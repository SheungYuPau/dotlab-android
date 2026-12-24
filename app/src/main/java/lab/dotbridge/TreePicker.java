package lab.dotbridge;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;

import lab.dotbridge.NoteEngine.Code;
import lab.dotbridge.NoteEngine.Problem;

/** Receive an OS picker grant on a short-lived, non-exported Activity.
 * The main task only receives the chosen subset. No grant is forwarded to other packages.
 */
public final class TreePicker extends Activity {
    private static final int PICK = 1;
    private static final String MODE = "write", KEEP = "remember", ERROR = "reason";

    static Intent launch(Context context, boolean write, boolean remember) {
        return new Intent(context,TreePicker.class).putExtra(MODE,write).putExtra(KEEP,remember);
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (!new ComponentName(this,MainActivity.class).equals(getCallingActivity())) {
            finish();
            return;
        }
        if (state == null) {
            try { startActivityForResult(SafFolder.picker(write(),remember()),PICK); }
            catch (RuntimeException e) { reject(Code.TARGET_DENIED); finish(); }
        }
    }

    private boolean write() { return getIntent().getBooleanExtra(MODE,false); }
    private boolean remember() { return getIntent().getBooleanExtra(KEEP,false); }

    static Intent narrowed(Context context, Intent data, boolean write, boolean remember) throws Problem {
        SafFolder.bind(context,data,write);
        int bits = (write ? SafFolder.GRANTS : SafFolder.READ) | Intent.FLAG_GRANT_PREFIX_URI_PERMISSION;
        if (remember) bits |= Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION;
        if ((data.getFlags() & bits) != bits) throw new Problem(Code.ACCESS_DENIED);
        SafFolder.trimOffer(context,data,write,remember);
        return new Intent().setData(data.getData()).addFlags(bits);
    }

    private void reject(Code reason) {
        setResult(RESULT_FIRST_USER,new Intent().putExtra(ERROR,reason.name()));
    }

    static Code error(Intent data) {
        try { return Code.valueOf(data.getStringExtra(ERROR)); }
        catch (RuntimeException e) { return Code.TARGET_DENIED; }
    }

    @Override protected void onActivityResult(int request, int response, Intent data) {
        super.onActivityResult(request,response,data);
        if (request != PICK) return;
        if (response == RESULT_OK) {
            try {
                setResult(RESULT_OK,narrowed(this,data,write(),remember()));
            } catch (Problem | RuntimeException e) {
                try {
                    SafFolder.trimOffer(this,data,false,false);
                    reject(e instanceof Problem ? ((Problem)e).code : Code.TARGET_DENIED);
                } catch (Problem | RuntimeException cleanup) { reject(Code.ACCESS_DENIED); }
            }
        }
        finish();
    }
}
