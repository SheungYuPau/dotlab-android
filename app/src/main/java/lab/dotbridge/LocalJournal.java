package lab.dotbridge;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import lab.dotbridge.NoteEngine.Code;
import lab.dotbridge.NoteEngine.Entry;
import lab.dotbridge.NoteEngine.Problem;

/** Private database with three hashes and a progress bit, never note text or a usable URI. */
final class LocalJournal extends SQLiteOpenHelper implements NoteEngine.Journal {
    LocalJournal(Context context) { super(context, "receipts.db", null, 1); }

    @Override public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE receipts (k TEXT PRIMARY KEY NOT NULL, binding TEXT NOT NULL," +
            " doc TEXT, verified INTEGER NOT NULL DEFAULT 0)");
    }
    @Override public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        throw new IllegalStateException("migration required");
    }

    @Override public Entry find(String key) throws Problem {
        try (Cursor c = getReadableDatabase().query("receipts", new String[]{"binding","doc","verified"},
                "k=?", new String[]{key}, null, null, null)) {
            if (!c.moveToFirst()) return null;
            return new Entry(c.getString(0), c.getString(1), c.getInt(2) == 1);
        } catch (RuntimeException e) { throw new Problem(Code.JOURNAL_ERROR); }
    }

    @Override public void reserve(String key, String binding) throws Problem {
        ContentValues v = new ContentValues();
        v.put("k", key);
        v.put("binding", binding);
        try {
            if (getWritableDatabase().insertOrThrow("receipts", null, v) < 0) {
                throw new Problem(Code.JOURNAL_ERROR);
            }
        } catch (RuntimeException e) { throw new Problem(Code.JOURNAL_ERROR); }
    }

    @Override public void attach(String key, String doc) throws Problem {
        ContentValues v = new ContentValues();
        v.put("doc", doc);
        updateOne(key, v, "doc IS NULL AND verified=0");
    }
    @Override public void finish(String key) throws Problem {
        ContentValues v = new ContentValues();
        v.put("verified", 1);
        updateOne(key, v, "doc IS NOT NULL AND verified=0");
    }

    private void updateOne(String key, ContentValues v, String state) throws Problem {
        try {
            if (getWritableDatabase().update("receipts", v, "k=? AND " + state, new String[]{key}) != 1) {
                throw new Problem(Code.JOURNAL_ERROR);
            }
        } catch (RuntimeException e) { throw new Problem(Code.JOURNAL_ERROR); }
    }
}
