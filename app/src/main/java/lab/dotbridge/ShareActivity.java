package lab.dotbridge;

import android.app.Activity;
import android.content.ClipData;
import android.content.Intent;
import android.os.Bundle;
import lab.dotbridge.NoteEngine.Problem;

/** Never let the long-lived launcher task be rooted in a sender's intent or extras. */
public final class ShareActivity extends Activity {
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        Pilot app = (Pilot)getApplication();
        if (state == null && !app.busy && !app.choosing && app.task == null) {
            app.staged = proposal(getIntent());
            startActivity(new Intent(this,MainActivity.class).setAction(Intent.ACTION_MAIN)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP));
        }
        setIntent(new Intent());
        finish();
    }

    static String proposal(Intent incoming) {
        try {
            if (!Intent.ACTION_SEND.equals(incoming.getAction()) || !"text/plain".equals(incoming.getType()) ||
                    incoming.getData() != null || incoming.hasExtra(Intent.EXTRA_STREAM)) return "";
            CharSequence raw = incoming.getCharSequenceExtra(Intent.EXTRA_TEXT);
            if (raw == null || raw.length() > 220) return "";
            String text = raw.toString();
            ClipData clip = incoming.getClipData();
            if (clip != null) {
                if (clip.getItemCount() != 1) return "";
                ClipData.Item item = clip.getItemAt(0);
                if (item.getUri() != null || item.getIntent() != null || item.getText() == null ||
                        !text.contentEquals(item.getText())) return "";
            }
            NoteEngine.parse(text);
            return text;
        } catch (Problem | RuntimeException ignored) { return ""; }
    }
}
