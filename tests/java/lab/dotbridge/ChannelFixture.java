package lab.dotbridge;

import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.spec.ECGenParameterSpec;
import java.util.EnumSet;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import lab.dotbridge.NoteEngine.Code;
import lab.dotbridge.NoteEngine.Problem;
import lab.dotbridge.Workspace.Command;
import lab.dotbridge.Workspace.Reply;
import lab.dotbridge.Workspace.Right;

/** JVM only. Reuses production TLS, signatures, parser and engine against disposable files. */
public final class ChannelFixture {
    private ChannelFixture() {}

    public static void main(String[] args) throws Exception {
        KeyPairGenerator generator=KeyPairGenerator.getInstance("EC");
        generator.initialize(new ECGenParameterSpec("secp256r1"));
        KeyPair pair=generator.generateKeyPair();
        System.out.println(NoteEngine.sha(pair.getPublic().getEncoded()));
        Channel.Endpoint endpoint=new Channel.Endpoint(args[0]);
        EnumSet<Right> rights=EnumSet.of(Right.CREATE,Right.READ,Right.REVISE,Right.LIST,Right.BUILD,Right.PROBE);
        EngineTest.Trial trial=new EngineTest.Trial();
        ExecutorService pool=Executors.newSingleThreadExecutor();
        String task=Channel.randomHex(16);
        Channel.Listener action=new Channel.Listener() {
            @Override public void check() {}
            @Override public void status(Channel.State state) { System.out.println(state); }
            @Override public Reply execute(Command c, Channel.Cancellation cancellation) {
                Workspace.Guard guard=new Workspace.Guard() {
                    @Override public String environment() { return "JVM synthetic"; }
                    @Override public void check() throws Problem {
                        if (c.id.equals("CANCEL01")) {
                            System.out.println("BARRIER");
                            for(int i=0;i<1000 && !cancellation.cancelled();i++) {
                                try { Thread.sleep(10); }
                                catch(InterruptedException e) { Thread.currentThread().interrupt(); throw new Problem(Code.CANCELLED); }
                            }
                        }
                        if (cancellation.cancelled()) throw new Problem(Code.CANCELLED);
                    }
                };
                return new Workspace(trial.disk,trial.journal,endpoint.pin,rights,guard).run(c);
            }
        };
        try {
            for(int i=0; i<Integer.parseInt(args[1]); i++) {
                try (Channel channel=new Channel(endpoint,pair,task,rights,pool,action)) {
                    channel.exchange();
                } catch (Problem e) { System.out.println(e.code); }
                catch(javax.net.ssl.SSLException | java.security.GeneralSecurityException e) {
                    System.out.println("UNTRUSTED");
                } catch(java.io.IOException e) { System.out.println("DISCONNECTED"); }
            }
        } finally { pool.shutdownNow(); }
    }
}
