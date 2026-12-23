package lab.dotbridge;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;

import lab.dotbridge.NoteEngine.Code;
import lab.dotbridge.NoteEngine.Problem;
import lab.dotbridge.NoteEngine.Verified;

/** Optional first adapter, isolated from writing. No shared content or file URI is handed over. */
final class ObsidianOpen implements NoteEngine.Opener {
    private static final String PACKAGE = "md.obsidian";
    // Signer certificate SHA-256 observed on the official 1.15.1 download. See docs/EVIDENCE.md.
    private static final String CERT = "bd3bd52f4427b5ab7f8059d071a35e3de943c646546d32313da5f1cac254b7e4";
    private final Activity activity;
    ObsidianOpen(Activity activity) { this.activity = activity; }

    @Override public void request(Verified note) throws Problem {
        if (activity.isFinishing() || activity.isDestroyed() || !activity.hasWindowFocus()) {
            throw new Problem(Code.OPEN_DENIED);
        }
        PackageManager pm = activity.getPackageManager();
        try {
            if (!pm.getApplicationInfo(PACKAGE, 0).enabled) throw new Problem(Code.APP_UNAVAILABLE);
            byte[] bytes = new byte[32];
            for (int i=0; i<bytes.length; ++i) {
                bytes[i] = (byte)Integer.parseInt(CERT.substring(i*2, i*2+2), 16);
            }
            if (!pm.hasSigningCertificate(PACKAGE, bytes, PackageManager.CERT_INPUT_SHA256)) {
                throw new Problem(Code.APP_UNTRUSTED);
            }
            Uri uri = new Uri.Builder().scheme("obsidian").authority("open")
                .appendQueryParameter("vault", note.target.vault)
                .appendQueryParameter("file", note.target.folder + "/" + note.request.filename)
                .build();
            activity.startActivity(new Intent(Intent.ACTION_VIEW, uri).setPackage(PACKAGE));
        } catch (PackageManager.NameNotFoundException | ActivityNotFoundException e) {
            throw new Problem(Code.APP_UNAVAILABLE);
        } catch (SecurityException e) {
            throw new Problem(Code.OPEN_DENIED);
        }
    }
}
