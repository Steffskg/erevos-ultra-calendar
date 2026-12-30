package gr.erevos.calendar.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

class SqliteRecDb(ctx: Context) : RecDb {
    private val helper = object : SQLiteOpenHelper(ctx, "erevos.db", null, 1) {
        override fun onCreate(db: SQLiteDatabase) {
            db.execSQL(
                "CREATE TABLE recs (id TEXT PRIMARY KEY, kind TEXT NOT NULL, ts INTEGER NOT NULL, " +
                    "author TEXT NOT NULL, del INTEGER NOT NULL, data TEXT NOT NULL, seq INTEGER NOT NULL)"
            )
            db.execSQL("CREATE INDEX recs_seq ON recs(seq)")
        }

        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {}
    }

    private val db: SQLiteDatabase get() = helper.writableDatabase

    override fun loadAll(): List<Pair<Rec, Long>> {
        val out = ArrayList<Pair<Rec, Long>>()
        db.rawQuery("SELECT id, kind, ts, author, del, data, seq FROM recs", null).use { c ->
            while (c.moveToNext()) {
                val r = Rec(c.getString(0), c.getString(1), c.getLong(2), c.getString(3), c.getInt(4) != 0, c.getString(5))
                out.add(r to c.getLong(6))
            }
        }
        return out
    }

    override fun writeAll(rows: List<Pair<Rec, Long>>) {
        val d = db
        d.beginTransaction()
        try {
            for ((r, s) in rows) {
                val cv = ContentValues()
                cv.put("id", r.id)
                cv.put("kind", r.kind)
                cv.put("ts", r.ts)
                cv.put("author", r.by)
                cv.put("del", if (r.del) 1 else 0)
                cv.put("data", r.data)
                cv.put("seq", s)
                d.insertWithOnConflict("recs", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
            }
            d.setTransactionSuccessful()
        } finally {
            d.endTransaction()
        }
    }

    override fun since(after: Long, limit: Int): List<Pair<Long, Rec>> {
        val out = ArrayList<Pair<Long, Rec>>()
        db.rawQuery(
            "SELECT seq, id, kind, ts, author, del, data FROM recs WHERE seq > ? ORDER BY seq LIMIT $limit",
            arrayOf(after.toString()),
        ).use { c ->
            while (c.moveToNext()) {
                out.add(c.getLong(0) to Rec(c.getString(1), c.getString(2), c.getLong(3), c.getString(4), c.getInt(5) != 0, c.getString(6)))
            }
        }
        return out
    }

    override fun wipe() {
        db.delete("recs", null, null)
    }
}
