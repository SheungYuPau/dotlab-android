package lab.dotbridge;

import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.ProviderInfo;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.provider.DocumentsContract;
import android.provider.DocumentsContract.Document;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

import lab.dotbridge.NoteEngine.Code;
import lab.dotbridge.NoteEngine.Problem;
import lab.dotbridge.NoteEngine.Target;

/** Transient SAF access to one local, user-selected pilot folder. No persisted URI grant. */
final class SafFolder implements NoteEngine.Folder {
    static final int GRANTS = Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION;
    private final ContentResolver resolver;
    private final Target selected;
    private final Uri tree;
    private final Uri parent;
    private final Uri children;
    private String fresh;

    static Intent picker() {
        return new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
            .addFlags(GRANTS | Intent.FLAG_GRANT_PREFIX_URI_PERMISSION)
            .putExtra(Intent.EXTRA_LOCAL_ONLY, true);
    }

    static SafFolder bind(Context context, Intent response) throws Problem {
        try {
            if (response == null || (response.getFlags() & GRANTS) != GRANTS) {
                throw new Problem(Code.ACCESS_DENIED);
            }
            Uri tree = response.getData();
            if (tree == null || !"content".equals(tree.getScheme()) || !DocumentsContract.isTreeUri(tree)) {
                throw new Problem(Code.TARGET_DENIED);
            }
            String authority = tree.getAuthority();
            String id = DocumentsContract.getTreeDocumentId(tree);
            Target target = Target.match(authority, id);
            if (!tree.equals(DocumentsContract.buildTreeDocumentUri(authority, id))) {
                throw new Problem(Code.TARGET_DENIED);
            }
            ProviderInfo provider = context.getPackageManager().resolveContentProvider(authority, 0);
            if (provider == null || !"com.android.externalstorage".equals(provider.packageName)
                    || (provider.applicationInfo.flags & ApplicationInfo.FLAG_SYSTEM) == 0) {
                throw new Problem(Code.TARGET_DENIED);
            }
            return new SafFolder(context.getContentResolver(), tree, target);
        } catch (SecurityException e) {
            throw new Problem(Code.ACCESS_DENIED);
        } catch (RuntimeException e) {
            throw new Problem(Code.TARGET_DENIED);
        }
    }

    private SafFolder(ContentResolver resolver, Uri tree, Target target) {
        this.resolver = resolver;
        this.selected = target;
        this.tree = tree;
        parent = DocumentsContract.buildDocumentUriUsingTree(tree, target.opaqueId);
        children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, target.opaqueId);
    }

    @Override public Target target() { return selected; }

    private Cursor query(Uri uri, String... projection) throws IOException {
        // Use DocumentsProvider's API 26+ Bundle query directly on all supported SDKs.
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

    @Override public boolean empty() throws IOException, Problem {
        try (Cursor c = query(parent, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE,
                Document.COLUMN_FLAGS)) {
            if (!c.moveToFirst() || !selected.folder.equals(c.getString(0)) ||
                    !Document.MIME_TYPE_DIR.equals(c.getString(1)) ||
                    (c.getInt(2) & Document.FLAG_DIR_SUPPORTS_CREATE) == 0 || c.moveToNext()) {
                throw new Problem(Code.TARGET_DENIED);
            }
        }
        // No reading names or bodies of pre-existing notes for a first request.
        try (Cursor c = query(children, Document.COLUMN_DOCUMENT_ID)) { return !c.moveToFirst(); }
    }

    @Override public String create(String name) throws IOException, Problem {
        if (!empty()) throw new Problem(Code.NOT_EMPTY);
        Uri made = DocumentsContract.createDocument(resolver, parent, "text/markdown", name);
        if (made == null) throw new Problem(Code.UNCERTAIN);
        String id = DocumentsContract.getDocumentId(made);
        if (selected.opaqueId.equals(id) ||
                !made.equals(DocumentsContract.buildDocumentUriUsingTree(tree, id)) ||
                !id.equals(soleChild(name))) throw new Problem(Code.UNCERTAIN);
        fresh = id;
        return id;
    }

    @Override public String soleChild(String name) throws IOException, Problem {
        try (Cursor c = query(children, Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME,
                Document.COLUMN_MIME_TYPE, Document.COLUMN_FLAGS)) {
            if (!c.moveToFirst() || !name.equals(c.getString(1))
                    || Document.MIME_TYPE_DIR.equals(c.getString(2))
                    || (c.getInt(3) & Document.FLAG_VIRTUAL_DOCUMENT) != 0) {
                throw new Problem(Code.MISSING_OR_MOVED);
            }
            String id = c.getString(0);
            if (id == null || selected.opaqueId.equals(id) || c.moveToNext()) {
                throw new Problem(Code.MISSING_OR_MOVED);
            }
            return id;
        }
    }

    @Override public void writeNew(String id, String name, byte[] data) throws IOException, Problem {
        String justCreated = fresh;
        fresh = null;
        if (!id.equals(justCreated) || !id.equals(soleChild(name))) throw new Problem(Code.UNCERTAIN);
        Uri doc = DocumentsContract.buildDocumentUriUsingTree(tree, id);
        try (Cursor c = query(doc, Document.COLUMN_SIZE, Document.COLUMN_FLAGS)) {
            if (!c.moveToFirst() || c.isNull(0) || c.getLong(0) != 0 ||
                    (c.getInt(1) & Document.FLAG_SUPPORTS_WRITE) == 0 || c.moveToNext()) {
                throw new Problem(Code.UNCERTAIN);
            }
        }
        // Non-truncating mode, only on the verified empty document created for this reservation.
        try (OutputStream out = resolver.openOutputStream(doc, "wa")) {
            if (out == null) throw new IOException();
            out.write(data);
            out.flush();
        }
    }

    @Override public InputStream reopen(String id) throws IOException {
        return resolver.openInputStream(DocumentsContract.buildDocumentUriUsingTree(tree, id));
    }
}
