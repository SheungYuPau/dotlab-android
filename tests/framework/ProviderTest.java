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
import org.robolectric.annotation.Implements;
import org.robolectric.annotation.Implementation;
import org.robolectric.shadow.api.Shadow;
import org.robolectric.shadows.ShadowContentResolver;
import org.robolectric.shadows.ShadowPackageManager;

import lab.dotbridge.NoteEngine.Code;
import lab.dotbridge.NoteEngine.Request;
import lab.dotbridge.NoteEngine.Result;

/** A fresh synthetic DocumentsProvider on every run. Nothing is installed on a device. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk={29,34,35,36}, manifest=Config.NONE, shadows={ProviderTest.DescriptorStat.class})
public class ProviderTest {
    // Robolectric's fstat stub provides no useful inode/link count. Use the JVM's
    // actual open descriptor in this Linux-only test. Production calls Os.fstat.
    @Implements(android.system.Os.class)
    public static class DescriptorStat {
        @Implementation protected static android.system.StructStat fstat(java.io.FileDescriptor fd) {
            try {
                java.lang.reflect.Field number=java.io.FileDescriptor.class.getDeclaredField("fd");
                number.setAccessible(true);
                java.nio.file.Path ref=java.nio.file.Path.of("/proc/self/fd/"+number.getInt(fd));
                java.util.Map<String,Object> m=Files.readAttributes(ref,"unix:dev,ino,nlink,mode,size");
                return new android.system.StructStat((long)m.get("dev"),(long)m.get("ino"),
                    (int)m.get("mode"),(int)m.get("nlink"),0,0,0L,(long)m.get("size"),0L,0L,0L,4096L,0L);
            } catch (Exception e) { throw new AssertionError(e); }
        }
    }

    private static final String AUTH = "com.android.externalstorage.documents";
    private static final String TREE = "primary:Documents/DotLab/DotTest";
    private static final String HANDLE = TREE + "/Idea-A7K4N6P9.md";
    private static final String BODY = "虚构：月球图书馆每周三借出一朵云。";
    private static final String NAME = "Idea-A7K4N6P9.md";
    private static final String LINE = "dot A7K4N6P9 " + BODY;
    private TestProvider provider;
    private Context context;
    private Intent grant;
    private Request request;

    public static final class TestProvider extends DocumentsProvider {
        File file;
        int creates, otherEntries;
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
            MatrixCursor result = columns(false, projection, file.exists());
            for (int i=0; i<otherEntries; ++i) {
                String label = i == 0 ? ".obsidian" : "Other-" + i;
                MatrixCursor.RowBuilder entry = result.newRow();
                for (String field : projection) {
                    switch (field) {
                        case Document.COLUMN_DOCUMENT_ID: entry.add(TREE + "/" + label); break;
                        case Document.COLUMN_DISPLAY_NAME: entry.add(label); break;
                        case Document.COLUMN_MIME_TYPE: entry.add(Document.MIME_TYPE_DIR); break;
                        case Document.COLUMN_FLAGS: entry.add(0); break;
                        default: throw new AssertionError("unexpected metadata field " + field);
                    }
                }
            }
            return result;
        }
        private MatrixCursor columns(boolean root, String[] projection, boolean present) {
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
        assertEquals(1, java.util.Collections.frequency(provider.opens, "wa"));
        assertEquals(10,java.util.Collections.frequency(provider.opens, "r"));
    }

    @Test public void fullFolderLeavesNoEmptyDocumentOrReservation() throws Exception {
        provider.otherEntries = Workspace.MAX_ENTRIES;
        assertEquals(Code.DIRECTORY_TOO_LARGE,run(false).code);
        assertEquals(0,provider.creates);
        assertFalse(provider.file.exists());
        assertTrue(provider.opens.isEmpty());
        provider.otherEntries--;
        assertEquals(Code.VERIFIED,run(false).code);
        assertEquals(Code.REPLAY_VERIFIED,run(true).code);
        assertEquals(1,provider.creates);
    }

    @Test public void createOnlyTaskRespectsCapacityWithoutReadingCollisions() throws Exception {
        Workspace.Command add = new Workspace.Command("ADDTASK1", Workspace.Op.CREATE,NAME,"",BODY);
        try (LocalJournal journal = new LocalJournal(context)) {
            Workspace workspace = new Workspace(SafFolder.bind(context,grant),journal,"fixture",
                java.util.EnumSet.of(Workspace.Right.CREATE), new Workspace.Guard() {
                    @Override public void check() {}
                    @Override public String environment() { throw new AssertionError(); }
                });
            provider.otherEntries = Workspace.MAX_ENTRIES;
            assertEquals(Code.DIRECTORY_TOO_LARGE,workspace.run(add).code);
            assertEquals(0,provider.creates);
            assertFalse(provider.file.exists());
            provider.otherEntries--;
            assertEquals(Code.VERIFIED,workspace.run(add).code);
            assertEquals(Code.REPLAY_VERIFIED,workspace.run(add).code);
            provider.opens.clear();
            Workspace.Command collision = new Workspace.Command("ADDTASK2", Workspace.Op.CREATE,NAME,"",BODY);
            assertEquals(Code.NOT_EMPTY,workspace.run(collision).code);
            assertEquals(1,provider.creates);
            assertTrue(provider.opens.isEmpty());
        }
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

    @Test public void cancellationAtMutationBoundariesCannotOverwrite() throws Exception {
        SafFolder folder = SafFolder.bind(context,grant);
        NoteEngine.Gate stopped = () -> { throw new NoteEngine.Problem(Code.CANCELLED); };
        try { folder.create(NAME,stopped); fail(); }
        catch (NoteEngine.Problem p) { assertEquals(Code.CANCELLED,p.code); }
        assertEquals(0,provider.creates);
        String id = folder.create(NAME);
        try { folder.writeNew(id,NAME,new byte[]{65},stopped); fail(); }
        catch (NoteEngine.Problem p) { assertEquals(Code.CANCELLED,p.code); }
        assertEquals(1,provider.creates);
        assertEquals(0,provider.file.length());
        try { folder.writeNew(id,NAME,new byte[]{65}); fail(); }
        catch (NoteEngine.Problem p) { assertEquals(Code.UNCERTAIN,p.code); }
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
        assertEquals(List.of("r","wa","r","r","r","r","r"),provider.opens);
    }
}
