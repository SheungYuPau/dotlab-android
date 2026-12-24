package lab.dotbridge;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.regex.Pattern;

import lab.dotbridge.NoteEngine.Code;
import lab.dotbridge.NoteEngine.Entry;
import lab.dotbridge.NoteEngine.Folder;
import lab.dotbridge.NoteEngine.Journal;
import lab.dotbridge.NoteEngine.Problem;
import static lab.dotbridge.NoteEngine.sha;

/** One task, one folder, one authenticated principal. File contents are inert data. */
final class Workspace {
    enum Right { LIST, READ, CREATE, REVISE, PROBE, BUILD, OBSIDIAN, SHARE }
    enum Op { LIST, READ, CREATE, REVISE, PROBE, BUILD, TEST, OBSIDIAN, SHARE }

    interface Guard extends NoteEngine.Gate {
        String environment() throws Problem;
    }

    static final int MAX_BYTES = 16384;
    static final int MAX_ENTRIES = 96;
    static final Pattern ID = Pattern.compile("[A-Z0-9]{8,24}");
    private static final Pattern HASH = Pattern.compile("[a-f0-9]{64}");
    private static final Pattern FILE = Pattern.compile("[\\p{L}\\p{Nd}][\\p{L}\\p{Nd}\\p{M}_ -]{0,63}\\.(md|txt)");
    private static final Pattern PAGE = Pattern.compile("[\\p{L}\\p{Nd}][\\p{L}\\p{Nd}\\p{M}_ -]{0,63}\\.html");
    static boolean sourceName(String name) {
        return name != null && FILE.matcher(name).matches() && !name.contains(" .");
    }
    static boolean allowedName(String name) {
        return sourceName(name) || (name != null && PAGE.matcher(name).matches() && !name.contains(" ."));
    }

    static final class Command {
        final String id, name, version, text;
        final Op op;
        Command(String id, Op op, String name, String version, String text) {
            this.id = id; this.op = op; this.name = name; this.version = version; this.text = text;
        }

        void validate() throws Problem {
            if (id == null || !ID.matcher(id).matches() || op == null || name == null ||
                    version == null || text == null) throw new Problem(Code.BAD_REQUEST);
            if (op == Op.LIST || op == Op.PROBE) {
                if (!name.isEmpty() || !text.isEmpty() || !version.isEmpty()) throw new Problem(Code.BAD_REQUEST);
                return;
            }
            if (!sourceName(name)) throw new Problem(Code.INVALID_FILE);
            if ((op == Op.BUILD || op == Op.TEST || op == Op.OBSIDIAN) && !name.endsWith(".md"))
                throw new Problem(Code.INVALID_FILE);
            if (op == Op.REVISE || op == Op.BUILD || op == Op.TEST || op == Op.OBSIDIAN || op == Op.SHARE) {
                if (!HASH.matcher(version).matches()) throw new Problem(Code.BAD_REQUEST);
            } else if (!version.isEmpty()) throw new Problem(Code.BAD_REQUEST);
            if (op == Op.CREATE || op == Op.REVISE || op == Op.TEST) {
                safeText(text);
            } else if (!text.isEmpty()) throw new Problem(Code.BAD_REQUEST);
        }
    }

    static final class Reply {
        final Code code;
        final String name, hash, version, data;
        final int size;
        Reply(Code result) { this(result, "", "", "", 0, ""); }
        Reply(Code result, String value) { this(result, "", "", "", 0, value); }
        Reply(Code result, String name, String hash, String version, int size, String data) {
            this.code = result; this.name = name; this.hash = hash;
            this.version = version; this.size = size; this.data = data;
        }
    }

    private static final class Snapshot {
        final String handle, hash, version;
        final byte[] bytes;
        Snapshot(Folder folder, String handle, byte[] bytes) {
            this.handle = handle; this.bytes = bytes;
            hash = sha(bytes);
            version = sha(folder.target().canonical + "\n" + folder.target().revisionHandle(handle) + "\n" + hash);
        }
        Reply response(Code c, String name, String value) {
            return new Reply(c, name, hash, version, bytes.length, value);
        }
    }

    private final Folder folder;
    private final Journal journal;
    private final String principal;
    private final EnumSet<Right> rights;
    private final Guard guard;
    // Confined to the serialized run. A cancelled write may already have reached the provider.
    private boolean mutationAttempted;

    Workspace(Folder folder, Journal journal, String principal, EnumSet<Right> rights, Guard guard) {
        this.folder = folder; this.journal = journal; this.principal = principal;
        this.rights = rights.clone(); this.guard = guard;
    }

    private void require(Right permission) throws Problem {
        if (!rights.contains(permission)) throw new Problem(Code.OUT_OF_SCOPE);
    }

    private void authorize(Op op) throws Problem {
        switch (op) {
            case PROBE: require(Right.PROBE); break;
            case LIST: require(Right.LIST); break;
            case READ: require(Right.READ); break;
            case CREATE: require(Right.CREATE); break;
            case REVISE: require(Right.READ); require(Right.REVISE); break;
            case TEST: require(Right.READ); require(Right.BUILD); break;
            case BUILD: require(Right.READ); require(Right.BUILD); require(Right.CREATE); break;
            case OBSIDIAN: require(Right.READ); require(Right.OBSIDIAN); break;
            case SHARE: require(Right.READ); require(Right.SHARE); break;
            default: throw new Problem(Code.OUT_OF_SCOPE);
        }
        if (op != Op.PROBE && folder == null) throw new Problem(Code.TARGET_DENIED);
    }

    /** Closed subset. No embeds, front matter, raw HTML, control sequences or URLs. */
    static void safeText(String s) throws Problem {
        if (s.isEmpty() || s.trim().isEmpty() || s.startsWith("---") || s.contains("://")
                || s.contains("[") || s.contains("]") || s.contains("<") || s.contains(">")
                || s.indexOf(96) >= 0 || s.contains("\\") || s.contains("%%"))
            throw new Problem(Code.INVALID_FILE);
        if (s.length() > MAX_BYTES || s.getBytes(StandardCharsets.UTF_8).length > MAX_BYTES)
            throw new Problem(Code.TOO_LARGE);
        for (int i=0; i<s.length();) {
            int c = s.codePointAt(i);
            i += Character.charCount(c);
            int type = Character.getType(c);
            if ((Character.isISOControl(c) && c != '\n') || type == Character.FORMAT ||
                    type == Character.LINE_SEPARATOR || type == Character.PARAGRAPH_SEPARATOR ||
                    type == Character.SURROGATE || c == 0xfffd) throw new Problem(Code.INVALID_FILE);
        }
    }

    static String decode(byte[] value) throws Problem {
        try {
            return StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(value)).toString();
        } catch (CharacterCodingException e) { throw new Problem(Code.INVALID_FILE); }
    }

    Reply run(Command request) {
        synchronized (NoteEngine.class) {
            mutationAttempted = false;
            try {
                guard.check();
                request.validate();
                authorize(request.op);
                Reply result = execute(request);
                guard.check();
                return result;
            } catch (Problem e) {
                if (mutationAttempted && (e.code == Code.CANCELLED || e.code == Code.EXPIRED))
                    return new Reply(Code.UNCERTAIN);
                return new Reply(e.code);
            }
            catch (SecurityException e) { return new Reply(Code.ACCESS_DENIED); }
            catch (IOException | RuntimeException e) {
                return new Reply(mutationAttempted ? Code.UNCERTAIN : Code.IO_ERROR);
            }
        }
    }

    private Snapshot snapshot(String name, String identity) throws Problem, IOException {
        guard.check();
        String handle = folder.locate(name);
        if (handle == null || (identity != null && !sha(handle).equals(identity)))
            throw new Problem(Code.MISSING_OR_MOVED);
        guard.check();
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (InputStream input = folder.reopen(handle)) {
            if (input == null) throw new IOException();
            byte[] block = new byte[4096];
            for (;;) {
                int n = input.read(block);
                if (n == -1) break;
                if (n == 0) throw new IOException();
                if (bytes.size() + n > MAX_BYTES) throw new Problem(Code.TOO_LARGE);
                bytes.write(block, 0, n);
            }
        }
        if (!handle.equals(folder.locate(name))) throw new Problem(Code.MISSING_OR_MOVED);
        guard.check();
        return new Snapshot(folder, handle, bytes.toByteArray());
    }

    private Snapshot base(Command c) throws Problem, IOException {
        Snapshot source = snapshot(c.name, null);
        if (!c.version.isEmpty() && !c.version.equals(source.version)) throw new Problem(Code.STALE_BASE);
        safeText(decode(source.bytes));
        return source;
    }

    private Reply execute(Command c) throws Problem, IOException {
        if (c.op == Op.PROBE) return new Reply(Code.ENVIRONMENT, guard.environment());
        if (c.op == Op.LIST) {
            List<String> entries = folder.names();
            if (entries.size() > MAX_ENTRIES) throw new Problem(Code.DIRECTORY_TOO_LARGE);
            for (String item : entries) if (!sourceName(item)) throw new Problem(Code.INVALID_FILE);
            Collections.sort(entries);
            String listing = String.join("\n",entries);
            if (listing.getBytes(StandardCharsets.UTF_8).length > MAX_BYTES)
                throw new Problem(Code.DIRECTORY_TOO_LARGE);
            return new Reply(Code.LISTED,listing);
        }
        if (c.op == Op.CREATE) return publish(c, c.name, c.text);
        Snapshot source = base(c);
        String plain = decode(source.bytes);
        if (c.op == Op.READ) return source.response(Code.READ, c.name, plain);
        if (c.op == Op.OBSIDIAN || c.op == Op.SHARE) return source.response(Code.PENDING_USER, c.name, "");
        int split = c.name.lastIndexOf('.');
        String stem = c.name.substring(0,split);
        if (c.op == Op.REVISE) {
            String out = stem + "-v" + c.id + c.name.substring(split);
            return publish(c, out, c.text);
        }
        String html = MiniSite.compile(plain);
        if (c.op == Op.TEST) return new Reply(MiniSite.test(html, c.text) ? Code.TEST_PASSED : Code.TEST_FAILED);
        return publish(c, stem + "-" + c.id + ".html", html);
    }

    /** Monotonic journal. A failed create can only be inspected or re-read. */
    private Reply publish(Command c, String name, String content) throws IOException, Problem {
        if (!allowedName(name)) throw new Problem(Code.INVALID_FILE);
        byte[] expected = content.getBytes(StandardCharsets.UTF_8);
        if (expected.length > MAX_BYTES) throw new Problem(Code.TOO_LARGE);
        String key = sha("task\n" + principal + "\n" + c.id);
        String tree = folder.target().opaqueId;
        String binding = sha(tree + "\n" + c.op + "\n" + c.name + "\n" + c.version + "\n" + name + "\n" + sha(expected));
        Entry saved = journal.find(key);
        Code success;
        String identity;
        if (saved != null) {
            if (!saved.binding.equals(binding)) throw new Problem(Code.ID_CONFLICT);
            identity = saved.document;
            if (identity == null) throw new Problem(Code.UNCERTAIN);
            success = saved.complete ? Code.REPLAY_VERIFIED : Code.RECOVERED;
        } else {
            guard.check();
            folder.checkNew(name);
            if (c.op != Op.CREATE) base(c);
            guard.check();
            if (c.op == Op.REVISE)
                journal.claimRevision(key, binding, sha(folder.target().canonical + "\n" + c.name + "\n" + c.version));
            else journal.reserve(key, binding);
            guard.check();
            mutationAttempted = true;
            String handle = folder.create(name,guard);
            if (handle == null || handle.isEmpty()) throw new Problem(Code.UNCERTAIN);
            identity = sha(handle);
            journal.attach(key, identity);
            if (c.op != Op.CREATE) base(c);
            guard.check();
            folder.writeNew(handle, name, expected.clone(),guard);
            success = Code.VERIFIED;
        }
        Snapshot actual = snapshot(name, identity);
        if (!Arrays.equals(actual.bytes, expected)) throw new Problem(Code.MISMATCH);
        if (c.op != Op.CREATE) base(c);
        guard.check();
        if (success != Code.REPLAY_VERIFIED) journal.finish(key);
        return actual.response(success, name, "");
    }
}
