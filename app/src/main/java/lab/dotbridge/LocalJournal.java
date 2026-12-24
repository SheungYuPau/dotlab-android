package lab.dotbridge;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import lab.dotbridge.NoteEngine.Code;
import lab.dotbridge.NoteEngine.Entry;
import lab.dotbridge.NoteEngine.Problem;

/** Private receipt hashes, revision claims and bounded operation codes. No note text or usable URI. */
final class LocalJournal extends SQLiteOpenHelper implements NoteEngine.Journal {
    LocalJournal(Context context) { super(context, "receipts.db", null, 1); }

    @Override public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE receipts (k TEXT PRIMARY KEY NOT NULL, binding TEXT NOT NULL," +
            " doc TEXT, verified INTEGER NOT NULL DEFAULT 0)");
        db.execSQL("CREATE TABLE revisions (base TEXT PRIMARY KEY NOT NULL)");
        db.execSQL("CREATE TABLE events (n INTEGER PRIMARY KEY, minute INTEGER NOT NULL," +
            " actor TEXT NOT NULL, op TEXT NOT NULL, result TEXT NOT NULL)");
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

    @Override public void claimRevision(String key, String binding, String base) throws Problem {
        try {
            SQLiteDatabase db = getWritableDatabase();
            db.beginTransaction();
            try {
                ContentValues v = new ContentValues();
                v.put("base", base);
                if (db.insertWithOnConflict("revisions", null, v, SQLiteDatabase.CONFLICT_IGNORE) < 0)
                    throw new Problem(Code.REVISION_EXISTS);
                reserve(key, binding);
                db.setTransactionSuccessful();
            } finally { db.endTransaction(); }
        } catch (RuntimeException e) { throw new Problem(Code.JOURNAL_ERROR); }
    }

    void audit(String actorHash, Workspace.Op op, Code result) throws Problem {
        if (!actorHash.matches("[a-f0-9]{64}")) throw new Problem(Code.JOURNAL_ERROR);
        try {
            SQLiteDatabase db = getWritableDatabase();
            ContentValues v = new ContentValues();
            v.put("minute", System.currentTimeMillis()/60000L);
            v.put("actor", actorHash.substring(0,12));
            v.put("op", op.name());
            v.put("result", result.name());
            long n = db.insertOrThrow("events", null, v);
            db.delete("events", "n<=?", new String[]{Long.toString(n-40)});
        } catch (RuntimeException e) { throw new Problem(Code.JOURNAL_ERROR); }
    }

    String recent() {
        StringBuilder lines = new StringBuilder();
        java.text.DateFormat date = new java.text.SimpleDateFormat("MM-dd HH:mm", java.util.Locale.ROOT);
        try (Cursor c = getReadableDatabase().rawQuery(
                "SELECT minute,actor,op,result FROM events ORDER BY n DESC LIMIT 12", null)) {
            while (c.moveToNext()) lines.append(date.format(new java.util.Date(c.getLong(0)*60000L)))
                .append("  ").append(c.getString(1)).append("  ").append(c.getString(2))
                .append(" · ").append(c.getString(3)).append('\n');
        }
        return lines.toString().trim();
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
