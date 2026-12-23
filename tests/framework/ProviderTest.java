package lab.dotbridge;

import static org.junit.Assert.*;

import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.ProviderInfo;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.CancellationSignal;
import android.os.ParcelFileDescriptor;
import android.provider.DocumentsContract;
import android.provider.DocumentsContract.Document;
import android.provider.DocumentsProvider;

import java.io.File;
import java.io.FileNotFoundException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.shadow.api.Shadow;
import org.robolectric.shadows.ShadowContentResolver;
import org.robolectric.shadows.ShadowPackageManager;

import lab.dotbridge.NoteEngine.Code;
import lab.dotbridge.NoteEngine.Request;
import lab.dotbridge.NoteEngine.Result;

/** A fresh synthetic DocumentsProvider on every run. Nothing is installed on a device. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk={29,34,35,36}, manifest=Config.NONE)
public class ProviderTest {
    private static final String AUTH = "com.android.externalstorage.documents";
    private static final String TREE = "primary:Documents/DotLab/DotTest";
    private static final String HANDLE = "synthetic:opaque";
    private static final String BODY = "虚构：月球图书馆每周三借出一朵云。";
    private static final String NAME = "Idea-A7K4N6P9.md";
    private static final String LINE = "dot A7K4N6P9 " + BODY;
    private TestProvider provider;
    private Context context;
    private Intent grant;
    private Request request;

    public static final class TestProvider extends DocumentsProvider {
        File file;
        int creates;
        String displayName = NAME;
        final List<String> opens = new ArrayList<>();
        boolean revoked, rename;
        @Override public boolean onCreate() {
            file = new File(getContext().getCacheDir(), "fixture");
            return true;
        }
        @Override public Cursor queryRoots(String[] projection) {
            throw new AssertionError("never enumerate the device");
        }
        @Override public boolean isChildDocument(String parent, String child) {
            return TREE.equals(parent) && HANDLE.equals(child);
        }
        @Override public Cursor queryDocument(String id, String[] projection) {
            if (revoked) throw new SecurityException("simulated loss");
            boolean root = TREE.equals(id);
            assertTrue(root || (HANDLE.equals(id) && file.exists()));
            return columns(root, projection, true);
        }
        @Override public Cursor queryChildDocuments(String parent, String[] projection, String order) {
            if (revoked) throw new SecurityException("simulated loss");
            assertEquals(TREE, parent);
            return columns(false, projection, file.exists());
        }
        private Cursor columns(boolean root, String[] projection, boolean present) {
            MatrixCursor cursor = new MatrixCursor(projection);
            if (!present) return cursor;
            MatrixCursor.RowBuilder row = cursor.newRow();
            for (String key : projection) {
                switch (key) {
                    case Document.COLUMN_DOCUMENT_ID: row.add(root ? TREE : HANDLE); break;
                    case Document.COLUMN_DISPLAY_NAME: row.add(root ? "DotTest" : displayName); break;
                    case Document.COLUMN_FLAGS:
                        row.add(root ? Document.FLAG_DIR_SUPPORTS_CREATE : Document.FLAG_SUPPORTS_WRITE); break;
                    case Document.COLUMN_MIME_TYPE: row.add(root ? Document.MIME_TYPE_DIR : "text/markdown"); break;
                    case Document.COLUMN_SIZE: row.add(root ? 0L : file.length()); break;
                    default: throw new AssertionError("unexpected metadata field " + key);
                }
            }
            return cursor;
        }
        @Override public String createDocument(String parent, String mime, String name) {
            assertEquals(TREE,parent);
            assertEquals("text/markdown",mime);
            assertEquals(NAME,name);
            ++creates;
            if (rename) displayName = "renamed.md";
            try { assertTrue(file.createNewFile()); }
            catch (Exception e) { throw new AssertionError(e); }
            return HANDLE;
        }
        @Override public ParcelFileDescriptor openDocument(String id, String mode, CancellationSignal signal)
                throws FileNotFoundException {
            if (revoked) throw new SecurityException("simulated loss");
            assertEquals(HANDLE,id);
            assertTrue(mode.equals("r") || mode.equals("wa"));
            if (mode.equals("wa")) assertEquals(0,file.length());
            opens.add(mode);
            return ParcelFileDescriptor.open(file,ParcelFileDescriptor.parseMode(mode));
        }
    }

    @Before public void setup() throws Exception {
        context = RuntimeEnvironment.getApplication();
        PackageInfo p = new PackageInfo();
        p.packageName = "com.android.externalstorage";
        ApplicationInfo app = p.applicationInfo = new ApplicationInfo();
        app.packageName = p.packageName;
        app.enabled = true;
        app.flags = ApplicationInfo.FLAG_SYSTEM;
        ProviderInfo info = new ProviderInfo();
        info.authority = AUTH;
        info.applicationInfo = app;
        info.packageName = p.packageName;
        info.name = TestProvider.class.getName();
        info.exported = true;
        info.grantUriPermissions = true;
        info.readPermission = info.writePermission = "android.permission.MANAGE_DOCUMENTS";
        p.providers = new ProviderInfo[]{info};
        ShadowPackageManager pm = Shadow.extract(context.getPackageManager());
        pm.installPackage(p);
        provider = new TestProvider();
        provider.attachInfo(context, info);
        ShadowContentResolver.registerProviderInternal(AUTH, provider);
        Uri tree = DocumentsContract.buildTreeDocumentUri(AUTH, TREE);
        grant = new Intent().setData(tree).setFlags(SafFolder.GRANTS | Intent.FLAG_GRANT_PREFIX_URI_PERMISSION);
        request = NoteEngine.parse(LINE);
    }

    private Result run(boolean readOnly) throws Exception {
        try (LocalJournal j = new LocalJournal(context)) {
            return NoteEngine.check(request, SafFolder.bind(context, grant), j, true, readOnly);
        }
    }

    @Test public void fileDescriptorReadbackAndReplay() throws Exception {
        Result first = run(false);
        assertEquals(Code.VERIFIED, first.code);
        assertEquals(BODY, first.note.readback);
        assertArrayEquals(BODY.getBytes(StandardCharsets.UTF_8), Files.readAllBytes(provider.file.toPath()));
        assertEquals(Code.REPLAY_VERIFIED, run(false).code);
        assertEquals(Code.REPLAY_VERIFIED, run(true).code);
        assertEquals(1,provider.creates);
        assertEquals(List.of("wa", "r", "r", "r"), provider.opens);
    }

    @Test public void cannotReadUnregisteredOrCreateOnReadOnly() throws Exception {
        assertEquals(Code.NOT_VERIFIED,run(true).code);
        assertTrue(provider.file.createNewFile());
        assertEquals(Code.NOT_EMPTY,run(false).code);
        assertEquals(0,provider.creates);
        assertTrue(provider.opens.isEmpty());
    }

    @Test public void providerRenameMeansNoWriteAndNoBlindRetry() throws Exception {
        provider.rename = true;
        Code result = run(false).code;
        assertTrue(result.toString(), result == Code.MISSING_OR_MOVED || result == Code.UNCERTAIN);
        assertEquals(Code.UNCERTAIN,run(false).code);
        assertEquals(1,provider.creates);
        assertTrue(provider.opens.isEmpty());
        assertEquals(0,provider.file.length());
    }

    @Test public void revokedAndChangedFilesStopOpening() throws Exception {
        assertEquals(Code.VERIFIED,run(false).code);
        provider.revoked = true;
        assertEquals(Code.ACCESS_DENIED,run(true).code);
        provider.revoked = false;
        Files.write(provider.file.toPath(),"changed synthetic file".getBytes(StandardCharsets.UTF_8));
        Result changed = run(true);
        assertEquals(Code.MISMATCH,changed.code);
        assertNull(changed.note);
        assertEquals("MISMATCH",changed.receipt());
        assertEquals(List.of("wa","r","r"),provider.opens);
    }
}
