package com.example.locktest

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.webkit.JavascriptInterface

/** Cầu nối giữa giao diện web và mã gốc. Chỉ có các hàm cần thiết. */
class Bridge(private val ctx: Context) {

    @JavascriptInterface
    fun startSpeechRecognition() {
        MainActivity.instance?.startNativeSpeech()
    }

    @JavascriptInterface
    fun configureSheetSync(key: String): Boolean = SheetSync.configure(ctx, key.trim())

    @JavascriptInterface
    fun configureSheetUser(id: String, key: String): Boolean = SheetSync.configureUser(ctx, id, key)

    @JavascriptInterface
    fun activateSheetUser(id: String, code: String): Boolean = SheetSync.activate(ctx, id, code)

    @JavascriptInterface
    fun confirmSheetOverwrite(): Boolean = SheetSync.confirmUpload(ctx)

    @JavascriptInterface
    fun adminDeviceV3(target: String, operation: String): Boolean = SheetSync.adminV3(ctx, target, operation)

    @JavascriptInterface
    fun adminDeviceStatusV3(): String = SheetSync.adminStatusV3(ctx)

    @JavascriptInterface
    fun syncSheetNow() { SheetSync.enqueue(ctx) }

    @JavascriptInterface
    fun sheetSyncStatus(): String = SheetSync.status(ctx)

    private val writes = java.util.concurrent.Executors.newSingleThreadExecutor()
    @Volatile private var writeResult = ""
    private val writing = java.util.concurrent.atomic.AtomicBoolean(false)
    @JavascriptInterface
    fun beginRecordsWrite(json: String): Boolean {
        if (!writing.compareAndSet(false, true)) return false
        writeResult = ""
        writes.execute {
            try {
                val ok = Store.writeRecords(ctx, json)
                writeResult = if (ok) "OK" else "ERR:" + org.json.JSONObject(SheetSync.status(ctx)).optString("lastError", "Không lưu được")
                if (ok) Notif.refresh(ctx)
            } catch (e: Exception) { writeResult = "ERR:" + (e.message ?: "Không lưu được") }
            finally { writing.set(false) }
        }
        return true
    }
    @JavascriptInterface
    fun recordsWriteResult(): String = if (writing.get()) "" else writeResult

    @JavascriptInterface
    fun getItem(k: String): String? = Store.get(ctx, k)

    @JavascriptInterface
    fun setItem(k: String, v: String): Boolean {
        val ok = if (k == Store.KEY) Store.writeRecords(ctx, v) else Store.set(ctx, k, v)
        if (ok && (k == Store.KEY || k == Store.SK)) Notif.refresh(ctx)
        
        return ok
    }

    @JavascriptInterface
    fun conflictId(start: String, end: String, visitId: String, ignoreId: String, kind: String): String {
        return try {
            Rules.conflict(Rules.load(ctx), start.toLong(), end.toLong(), visitId, ignoreId, kind, Rules.gapMs(ctx))?.id ?: ""
        } catch (e: Exception) {
            ""
        }
    }

    @JavascriptInterface
    fun earliest(ref: String, dur: String, visitId: String, ignoreId: String, kind: String, align: String): String {
        return try {
            Rules.earliest(
                Rules.load(ctx), ref.toLong(), dur.toLong(), visitId, ignoreId, kind,
                Rules.gapMs(ctx), align.toLong()
            ).toString()
        } catch (e: Exception) {
            "ERR:" + (e.message ?: "Lỗi")
        }
    }

    /** Trả về mảng JSON các mốc (ms), hoặc chuỗi bắt đầu bằng ERR: */
    @JavascriptInterface
    fun quickSlots(ref: String, dur: String, count: String, useNow: String): String {
        return try {
            val list = Rules.quickSlots(ctx, ref.toLong(), dur.toLong(), count.toInt(), useNow == "1")
            list.joinToString(prefix = "[", postfix = "]", separator = ",")
        } catch (e: Exception) {
            "ERR:" + (e.message ?: "Lỗi")
        }
    }

    @JavascriptInterface
    fun clsClashes(begin: String, end: String, tech: String, ignoreId: String): String {
        return try {
            Rules.clsClashes(ctx, begin.toLong(), end.toLong(), tech, ignoreId).toString()
        } catch (e: Exception) {
            "[]"
        }
    }

    @JavascriptInterface
    fun saveFile(name: String, content: String, mime: String): String {
        if (Build.VERSION.SDK_INT < 29) return "ERR:Cần Android 10 trở lên"
        return try {
            val v = ContentValues()
            v.put(MediaStore.Downloads.DISPLAY_NAME, name)
            v.put(MediaStore.Downloads.MIME_TYPE, mime.substringBefore(';'))
            v.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
            val uri = ctx.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v)
                ?: return "ERR:Không tạo được tệp"
            ctx.contentResolver.openOutputStream(uri)?.use { it.write(content.toByteArray(Charsets.UTF_8)) }
            "OK:$name"
        } catch (e: Exception) {
            "ERR:" + (e.message ?: "Lỗi")
        }
    }
}
