package lab.dotbridge;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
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
        OPEN_DISPATCHED, APP_UNAVAILABLE, APP_UNTRUSTED, OPEN_DENIED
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

    /** Opaque IDs for the primary Android external-storage provider in this pilot.
     * No conversions to filesystem paths and no fallback for unknown providers.
     */
    public static final class Target {
        public final String opaqueId, vault, folder;
        private Target(String opaqueId, String folder) {
            this.opaqueId = opaqueId;
            this.vault = "DotLab";
            this.folder = folder;
        }
        public static Target match(String provider, String id) throws Problem {
            if ("com.android.externalstorage.documents".equals(provider) && id != null) {
                // Only these disposable folders are eligible. No nesting or caller-chosen paths.
                for (String folder : new String[]{"DotTest", "DotTest-02", "DotTest-03"}) {
                    // AOSP 10 can return home: for Documents. Keep the precise provider ID
                    // when binding the journal. Never translate between distinct grants.
                    for (String prefix : new String[]{"primary:Documents/DotLab/", "primary:DotLab/",
                            "home:DotLab/"}) {
                        if ((prefix + folder).equals(id)) return new Target(id, folder);
                    }
                }
            }
            throw new Problem(Code.TARGET_DENIED);
        }
    }

    /** All file operations are in the picked directory. There is no read-by-path entry point. */
    public interface Folder {
        Target target();
        boolean empty() throws IOException, Problem;
        String create(String name) throws IOException, Problem;
        void writeNew(String handle, String name, byte[] bytes) throws IOException, Problem;
        // Returns a handle only if there is exactly one eligible direct child.
        String soleChild(String name) throws IOException, Problem;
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
        void attach(String key, String document) throws Problem;
        void finish(String key) throws Problem;
    }

    public static String sha(String value) {
        return sha(value.getBytes(StandardCharsets.UTF_8));
    }

    private static String sha(byte[] value) {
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
            String key = sha(r.id);
            String binding = sha(t.opaqueId + "\n" + r.source + "\n" + r.text);
            Entry row = journal.find(key);
            byte[] expected = r.bytes();
            String docHash;
            Code ok;
            if (row == null) {
                if (readOnly) throw new Problem(Code.NOT_VERIFIED);
                if (!folder.empty()) throw new Problem(Code.NOT_EMPTY);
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

            String actualHandle = folder.soleChild(r.filename);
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
            if (!actualHandle.equals(folder.soleChild(r.filename))) throw new Problem(Code.MISSING_OR_MOVED);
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
