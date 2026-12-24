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
@Config(sdk={29,34,35,36},manifest=Config.NONE, application=Pilot.class)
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
        expectRejected(granted(tree("primary:Documents")), Code.LOCATION_DENIED);
        expectRejected(granted(tree("home:")), Code.LOCATION_DENIED);
        expectRejected(granted(tree("home:DotLab/DotTest/..")), Code.LOCATION_DENIED);
        expectRejected(granted(tree(ID+"/.hidden")), Code.LOCATION_DENIED);
        expectRejected(granted(tree(ID).buildUpon().appendQueryParameter("unused","1").build()), Code.TARGET_DENIED);
        expectRejected(granted(DocumentsContract.buildTreeDocumentUri("example.invalid", ID)), Code.PROVIDER_DENIED);
        expectRejected(granted(Uri.parse("file:///synthetic")), Code.TARGET_DENIED);
        expectRejected(granted(tree(ID)), Code.PROVIDER_DENIED);
    }

    @Test public void nonSystemProviderCannotBind() {
        attachFakeSystemMetadata(false);
        expectRejected(granted(tree(ID)), Code.PROVIDER_DENIED);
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
            field(a,"writePick",Button.class).performClick();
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
            field(a,"writePick",Button.class).performClick();
            a.onActivityResult(11, Activity.RESULT_OK, granted(tree(ID)));
            assertTrue(field(a,"commit",Button.class).isEnabled());
            assertTrue(field(a,"commit",Button.class).getFilterTouchesWhenObscured());
            assertTrue(field(a,"directory",TextView.class).getText().toString()
                    .contains("Documents/DotLab/DotTest"));
            ((Pilot)a.getApplication()).choosing = true;
            a.onActivityResult(11, Activity.RESULT_OK, granted(tree("home:DotLab/DotTest")));
            assertTrue(field(a,"directory",TextView.class).getText().toString()
                    .contains("Documents/DotLab/DotTest"));
            ((Pilot)a.getApplication()).choosing = true;
            a.onActivityResult(11, Activity.RESULT_OK, granted(tree("primary:DotLab/DotTest")));
            // A delayed picker result must not replace the scope that is already active.
            assertEquals(ID,((Pilot)a.getApplication()).folder.target().opaqueId);
            assertTrue(field(a,"directory",TextView.class).getText().toString()
                    .contains("已选择  Documents/DotLab/DotTest"));
            assertFalse(a.getDatabasePath("receipts.db").exists());
            field(a,"input",EditText.class).setText("invalid");
            idle(a);
        }
    }

    @Test public void recreateKeepsDraftAndScopeButNewShareNeverReplacesAnActiveProposal() throws Exception {
        attachFakeSystemMetadata(true);
        try (ActivityController<MainActivity> controller =
                Robolectric.buildActivity(MainActivity.class, proposed(LINE)).setup()) {
            MainActivity a = controller.get();
            field(a,"writePick",Button.class).performClick();
            a.onActivityResult(11, Activity.RESULT_OK, granted(tree(ID)));
            assertTrue(field(a,"commit",Button.class).isEnabled());
            a = controller.recreate().get();
            assertEquals(LINE, field(a,"input",EditText.class).getText().toString());
            assertTrue(field(a,"commit",Button.class).isEnabled());
            assertEquals(ID,((Pilot)a.getApplication()).folder.target().opaqueId);
            String newLine = LINE.replace("A7K4N6P9","B2D6M8V4");
            a.onNewIntent(proposed(newLine));
            assertEquals(LINE, field(a,"input",EditText.class).getText().toString());
            assertEquals(newLine, ((Pilot)a.getApplication()).staged);
            a.onNewIntent(proposed("../blocked"));
            assertEquals(LINE, field(a,"input",EditText.class).getText().toString());
            assertTrue(field(a,"outcome",TextView.class).getText().toString().contains("BAD_REQUEST"));
            assertFalse(a.getDatabasePath("receipts.db").exists());
        }
    }

    @Test public void ignoredPickerResultsAndReadOnlyRemainInert() throws Exception {
        attachFakeSystemMetadata(true);
        try (ActivityController<MainActivity> ctl = Robolectric.buildActivity(MainActivity.class,proposed(LINE)).setup()) {
            MainActivity a = ctl.get();
            Pilot app = (Pilot)a.getApplication();
            a.onActivityResult(11,Activity.RESULT_OK,granted(tree(ID)));
            assertNull(app.folder);
            field(a,"pick",Button.class).performClick();
            a.onActivityResult(11,Activity.RESULT_OK,granted(tree(ID)));
            assertFalse(app.folder.writable);
            assertFalse(app.folder.persistent());
            assertNull(app.task);
            assertFalse(app.storage.saved());
            assertTrue(field(a,"commit",Button.class).getText().toString().contains("只复核"));
            field(a,"revoke",Button.class).performClick();
            assertNull(app.folder);
            assertEquals("",app.draft);
            assertFalse(a.getDatabasePath("receipts.db").exists());
        }
    }

    @Test public void appLabelsNeverAuthorizeAndDraftExpiryIsBounded() throws Exception {
        Pilot app = (Pilot)context();
        assertNull(app.task);
        assertNull(app.folder);
        assertTrue(app.candidates.isEmpty());
        assertFalse(app.storage.releaseBlocked());
        assertTrue(app.storage.markReleasing(true));
        assertTrue(new PrivateState(app).releaseBlocked());
        assertTrue(app.storage.markReleasing(false));
        long now = System.currentTimeMillis(), run = android.os.SystemClock.elapsedRealtime();
        assertEquals(0, new PrivateState.Saved(0,now+60000,run,LINE,"").remaining());
        assertEquals(0, new PrivateState.Saved(0,now-PrivateState.DRAFT_LIFE,run,LINE,"").remaining());
        assertEquals(0, new PrivateState.Saved(0,now,run-PrivateState.DRAFT_LIFE,LINE,"").remaining());
        assertTrue(new PrivateState.Saved(0,now,run,LINE,"").remaining() > 0);
        int before = app.storage.token();
        assertTrue(app.storage.invalidate());
        assertNotEquals(before,app.storage.token());
    }

    @Test public void pickerNeverForwardsUnrequestedPrivilegesOrExtras() throws Exception {
        attachFakeSystemMetadata(true);
        Intent raw = granted(tree(ID)).putExtra("unrelated","unused");
        raw.setClipData(ClipData.newRawUri("unrelated",tree("primary:Elsewhere")));
        Intent read = TreePicker.narrowed(context(),raw,false,false);
        assertEquals(tree(ID),read.getData());
        assertEquals(SafFolder.READ | Intent.FLAG_GRANT_PREFIX_URI_PERMISSION,read.getFlags());
        assertNull(read.getClipData());
        assertNull(read.getExtras());
        assertNull(read.getComponent());
        assertEquals(raw.getFlags(),TreePicker.narrowed(context(),raw,true,false).getFlags());
        try { TreePicker.narrowed(context(),raw,false,true); fail(); }
        catch (Problem p) { assertEquals(Code.ACCESS_DENIED,p.code); }
        try { TreePicker.narrowed(context(),granted(tree(ID)).setFlags(SafFolder.READ),false,false); fail(); }
        catch (Problem p) { assertEquals(Code.ACCESS_DENIED,p.code); }
        raw.addFlags(Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        assertEquals(raw.getFlags(),TreePicker.narrowed(context(),raw,true,true).getFlags());
        try (ActivityController<TreePicker> picker = Robolectric.buildActivity(TreePicker.class).setup()) {
            assertTrue(picker.get().isFinishing());
        }
    }

    @Test public void trimPickerOffersAndProtectExistingHistory() throws Exception {
        int offer = SafFolder.GRANTS | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
            | Intent.FLAG_GRANT_PREFIX_URI_PERMISSION;
        assertEquals(SafFolder.GRANTS, SafFolder.unusedOffer(offer,true,false));
        assertEquals(SafFolder.GRANTS, SafFolder.unusedOffer(offer,false,false));
        assertEquals(Intent.FLAG_GRANT_WRITE_URI_PERMISSION,SafFolder.unusedOffer(offer,false,true));
        assertEquals(0,SafFolder.unusedOffer(offer,true,true));
        assertEquals(0,SafFolder.unusedOffer(SafFolder.GRANTS,false,false));
        assertEquals(0,SafFolder.unusedOffer(offer & ~Intent.FLAG_GRANT_WRITE_URI_PERMISSION,false,true));
        try (ActivityController<MainActivity> activity =
                Robolectric.buildActivity(MainActivity.class,proposed(LINE)).setup()) {
            MainActivity a = activity.get();
            Pilot app = (Pilot)a.getApplication();
            app.recheckOnly = true;
            app.report = "Historic";
            app.receipt = "HISTORY VERIFIED synthetic";
            a.onNewIntent(proposed(LINE));
            idle(a);
            assertEquals("Historic",app.report);
            assertEquals("HISTORY VERIFIED synthetic",app.receipt);
            assertTrue(app.recheckOnly);
            assertFalse(a.getDatabasePath("receipts.db").exists());
        }
    }

    @Test public void pickerRightsAndObsidianUris() throws Exception {
        Intent picker = SafFolder.picker(false,true);
        assertEquals(0, picker.getFlags() & Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        assertTrue((picker.getFlags() & Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION) != 0);
        NoteEngine.Target picked = NoteEngine.Target.match(AUTH,"primary:Test Vault/Group/笔记 2");
        Uri deep = ObsidianOpen.uri(picked,"Test Vault","Demo.md");
        assertEquals("open",deep.getAuthority());
        assertEquals("Test Vault",deep.getQueryParameter("vault"));
        assertEquals("Group/笔记 2/Demo",deep.getQueryParameter("file"));
        assertEquals("Demo",ObsidianOpen.uri(picked,"笔记 2","Demo.md").getQueryParameter("file"));
        NoteEngine.Target numbered = NoteEngine.Target.match(AUTH,"home:DotLab/DotTest-02");
        assertEquals("obsidian://open?vault=DotLab&file=DotTest-02%2FIdea-A7K4N6P9",
                ObsidianOpen.uri(numbered,"DotLab","Idea-A7K4N6P9.md").toString());
        NoteEngine.Target chinese = NoteEngine.Target.match(AUTH,"home:DotLab/云端试写-03");
        assertEquals("obsidian://open?vault=DotLab&file=%E4%BA%91%E7%AB%AF%E8%AF%95%E5%86%99-03%2FIdea-A7K4N6P8",
                ObsidianOpen.uri(chinese,"DotLab","Idea-A7K4N6P8.md").toString());
        try { ObsidianOpen.uri(picked,"Unknown","Demo.md"); fail(); }
        catch (Problem e) { assertEquals(Code.LOCATION_DENIED,e.code); }
        assertEquals(Code.APP_UNAVAILABLE,ObsidianOpen.inspect(context().getPackageManager()));
    }

    private static Task lease(Pilot app, SafFolder folder, int minutes, Workspace.Right... rights)
            throws Exception {
        java.util.EnumSet<Workspace.Right> approved = java.util.EnumSet.noneOf(Workspace.Right.class);
        java.util.Collections.addAll(approved,rights);
        Channel.Endpoint endpoint = new Channel.Endpoint("D2|127.0.0.1|9443|" + NoteEngine.sha("dummy"));
        // Never call start(). The synthetic lease has no private key or network transport.
        return new Task(app,endpoint,null,"fixture",approved,folder,false,minutes);
    }

    @Test public void persistedTreeMustMatchBothLocalDecisionAndSystemMode() throws Exception {
        Pilot app = (Pilot)context();
        attachFakeSystemMetadata(true);
        PrivateState before = app.storage;
        assertTrue(before.scopeMatches(null));
        SafFolder read = SafFolder.bind(app,granted(tree(ID)),false);
        assertFalse(before.confirmScope(read));
        read.remember();
        assertFalse(before.scopeMatches(SafFolder.restore(app)));
        assertTrue(before.confirmScope(read));
        PrivateState restored = new PrivateState(app);
        assertTrue(restored.scopeMatches(SafFolder.restore(app)));
        assertFalse(restored.scopeMatches(SafFolder.bind(app,granted(tree(ID)),true)));
        assertFalse(restored.scopeMatches(SafFolder.bind(app,granted(tree(ID+"2")),false)));
        assertFalse(restored.scopeMatches(SafFolder.bind(app,granted(tree("home:DotLab/DotTest")),false)));
        SafFolder.forgetAll(app);
        assertFalse(restored.scopeMatches(SafFolder.restore(app)));
        assertTrue(restored.markReleasing(true));
        assertFalse(new PrivateState(app).scopeMatches(null));
        assertTrue(restored.markReleasing(false));
        assertTrue(new PrivateState(app).scopeMatches(null));
    }

    @Test public void monotonicExpiryDropsPendingActionAndDoesNotResume() throws Exception {
        Pilot app = (Pilot)context();
        attachFakeSystemMetadata(true);
        app.folder = SafFolder.bind(app,granted(tree(ID)),false);
        Task t = lease(app,app.folder,5,Workspace.Right.READ,Workspace.Right.SHARE);
        app.task = t;
        Workspace.Command c = new Workspace.Command("OFFER003",Workspace.Op.SHARE,"Cloud.md",
                NoteEngine.sha("fixture"),"");
        assertTrue(app.suggest(t,c));
        org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofMinutes(5));
        try { t.check(); fail(); }
        catch (Problem p) { assertEquals(Code.EXPIRED,p.code); }
        app.foreground();
        assertNull(app.task);
        assertNull(app.pending);
        app.foreground();
        assertNull(app.task);
    }

    @Test public void temporaryScopeCannotBeStackedAfterLongBackgroundGap() throws Exception {
        Pilot app = (Pilot)context();
        attachFakeSystemMetadata(true);
        SafFolder first = SafFolder.bind(app,granted(tree(ID)),true);
        app.folder = first;
        app.draft = LINE;
        app.source = "Synthetic private buffer";
        app.candidates.add(Workspace.Right.SHARE);
        org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofMillis(100));
        app.background();
        app.foreground();
        assertEquals(LINE,app.draft);
        assertSame(first,app.folder);
        assertFalse(app.releaseNeeded);
        app.background();
        org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofMinutes(30));
        app.foreground();
        assertNull(app.folder);
        assertEquals("",app.draft);
        assertEquals("# Cloud\nA small page.",app.source);
        assertTrue(app.candidates.isEmpty());
        assertTrue(app.releaseNeeded);
        assertFalse(app.folderError.isEmpty());
        try { first.checkGrant(); fail(); }
        catch (Problem e) { assertEquals(Code.ACCESS_DENIED,e.code); }
    }

    @Test public void changedSystemGrantSetBlocksAccessAndRetiresProjectState() throws Exception {
        Pilot app = (Pilot)context();
        attachFakeSystemMetadata(true);
        SafFolder first = SafFolder.bind(app,granted(tree(ID)),false);
        first.remember();
        assertTrue(app.storage.confirmScope(first));
        app.folder = first;
        app.source = "Synthetic private buffer";
        app.task = lease(app,first,5,Workspace.Right.READ);
        app.getContentResolver().takePersistableUriPermission(tree(ID+"2"),SafFolder.READ);
        app.foreground();
        assertNull(app.task);
        assertNull(app.folder);
        assertTrue(app.releaseNeeded);
        assertEquals("# Cloud\nA small page.",app.source);
        SafFolder.forgetAll(app);
        assertNull(SafFolder.restore(app));
    }

    @Test public void revokingDoesNotTurnPlaintextIntoAPersistentDraft() throws Exception {
        Pilot app = (Pilot)context();
        app.draft = LINE;
        app.receipt = "VERIFIED synthetic";
        app.clearTransient(true);
        assertEquals("",app.draft);
        assertEquals("",app.receipt);
        assertFalse(app.storage.saved());
        app.getSharedPreferences("pilot",Context.MODE_PRIVATE).edit().putString("draft","fixture").commit();
        app.draft = LINE;
        app.receipt = "VERIFIED synthetic";
        app.lastOpen = Code.OPEN_DISPATCHED;
        app.recheckOnly = true;
        int token = app.storage.token();
        app.clearTransient(true);
        assertEquals(token,app.storage.token());
        assertTrue(app.storage.saved());
        assertEquals(LINE,app.draft);
        assertEquals("HISTORY VERIFIED synthetic",app.receipt);
        assertNull(app.lastOpen);
        assertNull(app.verified);
        assertTrue(app.recheckOnly);
        assertNull(app.storage.load());
        assertFalse(app.storage.saved());
    }

    @Test public void leaseStopBackgroundBudgetAndPermissions() throws Exception {
        Pilot app = (Pilot)context();
        attachFakeSystemMetadata(true);
        SafFolder read = SafFolder.bind(app,granted(tree(ID)),false);
        app.folder = read;
        try { lease(app,read,5,Workspace.Right.CREATE); fail(); }
        catch (Problem p) { assertEquals(Code.ACCESS_DENIED,p.code); }
        try { lease(app,read,5,Workspace.Right.SHARE); fail(); }
        catch (Problem p) { assertEquals(Code.OUT_OF_SCOPE,p.code); }
        try { lease(app,read,60,Workspace.Right.READ); fail(); }
        catch (Problem p) { assertEquals(Code.OUT_OF_SCOPE,p.code); }
        Task current = lease(app,read,5,Workspace.Right.READ);
        app.task = current;
        current.check();
        assertEquals(64,current.available());
        for (int i=0; i<64; i++) current.admit();
        assertEquals(0,current.available());
        try { current.admit(); fail(); }
        catch (Problem p) { assertEquals(Code.SESSION_LIMIT,p.code); }
        app.background();
        assertNull(app.task);
        try { current.check(); fail(); }
        catch (Problem p) { assertEquals(Code.CANCELLED,p.code); }
        Task another = lease(app,read,5,Workspace.Right.READ);
        assertNotEquals(current.id,another.id);
        assertNotEquals(current.auditId(),another.auditId());
        app.task = another;
        app.finishTask(current,"stale");
        another.check();
        read.revoke();
        try { another.check(); fail(); }
        catch (Problem p) { assertEquals(Code.ACCESS_DENIED,p.code); }
        app.finishTask(another,"done");
    }

    @Test public void proposalsRequireActiveLeaseAndCannotSurviveRevocation() throws Exception {
        Pilot app = (Pilot)context();
        attachFakeSystemMetadata(true);
        app.folder = SafFolder.bind(app,granted(tree(ID)),false);
        Task lease = lease(app,app.folder,5,Workspace.Right.READ,Workspace.Right.SHARE);
        Workspace.Command c = new Workspace.Command("OFFER001",Workspace.Op.SHARE,"Cloud.md",
                NoteEngine.sha("fixture"),"");
        assertFalse(app.suggest(lease,c));
        app.task = lease;
        assertTrue(app.suggest(lease,c));
        assertFalse(app.suggest(lease,c));
        assertSame(c,app.pending.command);
        app.finishTask(lease,"revoked");
        assertNull(app.pending);
        assertNull(app.task);
        assertFalse(app.suggest(lease,c));
    }

    @Test public void sessionLogBoundAndNoPrivateInputs() throws Exception {
        Pilot app = (Pilot)context();
        Task t = lease(app,null,5,Workspace.Right.PROBE);
        app.task = t;
        try (LocalJournal j = new LocalJournal(app)) {
            for (int i=0; i<45; i++) j.audit(t.auditId(),Workspace.Op.READ,Code.STARTED);
            try (Cursor count = j.getReadableDatabase().rawQuery("SELECT COUNT(*) FROM events",null)) {
                assertTrue(count.moveToFirst());
                assertEquals(40,count.getInt(0));
            }
            String display = j.recent();
            assertEquals(12, display.split("\n").length);
            assertFalse(display.contains(t.id));
            assertFalse(display.contains(t.endpoint.pin));
            assertFalse(display.contains(t.purpose));
            assertTrue(display.contains(t.auditId().substring(0,12)));
        }
        app.finishTask(t,"done");
    }

    @Test public void revisionClaimAndRecoveryAreTransactional() throws Exception {
        String base = NoteEngine.sha("base");
        String key = NoteEngine.sha("id");
        try (LocalJournal first = new LocalJournal(context())) {
            first.claimRevision(key,NoteEngine.sha("binding"),base);
            assertNotNull(first.find(key));
            assertFalse(first.find(key).complete);
        }
        try (LocalJournal second = new LocalJournal(context())) {
            try { second.claimRevision(NoteEngine.sha("next"),NoteEngine.sha("other"),base); fail(); }
            catch (Problem e) { assertEquals(Code.REVISION_EXISTS,e.code); }
            assertNull(second.find(NoteEngine.sha("next")));
            second.audit(key, Workspace.Op.READ,Code.ACCESS_DENIED);
            assertTrue(second.recent().contains("ACCESS_DENIED"));
            assertFalse(second.recent().contains(ID));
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
