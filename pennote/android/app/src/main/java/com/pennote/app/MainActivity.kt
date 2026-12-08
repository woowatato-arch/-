package com.pennote.app

import android.Manifest
import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.webkit.JavascriptInterface
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import java.io.File
import org.json.JSONObject
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import android.content.Intent
import androidx.core.content.FileProvider
import androidx.lifecycle.lifecycleScope
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.PermissionController
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.BasalMetabolicRateRecord
import androidx.health.connect.client.records.BodyFatRecord
import androidx.health.connect.client.records.BodyWaterMassRecord
import androidx.health.connect.client.records.HeightRecord
import androidx.health.connect.client.records.LeanBodyMassRecord
import androidx.health.connect.client.records.Record
import androidx.health.connect.client.records.WeightRecord
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.korean.KoreanTextRecognizerOptions
import kotlinx.coroutines.launch
import org.json.JSONArray
import java.time.Duration
import java.time.Instant
import kotlin.reflect.KClass

class MainActivity : ComponentActivity() {
    private lateinit var web: WebView
    private var fileCallback: ValueCallback<Array<Uri>>? = null

    private val pickFile = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        fileCallback?.onReceiveValue(if (uri != null) arrayOf(uri) else null)
        fileCallback = null
    }
    private val askNotify = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    /* ---- 인바디: 결과지 사진 인식 / 헬스 커넥트 ---- */
    private var camUri: Uri? = null
    private val takePic = registerForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val u = camUri
        if (ok && u != null) runOcr(u) else sendJs("onInbodyOCR", null, "cancel")
    }
    private val pickImg = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) runOcr(uri) else sendJs("onInbodyOCR", null, "cancel")
    }
    private val hcPerms = setOf(
        HealthPermission.getReadPermission(WeightRecord::class),
        HealthPermission.getReadPermission(BodyFatRecord::class),
        HealthPermission.getReadPermission(LeanBodyMassRecord::class),
        HealthPermission.getReadPermission(BasalMetabolicRateRecord::class),
        HealthPermission.getReadPermission(BodyWaterMassRecord::class),
        HealthPermission.getReadPermission(HeightRecord::class)
    )
    private var hcDays = 400
    private val hcPermLauncher = registerForActivityResult(PermissionController.createRequestPermissionResultContract()) { granted ->
        if (granted.contains(HealthPermission.getReadPermission(WeightRecord::class))) readHealth()
        else sendJs("onHealthData", null, "denied")
    }

    private fun sendJs(fn: String, payload: String?, err: String?) {
        val a = if (payload == null) "null" else JSONObject.quote(payload)
        val b = if (err == null) "null" else JSONObject.quote(err)
        runOnUiThread { web.evaluateJavascript("window.$fn && window.$fn($a,$b)", null) }
    }

    private fun startOcr(mode: String) {
        try {
            if (mode == "gallery") { pickImg.launch("image/*"); return }
            val dir = File(cacheDir, "cam").apply { mkdirs() }
            val f = File(dir, "inbody_${System.currentTimeMillis()}.jpg")
            val u = FileProvider.getUriForFile(this, "$packageName.fileprovider", f)
            camUri = u
            takePic.launch(u)
        } catch (e: Exception) { sendJs("onInbodyOCR", null, "fail") }
    }

    private fun runOcr(uri: Uri) {
        runOnUiThread { Toast.makeText(this, "결과지를 읽는 중…", Toast.LENGTH_SHORT).show() }
        try {
            val img = InputImage.fromFilePath(this, uri)
            TextRecognition.getClient(KoreanTextRecognizerOptions.Builder().build()).process(img)
                .addOnSuccessListener { t ->
                    val arr = JSONArray()
                    for (b in t.textBlocks) for (l in b.lines) for (e in l.elements) {
                        val r = e.boundingBox ?: continue
                        arr.put(JSONObject().put("t", e.text).put("x", r.left).put("y", r.top).put("w", r.width()).put("h", r.height()))
                    }
                    sendJs("onInbodyOCR", arr.toString(), null)
                }
                .addOnFailureListener { sendJs("onInbodyOCR", null, "fail") }
        } catch (e: Exception) { sendJs("onInbodyOCR", null, "fail") }
    }

    private fun startHealth(days: Int) {
        hcDays = days
        when (HealthConnectClient.getSdkStatus(this)) {
            HealthConnectClient.SDK_UNAVAILABLE -> sendJs("onHealthData", null, "unavailable")
            HealthConnectClient.SDK_UNAVAILABLE_PROVIDER_UPDATE_REQUIRED -> {
                try {
                    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=com.google.android.apps.healthdata&url=healthconnect%3A%2F%2Fonboarding")).setPackage("com.android.vending"))
                } catch (e: Exception) { }
                sendJs("onHealthData", null, "update")
            }
            else -> lifecycleScope.launch {
                try {
                    val c = HealthConnectClient.getOrCreate(this@MainActivity)
                    val g = c.permissionController.getGrantedPermissions()
                    if (g.contains(HealthPermission.getReadPermission(WeightRecord::class))) readHealth() else hcPermLauncher.launch(hcPerms)
                } catch (e: Exception) { sendJs("onHealthData", null, "fail") }
            }
        }
    }

    private fun readHealth() {
        lifecycleScope.launch {
            try {
                val c = HealthConnectClient.getOrCreate(this@MainActivity)
                val granted = c.permissionController.getGrantedPermissions()
                val since = Instant.now().minus(Duration.ofDays(hcDays.toLong()))
                val arr = JSONArray()
                suspend fun <T : Record> rd(k: KClass<T>, type: String, f: (T) -> Pair<Instant, Double>) {
                    if (!granted.contains(HealthPermission.getReadPermission(k))) return
                    var tok: String? = null
                    do {
                        val r = c.readRecords(ReadRecordsRequest(recordType = k, timeRangeFilter = TimeRangeFilter.after(since), pageToken = tok))
                        for (x in r.records) {
                            val (t, v) = f(x)
                            arr.put(JSONObject().put("type", type).put("t", t.toEpochMilli()).put("v", v).put("src", x.metadata.dataOrigin.packageName))
                        }
                        tok = r.pageToken
                    } while (tok != null)
                }
                rd(WeightRecord::class, "weight") { it.time to it.weight.inKilograms }
                rd(BodyFatRecord::class, "bodyfat") { it.time to it.percentage.value }
                rd(LeanBodyMassRecord::class, "lean") { it.time to it.mass.inKilograms }
                rd(BasalMetabolicRateRecord::class, "bmr") { it.time to it.basalMetabolicRate.inKilocaloriesPerDay }
                rd(BodyWaterMassRecord::class, "water") { it.time to it.mass.inKilograms }
                rd(HeightRecord::class, "height") { it.time to it.height.inMeters }
                sendJs("onHealthData", arr.toString(), null)
            } catch (e: Exception) { sendJs("onHealthData", null, "fail") }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        web = WebView(this)
        setContentView(web)
        web.settings.javaScriptEnabled = true
        web.settings.domStorageEnabled = true
        web.settings.allowFileAccess = true
        web.addJavascriptInterface(Bridge(), "PenNoteAndroid")
        web.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val u = request.url
                if (u.scheme == "file") return false
                startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, u))
                return true
            }
        }
        web.webChromeClient = object : WebChromeClient() {
            override fun onShowFileChooser(v: WebView, cb: ValueCallback<Array<Uri>>, p: FileChooserParams): Boolean {
                fileCallback?.onReceiveValue(null)
                fileCallback = cb
                pickFile.launch("*/*")
                return true
            }
        }
        web.loadUrl("file:///android_asset/index.html")

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                web.evaluateJavascript(
                    "(function(){var s=document.getElementById('sheet');if(s&&s.classList.contains('on')){closeSheet();return 1}return 0})()"
                ) { r -> if (r != "1") finish() }
            }
        })

        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) askNotify.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    private fun sendScan(raw: String?, err: String?) {
        val a = if (raw == null) "null" else JSONObject.quote(raw)
        val b = if (err == null) "null" else JSONObject.quote(err)
        web.evaluateJavascript("window.onNativeScan && window.onNativeScan($a,$b)", null)
    }

    private fun scan() {
        try {
            val opts = GmsBarcodeScannerOptions.Builder()
                .setBarcodeFormats(Barcode.FORMAT_DATA_MATRIX, Barcode.FORMAT_QR_CODE, Barcode.FORMAT_EAN_13, Barcode.FORMAT_CODE_128)
                .enableAutoZoom()
                .build()
            GmsBarcodeScanning.getClient(this, opts).startScan()
                .addOnSuccessListener { b -> sendScan(b.rawValue ?: "", null) }
                .addOnCanceledListener { sendScan(null, "cancel") }
                .addOnFailureListener { e -> sendScan(null, e.message ?: "fail") }
        } catch (e: Exception) {
            sendScan(null, e.message ?: "fail")
        }
    }

    inner class Bridge {
        @JavascriptInterface
        fun scanBarcode() { runOnUiThread { scan() } }

        @JavascriptInterface
        fun ocrInbody(mode: String) { runOnUiThread { startOcr(mode) } }

        @JavascriptInterface
        fun readHealth(days: Int) { runOnUiThread { startHealth(days) } }

        @JavascriptInterface
        fun setReminders(json: String) {
            Reminders.save(this@MainActivity, json)
            Reminders.scheduleAll(this@MainActivity)
        }

        @JavascriptInterface
        fun saveFile(name: String, text: String, type: String) {
            try {
                val bytes = text.toByteArray(Charsets.UTF_8)
                if (Build.VERSION.SDK_INT >= 29) {
                    val v = ContentValues().apply {
                        put(MediaStore.Downloads.DISPLAY_NAME, name)
                        put(MediaStore.Downloads.MIME_TYPE, type)
                        put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/PenNote")
                    }
                    val uri = contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v)
                        ?: throw Exception("no uri")
                    contentResolver.openOutputStream(uri)!!.use { it.write(bytes) }
                } else {
                    val dir = File(getExternalFilesDir(null), "PenNote").apply { mkdirs() }
                    File(dir, name).writeBytes(bytes)
                }
                runOnUiThread { Toast.makeText(this@MainActivity, "다운로드/PenNote 폴더에 저장했어요", Toast.LENGTH_LONG).show() }
            } catch (e: Exception) {
                runOnUiThread { Toast.makeText(this@MainActivity, "저장하지 못했어요", Toast.LENGTH_LONG).show() }
            }
        }
    }
}
