package lab.dotbridge;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * One explicit human approval creates at most one synthetic note.
 * No Android, network, app, command, or generic path API is needed here.
 */
public final class NoteEngine {
    private NoteEngine() {}

    public enum Code {
        VERIFIED, REPLAY_VERIFIED, RECOVERED,
        BAD_REQUEST, APPROVAL_REQUIRED, TARGET_DENIED, NOT_EMPTY,
        ID_CONFLICT, UNCERTAIN, MISSING_OR_MOVED, MISMATCH,
        ACCESS_DENIED, IO_ERROR, JOURNAL_ERROR, NOT_VERIFIED,
        OPEN_DISPATCHED, APP_UNAVAILABLE, APP_UNTRUSTED, OPEN_DENIED,
        PROVIDER_DENIED, LOCATION_DENIED, DIRECTORY_TOO_LARGE, INVALID_FILE,
        TOO_LARGE, OUT_OF_SCOPE, STALE_BASE, REVISION_EXISTS, CANCELLED, EXPIRED,
        LISTED, READ, TEST_PASSED, TEST_FAILED, ENVIRONMENT, STARTED, PENDING_USER, BUSY,
        USER_DECLINED, NOT_CONNECTED, INVALID_PAIRING, NOT_PAIRED, SESSION_LIMIT
    }

    public static final class Problem extends Exception {
        private static final long serialVersionUID = 1L;
        public final Code code;
        public Problem(Code code) { super(code.name()); this.code = code; }
    }

    // These words are labels on a user-supplied line, never a proof of origin.
    private static final Pattern LINE = Pattern.compile(
        "(dot|chat|codex) ([A-Z0-9]{8}) (虚构：[㐀-䶿一-鿿A-Za-z0-9，。？！、；：‘’“”（）《》 ]{1,96})");

    public static final class Request {
        public final String source, id, text, filename;
        private Request(Matcher m) {
            source = m.group(1);
            id = m.group(2);
            text = m.group(3);
            filename = "Idea-" + id + ".md";
        }

        private byte[] bytes() { return text.getBytes(StandardCharsets.UTF_8); }
    }

    public static Request parse(String line) throws Problem {
        if (line == null || line.length() > 220) throw new Problem(Code.BAD_REQUEST);
        // Some clients copy a final newline after a fenced line. Never fold internal lines.
        if (line.endsWith("\r\n")) line = line.substring(0, line.length()-2);
        else if (line.endsWith("\n")) line = line.substring(0, line.length()-1);
        Matcher m = LINE.matcher(line);
        if (!m.matches() || m.group(3).endsWith(" ") || m.group(3).startsWith("虚构： ")) {
            throw new Problem(Code.BAD_REQUEST);
        }
        return new Request(m);
    }

    /**
     * Strict subset of the AOSP local provider's IDs. Never turn these into File paths.
     * Only a system-picked tree can create a binding. Remote commands cannot select one.
     */
    public static final class Target {
        private static final Pattern SEGMENT = Pattern.compile(
            "[\\p{L}\\p{Nd}][\\p{L}\\p{M}\\p{Nd} _-]{0,63}");
        public final String opaqueId, vault, folder, display;
        final String canonical;
        private final String[] parts;
        private Target(String id, String[] parts) {
            this.opaqueId = id;
            canonical = id.startsWith("home:") ? "primary:Documents/" + id.substring(5) : id;
            this.parts = parts;
            this.folder = parts[parts.length-1];
            this.vault = parts.length > 1 && !publicRoot(parts[parts.length-2])
                ? parts[parts.length-2] : folder;
            this.display = (id.startsWith("home:") ? "Documents/" : "") + String.join("/", parts);
        }
        private static boolean publicRoot(String name) {
            switch (name.toLowerCase(Locale.ROOT)) {
                case "documents": case "download": case "downloads": case "dcim": case "pictures":
                case "music": case "movies": case "podcasts": case "bluetooth": case "recordings":
                case "alarms": case "audiobooks": case "notifications": case "ringtones": return true;
                default: return false;
            }
        }
        public static Target match(String provider, String id) throws Problem {
            if (!"com.android.externalstorage.documents".equals(provider)) throw new Problem(Code.PROVIDER_DENIED);
            if (id == null || id.length() > 256 || !(id.startsWith("primary:") || id.startsWith("home:")))
                throw new Problem(Code.LOCATION_DENIED);
            String[] parts = id.substring(id.indexOf(':')+1).split("/", -1);
            if (parts.length > 8 || (parts.length == 1 && publicRoot(parts[0])))
                throw new Problem(Code.LOCATION_DENIED);
            for (String part : parts) {
                if (!SEGMENT.matcher(part).matches() || part.endsWith(" ")
                        || "android".equalsIgnoreCase(part) || "lost_dir".equalsIgnoreCase(part))
                    throw new Problem(Code.LOCATION_DENIED);
            }
            return new Target(id, parts);
        }
        boolean validChildId(String id, String name) {
            // Documents' home: alias may be returned as primary:Documents/ by AOSP.
            return (opaqueId + "/" + name).equals(id) || (canonical + "/" + name).equals(id);
        }
        // Normalization is used only for detecting competing revisions. A different picker
        // ID must never substitute for the grant bound to an earlier receipt.
        String revisionHandle(String handle) {
            if (handle.startsWith(opaqueId + "/")) return canonical + handle.substring(opaqueId.length());
            return handle;
        }

        public String relative(String chosenVault, String file) throws Problem {
            int start = -1;
            for (int i=0; i<parts.length; i++) {
                if (!parts[i].equals(chosenVault)) continue;
                if (start != -1 || publicRoot(parts[i])) throw new Problem(Code.LOCATION_DENIED);
                start = i+1;
            }
            if (start < 0 || !Workspace.sourceName(file) || !file.endsWith(".md"))
                throw new Problem(Code.LOCATION_DENIED);
            StringBuilder path = new StringBuilder();
            for (int i=start; i<parts.length; i++) path.append(parts[i]).append('/');
            return path.append(file).toString();
        }
    }

    interface Gate { void check() throws Problem; }

    /** All handles identify exact direct children of one picked tree. */
    public interface Folder {
        Target target();
        String locate(String name) throws IOException, Problem;
        default void checkNew(String name) throws IOException, Problem {
            if (locate(name) != null) throw new Problem(Code.NOT_EMPTY);
        }
        List<String> names() throws IOException, Problem;
        String create(String name) throws IOException, Problem;
        void writeNew(String handle, String name, byte[] bytes) throws IOException, Problem;
        default String create(String name, Gate gate) throws IOException, Problem {
            gate.check();
            return create(name);
        }
        default void writeNew(String handle, String name, byte[] bytes, Gate gate) throws IOException, Problem {
            gate.check();
            writeNew(handle, name, bytes);
        }
        InputStream reopen(String handle) throws IOException, Problem;
    }

    public static final class Entry {
        public final String binding, document;
        public final boolean complete;
        public Entry(String binding, String document, boolean complete) {
            this.binding = binding;
            this.document = document;
            this.complete = complete;
        }
    }

    /** Implementations persist each step before returning. reserve must be exclusive. */
    public interface Journal {
        Entry find(String key) throws Problem;
        void reserve(String key, String binding) throws Problem;
        void claimRevision(String key, String binding, String base) throws Problem;
        void attach(String key, String document) throws Problem;
        void finish(String key) throws Problem;
    }

    public static String sha(String value) {
        return sha(value.getBytes(StandardCharsets.UTF_8));
    }

    static String sha(byte[] value) {
        final byte[] digest;
        try {
            digest = MessageDigest.getInstance("SHA-256").digest(value);
        } catch (NoSuchAlgorithmException e) {
            throw new AssertionError(e);
        }
        char[] output = new char[digest.length * 2];
        String hex = "0123456789abcdef";
        for (int i = 0; i < digest.length; ++i) {
            output[2*i] = hex.charAt((digest[i] >>> 4) & 15);
            output[2*i+1] = hex.charAt(digest[i] & 15);
        }
        return new String(output);
    }

    /** Created only by a successful read-back. Read from a fresh stream, never from the draft. */
    public static final class Verified {
        public final Request request;
        public final Target target;
        public final String readback, hash;
        public final int size;
        private Verified(Request req, Target target, byte[] bytes) {
            request = req;
            this.target = target;
            readback = new String(bytes, StandardCharsets.UTF_8);
            size = bytes.length;
            hash = sha(bytes);
        }
    }

    public static final class Result {
        public final Code code;
        public final Verified note;
        private Result(Code code, Verified note) {
            this.code = code;
            this.note = note;
        }
        public String receipt() {
            if (note == null) return code.name();
            return code.name() + " " + note.request.source + " " + note.request.id +
                " bytes=" + note.size + " sha256=" + note.hash;
        }
    }

    /** Guard all entry points within this single-process app. SQLite also enforces unique keys. */
    public static synchronized Result check(Request r, Folder folder, Journal journal,
                                             boolean approved, boolean readOnly) {
        if (!approved) return new Result(Code.APPROVAL_REQUIRED, null);
        if (r == null) return new Result(Code.BAD_REQUEST, null);
        if (folder == null || folder.target() == null) return new Result(Code.TARGET_DENIED, null);
        try {
            Target t = folder.target();
            String key = sha("local-proposal\n" + r.id);
            String binding = sha(t.opaqueId + "\n" + r.source + "\n" + r.text);
            Entry row = journal.find(key);
            byte[] expected = r.bytes();
            String docHash;
            Code ok;
            if (row == null) {
                if (readOnly) throw new Problem(Code.NOT_VERIFIED);
                folder.checkNew(r.filename);
                journal.reserve(key, binding);     // no mutation before reservation
                String handle = folder.create(r.filename);
                if (handle == null || handle.isEmpty()) throw new Problem(Code.UNCERTAIN);
                docHash = sha(handle);
                journal.attach(key, docHash);      // even if interrupted, never write again
                folder.writeNew(handle, r.filename, expected.clone());
                ok = Code.VERIFIED;
            } else {
                if (!binding.equals(row.binding)) throw new Problem(Code.ID_CONFLICT);
                if (row.document == null) throw new Problem(Code.UNCERTAIN);
                if (readOnly && !row.complete) throw new Problem(Code.NOT_VERIFIED);
                docHash = row.document;
                ok = row.complete ? Code.REPLAY_VERIFIED : Code.RECOVERED;
            }

            String actualHandle = folder.locate(r.filename);
            if (actualHandle == null || !docHash.equals(sha(actualHandle))) {
                throw new Problem(Code.MISSING_OR_MOVED);
            }
            byte[] actual = new byte[expected.length];
            try (InputStream in = folder.reopen(actualHandle)) {
                if (in == null) throw new IOException();
                int n = 0;
                while (n < expected.length) {
                    int got = in.read(actual, n, expected.length - n);
                    if (got <= 0) throw new Problem(Code.MISMATCH);
                    n += got;
                }
                if (in.read() != -1 || !Arrays.equals(expected, actual)) throw new Problem(Code.MISMATCH);
            }
            if (!actualHandle.equals(folder.locate(r.filename))) throw new Problem(Code.MISSING_OR_MOVED);
            if (ok != Code.REPLAY_VERIFIED) journal.finish(key);
            return new Result(ok, new Verified(r, t, actual));
        } catch (Problem e) {
            return new Result(e.code, null);
        } catch (SecurityException e) {
            return new Result(Code.ACCESS_DENIED, null);
        } catch (IOException | RuntimeException e) {
            return new Result(Code.IO_ERROR, null);
        }
    }

    /** Optional foreground action. An error here does not undo or repeat a verified write. */
    public interface Opener {
        void request(Verified note) throws Problem;
    }

    public static Code openAfterCheck(Result check, boolean userTapped, Opener app) {
        if (!userTapped) return Code.APPROVAL_REQUIRED;
        if (check == null || check.note == null) return Code.NOT_VERIFIED;
        if (app == null) return Code.APP_UNAVAILABLE;
        try {
            app.request(check.note);
            return Code.OPEN_DISPATCHED;
        } catch (Problem e) {
            return e.code;
        } catch (RuntimeException e) {
            return Code.OPEN_DENIED;
        }
    }
}
