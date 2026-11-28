package com.example.locktest

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.util.UUID

class SlotReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val pendingResult = goAsync()
        Thread { try {
        when (i.action) {
            Notif.ACTION_SLOT -> handleSlot(c, i.getLongExtra("start", 0L))
            Notif.ACTION_UNDO -> handleUndo(c, i.getStringExtra("id") ?: "")
        }
        Notif.refresh(c)
        MainActivity.instance?.reloadWeb()
        } finally { pendingResult.finish() } }.start()
    }

    private fun handleSlot(c: Context, start: Long) {
        val tapAt = SystemClock.elapsedRealtime()
        if (tapAt - Notif.lastTap < 2000L) return          // chống chạm lặp trong 2 giây
        Notif.lastTap = tapAt
        val now = System.currentTimeMillis()
        val label = Notif.fmt(start)
        val dur = Rules.durationMs(c)
        val gap = Rules.gapMs(c)
        val recs = Rules.load(c)
        val pending = recs.count { it.patient == Rules.PLACEHOLDER && it.start > now }
        if (pending >= Rules.MAX_PENDING) {
            Notif.lastMsg = "Đã đủ 5 chỗ chưa có tên, mở app để nhập tên hoặc hủy"
            return
        }
        if (start <= now) {
            Notif.lastMsg = "Mốc $label đã trôi qua"
            return
        }
        // Kiểm tra lại xung đột ngay lúc bấm, không lưu mù.
        if (Rules.conflict(recs, start, start + dur, "", "", "CONSULTATION", gap) != null) {
            Notif.lastMsg = "Mốc $label không còn trống, đã làm mới"
            return
        }
        val id = UUID.randomUUID().toString()
        val ts = Instant.now().toString()
        val o = JSONObject()
            .put("id", id).put("visitId", id).put("kind", "CONSULTATION")
            .put("procedureName", "").put("patient", Rules.PLACEHOLDER).put("technicianId", "")
            .put("start", start).put("end", start + dur)
            .put("createdAt", ts).put("updatedAt", ts).put("source", "lockscreen")
            .put("pressedAt", now)
        val arr = try { JSONArray(Store.get(c, Store.KEY) ?: "[]") } catch (e: Exception) { JSONArray() }
        arr.put(o)
        if (!Store.writeRecords(c, arr.toString())) {
            Notif.lastMsg = "Không giữ được: kiểm tra Sheet hoặc mạng"
            return
        }
        SheetSync.enqueue(c)
        Notif.undoId = id
        Notif.undoStart = start
        Notif.undoExpiry = SystemClock.elapsedRealtime() + Notif.UNDO_MS
        val token = ++Notif.undoToken
        Notif.lastMsg = "Đã giữ $label"
        Notif.scheduleUndoExpiry(c, token)
    }

    private fun handleUndo(c: Context, id: String) {
        val ok = Notif.undoId == id && SystemClock.elapsedRealtime() <= Notif.undoExpiry
        val arr = try { JSONArray(Store.get(c, Store.KEY) ?: "[]") } catch (e: Exception) { JSONArray() }
        var idx = -1
        var label = ""
        for (k in 0 until arr.length()) {
            val o = arr.optJSONObject(k) ?: continue
            if (o.optString("id") == id && o.optString("patient") == Rules.PLACEHOLDER) {
                idx = k
                label = Notif.fmt(o.optLong("start"))
            }
        }
        if (!ok || idx < 0) {
            Notif.lastMsg = "Đã quá hạn, hủy trong app"
        } else {
            arr.remove(idx)
            if (Store.writeRecords(c, arr.toString())) { Notif.lastMsg = "Đã hoàn tác $label"; SheetSync.enqueue(c) }
            else Notif.lastMsg = "Không hủy được, thử lại trong app"
        }
        Notif.undoId = null
        Notif.undoToken++
    }
}
