package com.m3.chargemonitor

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/** Historique des sessions de charge (SQLite natif : pas de dépendance, APK léger). */
class SessionStore private constructor(ctx: Context) : SQLiteOpenHelper(ctx, "sessions.db", null, 1) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE sessions(" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, start_ms INTEGER, end_ms INTEGER, " +
                "start_level INTEGER, end_level INTEGER, peak_w REAL, avg_w REAL, " +
                "label TEXT, plug INTEGER, buckets TEXT, curve TEXT)"
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {}

    fun insert(r: SessionRecord): Long {
        val v = ContentValues().apply {
            put("start_ms", r.startMs); put("end_ms", r.endMs)
            put("start_level", r.startLevel); put("end_level", r.endLevel)
            put("peak_w", r.peakW); put("avg_w", r.avgW)
            put("label", r.label); put("plug", r.plug)
            put("buckets", r.buckets.joinToString(",")); put("curve", r.curve.joinToString(","))
        }
        return writableDatabase.insert("sessions", null, v)
    }

    fun all(): List<SessionRecord> = query("SELECT * FROM sessions ORDER BY start_ms DESC", emptyArray())

    fun setLabel(id: Long, label: String) {
        writableDatabase.update("sessions", ContentValues().apply { put("label", label.trim()) }, "id=?", arrayOf(id.toString()))
    }

    fun delete(id: Long) {
        writableDatabase.delete("sessions", "id=?", arrayOf(id.toString()))
    }

    fun labels(): List<String> {
        val out = ArrayList<String>()
        readableDatabase.rawQuery(
            "SELECT label, MAX(start_ms) m FROM sessions WHERE label <> '' GROUP BY label ORDER BY m DESC", null
        ).use { c -> while (c.moveToNext()) out.add(c.getString(0)) }
        return out
    }

    /**
     * Profil de charge appris : courant moyen (mA) par tranche de 5 %, moyenné sur les 10 dernières sessions
     * du même chargeur (ou, à défaut, de toutes les sessions). Retourne le profil et le nombre de sessions utilisées.
     */
    fun profile(label: String): Pair<FloatArray, Int> {
        var rows = if (label.isNotEmpty()) query("SELECT * FROM sessions WHERE label=? ORDER BY start_ms DESC LIMIT 10", arrayOf(label)) else emptyList()
        if (rows.isEmpty()) rows = query("SELECT * FROM sessions ORDER BY start_ms DESC LIMIT 10", emptyArray())
        val sum = FloatArray(ChargeMath.BUCKETS)
        val cnt = IntArray(ChargeMath.BUCKETS)
        rows.forEach { r ->
            r.buckets.forEachIndexed { i, ma -> if (i < ChargeMath.BUCKETS && ma > 0f) { sum[i] += ma; cnt[i]++ } }
        }
        val p = FloatArray(ChargeMath.BUCKETS) { if (cnt[it] > 0) sum[it] / cnt[it] else 0f }
        return p to rows.size
    }

    private fun query(sql: String, args: Array<String>): List<SessionRecord> {
        val out = ArrayList<SessionRecord>()
        readableDatabase.rawQuery(sql, args).use { c ->
            while (c.moveToNext()) {
                out.add(
                    SessionRecord(
                        id = c.getLong(c.getColumnIndexOrThrow("id")),
                        startMs = c.getLong(c.getColumnIndexOrThrow("start_ms")),
                        endMs = c.getLong(c.getColumnIndexOrThrow("end_ms")),
                        startLevel = c.getInt(c.getColumnIndexOrThrow("start_level")),
                        endLevel = c.getInt(c.getColumnIndexOrThrow("end_level")),
                        peakW = c.getFloat(c.getColumnIndexOrThrow("peak_w")),
                        avgW = c.getFloat(c.getColumnIndexOrThrow("avg_w")),
                        label = c.getString(c.getColumnIndexOrThrow("label")) ?: "",
                        plug = c.getInt(c.getColumnIndexOrThrow("plug")),
                        buckets = parse(c.getString(c.getColumnIndexOrThrow("buckets"))),
                        curve = parse(c.getString(c.getColumnIndexOrThrow("curve"))),
                    )
                )
            }
        }
        return out
    }

    private fun parse(s: String?): List<Float> =
        if (s.isNullOrBlank()) emptyList() else s.split(",").mapNotNull { it.toFloatOrNull() }

    companion object {
        @Volatile private var instance: SessionStore? = null
        fun get(context: Context): SessionStore =
            instance ?: synchronized(this) { instance ?: SessionStore(context.applicationContext).also { instance = it } }
    }
}
