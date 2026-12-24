package lab.dotbridge;

import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.UriPermission;
import android.content.pm.ApplicationInfo;
import android.content.pm.ProviderInfo;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.os.ParcelFileDescriptor;
import android.provider.DocumentsContract;
import android.provider.DocumentsContract.Document;
import android.system.ErrnoException;
import android.system.Os;
import android.system.OsConstants;
import android.system.StructStat;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;

import lab.dotbridge.NoteEngine.Code;
import lab.dotbridge.NoteEngine.Problem;
import lab.dotbridge.NoteEngine.Target;

/** Exactly one local SAF tree. The picker result is checked independently of the requested rights. */
final class SafFolder implements NoteEngine.Folder {
    static final int READ = Intent.FLAG_GRANT_READ_URI_PERMISSION;
    static final int GRANTS = READ | Intent.FLAG_GRANT_WRITE_URI_PERMISSION;
    private final ContentResolver resolver;
    private final Target selected;
    private final Uri tree;
    private final Uri parent;
    private final Uri children;
    private String fresh;
    final boolean writable;
    private volatile boolean remembered;
    private volatile boolean revoked;

    static Intent picker() { return picker(true, false); }

    static Intent picker(boolean write, boolean remember) {
        return new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
            .addFlags((write ? GRANTS : READ) | Intent.FLAG_GRANT_PREFIX_URI_PERMISSION
                | (remember ? Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION : 0))
            .putExtra(Intent.EXTRA_LOCAL_ONLY, true);
    }

    // DocumentsUI may offer both persistable modes even for a temporary or read-only request.
    // On Android 10 an untaken offer can outlive its activity. Drop unused modes immediately.
    // Activity-owned access lasts until that task finishes. All writes check our own scope too.
    static int unusedOffer(int flags, boolean write, boolean remember) {
        if ((flags & Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION) == 0) return 0;
        int keep = remember ? (write ? GRANTS : READ) : 0;
        return flags & GRANTS & ~keep;
    }

    static void trimOffer(Context context, Intent result, boolean write, boolean remember) throws Problem {
        if (result == null || result.getData() == null) return;
        int release = unusedOffer(result.getFlags(),write,remember);
        if (release == 0) return;
        try { context.getContentResolver().releasePersistableUriPermission(result.getData(),release); }
        catch (RuntimeException e) { throw new Problem(Code.ACCESS_DENIED); }
    }

    static SafFolder bind(Context context, Intent response) throws Problem {
        return bind(context, response, true);
    }

    static SafFolder bind(Context context, Intent response, boolean write) throws Problem {
        try {
            int required = write ? GRANTS : READ;
            if (response == null || (response.getFlags() & required) != required)
                throw new Problem(Code.ACCESS_DENIED);
            Uri tree = response.getData();
            if (tree == null || !"content".equals(tree.getScheme()) || !DocumentsContract.isTreeUri(tree))
                throw new Problem(Code.TARGET_DENIED);
            String authority = tree.getAuthority();
            String id = DocumentsContract.getTreeDocumentId(tree);
            Target target = Target.match(authority, id);
            if (!tree.equals(DocumentsContract.buildTreeDocumentUri(authority, id)))
                throw new Problem(Code.TARGET_DENIED);
            ProviderInfo provider = context.getPackageManager().resolveContentProvider(authority, 0);
            if (provider == null || !"com.android.externalstorage".equals(provider.packageName)
                    || (provider.applicationInfo.flags & ApplicationInfo.FLAG_SYSTEM) == 0)
                throw new Problem(Code.PROVIDER_DENIED);
            return new SafFolder(context.getContentResolver(), tree, target, write);
        } catch (SecurityException e) {
            throw new Problem(Code.ACCESS_DENIED);
        } catch (RuntimeException e) {
            throw new Problem(Code.TARGET_DENIED);
        }
    }

    private SafFolder(ContentResolver resolver, Uri tree, Target target, boolean write) {
        this.resolver = resolver;
        this.selected = target;
        this.tree = tree;
        writable = write;
        parent = DocumentsContract.buildDocumentUriUsingTree(tree, target.opaqueId);
        children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, target.opaqueId);
    }

    static SafFolder restore(Context context) throws Problem {
        try {
            List<UriPermission> grants = context.getContentResolver().getPersistedUriPermissions();
            if (grants.isEmpty()) return null;
            if (grants.size() != 1) throw new Problem(Code.ACCESS_DENIED);
            UriPermission held = grants.get(0);
            if (!held.isReadPermission()) throw new Problem(Code.ACCESS_DENIED);
            boolean write = held.isWritePermission();
            SafFolder folder = bind(context, new Intent().setData(held.getUri()).addFlags(write ? GRANTS : READ), write);
            folder.remembered = true;
            return folder;
        } catch (RuntimeException e) { throw new Problem(Code.ACCESS_DENIED); }
    }

    static void forgetAll(Context context) throws Problem {
        try {
            ContentResolver cr = context.getContentResolver();
            // Releasing may mutate the returned list. Re-query after draining a snapshot.
            for (UriPermission held : new ArrayList<>(cr.getPersistedUriPermissions())) {
                int flags = (held.isReadPermission() ? READ : 0)
                    | (held.isWritePermission() ? Intent.FLAG_GRANT_WRITE_URI_PERMISSION : 0);
                cr.releasePersistableUriPermission(held.getUri(), flags);
            }
            if (!cr.getPersistedUriPermissions().isEmpty()) throw new Problem(Code.ACCESS_DENIED);
        } catch (RuntimeException e) { throw new Problem(Code.ACCESS_DENIED); }
    }

    void remember() throws Problem {
        if (revoked) throw new Problem(Code.ACCESS_DENIED);
        try {
            resolver.takePersistableUriPermission(tree, writable ? GRANTS : READ);
            remembered = true;
            checkGrant();
        } catch (RuntimeException e) { throw new Problem(Code.ACCESS_DENIED); }
    }
    void revoke() { revoked = true; }
    boolean persistent() { return remembered; }
    void checkGrant() throws Problem {
        if (revoked) throw new Problem(Code.ACCESS_DENIED);
        if (!remembered) return;
        try {
            List<UriPermission> grants = resolver.getPersistedUriPermissions();
            if (grants.size() != 1) throw new Problem(Code.ACCESS_DENIED);
            UriPermission grant = grants.get(0);
            if (tree.equals(grant.getUri()) && grant.isReadPermission() &&
                    writable == grant.isWritePermission()) return;
        } catch (RuntimeException ignored) { /* fail closed */ }
        throw new Problem(Code.ACCESS_DENIED);
    }

    @Override public Target target() { return selected; }

    private Cursor query(Uri uri, String... projection) throws IOException, Problem {
        checkGrant();
        Cursor c = resolver.query(uri, projection, (Bundle) null, null);
        if (c == null) throw new IOException();
        Bundle meta = c.getExtras();
        if (meta != null && (meta.getBoolean(DocumentsContract.EXTRA_LOADING, false)
                || meta.containsKey(DocumentsContract.EXTRA_ERROR))) {
            c.close();
            throw new IOException();
        }
        return c;
    }

    void verifyTree() throws IOException, Problem {
        try (Cursor c = query(parent, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE,
                Document.COLUMN_FLAGS, Document.COLUMN_DOCUMENT_ID)) {
            if (!c.moveToFirst() || !selected.folder.equals(c.getString(0)) ||
                    !Document.MIME_TYPE_DIR.equals(c.getString(1)) ||
                    (writable && (c.getInt(2) & Document.FLAG_DIR_SUPPORTS_CREATE) == 0) ||
                    !selected.opaqueId.equals(c.getString(3)) || c.moveToNext())
                throw new Problem(Code.TARGET_DENIED);
        }
    }

    private Cursor rows() throws IOException, Problem {
        verifyTree();
        return query(children, Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME,
            Document.COLUMN_MIME_TYPE, Document.COLUMN_FLAGS);
    }

    private boolean regular(Cursor c) {
        return c.getString(2) != null && !Document.MIME_TYPE_DIR.equals(c.getString(2))
            && (c.getInt(3) & (Document.FLAG_VIRTUAL_DOCUMENT | Document.FLAG_PARTIAL)) == 0
            && selected.validChildId(c.getString(0), c.getString(1));
    }

    @Override public List<String> names() throws IOException, Problem {
        TreeSet<String> result = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        int seen = 0;
        try (Cursor c = rows()) {
            while (c.moveToNext()) {
                if (++seen > Workspace.MAX_ENTRIES) throw new Problem(Code.DIRECTORY_TOO_LARGE);
                String name = c.getString(1);
                if (!Workspace.sourceName(name) || !regular(c)) continue;
                if (!result.add(name)) throw new Problem(Code.MISSING_OR_MOVED);
            }
        }
        return new ArrayList<>(result);
    }

    private String exactId(String name) throws IOException, Problem {
        return exactId(name, false);
    }

    private String exactId(String name, boolean needSpace) throws IOException, Problem {
        if (!Workspace.allowedName(name)) throw new Problem(Code.INVALID_FILE);
        String found = null;
        int seen = 0;
        try (Cursor c = rows()) {
            while (c.moveToNext()) {
                if (++seen > Workspace.MAX_ENTRIES) throw new Problem(Code.DIRECTORY_TOO_LARGE);
                if (!name.equalsIgnoreCase(c.getString(1))) continue;
                if (found != null || !name.equals(c.getString(1)) || !regular(c))
                    throw new Problem(Code.MISSING_OR_MOVED);
                found = c.getString(0);
            }
        }
        if (needSpace && found == null && seen >= Workspace.MAX_ENTRIES)
            throw new Problem(Code.DIRECTORY_TOO_LARGE);
        return found;
    }

    @Override public void checkNew(String name) throws IOException, Problem {
        if (!writable) throw new Problem(Code.ACCESS_DENIED);
        // Count hidden entries as well. Avoid opening an existing file for a name collision.
        if (exactId(name, true) != null) throw new Problem(Code.NOT_EMPTY);
    }

    private ParcelFileDescriptor descriptor(String id, String mode) throws IOException, Problem {
        checkGrant();
        Uri uri = DocumentsContract.buildDocumentUriUsingTree(tree, id);
        ParcelFileDescriptor pfd = resolver.openFileDescriptor(uri, mode);
        if (pfd == null) throw new IOException();
        return pfd;
    }

    private static StructStat stat(ParcelFileDescriptor fd) throws IOException, Problem {
        try {
            StructStat value = Os.fstat(fd.getFileDescriptor());
            if (!OsConstants.S_ISREG(value.st_mode) || value.st_nlink != 1 || value.st_ino <= 0)
                throw new Problem(Code.MISSING_OR_MOVED);
            return value;
        } catch (ErrnoException e) { throw new IOException(); }
    }

    // Document IDs in external storage can be path-derived. Bind to a regular-file inode too.
    private static String token(String id, StructStat st) { return id + "\n" + st.st_ino; }

    @Override public String locate(String name) throws IOException, Problem {
        String id = exactId(name);
        if (id == null) return null;
        try (ParcelFileDescriptor fd = descriptor(id, "r")) { return token(id,stat(fd)); }
    }

    @Override public String create(String name) throws IOException, Problem {
        return create(name,this::checkGrant);
    }

    @Override public String create(String name, NoteEngine.Gate gate) throws IOException, Problem {
        fresh = null;
        checkNew(name);
        String mime = name.endsWith(".md") ? "text/markdown" : name.endsWith(".txt") ? "text/plain" : "text/html";
        checkGrant();
        gate.check();
        Uri made = DocumentsContract.createDocument(resolver, parent, mime, name);
        if (made == null) throw new Problem(Code.UNCERTAIN);
        String id = DocumentsContract.getDocumentId(made);
        if (!selected.validChildId(id, name) || !made.equals(DocumentsContract.buildDocumentUriUsingTree(tree, id))
                || !id.equals(exactId(name))) throw new Problem(Code.UNCERTAIN);
        fresh = locate(name);
        return fresh;
    }

    @Override public void writeNew(String handle, String name, byte[] data) throws IOException, Problem {
        writeNew(handle,name,data,this::checkGrant);
    }

    @Override public void writeNew(String handle, String name, byte[] data, NoteEngine.Gate gate)
            throws IOException, Problem {
        if (!writable) throw new Problem(Code.ACCESS_DENIED);
        String justCreated = fresh;
        fresh = null;
        String id = exactId(name);
        if (!handle.equals(justCreated) || id == null) throw new Problem(Code.UNCERTAIN);
        Uri doc = DocumentsContract.buildDocumentUriUsingTree(tree, id);
        try (Cursor c = query(doc, Document.COLUMN_SIZE, Document.COLUMN_FLAGS)) {
            if (!c.moveToFirst() || c.isNull(0) || c.getLong(0) != 0 ||
                    (c.getInt(1) & Document.FLAG_SUPPORTS_WRITE) == 0 || c.moveToNext())
                throw new Problem(Code.UNCERTAIN);
        }
        // Non-truncating append, with identity checked on the actual open descriptor.
        try (ParcelFileDescriptor fd = descriptor(id, "wa");
                OutputStream out = new ParcelFileDescriptor.AutoCloseOutputStream(fd)) {
            StructStat st = stat(fd);
            if (st.st_size != 0 || !handle.equals(token(id,st))) throw new Problem(Code.UNCERTAIN);
            checkGrant();
            gate.check();
            out.write(data);
            out.flush();
            fd.getFileDescriptor().sync();
        }
    }

    @Override public InputStream reopen(String handle) throws IOException, Problem {
        int end = handle.indexOf('\n');
        int slash = handle.lastIndexOf('/',end);
        if (slash < 0 || end <= slash+1) throw new Problem(Code.MISSING_OR_MOVED);
        String id = handle.substring(0,end), name = handle.substring(slash+1,end);
        if (!Workspace.allowedName(name) || !selected.validChildId(id,name)) throw new Problem(Code.INVALID_FILE);
        ParcelFileDescriptor fd = descriptor(id, "r");
        try {
            if (!handle.equals(token(id,stat(fd)))) throw new Problem(Code.MISSING_OR_MOVED);
            return new ParcelFileDescriptor.AutoCloseInputStream(fd);
        } catch (IOException | Problem | RuntimeException e) {
            fd.close();
            throw e;
        }
    }
}
