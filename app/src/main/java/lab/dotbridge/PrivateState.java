package lab.dotbridge;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.SystemClock;
import android.provider.Settings;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.KeyStore;
import java.security.PrivateKey;
import java.security.spec.ECGenParameterSpec;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/** Optional, explicitly saved synthetic draft. No persisted remote lease, work queue or plaintext note. */
final class PrivateState {
    private static final String STORE = "AndroidKeyStore", DRAFT = "draft", HOST = "host";
    static final long DRAFT_LIFE = 30 * 60_000L;
    private final Context app;
    private final SharedPreferences prefs;

    PrivateState(Context context) {
        app = context.getApplicationContext();
        prefs = app.getSharedPreferences("pilot",Context.MODE_PRIVATE);
    }

    private static KeyStore keys() throws Exception {
        KeyStore store = KeyStore.getInstance(STORE);
        store.load(null);
        return store;
    }

    synchronized KeyPair pair(String descriptor) throws Exception {
        Channel.Endpoint target = new Channel.Endpoint(descriptor);
        String existing = host();
        if (!existing.isEmpty() && !existing.equals(descriptor)) throw new IllegalStateException();
        String alias = "pair-" + target.pin;
        KeyStore store = keys();
        if (store.containsAlias(alias)) {
            if (existing.isEmpty()) store.deleteEntry(alias);
            else return new KeyPair(store.getCertificate(alias).getPublicKey(), (PrivateKey)store.getKey(alias,null));
        }
        KeyPairGenerator generator = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC,STORE);
        generator.initialize(new KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_SIGN)
            .setAlgorithmParameterSpec(new ECGenParameterSpec("secp256r1"))
            .setDigests(KeyProperties.DIGEST_SHA256).build());
        KeyPair result = generator.generateKeyPair();
        if (!prefs.edit().putString(HOST,descriptor).commit()) {
            store.deleteEntry(alias);
            throw new IllegalStateException();
        }
        return result;
    }

    String host() { return prefs.getString(HOST,""); }
    synchronized void forgetPeer() throws Exception {
        String descriptor = host();
        if (descriptor.isEmpty()) return;
        keys().deleteEntry("pair-" + new Channel.Endpoint(descriptor).pin);
        if (!prefs.edit().remove(HOST).commit()) throw new IllegalStateException();
    }

    boolean saved() { return prefs.contains(DRAFT); }
    private int boot() throws Settings.SettingNotFoundException {
        return Settings.Global.getInt(app.getContentResolver(),Settings.Global.BOOT_COUNT);
    }

    // Only the small preference commit is inside this lock. Keystore operations stay on the I/O queue.
    private int generation;
    synchronized int token() { return generation; }
    synchronized boolean invalidate() {
        generation++;
        return !saved() || prefs.edit().remove(DRAFT).commit();
    }

    boolean releaseBlocked() { return prefs.getBoolean("releasing",false); }
    // Tie the system grant to the exact tree and mode the owner actually chose.
    // A missing, stale or broader grant after process death must never silently rebind.
    private static String scope(SafFolder f) {
        return f == null ? "" : NoteEngine.sha("tree\n" + f.target().opaqueId + "\n" + f.writable);
    }
    boolean scopeMatches(SafFolder folder) {
        return !releaseBlocked() && scope(folder).equals(prefs.getString("scope",""));
    }
    boolean confirmScope(SafFolder folder) {
        if (!folder.persistent() || releaseBlocked()) return false;
        return prefs.edit().putString("scope",scope(folder)).commit();
    }
    boolean markReleasing(boolean value) {
        return prefs.edit().remove("scope").putBoolean("releasing",value).commit();
    }

    static final class Saved {
        final String line, receipt;
        final int bootNumber;
        final long wall, start;
        Saved(int bootNumber, long wall, long start, String line, String receipt) {
            this.bootNumber = bootNumber;
            this.wall = wall;
            this.start = start;
            this.line = line;
            this.receipt = receipt;
        }
        long remaining() {
            long wallElapsed = System.currentTimeMillis() - wall;
            long elapsed = SystemClock.elapsedRealtime() - start;
            if (wallElapsed < 0 || elapsed < 0) return 0;
            return Math.max(0,DRAFT_LIFE - Math.max(elapsed,wallElapsed));
        }
    }

    void save(String line, String receipt, int token) throws Exception {
        NoteEngine.parse(line);
        if (saved() || token != token()) throw new IllegalStateException();
        KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, STORE);
        generator.init(new KeyGenParameterSpec.Builder(DRAFT,KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).build());
        SecretKey secret = generator.generateKey();
        seal(new Saved(boot(),System.currentTimeMillis(),SystemClock.elapsedRealtime(),line,receipt),secret,token);
    }

    private void seal(Saved saved, SecretKey secret, int token) throws Exception {
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, secret);
        byte[] text = saved.line.getBytes(StandardCharsets.UTF_8);
        byte[] receipt = saved.receipt.getBytes(StandardCharsets.UTF_8);
        byte[] message = ByteBuffer.allocate(24+text.length+receipt.length).putInt(saved.bootNumber)
            .putLong(saved.wall).putLong(saved.start).putInt(text.length).put(text).put(receipt).array();
        byte[] sealed = cipher.doFinal(message);
        byte[] iv = cipher.getIV();
        if (iv.length != 12) throw new IllegalStateException();
        String record = Base64.getEncoder().encodeToString(
            ByteBuffer.allocate(iv.length+sealed.length).put(iv).put(sealed).array());
        synchronized (this) {
            if (token != generation || saved.remaining() == 0 ||
                    !prefs.edit().putString(DRAFT,record).commit()) throw new IllegalStateException();
        }
    }

    // Update only the historical receipt for this exact draft. Never refresh its expiry.
    boolean record(String line, String receipt, int token) {
        if (!saved() || token != token()) return true;
        Saved prior = load();
        if (prior == null || !prior.line.equals(line)) return false;
        try {
            seal(new Saved(prior.bootNumber,prior.wall,prior.start,prior.line,receipt),
                (SecretKey)keys().getKey(DRAFT,null),token);
            return true;
        } catch (Exception e) { return false; }
    }

    Saved load() {
        if (!saved()) return null;
        try {
            byte[] sealed = Base64.getDecoder().decode(prefs.getString(DRAFT,""));
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE,keys().getKey(DRAFT,null),new GCMParameterSpec(128,sealed,0,12));
            ByteBuffer plain = ByteBuffer.wrap(cipher.doFinal(sealed,12,sealed.length-12));
            int bootNumber = plain.getInt();
            if (bootNumber != boot()) throw new IllegalStateException();
            long wall = plain.getLong(), start = plain.getLong();
            int count = plain.getInt();
            if (count <= 0 || count > 880 || count > plain.remaining()) throw new IllegalStateException();
            byte[] bytes = new byte[count];
            plain.get(bytes);
            String line = Workspace.decode(bytes);
            NoteEngine.parse(line);
            String receipt = StandardCharsets.UTF_8.newDecoder().decode(plain).toString();
            Saved result = new Saved(bootNumber,wall,start,line,receipt);
            if (result.remaining() <= 0) throw new IllegalStateException();
            return result;
        } catch (Exception e) {
            invalidate();
            removeKey();
            return null;
        }
    }

    boolean removeKey() {
        if (saved()) return false;
        try { keys().deleteEntry(DRAFT); return true; }
        catch (Exception e) { return false; }
    }
}
