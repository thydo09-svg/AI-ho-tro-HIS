package com.example.locktest

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.speech.RecognizerIntent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.webkit.JsPromptResult
import android.webkit.JsResult
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.EditText
import java.io.ByteArrayInputStream

class MainActivity : Activity() {
    companion object {
        @Volatile var instance: MainActivity? = null
        const val HOST = "appassets.androidplatform.net"
        private const val REQ_FILE = 77
        private const val REQ_SPEECH = 78
    }

    private lateinit var web: WebView
    private var fileCb: ValueCallback<Array<Uri>>? = null
    private var pageLoaded = false
    private var pendingOpen = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        web = WebView(this)
        setContentView(web)
        val s = web.settings
        s.javaScriptEnabled = true
        s.domStorageEnabled = false
        s.allowFileAccess = false
        s.allowContentAccess = false
        s.setSupportZoom(false)
        s.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        web.addJavascriptInterface(Bridge(applicationContext), "MTG")

        web.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                return request?.url?.host != HOST
            }

            override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
                val u = request?.url
                if (u != null && u.host == HOST) {
                    val path = u.path ?: "/"
                    val name = if (path == "/" || path == "/index.html") "index.html" else path.trimStart('/')
                    if (name == "index.html" || name == "icon-192.png") {
                        val mime = if (name.endsWith(".png")) "image/png" else "text/html"
                        return WebResourceResponse(mime, "utf-8", assets.open(name))
                    }
                }
                return WebResourceResponse(
                    "text/plain", "utf-8", 404, "Not Found", emptyMap(), ByteArrayInputStream(ByteArray(0))
                )
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                pageLoaded = true
                if (pendingOpen) {
                    pendingOpen = false
                    runJs("window.mtgOpenProcedure&&window.mtgOpenProcedure()")
                }
            }
        }

        web.webChromeClient = object : WebChromeClient() {
            override fun onJsAlert(view: WebView?, url: String?, message: String?, result: JsResult?): Boolean {
                AlertDialog.Builder(this@MainActivity).setMessage(message)
                    .setPositiveButton("OK") { _, _ -> result?.confirm() }
                    .setOnCancelListener { result?.cancel() }.show()
                return true
            }

            override fun onJsConfirm(view: WebView?, url: String?, message: String?, result: JsResult?): Boolean {
                AlertDialog.Builder(this@MainActivity).setMessage(message)
                    .setPositiveButton("OK") { _, _ -> result?.confirm() }
                    .setNegativeButton("Hủy") { _, _ -> result?.cancel() }
                    .setOnCancelListener { result?.cancel() }.show()
                return true
            }

            override fun onJsPrompt(
                view: WebView?, url: String?, message: String?, defaultValue: String?, result: JsPromptResult?
            ): Boolean {
                val input = EditText(this@MainActivity)
                if (message != null && message.contains("PIN")) {
                    input.inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
                }
                input.setText(defaultValue ?: "")
                AlertDialog.Builder(this@MainActivity).setMessage(message).setView(input)
                    .setPositiveButton("OK") { _, _ -> result?.confirm(input.text.toString()) }
                    .setNegativeButton("Hủy") { _, _ -> result?.cancel() }
                    .setOnCancelListener { result?.cancel() }.show()
                return true
            }

            override fun onShowFileChooser(
                webView: WebView?, filePathCallback: ValueCallback<Array<Uri>>?,
                fileChooserParams: FileChooserParams?
            ): Boolean {
                fileCb?.onReceiveValue(null)
                fileCb = filePathCallback
                val i = Intent(Intent.ACTION_GET_CONTENT)
                i.addCategory(Intent.CATEGORY_OPENABLE)
                i.type = "*/*"
                return try {
                    startActivityForResult(i, REQ_FILE)
                    true
                } catch (e: Exception) {
                    fileCb?.onReceiveValue(null)
                    fileCb = null
                    false
                }
            }
        }

        web.loadUrl("https://$HOST/index.html")
        handleIntent(intent)

        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }
        startSlotService()
    }

    /** Launch the Android speech recognizer directly, without using the keyboard microphone. */
    private var scribeSpeech = false
    fun startNativeSpeech(scribe: Boolean = false) {
        runOnUiThread {
            scribeSpeech = scribe
            val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "vi-VN")
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "vi-VN")
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                putExtra(RecognizerIntent.EXTRA_PROMPT, if (scribe) "Đọc ca giả lập SOAP" else "Đọc tên hoặc mã bệnh nhân")
            }
            try {
                startActivityForResult(i, REQ_SPEECH)
            } catch (e: android.content.ActivityNotFoundException) {
                runJs("window.mtgVoiceError&&window.mtgVoiceError('Thiết bị chưa có dịch vụ nhận diện giọng nói. Hãy cài hoặc bật dịch vụ nhận diện giọng nói tiếng Việt.')")
            } catch (e: Exception) {
                runJs("window.mtgVoiceError&&window.mtgVoiceError('Không thể mở nhận diện giọng nói.')")
            }
        }
    }

    private fun startSlotService() {
        try {
            startForegroundService(Intent(this, SlotService::class.java))
        } catch (e: Exception) {
        }
    }

    private fun runJs(js: String) {
        web.post { web.evaluateJavascript(js, null) }
    }

    fun reloadWeb() {
        if (pageLoaded) runJs("window.mtgReload&&window.mtgReload()")
    }

    private fun handleIntent(i: Intent?) {
        if (i?.getStringExtra("open") == "procedure") {
            if (pageLoaded) runJs("window.mtgOpenProcedure&&window.mtgOpenProcedure()") else pendingOpen = true
        }
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        instance = this
        web.onResume()
        Notif.refresh(this)
        SheetSync.enqueue(this)
        reloadWeb()
    }

    override fun onPause() {
        web.onPause()
        if (instance === this) instance = null
        super.onPause()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        Notif.refresh(this)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (requestCode == REQ_SPEECH) {
            if (resultCode == RESULT_OK) {
                val recognized = data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                    ?.firstOrNull()?.trim()?.take(if (scribeSpeech) 8000 else 100)
                if (!recognized.isNullOrBlank()) {
                    val quoted = org.json.JSONObject.quote(recognized)
                    if (scribeSpeech) runJs("window.mtgScribeVoice&&window.mtgScribeVoice($quoted)")
                    else runJs("window.mtgVoiceResult&&window.mtgVoiceResult($quoted)")
                } else {
                    runJs("window.mtgVoiceError&&window.mtgVoiceError('Không nhận được nội dung.')")
                }
            } else {
                runJs("window.mtgVoiceError&&window.mtgVoiceError('Đã hủy hoặc không nhận diện được giọng nói.')")
            }
            return
        }
        if (requestCode == REQ_FILE) {
            val res = WebChromeClient.FileChooserParams.parseResult(resultCode, data)
            fileCb?.onReceiveValue(res)
            fileCb = null
            return
        }
        super.onActivityResult(requestCode, resultCode, data)
    }
}
