package lab.dotbridge;

import java.util.concurrent.atomic.AtomicInteger;
import lab.dotbridge.NoteEngine.*;

/** Inert test double. No Android dependency and no external programs. */
final class FakeOpener implements Opener {
    int mode;
    String filename;
    final AtomicInteger invocations = new AtomicInteger();
    @Override public void request(Verified note) throws Problem {
        invocations.incrementAndGet();
        if (mode == 1) throw new Problem(Code.APP_UNAVAILABLE);
        if (mode == 2) throw new IllegalStateException("simulated");
        if (mode == 3) throw new Problem(Code.APP_UNTRUSTED);
        filename = note.request.filename;
    }
}
