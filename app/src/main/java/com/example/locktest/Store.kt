package com.example.locktest

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant

/** Nguồn dữ liệu duy nhất của ứng dụng. Giao diện web chỉ đọc/ghi qua đây. */
object Store {
    const val KEY = "mtg_quick_v1"
    const val SK = "mtg_quick_settings_v1"
    const val LOG = "mtg_log_v1"
    private const val SEQ = "mtg_seq_v1"

    private fun sp(c: Context) =
        c.applicationContext.getSharedPreferences("mtg_store", Context.MODE_PRIVATE)

    fun get(c: Context, k: String): String? {
        val raw = sp(c).getString(k, null) ?: return null
        if (k != KEY && k != LOG) return raw
        return try {
            val arr = JSONArray(raw); val kept = JSONArray(); val cutoff = System.currentTimeMillis() - 172800000L
            for (i in 0 until arr.length()) { val o = arr.optJSONObject(i) ?: continue; if (o.optLong("end") > cutoff) kept.put(o) }
            if (kept.length() != arr.length()) sp(c).edit().putString(k, kept.toString()).commit()
            kept.toString()
        } catch (_: Exception) { raw }
    }

    @Synchronized
    fun set(c: Context, k: String, v: String): Boolean = sp(c).edit().putString(k, v).commit()

    @Synchronized
    fun nextSeq(c: Context): Long {
        val n = sp(c).getLong(SEQ, 0L) + 1L
        sp(c).edit().putLong(SEQ, n).commit()
        return n
    }

    private fun index(s: String?): Map<String, JSONObject> {
        val m = LinkedHashMap<String, JSONObject>()
        try {
            val a = JSONArray(s ?: "[]")
            for (i in 0 until a.length()) {
                val o = a.optJSONObject(i) ?: continue
                m[o.optString("id")] = o
            }
        } catch (e: Exception) {
        }
        return m
    }

    private fun entry(t: String, e: String, o: JSONObject): JSONObject =
        JSONObject().put("at", t).put("event", e).put("id", o.optString("id"))
            .put("seq", o.optLong("seq", 0L)).put("patient", o.optString("patient"))
            .put("kind", o.optString("kind")).put("start", o.optLong("start"))
            .put("end", o.optLong("end"))

    /**
     * Ghi toàn bộ danh sách bản ghi. Tự gán số thứ tự (không dùng lại) cho bản ghi chưa có,
     * và ghi nhật ký giữ/hủy dựa trên khác biệt với dữ liệu cũ. Không xóa vật lý nhật ký.
     */
    @Synchronized
    fun writeRecords(c: Context, json: String): Boolean {
        val before = index(get(c, KEY))
        val arr = try { JSONArray(json) } catch (e: Exception) { return false }
        val after = LinkedHashMap<String, JSONObject>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            if (!o.has("seq") || o.optLong("seq", 0L) <= 0L) {
                val prev = before[o.optString("id")]
                val seq = if (prev != null && prev.optLong("seq", 0L) > 0L) prev.optLong("seq") else nextSeq(c)
                o.put("seq", seq)
            }
            after[o.optString("id")] = o
        }
        if (!SheetSync.commit(c, arr.toString())) return false
        val log = try { JSONArray(get(c, LOG) ?: "[]") } catch (e: Exception) { JSONArray() }
        val t = Instant.now().toString()
        for ((id, o) in after) if (!before.containsKey(id)) log.put(entry(t, "giu", o))
        for ((id, o) in before) if (!after.containsKey(id)) log.put(entry(t, "huy", o))
        return sp(c).edit().putString(KEY, arr.toString()).putString(LOG, log.toString()).commit()
    }
}
