package lab.fixture;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.TextView;

/** Disposable emulator only. Shows a verdict for one fixed sample, never the incoming content. */
public final class Sink extends Activity {
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        render(getIntent());
    }

    @Override protected void onNewIntent(Intent next) {
        super.onNewIntent(next);
        render(next);
    }

    private void render(Intent i) {
        boolean match = false;
        try {
            match = Intent.ACTION_SEND.equals(i.getAction()) && "text/plain".equals(i.getType())
                && i.getData() == null && !i.hasExtra(Intent.EXTRA_STREAM)
                && "# Cloud\nA small page.".equals(i.getStringExtra(Intent.EXTRA_TEXT));
        } catch (RuntimeException ignored) { /* reject malformed input */ }
        TextView result = new TextView(this);
        result.setText(match ? "PASS\nSynthetic text received" : "REJECTED\nUnexpected input");
        result.setGravity(Gravity.CENTER);
        result.setTextSize(20);
        setContentView(result);
        setIntent(new Intent());
    }
}
