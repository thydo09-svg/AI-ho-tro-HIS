package com.example.locktest

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.View
import android.widget.RemoteViews
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

object Notif {
    const val ACTION_SLOT = "com.example.locktest.SLOT"
    const val ACTION_UNDO = "com.example.locktest.UNDO"
    const val CHANNEL = "mtg_slots"
    const val ID = 1
    const val UNDO_MS = 8000L

    @Volatile var undoId: String? = null
    @Volatile var undoStart: Long = 0L
    @Volatile var undoExpiry: Long = 0L
    @Volatile var undoToken: Int = 0
    @Volatile var lastTap: Long = 0L
    @Volatile var lastMsg: String = "Chạm một giờ để giữ chỗ"

    private val hm = DateTimeFormatter.ofPattern("HH:mm").withZone(ZoneId.of("Asia/Ho_Chi_Minh"))
    fun fmt(ms: Long): String = hm.format(Instant.ofEpochMilli(ms))

    fun undoActive(): Boolean = undoId != null && SystemClock.elapsedRealtime() <= undoExpiry

    fun ensureChannel(c: Context) {
        val ch = NotificationChannel(CHANNEL, "Giữ chỗ khám", NotificationManager.IMPORTANCE_DEFAULT)
        ch.lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        ch.setSound(null, null)
        ch.enableVibration(false)
        c.getSystemService(NotificationManager::class.java).createNotificationChannel(ch)
    }

    private fun flags() = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

    private fun slotIntent(c: Context, start: Long, code: Int): PendingIntent {
        val i = Intent(c, SlotReceiver::class.java).setAction(ACTION_SLOT).putExtra("start", start)
        return PendingIntent.getBroadcast(c, code, i, flags())
    }

    private fun undoIntent(c: Context, id: String): PendingIntent {
        val i = Intent(c, SlotReceiver::class.java).setAction(ACTION_UNDO).putExtra("id", id)
        return PendingIntent.getBroadcast(c, 10, i, flags())
    }

    private fun openIntent(c: Context, procedure: Boolean): PendingIntent {
        val i = Intent(c, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        if (procedure) i.putExtra("open", "procedure")
        return PendingIntent.getActivity(c, if (procedure) 99 else 98, i, flags())
    }

    private class Btn(val label: String, val bg: Int, val pi: PendingIntent)

    fun build(c: Context): Notification {
        val now = System.currentTimeMillis()
        val recs = Rules.load(c)
        val pending = recs.count { it.patient == Rules.PLACEHOLDER && it.start > now }
        val undo = undoActive()
        val btns = ArrayList<Btn>()
        val uid = undoId
        if (undo && uid != null) {
            btns.add(Btn("↩ Hoàn tác " + fmt(undoStart), R.drawable.btn_undo, undoIntent(c, uid)))
        }
        if (pending >= Rules.MAX_PENDING) {
            if (btns.isEmpty()) {
                btns.add(Btn("Đã đủ 5 chỗ chưa có tên · mở app", R.drawable.btn_undo, openIntent(c, false)))
            }
        } else {
            val slots = try {
                Rules.quickSlots(c, now, Rules.durationMs(c), 3 - btns.size, true)
            } catch (e: Exception) {
                emptyList<Long>()
            }
            slots.forEachIndexed { idx, s ->
                btns.add(Btn(fmt(s), R.drawable.btn_time, slotIntent(c, s, 20 + idx)))
            }
        }

        val ids = intArrayOf(R.id.b0, R.id.b1, R.id.b2)
        val small = RemoteViews(c.packageName, R.layout.notif_small)
        val big = RemoteViews(c.packageName, R.layout.notif_big)
        for (rv in listOf(small, big)) {
            for (idx in 0..2) {
                if (idx < btns.size) {
                    val b = btns[idx]
                    rv.setViewVisibility(ids[idx], View.VISIBLE)
                    rv.setTextViewText(ids[idx], b.label)
                    rv.setInt(ids[idx], "setBackgroundResource", b.bg)
                    rv.setOnClickPendingIntent(ids[idx], b.pi)
                } else {
                    rv.setViewVisibility(ids[idx], View.GONE)
                }
            }
        }
        big.setTextViewText(R.id.status, lastMsg)

        return Notification.Builder(c, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("Giữ chỗ khám")
            .setContentText(lastMsg)
            .setStyle(Notification.DecoratedCustomViewStyle())
            .setCustomContentView(small)
            .setCustomBigContentView(big)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openIntent(c, true))
            .build()
    }

    fun refresh(c: Context) {
        try {
            val app = c.applicationContext
            ensureChannel(app)
            app.getSystemService(NotificationManager::class.java).notify(ID, build(app))
        } catch (e: Exception) {
        }
    }

    fun scheduleUndoExpiry(c: Context, token: Int) {
        val app = c.applicationContext
        Handler(Looper.getMainLooper()).postDelayed({
            if (undoToken == token) {
                undoId = null
                refresh(app)
            }
        }, UNDO_MS + 150L)
    }
}
