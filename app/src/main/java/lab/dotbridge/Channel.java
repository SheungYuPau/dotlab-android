package lab.dotbridge;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Proxy;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.SecureRandom;
import java.security.Signature;
import java.security.cert.CertificateException;
import java.security.cert.X509Certificate;
import java.util.Base64;
import java.util.Collection;
import java.util.EnumSet;
import java.util.List;
import java.util.concurrent.Executor;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;

import lab.dotbridge.NoteEngine.Code;
import lab.dotbridge.NoteEngine.Problem;
import lab.dotbridge.Workspace.Command;
import lab.dotbridge.Workspace.Op;
import lab.dotbridge.Workspace.Reply;
import lab.dotbridge.Workspace.Right;

/** One outbound TLS connection for a currently authorized task. Never accepts a socket. */
final class Channel implements AutoCloseable {
    enum State { CONNECTING, COMPARE, ONLINE, RETRYING, REJECTED, UNTRUSTED, ENDED }
    interface Listener {
        void status(State state);
        void check() throws Problem;
        default void admit() throws Problem {}
        Reply execute(Command command, Cancellation cancellation);
    }
    interface Cancellation { boolean cancelled(); }

    static final class Endpoint implements X509TrustManager {
        final String address, pin;
        final int port;
        private final byte[] ip = new byte[4];
        // One endpoint per lease. A rejected certificate permanently invalidates that lease.
        private volatile boolean rejected;

        Endpoint(String descriptor) throws Problem {
            try {
                String[] pieces = descriptor.split("\\|",-1);
                if (pieces.length != 4 || !pieces[0].equals("D2") || !pieces[3].matches("[a-f0-9]{64}"))
                    throw new Problem(Code.INVALID_PAIRING);
                address = pieces[1];
                port = Integer.parseInt(pieces[2]);
                pin = pieces[3];
                if (port < 1024 || port > 65535 || !Integer.toString(port).equals(pieces[2]))
                    throw new Problem(Code.INVALID_PAIRING);
                String[] octets = address.split("\\.",-1);
                if (octets.length != 4) throw new Problem(Code.INVALID_PAIRING);
                for (int i=0; i<4; i++) {
                    int value = Integer.parseInt(octets[i]);
                    if (value < 0 || value > 255 || !Integer.toString(value).equals(octets[i]))
                        throw new Problem(Code.INVALID_PAIRING);
                    ip[i] = (byte)value;
                }
                int a = ip[0] & 255, b = ip[1] & 255;
                if (!address.equals("127.0.0.1") && a != 10 && !(a == 172 && b >= 16 && b <= 31)
                        && !(a == 192 && b == 168)) throw new Problem(Code.INVALID_PAIRING);
            } catch (RuntimeException e) { throw new Problem(Code.INVALID_PAIRING); }
        }

        @Override public X509Certificate[] getAcceptedIssuers() { return new X509Certificate[0]; }
        @Override public void checkClientTrusted(X509Certificate[] chain, String type) throws CertificateException {
            throw new CertificateException();
        }
        @Override public void checkServerTrusted(X509Certificate[] chain, String type) throws CertificateException {
            try { verifyCertificate(chain); }
            catch (CertificateException | RuntimeException e) {
                rejected = true;
                throw new CertificateException();
            }
        }
        private void verifyCertificate(X509Certificate[] chain) throws CertificateException {
            if (rejected || chain == null || chain.length != 1) throw new CertificateException();
            X509Certificate leaf = chain[0];
            leaf.checkValidity();
            if (!"EC".equals(leaf.getPublicKey().getAlgorithm()) || !pin.equals(NoteEngine.sha(leaf.getEncoded()))
                    || leaf.getBasicConstraints() != -1) throw new CertificateException();
            try { leaf.verify(leaf.getPublicKey()); }
            catch (GeneralSecurityException e) { throw new CertificateException(); }
            Collection<List<?>> names = leaf.getSubjectAlternativeNames();
            if (names != null) for (List<?> san : names) {
                if (san.size()==2 && Integer.valueOf(7).equals(san.get(0)) && address.equals(san.get(1))) return;
            }
            throw new CertificateException();
        }
    }

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final int LIMIT = 32768;
    private final Endpoint endpoint;
    private final KeyPair identity;
    private final Listener listener;
    private final Executor workers;
    private final String task, permissions;
    private volatile boolean closed;
    private volatile Socket socket;
    private volatile Job job;
    private DataInputStream reader;
    private DataOutputStream writer;
    private X509Certificate peer;
    private String binding;
    private int incoming, outgoing;

    Channel(Endpoint endpoint, KeyPair identity, String task, EnumSet<Right> rights,
            Executor workers, Listener listener) {
        this.endpoint = endpoint;
        this.identity = identity;
        this.task = task;
        this.workers = workers;
        this.listener = listener;
        StringBuilder caps = new StringBuilder();
        for (Right right : rights) {
            if (caps.length()>0) caps.append(',');
            caps.append(right.name());
        }
        permissions = caps.toString();
    }

    static String randomHex(int bytes) {
        byte[] value = new byte[bytes];
        RANDOM.nextBytes(value);
        StringBuilder text = new StringBuilder();
        for (byte b : value) text.append(Character.forDigit((b & 255) >> 4,16)).append(Character.forDigit(b & 15,16));
        return text.toString();
    }
    private static byte[] ascii(String text) { return text.getBytes(StandardCharsets.US_ASCII); }
    private static String encode(byte[] bytes) { return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes); }
    private static String encode(String s) { return encode(s.getBytes(StandardCharsets.UTF_8)); }
    private static byte[] decode(String s) throws IOException {
        try {
            byte[] data = Base64.getUrlDecoder().decode(s);
            if (s.equals(encode(data))) return data;
        } catch (IllegalArgumentException ignored) { /* noncanonical */ }
        throw new IOException();
    }

    private String read() throws IOException {
        int count = reader.readInt();
        if (count <= 0 || count > LIMIT) throw new IOException();
        byte[] bytes = new byte[count];
        reader.readFully(bytes);
        for (byte b : bytes) if (b < 32 || b > 126) throw new IOException();
        return new String(bytes, StandardCharsets.US_ASCII);
    }
    private void write(String line) throws IOException {
        byte[] bytes = ascii(line);
        if (bytes.length > LIMIT || closed) throw new IOException();
        writer.writeInt(bytes.length);
        writer.write(bytes);
        writer.flush();
    }
    private String sign(String text) throws GeneralSecurityException {
        Signature signer = Signature.getInstance("SHA256withECDSA");
        signer.initSign(identity.getPrivate());
        signer.update(ascii(text));
        return encode(signer.sign());
    }

    /** Each new socket has a fresh two-sided challenge. Never resume pending operations. */
    void exchange() throws IOException, GeneralSecurityException, Problem {
        listener.check();
        listener.status(State.CONNECTING);
        SSLContext tls = SSLContext.getInstance("TLS");
        tls.init(null, new TrustManager[]{endpoint}, RANDOM);
        try (Socket raw = new Socket(Proxy.NO_PROXY)) {
            socket = raw;
            if (closed) return;
            raw.connect(new InetSocketAddress(InetAddress.getByAddress(endpoint.ip),endpoint.port), 15000);
            raw.setSoTimeout(25000);
            try (SSLSocket secure = (SSLSocket)tls.getSocketFactory().createSocket(
                    raw,endpoint.address,endpoint.port,true)) {
                secure.setEnabledProtocols(new String[]{"TLSv1.3"});
                secure.setSoTimeout(25000);
                // Conscrypt can signal an EOF before receiving a certificate as a handshake
                // exception. Retry transport failures only. No identity or payload has been sent.
                try { secure.startHandshake(); }
                catch (IOException failure) {
                    if (endpoint.rejected) throw new GeneralSecurityException();
                    for (Throwable cause=failure; cause != null; cause=cause.getCause()) {
                        if (cause instanceof CertificateException) throw new GeneralSecurityException();
                    }
                    throw failure;
                }
                peer = (X509Certificate)secure.getSession().getPeerCertificates()[0];
                endpoint.checkServerTrusted(new X509Certificate[]{peer}, "EC");
                reader = new DataInputStream(new BufferedInputStream(secure.getInputStream()));
                writer = new DataOutputStream(secure.getOutputStream());
                String challenge = read();
                if (!challenge.matches("D2\\|[a-f0-9]{64}")) throw new IOException();
                String nonce = randomHex(32);
                String hello = "JOIN|" + nonce + "|" + encode(identity.getPublic().getEncoded()) +
                        "|" + task + "|" + permissions;
                String transcript = "D2|" + endpoint.pin + "|" + challenge.substring(3);
                binding = transcript + "|" + nonce + "|" + task;
                listener.check();
                write(hello + "|" + sign(transcript + "|" + hello));
                String reply = read();
                if ("COMPARE".equals(reply)) {
                    listener.status(State.COMPARE);
                    secure.setSoTimeout(185000);
                    reply = read();
                }
                if (!"READY".equals(reply)) throw new Problem(Code.NOT_PAIRED);
                listener.check();
                secure.setSoTimeout(110000);
                listener.status(State.ONLINE);
                while (!closed) receive(read());
            }
        } finally { close(); }
    }

    private synchronized void send(String payload) throws IOException, GeneralSecurityException, Problem {
        listener.check();
        String line = (++outgoing) + "|" + payload;
        String signature = sign(binding + "|P|" + line);
        listener.check();
        write(line + "|" + signature);
    }

    private void receive(String frame) throws IOException, GeneralSecurityException, Problem {
        listener.check();
        int separator = frame.lastIndexOf('|');
        if (separator < 1) throw new IOException();
        String message = frame.substring(0,separator);
        Signature verifier = Signature.getInstance("SHA256withECDSA");
        verifier.initVerify(peer.getPublicKey());
        verifier.update(ascii(binding + "|H|" + message));
        if (!verifier.verify(decode(frame.substring(separator+1)))) throw new GeneralSecurityException();
        String[] values = message.split("\\|",-1);
        if (values.length < 2 || !Integer.toString(++incoming).equals(values[0]) || incoming > 256)
            throw new GeneralSecurityException();
        if ("PING".equals(values[1]) && values.length == 2) {
            send("PONG");
            return;
        }
        if (values.length < 3 || !Workspace.ID.matcher(values[2]).matches()) throw new IOException();
        String id = values[2];
        if ("CANCEL".equals(values[1]) && values.length == 3) {
            Job running = job;
            if (running != null && id.equals(running.command.id)) running.cancel = true;
            return;
        }
        if (values.length != 7 || !"REQUEST".equals(values[1])) throw new IOException();
        // The per-lease limit also applies to rejected requests and survives reconnects.
        listener.admit();
        Command command;
        try {
            command = new Command(id, Op.valueOf(values[3]), Workspace.decode(decode(values[4])),
                values[5], Workspace.decode(decode(values[6])));
            // Workspace.run performs the schema check inside the audited operation.
        } catch (Problem e) { respond(id,new Reply(e.code)); return; }
        catch (IllegalArgumentException e) { respond(id,new Reply(Code.BAD_REQUEST)); return; }
        synchronized (this) {
            if (job != null) { respond(id,new Reply(Code.BUSY)); return; }
            job = new Job(command);
            workers.execute(job);
        }
    }

    private void respond(String id, Reply r) throws GeneralSecurityException, IOException, Problem {
        send("RESULT|" + id + "|" + r.code + "|" + encode(r.name) + "|" + r.hash +
            "|" + r.version + "|" + r.size + "|" + encode(r.data));
    }

    private final class Job implements Cancellation, Runnable {
        final Command command;
        volatile boolean cancel;
        Job(Command command) { this.command = command; }
        @Override public boolean cancelled() { return cancel || closed; }
        @Override public void run() {
            try {
                Reply r = listener.execute(command,this);
                synchronized (Channel.this) {
                    if (cancel && (r.code == Code.READ || r.code == Code.LISTED || r.code == Code.ENVIRONMENT))
                        r = new Reply(Code.CANCELLED);
                    respond(command.id,r);
                    job = null;
                }
            } catch (IOException | GeneralSecurityException | Problem | RuntimeException e) { close(); }
        }
    }

    @Override public void close() {
        closed = true;
        Socket current = socket;
        if (current != null) {
            try { current.close(); }
            catch (IOException ignored) { /* closed */ }
        }
    }
}
