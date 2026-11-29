package com.example.locktest

import android.content.Context
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import java.util.concurrent.Executors

/** MTG v2: explicit setup; local data remain authoritative. */
object SheetSync {
    // REPLACE AFTER DEPLOYING NEW APPS SCRIPT WEB APP
    private const val ENDPOINT = ""
    private const val PREFS = "mtg_sheet_sync_v2"
    private val executor = Executors.newSingleThreadExecutor()

    fun configure(c: Context, key: String): Boolean {
        val id = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("user_id", "BS001") ?: "BS001"
        return configureUser(c, id, key)
    }

    fun configureUser(c: Context, id: String, key: String): Boolean {
        val user = id.trim().uppercase()
        val secret = key.trim()
        if (!Regex("^BS00[1-6]$").matches(user) || secret.length != 64) return false
        val p = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val oldId = p.getString("user_id", null)
        // This app's Store is NOT account-scoped. Never upload one doctor's records under another account.
        if (oldId != null && oldId != user && hasLocalRecords(c)) return false
        if (oldId == null && user != "BS001" && hasLocalRecords(c)) return false
        return p.edit().putString("user_id", user).putString("key", secret)
            .remove("last_error").commit()
    }

    private fun hasLocalRecords(c: Context): Boolean = try {
        JSONArray(Store.get(c, Store.KEY) ?: "[]").length() > 0
    } catch (_: Exception) { true }

    /** Activation happens on a background worker; never put the six-digit code in preferences. */
    fun activate(c: Context, id: String, code: String): Boolean {
        val user = id.trim().uppercase()
        if (!Regex("^BS00[1-6]$").matches(user) || !Regex("^[0-9]{6}$").matches(code)) return false
        val app = c.applicationContext
        executor.execute {
            val p = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            try {
                if (!ENDPOINT.startsWith("https://script.google.com/macros/s/") || !ENDPOINT.endsWith("/exec"))
                    error("Chưa cấu hình URL Apps Script v2")
                // Prevent silent cross-account upload of Store.KEY.
                val previous = p.getString("user_id", null)
                if (previous != null && previous != user && hasLocalRecords(app))
                    error("Dữ liệu lịch đang thuộc tài khoản khác; sao lưu và tách dữ liệu trước khi chuyển")
                if (previous == null && user != "BS001" && hasLocalRecords(app))
                    error("Có dữ liệu lịch chưa xác định chủ sở hữu; không thể kích hoạt tài khoản khác")
                var device = p.getString("device_id", null)
                if (device == null) {
                    device = UUID.randomUUID().toString()
                    if (!p.edit().putString("device_id", device).commit()) error("Không lưu được deviceId")
                }
                val request = JSONObject().put("action", "activate")
                    .put("userId", user).put("code", code).put("deviceId", device).toString()
                val result = postJson(request)
                if (!result.optBoolean("ok")) error(result.optString("error", "ACTIVATION_FAILED"))
                val newKey = result.getString("key")
                val seq = result.getLong("serverSeq")
                val review = result.optBoolean("requiresReview")
                if (!p.edit().putString("user_id", user).putString("key", newKey)
                        .putLong("seq_$user", seq).putLong("last_server_seq", seq)
                        .putBoolean("review_$user", review).remove("last_error").commit())
                    error("Không lưu được khóa kích hoạt trên điện thoại")
                // No automatic upload: first user reviews existing sheet and local data.
            } catch (ex: Exception) {
                p.edit().putString("last_error", ex.message ?: "Kích hoạt thất bại").commit()
                Log.w("MTG-SheetSync", "Activation failed", ex)
            }
        }
        return true
    }

    /** Explicit confirmation required when the server already has a snapshot. */
    fun confirmUpload(c: Context): Boolean {
        val p = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val id = p.getString("user_id", null) ?: return false
        if (!hasLocalRecords(c)) return false // never replace an existing sheet with empty history
        return p.edit().putBoolean("review_$id", false).commit()
    }

    @Volatile private var verifiedAt = 0L
    private fun verifyTestEndpoint() {
        if (verifiedAt > 0 && android.os.SystemClock.elapsedRealtime()-verifiedAt < 300000L) return
        val conn = URL(ENDPOINT).openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = 15000; conn.readTimeout = 15000
            val result = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
            check(result.optString("service") == "MTG_HYBRID_TEST" && result.optInt("protocol") == 2) { "Chỉ cho phép backend TEST" }
            verifiedAt = android.os.SystemClock.elapsedRealtime()
        } finally { conn.disconnect() }
    }

    private fun postJson(payload: String): JSONObject {
        verifyTestEndpoint()
        val conn = URL(ENDPOINT).openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "POST"
            conn.instanceFollowRedirects = true
            conn.connectTimeout = 15000
            conn.readTimeout = 30000
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "text/plain; charset=utf-8")
            conn.outputStream.use { it.write(JSONObject(payload).put("environment", "MTG_HYBRID_TEST").toString().toByteArray(Charsets.UTF_8)) }
            val http = conn.responseCode
            if (http !in 200..299) error("HTTP $http")
            return JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
        } finally { conn.disconnect() }
    }

    const val MANUAL = "mtg_manual02"
    private fun auth(c: Context, action: String): JSONObject {
        val p = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return JSONObject().put("action", action).put("userId", p.getString("user_id", ""))
            .put("key", p.getString("key", "")).put("deviceId", p.getString("device_id", ""))
    }
    private fun cache(c: Context, result: JSONObject) {
        result.optJSONArray("manual")?.let { Store.set(c, MANUAL, it.toString()) }
    }
    @Synchronized fun pull(c: Context): Boolean {
        val p = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        try {
            val result = postJson(auth(c,"pull02").toString())
            if (!result.optBoolean("ok")) error(result.optString("error"))
            cache(c,result)
            p.edit().putLong("last_success",System.currentTimeMillis()).putLong("last_server_seq",result.optLong("seq")).remove("last_error").commit()
            return true
        } catch(e: Exception) { p.edit().putString("last_error",e.message ?: "Lỗi kết nối").commit(); return false }
    }
    @Synchronized fun commit(c: Context, json: String): Boolean {
        val p = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        try {
            val id = p.getString("user_id", "") ?: ""
            val original = JSONArray(json); val records = JSONArray()
            for(i in 0 until original.length()) {
                val r=original.getJSONObject(i)
                records.put(JSONObject().put("kind",r.getString("kind")).put("start",r.getLong("start")).put("end",r.getLong("end")))
            }
            val seqKey="seq_$id"; val seq=maxOf(p.getLong(seqKey,0),p.getLong("last_server_seq",0))+1
            p.edit().putLong(seqKey,seq).commit()
            val result=postJson(auth(c,"commit02").put("seq",seq).put("records",records).put("gap",Rules.gapMs(c)).toString())
            cache(c,result)
            if(!result.optBoolean("ok")) { if(result.has("serverSeq")) p.edit().putLong("last_server_seq",result.optLong("serverSeq")).commit(); error(result.optString("error")) }
            p.edit().putLong("last_success",System.currentTimeMillis()).putLong("last_server_seq",seq).remove("last_error").commit()
            return true
        } catch(e: Exception) { p.edit().putString("last_error",e.message ?: "Lỗi kết nối").commit(); return false }
    }
    fun enqueue(c: Context) {
        val app=c.applicationContext
        executor.execute { pull(app); Notif.refresh(app); MainActivity.instance?.reloadWeb() }
    }

    /** Admin requests run off the UI thread. Never persist the six-digit code. */
    fun adminV3(c: Context, target: String, operation: String): Boolean {
        if (!Regex("^BS00[1-6]$").matches(target) || operation !in listOf("status", "revoke", "replace", "issue")) return false
        val app = c.applicationContext
        val p = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (p.getString("user_id", "") != "BS001") return false
        // Invalidate old results before sending: never show an earlier activation code as new.
        p.edit().remove("admin_result").remove("admin_error").putBoolean("admin_pending", true).commit()
        executor.execute {
            try {
                val payload = JSONObject().put("action", "adminV3")
                    .put("userId", "BS001").put("target", target)
                    .put("operation", operation).put("confirm", true)
                    .put("key", p.getString("key", ""))
                    .put("deviceId", p.getString("device_id", ""))
                val result = postJson(payload.toString())
                if (!result.optBoolean("ok")) error(result.optString("error", "ADMIN_FAILED"))
                p.edit().putString("admin_result", result.toString()).remove("admin_error")
                    .putBoolean("admin_pending", false).commit()
            } catch (ex: Exception) {
                p.edit().putString("admin_error", ex.message ?: "ADMIN_FAILED")
                    .putBoolean("admin_pending", false).commit()
            }
        }
        return true
    }
    fun adminStatusV3(c: Context): String {
        val p = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val result = p.getString("admin_result", "{}") ?: "{}"
        val error = p.getString("admin_error", "") ?: ""
        val pending = p.getBoolean("admin_pending", false)
        // One-time read: do not retain activation codes in preferences after display.
        if (!pending) p.edit().remove("admin_result").remove("admin_error").commit()
        return JSONObject().put("isAdmin", p.getString("user_id", "") == "BS001")
            .put("pending", pending).put("result", JSONObject(result))
            .put("error", error).toString()
    }

    fun status(c: Context): String {
        val p = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val id = p.getString("user_id", "") ?: ""
        return JSONObject().put("configured", !p.getString("key", null).isNullOrEmpty() && id.isNotEmpty())
            .put("userId", id).put("lastSuccess", p.getLong("last_success", 0L))
            .put("lastError", p.getString("last_error", ""))
            .put("serverSeq", p.getLong("last_server_seq", 0L))
            .put("reviewRequired", p.getBoolean("review_$id", false)).toString()
    }
}
