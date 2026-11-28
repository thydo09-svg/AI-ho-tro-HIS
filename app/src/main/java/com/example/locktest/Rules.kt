package com.example.locktest

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

class Rec(
    val id: String, val visitId: String, val kind: String, val patient: String,
    val tech: String, val start: Long, val end: Long
)

/** Mọi quy tắc thời gian nằm ở đây (một nơi duy nhất). Múi giờ cố định Asia/Ho_Chi_Minh. */
object Rules {
    const val PLACEHOLDER = "Chưa có tên"
    const val MAX_PENDING = 5
    const val FIVE_MIN = 300000L
    private const val MINUTE = 60000L

    fun load(c: Context): List<Rec> {
        val out = ArrayList<Rec>()
        try {
            val a = JSONArray(Store.get(c, Store.KEY) ?: "[]")
            for (i in 0 until a.length()) {
                val o = a.optJSONObject(i) ?: continue
                val id = o.optString("id")
                val st = o.optLong("start")
                val en = o.optLong("end")
                if (id.isEmpty() || en <= st) continue
                var vid = o.optString("visitId")
                if (vid.isEmpty()) vid = id
                var kind = o.optString("kind")
                if (kind.isEmpty()) kind = "CONSULTATION"
                out.add(Rec(id, vid, kind, o.optString("patient"), o.optString("technicianId"), st, en))
            }
        } catch (e: Exception) {
        }
        try {
            val a=JSONArray(Store.get(c,SheetSync.MANUAL) ?: "[]")
            for(i in 0 until a.length()) { val r=a.getJSONObject(i); if(r.optLong("end")>System.currentTimeMillis()-172800000L) out.add(Rec(r.getString("id"),r.getString("id"),r.getString("kind"),"Google Sheets","",r.getLong("start"),r.getLong("end"))) }
        } catch (_: Exception) {}
        return out
    }

    private fun settings(c: Context): JSONObject = try {
        JSONObject(Store.get(c, Store.SK) ?: "{}")
    } catch (e: Exception) {
        JSONObject()
    }

    fun gapMs(c: Context): Long = settings(c).optLong("gap", 150L) * 1000L

    /** Thời lượng giữ chỗ khám (mặc định 1 phút = gần như một mốc). */
    fun durationMs(c: Context): Long {
        val m = Math.ceil(settings(c).optDouble("duration", 1.0)).toLong()
        return (if (m < 1L) 1L else m) * MINUTE
    }

    private fun ceilTo(ms: Long, unit: Long): Long = ((ms + unit - 1L) / unit) * unit

    fun conflict(
        recs: List<Rec>, start: Long, end: Long, visitId: String, ignoreId: String,
        kind: String, gap: Long
    ): Rec? {
        for (r in recs) {
            if (ignoreId.isNotEmpty() && r.id == ignoreId) continue
            val own = visitId.isNotEmpty() && r.visitId == visitId
            val buffer = if (own && kind == "PROCEDURE" && r.kind == "CONSULTATION") MINUTE
            else if (own) 0L else gap
            val pad = if (own) 0L else gap
            if (start < r.end + buffer && end > r.start - pad) return r
        }
        return null
    }

    fun earliest(
        recs: List<Rec>, ref: Long, dur: Long, visitId: String, ignoreId: String,
        kind: String, gap: Long, align: Long
    ): Long {
        var cand = ceilTo(ref, align)
        val maxSteps = recs.size + 10
        for (i in 0 until maxSteps) {
            val c = conflict(recs, cand, cand + dur, visitId, ignoreId, kind, gap) ?: return cand
            val same = visitId.isNotEmpty() && c.visitId == visitId
            val extra = if (same) (if (kind == "PROCEDURE" && c.kind == "CONSULTATION") MINUTE else 0L) else gap
            val next = c.end + extra
            if (next <= cand) throw IllegalStateException("Lỗi vòng lặp đề xuất giờ")
            cand = ceilTo(next, align)
        }
        throw IllegalStateException("Không thể tìm được giờ trống")
    }

    /** Các mốc trống gần nhất, chia hết cho 5 phút; mốc đầu cách hiện tại tối thiểu `gap` nếu useNow. */
    fun quickSlots(c: Context, ref0: Long, durMs: Long, count: Int, useNow: Boolean): List<Long> {
        val recs = load(c)
        val gap = gapMs(c)
        val ref = if (useNow) maxOf(ref0, System.currentTimeMillis() + gap) else ref0
        val out = ArrayList<Long>()
        var from = ref
        while (out.size < count) {
            val t = earliest(recs, from, durMs, "", "", "CONSULTATION", gap, FIVE_MIN)
            out.add(t)
            from = t + FIVE_MIN
        }
        return out
    }

    fun clsClashes(c: Context, begin: Long, end: Long, tech: String, ignoreId: String): JSONArray {
        val gap = gapMs(c)
        val out = JSONArray()
        for (r in load(c)) {
            if (ignoreId.isNotEmpty() && r.id == ignoreId) continue
            val direct = begin < r.end && end > r.start
            val docBusy = begin < r.end + gap && end > r.start - gap
            val sharedTech = tech.isNotEmpty() && r.tech == tech && direct
            if (docBusy || sharedTech) {
                val detail = if (docBusy) (if (direct) "Trùng giờ bác sĩ" else "Thiếu khoảng cách chuyển lượt bệnh nhân") else "Trùng giờ KTV"
                out.put(JSONObject().put("detail", detail).put("patient", r.patient).put("start", r.start).put("end", r.end))
            }
        }
        return out
    }
}
