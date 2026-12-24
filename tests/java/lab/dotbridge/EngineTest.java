package lab.dotbridge;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;

import lab.dotbridge.NoteEngine.*;
import static lab.dotbridge.NoteEngine.Code.*;
import static java.nio.file.StandardOpenOption.*;

/** Real temporary directories, distinct file opens, actual collisions. Never opens a user-supplied path. */
public final class EngineTest {
    static final String EXAMPLE = "dot A7K4N6P9 虚构：月球图书馆每周三借出一朵云。";
    static final String AUTH = "com.android.externalstorage.documents";
    static final String FIRST = "primary:Documents/DotLab/DotTest";
    static final String SECOND = "primary:Documents/DotLab/DotTest-02";
    static final String FILE = "Idea-A7K4N6P9.md";
    static final byte[] BYTES = EXAMPLE.substring(EXAMPLE.indexOf("虚构")).getBytes(StandardCharsets.UTF_8);

    static final Path ROOT = create();
    private static Path create() {
        try { return Files.createTempDirectory("isolated-pilot-"); }
        catch (IOException e) { throw new AssertionError(e); }
    }
    static int count;
    static void ok(boolean b) { if (!b) throw new AssertionError("unexpected state"); }
    static void equal(Object actual, Object expected) {
        if (!Objects.equals(actual,expected)) throw new AssertionError(actual + " != " + expected);
    }
    static void pass(String name) { count++; System.out.println("PASS  " + name); }
    static void noLine(String line) throws Exception {
        try { NoteEngine.parse(line); throw new AssertionError("accepted malformed line"); }
        catch (Problem p) { equal(p.code, BAD_REQUEST); }
    }

    static final class Disk implements Folder {
        final Path directory;
        final Target target;
        int creates, writes, reads, actions;
        String trouble = "";
        Path newFile;
        Disk(String id) throws Exception {
            directory = Files.createTempDirectory(ROOT, "selected-");
            target = Target.match(AUTH, id);
        }
        @Override public Target target() { return target; }
        @Override public List<String> names() throws IOException {
            List<String> names=new ArrayList<>();
            try (Stream<Path> items=Files.list(directory)) {
                items.filter(p->Files.isRegularFile(p,LinkOption.NOFOLLOW_LINKS))
                     .map(p->p.getFileName().toString()).filter(Workspace::sourceName).forEach(names::add);
            }
            return names;
        }
        Path path(String name) throws Problem {
            if (!Workspace.allowedName(name)) throw new Problem(TARGET_DENIED);
            return directory.resolve(name);
        }
        String identity(Path p) throws IOException, Problem {
            BasicFileAttributes a = Files.readAttributes(p,BasicFileAttributes.class,LinkOption.NOFOLLOW_LINKS);
            if (!a.isRegularFile() || a.isSymbolicLink()) throw new Problem(MISSING_OR_MOVED);
            return p.getFileName() + "|" + a.fileKey();
        }
        @Override public String create(String name) throws IOException, Problem {
            actions++;
            if (trouble.equals("create")) throw new IOException("fixture-failure");
            if (trouble.equals("racer")) Files.write(path(name), new byte[]{37}, CREATE_NEW);
            newFile = Files.createFile(path(name));
            creates++;
            if (trouble.equals("after-create")) throw new IOException("fixture-failure");
            return identity(newFile);
        }
        @Override public void writeNew(String id, String name, byte[] bytes) throws IOException, Problem {
            actions++;
            if (!path(name).equals(newFile) || !id.equals(locate(name)) || Files.size(newFile)!=0)
                throw new Problem(UNCERTAIN);
            Path destination = newFile;
            newFile = null;
            writes++;
            if (trouble.equals("partial")) {
                Files.write(destination, Arrays.copyOf(bytes, 4), APPEND);
                throw new IOException("fixture-failure");
            }
            Files.write(destination, bytes, APPEND, LinkOption.NOFOLLOW_LINKS);
        }
        @Override public String locate(String name) throws IOException, Problem {
            actions++;
            if (trouble.equals("grant")) throw new SecurityException("test-only");
            if (!Files.exists(path(name),LinkOption.NOFOLLOW_LINKS)) return null;
            if (trouble.equals("wrong-id") && writes>0) return "other";
            return identity(path(name));
        }
        @Override public InputStream reopen(String id) throws IOException, Problem {
            actions++;
            String name = id.split("\\|",2)[0];
            Path p = path(name);
            equal(identity(p),id);
            reads++;
            if (trouble.equals("read")) throw new IOException("fixture-failure");
            if (trouble.equals("revoked")) throw new SecurityException("test-only");
            if (trouble.equals("nullstream")) return null;
            if (trouble.equals("zero")) return new InputStream() {
                public int read() { return 0; }
                public int read(byte[] b,int i,int n) { return 0; }
            };
            return Files.newInputStream(p,StandardOpenOption.READ,LinkOption.NOFOLLOW_LINKS);
        }
    }

    /** Test-only append journal, independent from Android SQLite. */
    static final class Ledger implements Journal {
        final Path path;
        String trouble = "";
        Ledger(Path root) { path = root; }
        @Override public Entry find(String key) throws Problem {
            try {
                Path p = path.resolve(key);
                if (!Files.exists(p)) return null;
                List<String> lines = Files.readAllLines(p, StandardCharsets.UTF_8);
                return new Entry(lines.get(0),lines.size()>1 ? lines.get(1) : null,lines.size()==3);
            } catch (IOException | RuntimeException e) { throw new Problem(JOURNAL_ERROR); }
        }
        void step(String key,String val,String stage,OpenOption opt) throws Problem {
            if (trouble.equals(stage)) throw new Problem(JOURNAL_ERROR);
            try {
                Files.write(path.resolve(key),(val+"\n").getBytes(StandardCharsets.UTF_8),opt);
            } catch (IOException e) { throw new Problem(JOURNAL_ERROR); }
        }
        @Override public void reserve(String k,String b) throws Problem { step(k,b,"reserve",CREATE_NEW); }
        @Override public void claimRevision(String k,String b,String base) throws Problem {
            if(Files.exists(path.resolve("base-"+base))) throw new Problem(REVISION_EXISTS);
            step("base-"+base,k,"claim",CREATE_NEW);
            reserve(k,b);
        }
        @Override public void attach(String k,String d) throws Problem { step(k,d,"attach",APPEND); }
        @Override public void finish(String k) throws Problem { step(k,"1","finish",APPEND); }
    }

    static final class Trial {
        Disk disk = new Disk(FIRST);
        Ledger journal = new Ledger(Files.createTempDirectory(ROOT,"journal-"));
        Request req = NoteEngine.parse(EXAMPLE);
        Trial() throws Exception {}
        Result run() { return NoteEngine.check(req,disk,journal,true,false); }
        Result check() { return NoteEngine.check(req,disk,journal,true,true); }
        Result expect(Code code) {
            Result r = run();
            equal(r.code,code);
            if (r.note==null) equal(r.receipt(),code.name());
            return r;
        }
        Path file() { return disk.directory.resolve(req.filename); }
    }

    private static void gate() throws Exception {
        for (String s : new String[]{null, "",EXAMPLE + "\n\n",EXAMPLE + "\nopen pkg"," "+EXAMPLE,
                "other "+EXAMPLE, "dot ../abcde 虚构：示例","dot 12345678 秘密", "dot 12345678 虚构： ",
                "dot 12345678 虚构：a/b","dot 12345678 虚构：a\\b",EXAMPLE+"\u0000", EXAMPLE+"\u202e",
                EXAMPLE+"\u200b",EXAMPLE+"[[embed]]",EXAMPLE+"<img>",EXAMPLE+"obsidian://open",
                EXAMPLE+"https://example.invalid",EXAMPLE+"#",EXAMPLE+"%2F","dot 00000000 虚构："+ "云".repeat(97),
                "x".repeat(1024)}) noLine(s);
        pass("malformed, multi-action, control, path and oversized text denied");
        equal(NoteEngine.parse(EXAMPLE + "\n").text, NoteEngine.parse(EXAMPLE).text);
        equal(NoteEngine.parse(EXAMPLE + "\r\n").text, NoteEngine.parse(EXAMPLE).text);
        pass("one terminal LF or CRLF accepted for mobile copy, never included in the note");
        for (String source : new String[]{"dot","chat","codex"}) {
            Request request = NoteEngine.parse(EXAMPLE.replace("dot",source));
            equal(request.filename, FILE);
            equal(request.source,source);
        }
        pass("same narrow request for all three untrusted source labels");
        for (String id : new String[]{null,"primary:","primary:Documents","primary:Download",
                "primary:DCIM",FIRST+"/..",FIRST+"//private",FIRST+"%2Fchild",
                "primary:Android/data/DotLab/DotTest","primary:Documents/DotLab/.obsidian",
                "primary:Documents/DotLab/hidden.","primary:Documents/DotLab/ name","file:///DotTest",
                "home:", "home:DotLab/", "home:DotLab/../DotTest", "home:DotLab/DotTest%2Fchild"}) {
            try { Target.match(AUTH,id); throw new AssertionError("accepted target"); }
            catch (Problem e) { equal(e.code,LOCATION_DENIED); }
        }
        try { Target.match("cloud.example.invalid",FIRST); throw new AssertionError("accepted provider"); }
        catch (Problem e) { equal(e.code,PROVIDER_DENIED); }
        for (String id : new String[]{FIRST, SECOND, "primary:DotLab/DotTest-02","primary:Documents/测试/想法 02",
                "primary:DotLab/Group/Notes","home:Work/Notes","home:Project","primary:Sandbox"})
            equal(Target.match(AUTH,id).opaqueId,id);
        equal(Target.match(AUTH, "primary:DotLab/Group/Notes").relative("DotLab", FILE),"Group/Notes/"+FILE);
        equal(Target.match(AUTH, "primary:DotLab/Group/Notes").relative("Notes", FILE),FILE);
        pass("custom local trees accepted, roots, traversal, cloud providers and private areas denied");
        Trial t = new Trial();
        equal(NoteEngine.check(t.req,t.disk,t.journal,false,false).code,APPROVAL_REQUIRED);
        equal(NoteEngine.check(t.req,null,t.journal,true,false).code,TARGET_DENIED);
        equal(NoteEngine.check(null,t.disk,t.journal,true,false).code,BAD_REQUEST);
        equal(t.check().code,NOT_VERIFIED);
        equal(t.disk.actions,0);
        pass("no human approval or read-only preflight cannot create or read");
    }
    private static void normal() throws Exception {
        Trial t = new Trial();
        Result first = t.expect(VERIFIED);
        equal(first.note.readback,t.req.text);
        ok(Arrays.equals(Files.readAllBytes(t.file()),BYTES));
        equal(first.note.hash,NoteEngine.sha(t.req.text));
        equal(first.note.size,BYTES.length);
        equal(t.disk.reads,1);
        System.out.println("SYNTHETIC  " + first.receipt());
        System.out.println("READBACK  " + first.note.readback);
        ok(!first.receipt().contains(t.req.text) && !first.receipt().contains(FIRST));
        pass("UTF-8 exact content, independent reopen and minimal receipt");
        t.journal = new Ledger(t.journal.path);
        for (int i=0; i<3; i++) t.expect(REPLAY_VERIFIED);
        equal(t.disk.creates,1); equal(t.disk.writes,1); equal(t.disk.reads,4);
        pass("journal reload and repeated requests only reopen");
        int before = t.disk.actions;
        t.req=NoteEngine.parse(EXAMPLE+"云");
        t.expect(ID_CONFLICT);
        t.req=NoteEngine.parse(EXAMPLE.replace("dot","chat"));
        t.expect(ID_CONFLICT);
        equal(t.disk.actions,before);
        t.req=NoteEngine.parse(EXAMPLE);
        t.disk = new Disk(SECOND);
        t.expect(ID_CONFLICT);
        equal(t.disk.actions,0);
        t.disk = new Disk("home:DotLab/DotTest");
        t.expect(ID_CONFLICT);
        equal(t.disk.actions,0);
        Trial home = new Trial();
        home.disk = new Disk("home:DotLab/DotTest");
        home.expect(VERIFIED);
        home.expect(REPLAY_VERIFIED);
        equal(home.disk.creates,1); equal(home.disk.writes,1); equal(home.disk.reads,2);
        pass("AOSP Documents home ID works and cannot substitute a previously bound primary ID");
        pass("same ID with different content, source or target refused before storage");
        Trial extra = new Trial();
        Files.write(extra.file(),new byte[]{37},CREATE_NEW);
        extra.expect(NOT_EMPTY);
        equal(extra.disk.reads,0); equal(extra.disk.writes,0);
        equal(Files.readAllBytes(extra.file())[0],(byte)37);
        pass("unknown existing file never read or overwritten");
        Trial link = new Trial();
        Path sentinel = Files.createTempFile(ROOT,"synthetic-other-",".md");
        Files.write(sentinel,new byte[]{42},APPEND);
        Files.createSymbolicLink(link.file(),sentinel);
        link.expect(MISSING_OR_MOVED);
        equal(link.disk.reads,0);
        equal(Files.readAllBytes(sentinel)[0],(byte)42);
        pass("synthetic link outside selected folder untouched");
        Trial parallel = new Trial();
        ExecutorService pool=Executors.newFixedThreadPool(8);
        try {
            List<Future<Result>> list=new ArrayList<>();
            for (int i=0; i<32; i++) list.add(pool.submit(parallel::run));
            int firsts=0, again=0;
            for (Future<Result> f:list) {
                Code c=f.get(15,TimeUnit.SECONDS).code;
                if (c==VERIFIED) firsts++;
                if (c==REPLAY_VERIFIED) again++;
            }
            equal(firsts,1); equal(again,31); equal(parallel.disk.writes,1); equal(parallel.disk.creates,1);
        } finally { pool.shutdownNow(); }
        pass("32 concurrent same-process proposals, one create and one write");
    }
    private static void failures() throws Exception {
        Trial a=new Trial();
        a.disk.trouble="grant"; a.expect(ACCESS_DENIED); equal(a.disk.creates,0);
        a.disk.trouble=""; a.expect(VERIFIED);
        pass("permission denial before reservation can recover after selection");
        Trial b=new Trial();
        b.disk.trouble="racer"; b.expect(IO_ERROR); b.expect(UNCERTAIN); equal(b.disk.writes,0);
        equal(Files.readAllBytes(b.file())[0],(byte)37);
        pass("simulated concurrent create never clobbers a competing file");
        for (String trouble : new String[]{"create","after-create"}) {
            Trial t=new Trial();
            t.disk.trouble=trouble; t.expect(IO_ERROR);
            t.disk.trouble=""; t.expect(UNCERTAIN); equal(t.disk.writes,0);
            pass(trouble+" interruption cannot restart a write");
        }
        Trial partial=new Trial();
        partial.disk.trouble="partial"; partial.expect(IO_ERROR);
        partial.disk.trouble=""; partial.expect(MISMATCH);
        equal(Files.size(partial.file()),4L); equal(partial.disk.writes,1);
        pass("interrupted short file is neither completed automatically nor reported OK");
        for (String trouble : new String[]{"read","revoked","nullstream","zero"}) {
            Trial t=new Trial();
            t.disk.trouble=trouble;
            t.expect(trouble.equals("revoked") ? ACCESS_DENIED : trouble.equals("zero") ? MISMATCH : IO_ERROR);
            t.disk.trouble=""; t.expect(RECOVERED); t.expect(REPLAY_VERIFIED);
            equal(t.disk.writes,1);
            pass(trouble+" failure recovers only by verified reading");
        }
        for (String trouble : new String[]{"reserve","attach","finish"}) {
            Trial t=new Trial(); t.journal.trouble=trouble; t.expect(JOURNAL_ERROR);
            t.journal.trouble="";
            if (trouble.equals("reserve")) { equal(t.disk.creates,0); t.expect(VERIFIED); }
            if (trouble.equals("attach")) { equal(t.disk.writes,0); t.expect(UNCERTAIN); }
            if (trouble.equals("finish")) { t.expect(RECOVERED); equal(t.disk.writes,1); }
            pass("local journal "+trouble+" error fails safely");
        }
        Trial changed=new Trial();
        changed.expect(VERIFIED);
        Files.write(changed.file(),new byte[]{3},APPEND);
        changed.expect(MISMATCH);
        equal(changed.check().code,MISMATCH);
        Files.write(changed.file(),new byte[BYTES.length],TRUNCATE_EXISTING);
        changed.expect(MISMATCH);
        equal(changed.disk.writes,1);
        pass("longer and equal-length edited notes fail exact comparison before open");
        Trial missing=new Trial();
        missing.expect(VERIFIED);
        Files.move(missing.file(), ROOT.resolve("synthetic-moved.md"));
        missing.expect(MISSING_OR_MOVED);
        equal(missing.disk.creates,1);
        pass("moved note not silently recreated");
        Trial different=new Trial();
        different.disk.trouble="wrong-id"; different.expect(MISSING_OR_MOVED);
        equal(different.disk.reads,0);
        pass("changed document identifier refused without reading contents");
        Trial extra=new Trial();
        extra.expect(VERIFIED);
        Files.createFile(extra.disk.directory.resolve("second.md"));
        Files.createDirectory(extra.disk.directory.resolve(".obsidian"));
        extra.expect(REPLAY_VERIFIED);
        equal(extra.disk.reads,2);
        equal(extra.disk.writes,1);
        pass("unrelated sibling and Obsidian metadata do not change verified note identity");
    }

    private static void adapter() throws Exception {
        Trial t=new Trial();
        FakeOpener fake = new FakeOpener();
        equal(NoteEngine.openAfterCheck(t.check(),true,fake),NOT_VERIFIED);
        t.expect(VERIFIED);
        equal(NoteEngine.openAfterCheck(t.check(),false,fake),APPROVAL_REQUIRED);
        equal(fake.invocations.get(),0);
        pass("a separate tap and a verified read are required for an optional adapter");
        equal(NoteEngine.openAfterCheck(t.check(),true,null),APP_UNAVAILABLE);
        fake.mode=1;
        equal(NoteEngine.openAfterCheck(t.check(),true,fake),APP_UNAVAILABLE);
        fake.mode=2;
        equal(NoteEngine.openAfterCheck(t.check(),true,fake),OPEN_DENIED);
        fake.mode=3;
        equal(NoteEngine.openAfterCheck(t.check(),true,fake),APP_UNTRUSTED);
        t.expect(REPLAY_VERIFIED);
        equal(t.disk.writes,1);
        pass("missing, disabled, failing or untrusted fake adapter cannot impair the file core");
        fake.mode=0;
        equal(NoteEngine.openAfterCheck(t.check(),true,fake),OPEN_DISPATCHED);
        equal(fake.filename,FILE);
        equal(t.disk.writes,1);
        pass("fake adapter sees only the verified record and dispatch is not visual proof");
    }

    private static void bench() throws Exception {
        long[] fresh = new long[100],replayed = new long[100];
        for(int i=0;i<100;i++) {
            Trial t=new Trial();
            long start=System.nanoTime();
            t.expect(VERIFIED);
            long end=System.nanoTime();
            t.expect(REPLAY_VERIFIED);
            fresh[i]=end-start; replayed[i]=System.nanoTime()-end;
            equal(t.disk.writes,1);
        }
        Arrays.sort(fresh); Arrays.sort(replayed);
        System.out.printf(Locale.ROOT,"JVM warmed local temp, 100 pairs, first 100/100 p50 %.3f ms p95 %.3f ms, replay 100/100 p50 %.3f ms p95 %.3f ms%n",
                fresh[49]/1e6, fresh[94]/1e6, replayed[49]/1e6, replayed[94]/1e6);
    }

    public static void main(String[] args) throws Exception {
        gate(); normal(); failures(); adapter(); bench();
        System.out.println("PASS groups="+count+" failed=0");
    }
}
