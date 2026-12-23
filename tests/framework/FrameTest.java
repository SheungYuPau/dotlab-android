package lab.dotbridge;

import static org.junit.Assert.*;

import android.app.Activity;
import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.ProviderInfo;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;
import android.text.SpannableString;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;

import java.lang.reflect.Field;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.shadows.ShadowPackageManager;
import org.robolectric.shadow.api.Shadow;

import lab.dotbridge.NoteEngine.Code;
import lab.dotbridge.NoteEngine.Problem;

/** Optional offline framework regression tests. No physical device or production provider. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk={29,34,35,36},manifest=Config.NONE)
public class FrameTest {
    private static final String AUTH = "com.android.externalstorage.documents";
    private static final String SYSTEM_PKG = "com.android.externalstorage";
    private static final String ID = "primary:Documents/DotLab/DotTest";
    private static final String LINE = "dot A7K4N6P9 虚构：月球图书馆每周三借出一朵云。";

    private static Context context() { return RuntimeEnvironment.getApplication(); }
    private static Uri tree(String id) { return DocumentsContract.buildTreeDocumentUri(AUTH, id); }
    private static Intent granted(Uri uri) {
        return new Intent().setData(uri).setFlags(SafFolder.GRANTS | Intent.FLAG_GRANT_PREFIX_URI_PERMISSION);
    }
    private static void expectRejected(Intent intent, Code code) {
        try { SafFolder.bind(context(), intent); fail("unexpected grant"); }
        catch (Problem e) { assertEquals(code, e.code); }
    }

    private static void attachFakeSystemMetadata(boolean isSystem) {
        PackageInfo p = new PackageInfo();
        p.packageName = SYSTEM_PKG;
        p.applicationInfo = new ApplicationInfo();
        p.applicationInfo.packageName = SYSTEM_PKG;
        p.applicationInfo.flags = isSystem ? ApplicationInfo.FLAG_SYSTEM : 0;
        p.applicationInfo.enabled = true;
        ProviderInfo provider = new ProviderInfo();
        provider.authority = AUTH;
        provider.applicationInfo = p.applicationInfo;
        provider.packageName = p.packageName;
        provider.name = SYSTEM_PKG + ".Synthetic";
        provider.exported = true;
        p.providers = new ProviderInfo[]{provider};
        ShadowPackageManager manager = Shadow.extract(context().getPackageManager());
        manager.installPackage(p);
    }

    @Test public void pickerHasOnlyLocalTransientIntent() {
        Intent i = SafFolder.picker();
        assertEquals(Intent.ACTION_OPEN_DOCUMENT_TREE, i.getAction());
        assertEquals(SafFolder.GRANTS | Intent.FLAG_GRANT_PREFIX_URI_PERMISSION, i.getFlags());
        assertEquals(0, i.getFlags() & Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        assertTrue(i.getBooleanExtra(Intent.EXTRA_LOCAL_ONLY, false));
        assertNull(i.getData());
    }

    @Test public void missingRightsAndBadTargetsStopBeforeStorage() {
        expectRejected(null, Code.ACCESS_DENIED);
        expectRejected(granted(tree(ID)).setFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), Code.ACCESS_DENIED);
        expectRejected(granted(tree(ID)).setFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION), Code.ACCESS_DENIED);
        expectRejected(granted(tree("primary:Documents/DotLab")), Code.TARGET_DENIED);
        expectRejected(granted(tree("home:DotLab")), Code.TARGET_DENIED);
        expectRejected(granted(tree("home:DotLab/DotTest/sibling")), Code.TARGET_DENIED);
        expectRejected(granted(tree(ID+"/nested")), Code.TARGET_DENIED);
        expectRejected(granted(tree(ID).buildUpon().appendQueryParameter("unused","1").build()), Code.TARGET_DENIED);
        expectRejected(granted(DocumentsContract.buildTreeDocumentUri("example.invalid", ID)), Code.TARGET_DENIED);
        expectRejected(granted(Uri.parse("file:///synthetic")), Code.TARGET_DENIED);
        expectRejected(granted(tree(ID)), Code.TARGET_DENIED);
    }

    @Test public void nonSystemProviderCannotBind() {
        attachFakeSystemMetadata(false);
        expectRejected(granted(tree(ID)), Code.TARGET_DENIED);
    }

    @Test public void allowedSyntheticTreeCanBind() throws Exception {
        attachFakeSystemMetadata(true);
        assertEquals(ID, SafFolder.bind(context(), granted(tree(ID))).target().opaqueId);
        String home = "home:DotLab/DotTest";
        assertEquals(home, SafFolder.bind(context(), granted(tree(home))).target().opaqueId);
    }

    private static Intent proposed(String line) {
        return new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, line);
    }
    private static <T> T field(MainActivity a, String name, Class<T> type) throws Exception {
        Field f = MainActivity.class.getDeclaredField(name);
        f.setAccessible(true);
        return type.cast(f.get(a));
    }
    private static void idle(MainActivity a) throws Exception {
        assertFalse(field(a,"commit",Button.class).isEnabled());
        assertEquals(View.GONE, field(a,"open",Button.class).getVisibility());
        assertEquals(Intent.ACTION_MAIN, a.getIntent().getAction());
        assertNull(a.getIntent().getExtras());
        assertFalse(a.getDatabasePath("receipts.db").exists());
    }

    @Test public void sharePreviewsAndPickerCancellationStaysIdle() throws Exception {
        try (ActivityController<MainActivity> controller =
                Robolectric.buildActivity(MainActivity.class, proposed(LINE)).setup()) {
            MainActivity a = controller.get();
            idle(a);
            assertEquals(LINE, field(a,"input",EditText.class).getText().toString());
            assertTrue(field(a,"preview",TextView.class).getText().toString().contains("Idea-A7K4N6P9.md"));
            a.onActivityResult(11, Activity.RESULT_CANCELED, granted(tree(ID)));
            idle(a);
            assertTrue(field(a,"directory",TextView.class).getText().toString().contains("已取消"));
        }
    }

    @Test public void malformedShareAndAttachmentsAreInert() throws Exception {
        Intent withUri = proposed(LINE);
        withUri.setClipData(ClipData.newRawUri("synthetic",Uri.parse("content://example.invalid/file")));
        Intent withAnotherText = proposed(LINE);
        withAnotherText.setClipData(ClipData.newPlainText("synthetic","different"));
        Intent withManyItems = proposed(LINE);
        ClipData multi = ClipData.newPlainText("synthetic",LINE);
        multi.addItem(new ClipData.Item(LINE));
        withManyItems.setClipData(multi);
        for (Intent i : new Intent[]{
                proposed("dot A7K4N6P9 ../blocked.md"),
                withUri, withAnotherText, withManyItems,
                proposed(LINE).putExtra(Intent.EXTRA_STREAM, Uri.parse("content://example.invalid/file")),
                proposed(LINE).setDataAndType(Uri.parse("content://example.invalid/file"),"text/plain"),
                proposed(LINE).setType("application/octet-stream"),
                proposed(LINE).setAction(Intent.ACTION_SEND_MULTIPLE)}) {
            try (ActivityController<MainActivity> controller =
                    Robolectric.buildActivity(MainActivity.class, i).setup()) {
                MainActivity a = controller.get();
                idle(a);
                assertEquals("", field(a,"input",EditText.class).getText().toString());
            }
        }
    }

    @Test public void styledSelectionIsConvertedToPlainTextOnly() throws Exception {
        Intent i = proposed(LINE).putExtra(Intent.EXTRA_TEXT, new SpannableString(LINE));
        i.setClipData(ClipData.newPlainText("synthetic",LINE));
        try (ActivityController<MainActivity> controller =
                Robolectric.buildActivity(MainActivity.class, i).setup()) {
            MainActivity a = controller.get();
            idle(a);
            assertEquals(LINE, field(a,"input",EditText.class).getText().toString());
        }
    }

    @Test public void acceptedSelectionStillNeedsTapAndEditRevokesReadiness() throws Exception {
        attachFakeSystemMetadata(true);
        try (ActivityController<MainActivity> controller =
                Robolectric.buildActivity(MainActivity.class, proposed(LINE)).setup()) {
            MainActivity a = controller.get();
            a.onActivityResult(11, Activity.RESULT_OK, granted(tree(ID)));
            assertTrue(field(a,"commit",Button.class).isEnabled());
            assertTrue(field(a,"commit",Button.class).getFilterTouchesWhenObscured());
            assertTrue(field(a,"directory",TextView.class).getText().toString()
                    .contains("Documents/DotLab/DotTest"));
            a.onActivityResult(11, Activity.RESULT_OK, granted(tree("home:DotLab/DotTest")));
            assertTrue(field(a,"directory",TextView.class).getText().toString()
                    .contains("Documents/DotLab/DotTest"));
            a.onActivityResult(11, Activity.RESULT_OK, granted(tree("primary:DotLab/DotTest")));
            assertTrue(field(a,"directory",TextView.class).getText().toString()
                    .contains("已选择  DotLab/DotTest"));
            assertFalse(a.getDatabasePath("receipts.db").exists());
            field(a,"input",EditText.class).setText("invalid");
            idle(a);
        }
    }

    @Test public void recreateKeepsOnlyPlainDraftAndNewShareRequiresFreshApproval() throws Exception {
        attachFakeSystemMetadata(true);
        try (ActivityController<MainActivity> controller =
                Robolectric.buildActivity(MainActivity.class, proposed(LINE)).setup()) {
            MainActivity a = controller.get();
            a.onActivityResult(11, Activity.RESULT_OK, granted(tree(ID)));
            assertTrue(field(a,"commit",Button.class).isEnabled());
            a = controller.recreate().get();
            idle(a);
            assertEquals(LINE, field(a,"input",EditText.class).getText().toString());
            a.onActivityResult(11, Activity.RESULT_OK, granted(tree(ID)));
            assertTrue(field(a,"commit",Button.class).isEnabled());
            String newLine = LINE.replace("A7K4N6P9","B2D6M8V4");
            a.onNewIntent(proposed(newLine));
            idle(a);
            assertEquals(newLine, field(a,"input",EditText.class).getText().toString());
            a.onNewIntent(proposed("../blocked"));
            idle(a);
            assertEquals("", field(a,"input",EditText.class).getText().toString());
            assertTrue(field(a,"outcome",TextView.class).getText().toString().contains("BAD_REQUEST"));
        }
    }

    @Test public void journalReopensWithHashesAndFailsClosed() throws Exception {
        String key = NoteEngine.sha("A7K4N6P9");
        String bind = NoteEngine.sha(LINE);
        String doc = NoteEngine.sha("synthetic-id");
        try (LocalJournal j = new LocalJournal(context())) {
            assertNull(j.find(key));
            j.reserve(key, bind);
            assertNull(j.find(key).document);
            assertFalse(j.find(key).complete);
            try { j.finish(key); fail("unattached record accepted"); }
            catch (Problem e) { assertEquals(Code.JOURNAL_ERROR, e.code); }
        }
        try (LocalJournal j = new LocalJournal(context())) {
            assertEquals(bind, j.find(key).binding);
            try { j.reserve(key, bind); fail("duplicate reservation"); }
            catch (Problem e) { assertEquals(Code.JOURNAL_ERROR, e.code); }
            j.attach(key, doc);
        }
        try (LocalJournal j = new LocalJournal(context())) {
            assertEquals(doc, j.find(key).document);
            assertFalse(j.find(key).complete);
            j.finish(key);
        }
        try (LocalJournal j = new LocalJournal(context());
                Cursor row = j.getReadableDatabase().rawQuery("SELECT * FROM receipts", null)) {
            assertTrue(j.find(key).complete);
            assertTrue(row.moveToFirst());
            assertEquals(4, row.getColumnCount());
            assertEquals(key, row.getString(0));
            assertEquals(bind, row.getString(1));
            assertEquals(doc, row.getString(2));
            assertEquals(1, row.getInt(3));
            assertFalse(row.moveToNext());
            try { j.attach(key,doc); fail("rebinding completed record"); }
            catch (Problem e) { assertEquals(Code.JOURNAL_ERROR, e.code); }
        }
    }
}
