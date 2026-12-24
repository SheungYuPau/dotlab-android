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
    // Signer certificate SHA-256 observed on the official 1.15.1 and 1.16.2 downloads. See docs/EVIDENCE.md.
    private static final String CERT = "bd3bd52f4427b5ab7f8059d071a35e3de943c646546d32313da5f1cac254b7e4";
    private final Activity activity;
    private final String vault;
    ObsidianOpen(Activity activity, String vault) { this.activity = activity; this.vault = vault; }

    @Override public void request(Verified note) throws Problem {
        open(note.target, note.request.filename);
    }

    static Code inspect(PackageManager pm) {
        try {
            if (!pm.getApplicationInfo(PACKAGE, 0).enabled) return Code.APP_UNAVAILABLE;
            byte[] bytes = new byte[32];
            for (int i=0; i<bytes.length; ++i)
                bytes[i] = (byte)Integer.parseInt(CERT.substring(i*2, i*2+2), 16);
            if (!pm.hasSigningCertificate(PACKAGE, bytes, PackageManager.CERT_INPUT_SHA256))
                return Code.APP_UNTRUSTED;
            return Code.VERIFIED;
        } catch (PackageManager.NameNotFoundException | RuntimeException e) {
            return Code.APP_UNAVAILABLE;
        }
    }

    static Uri uri(NoteEngine.Target target, String vault, String file) throws Problem {
        // Mirror Copy Obsidian URL. relative() requires a terminal, lower-case ".md".
        String relative = target.relative(vault,file);
        return new Uri.Builder().scheme("obsidian").authority("open")
            .appendQueryParameter("vault",vault)
            .appendQueryParameter("file",relative.substring(0,relative.length()-3)).build();
    }

    void open(NoteEngine.Target target, String file) throws Problem {
        if (activity.isFinishing() || activity.isDestroyed() || !activity.hasWindowFocus())
            throw new Problem(Code.OPEN_DENIED);
        Code code = inspect(activity.getPackageManager());
        if (code != Code.VERIFIED) throw new Problem(code);
        try {
            activity.startActivity(new Intent(Intent.ACTION_VIEW,uri(target,vault,file)).setPackage(PACKAGE));
        } catch (ActivityNotFoundException e) { throw new Problem(Code.APP_UNAVAILABLE); }
        catch (SecurityException e) { throw new Problem(Code.OPEN_DENIED); }
    }
}
