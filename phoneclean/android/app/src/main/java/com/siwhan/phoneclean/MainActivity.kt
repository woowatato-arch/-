package com.siwhan.phoneclean

import android.Manifest
import android.app.Activity
import android.app.ActivityManager
import android.app.AppOpsManager
import android.app.KeyguardManager
import android.app.admin.DevicePolicyManager
import android.app.usage.StorageStatsManager
import android.app.usage.UsageStatsManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.media.ThumbnailUtils
import android.util.Size
import android.webkit.MimeTypeMap
import android.webkit.WebResourceResponse
import java.io.ByteArrayInputStream
import java.io.FileInputStream
import android.media.MediaScannerConnection
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.net.wifi.WifiInfo
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Process
import android.os.StatFs
import android.os.storage.StorageManager
import android.provider.MediaStore
import android.provider.Settings
import android.util.Base64
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.webkit.WebViewAssetLoader
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.RandomAccessFile
import java.security.MessageDigest
import kotlin.concurrent.thread

/**
 * 웹앱(window.Clean)에 폰 점검·정리 기능을 넘긴다.
 * 원칙: 보안 설정은 직접 바꾸지 않고 설정 화면만 연다. 삭제는 웹앱에서 확인받은 항목만,
 * 사진·동영상은 시스템 휴지통 확인창(createTrashRequest)을 거친다.
 */
class CleanBridge(private val act: MainActivity) {
    private val ctx: Context = act.applicationContext
    private val pm: PackageManager = ctx.packageManager
    private val root: File = Environment.getExternalStorageDirectory()
    private val DAY = 86_400_000L

    private fun bg(kind: String, work: () -> JSONObject) = thread {
        val out = try { work() } catch (e: Throwable) { JSONObject().put("error", e.toString()) }
        act.emit(kind, out.toString())
    }

    @Volatile private var lastProg = 0L
    private fun progress(stage: String, n: Int, total: Int = 0) {
        val t = System.currentTimeMillis()
        if (t - lastProg < 400) return
        lastProg = t
        act.emit("progress", JSONObject().put("stage", stage).put("n", n).put("total", total).toString())
    }

    /** 큰 목록은 용량 큰 순으로 잘라서 보낸다 (화면·전송이 멈추지 않게) */
    private fun top(a: JSONArray, max: Int): JSONArray {
        if (a.length() <= max) return a
        val l = (0 until a.length()).map { a.getJSONObject(it) }.sortedByDescending { it.optLong("size") }
        return JSONArray().apply { l.take(max).forEach { put(it) } }
    }

    // ---------- 권한 상태 ----------
    private fun hasUsage(): Boolean = try {
        val ops = ctx.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        val mode = if (Build.VERSION.SDK_INT >= 29)
            ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), ctx.packageName)
        else @Suppress("DEPRECATION") ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), ctx.packageName)
        mode == AppOpsManager.MODE_ALLOWED
    } catch (e: Throwable) { false }

    private fun hasAllFiles(): Boolean =
        if (Build.VERSION.SDK_INT >= 30) Environment.isExternalStorageManager()
        else ctx.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED

    // ---------- 기본 정보 ----------
    @JavascriptInterface
    fun info() { bg("info") {
        val o = JSONObject()
        var total = 0L; var free = 0L
        try {
            val ssm = ctx.getSystemService(Context.STORAGE_STATS_SERVICE) as StorageStatsManager
            total = ssm.getTotalBytes(StorageManager.UUID_DEFAULT); free = ssm.getFreeBytes(StorageManager.UUID_DEFAULT)
        } catch (e: Throwable) {
            val st = StatFs(Environment.getDataDirectory().path); total = st.totalBytes; free = st.availableBytes
        }
        o.put("total", total).put("free", free)
        o.put("model", (if (Build.MANUFACTURER.equals("samsung", true)) "Galaxy " else Build.MANUFACTURER + " ") + Build.MODEL)
        o.put("release", Build.VERSION.RELEASE).put("sdk", Build.VERSION.SDK_INT)
        val usage = hasUsage()
        o.put("perms", JSONObject().put("usage", usage).put("allFiles", hasAllFiles()))
        val cats = JSONObject()
        if (usage) try {
            val ssm = ctx.getSystemService(Context.STORAGE_STATS_SERVICE) as StorageStatsManager
            val ext = ssm.queryExternalStatsForUser(StorageManager.UUID_DEFAULT, Process.myUserHandle())
            val us = ssm.queryStatsForUser(StorageManager.UUID_DEFAULT, Process.myUserHandle())
            // 사용자 dataBytes 에는 공용 저장소(사진·동영상 등)가 이미 들어 있어서 앱 몫만 남긴다
            val sharedMedia = (ext.totalBytes - ext.appBytes).coerceAtLeast(0)
            val docs = (ext.totalBytes - ext.appBytes - ext.imageBytes - ext.videoBytes - ext.audioBytes).coerceAtLeast(0)
            cats.put("images", ext.imageBytes).put("videos", ext.videoBytes).put("audio", ext.audioBytes + docs)
                .put("apps", (us.appBytes + us.dataBytes - sharedMedia).coerceAtLeast(0))
        } catch (e: Throwable) { }
        o.put("cats", cats)
        val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val mi = ActivityManager.MemoryInfo(); am.getMemoryInfo(mi)
        o.put("ramTotal", mi.totalMem).put("ramAvail", mi.availMem)
        o
    } }

    // ---------- 파일 점검 ----------
    private val standardTop = setOf("android", "dcim", "download", "pictures", "movies", "music", "documents",
        "alarms", "notifications", "ringtones", "podcasts", "audiobooks", "recordings")
    private val mediaExt = Regex("\\.(jpe?g|png|heic|heif|webp|gif|bmp|dng|mp4|mov|3gp|mkv|avi|webm|mp3|m4a|wav|ogg|flac|aac)$", RegexOption.IGNORE_CASE)

    private fun item(f: File, size: Long = f.length()) =
        JSONObject().put("path", f.absolutePath).put("size", size).put("mod", f.lastModified())

    private fun dirSize(d: File): Long = d.walkTopDown().filter { it.isFile }.sumOf { it.length() }

    @JavascriptInterface
    fun scanFiles() { bg("files") {
        if (!hasAllFiles()) return@bg JSONObject().put("error", "파일 접근 권한이 없어요")
        val apks = JSONArray(); val thumbs = JSONArray(); val temp = JSONArray(); val empty = JSONArray()
        val large = JSONArray(); val oldDl = JSONArray(); val shots = JSONArray()
        val bySize = HashMap<Long, MutableList<File>>()
        val now = System.currentTimeMillis()
        val dl = File(root, Environment.DIRECTORY_DOWNLOADS).absolutePath
        var count = 0
        val start = System.currentTimeMillis()
        val limitMs = 60_000L          // 파일 찾기는 최대 60초
        var partial = false

        fun walk(dir: File, depth: Int) {
            if (depth > 14 || count > 300_000 || partial) return
            if (System.currentTimeMillis() - start > limitMs) { partial = true; return }
            progress("files", count)
            val kids = dir.listFiles() ?: return
            if (kids.isEmpty()) {
                val top = depth == 1 && dir.name.lowercase() in standardTop
                if (depth >= 1 && !top) empty.put(item(dir, 0))
                return
            }
            for (f in kids) {
                count++
                val name = f.name
                if (f.isDirectory) {
                    val ln = name.lowercase()
                    if (depth == 1 && ln == "android") { // Android/media 안의 임시 파일만 본다
                        File(f, "media").takeIf { it.isDirectory }?.walkTopDown()?.maxDepth(6)?.filter { it.isFile }?.forEach {
                            count++
                            val n2 = it.name.lowercase()
                            if ((n2.endsWith(".tmp") || n2.endsWith(".temp") || n2.endsWith(".log")) && it.length() > 0) temp.put(item(it))
                        }
                        continue
                    }
                    if (ln == ".thumbnails") { val s = dirSize(f); if (s > 0) thumbs.put(item(f, s)); continue }
                    if (name.startsWith(".")) continue     // 숨김·휴지통 폴더는 건드리지 않음
                    walk(f, depth + 1); continue
                }
                val len = f.length(); val ln = name.lowercase()
                when {
                    ln.endsWith(".apk") -> {
                        val o = item(f, len); o.put("installed", apkInstalled(f)); apks.put(o); continue
                    }
                    ln.endsWith(".tmp") || ln.endsWith(".temp") || ln.endsWith(".log") -> { if (len > 0) temp.put(item(f, len)); continue }
                }
                if (len >= 100L * 1024 * 1024) large.put(item(f, len))
                if (f.absolutePath.startsWith(dl) && now - f.lastModified() > 90 * DAY) oldDl.put(item(f, len))
                val p = f.absolutePath.lowercase()
                if (p.contains("/screenshots/") && now - f.lastModified() > 60 * DAY) shots.put(item(f, len))
                if (len >= 100 * 1024) bySize.getOrPut(len) { mutableListOf() }.add(f)
            }
        }
        walk(root, 1)

        // 중복: 크기 같음 → 앞·중간·뒤 64KB 해시 → (64MB 이하만) 전체 해시. 최대 40초.
        val dups = JSONArray()
        val groups = bySize.values.filter { it.size in 2..50 }.sortedByDescending { it[0].length() }
        val dupStart = System.currentTimeMillis()
        for ((gi, list) in groups.withIndex()) {
            if (System.currentTimeMillis() - dupStart > 40_000L || dups.length() >= 300) { partial = true; break }
            progress("dups", gi, groups.size)
            val quick = list.groupBy { partialHash(it) }
            for ((qh, l2) in quick) {
                if (qh.isEmpty() || l2.size < 2) continue
                val same = if (l2[0].length() <= 64L * 1024 * 1024) l2.groupBy { fullHash(it) }.filterKeys { it.isNotEmpty() }.values
                           else listOf(l2)   // 아주 큰 파일은 세 군데 표본 해시로 판정
                for (g in same) if (g.size > 1) {
                    val arr = JSONArray(); g.forEach { arr.put(item(it)) }; dups.put(arr)
                }
            }
        }
        JSONObject().put("apks", top(apks, 300)).put("thumbs", thumbs).put("temp", top(temp, 500)).put("empty", top(empty, 500))
            .put("large", top(large, 300)).put("dups", dups).put("oldDl", top(oldDl, 300)).put("shots", top(shots, 500))
            .put("partial", partial).put("scanned", count).put("secs", (System.currentTimeMillis() - start) / 1000)
    } }

    private fun apkInstalled(f: File): Boolean {
        return try {
            val a = pm.getPackageArchiveInfo(f.absolutePath, 0) ?: return false
            val i = pm.getPackageInfo(a.packageName, 0)
            vc(i) >= vc(a)
        } catch (e: Throwable) { false }
    }

    @Suppress("DEPRECATION")
    private fun vc(p: PackageInfo): Long = if (Build.VERSION.SDK_INT >= 28) p.longVersionCode else p.versionCode.toLong()

    private fun partialHash(f: File): String = try {
        val md = MessageDigest.getInstance("MD5"); val buf = ByteArray(65536)
        RandomAccessFile(f, "r").use { r ->
            var n = r.read(buf); if (n > 0) md.update(buf, 0, n)
            val len = r.length()
            if (len > 196608) { r.seek(len / 2); n = r.read(buf); if (n > 0) md.update(buf, 0, n) }
            if (len > 131072) { r.seek(len - 65536); n = r.read(buf); if (n > 0) md.update(buf, 0, n) }
        }
        md.digest().joinToString("") { "%02x".format(it) }
    } catch (e: Throwable) { "" }

    private fun fullHash(f: File): String = try {
        val md = MessageDigest.getInstance("MD5"); val buf = ByteArray(262144)
        f.inputStream().use { s -> while (true) { val n = s.read(buf); if (n <= 0) break; md.update(buf, 0, n) } }
        md.digest().joinToString("") { "%02x".format(it) }
    } catch (e: Throwable) { "" }

    // ---------- 삭제 ----------
    @JavascriptInterface
    fun deleteFiles(json: String) { thread {
        try {
            val arr = JSONArray(json)
            val rootPath = root.absolutePath
            var freed = 0L; var count = 0; var failed = 0
            val media = mutableListOf<Uri>(); var mediaBytes = 0L
            val scanned = mutableListOf<String>()
            for (k in 0 until arr.length()) {
                val f = File(arr.getString(k))
                // 안전장치: 공용 저장소 안, Android/data·obb 밖만
                val p = f.absolutePath
                if (p.contains("/../") || !p.startsWith(rootPath + "/") || p.startsWith("$rootPath/Android/data") || p.startsWith("$rootPath/Android/obb") || !f.exists()) { failed++; continue }
                if (Build.VERSION.SDK_INT >= 30 && f.isFile && mediaExt.containsMatchIn(f.name)) {
                    val u = mediaUri(f.absolutePath)
                    if (u != null) { media.add(u); mediaBytes += f.length(); continue }
                }
                val size = if (f.isDirectory) dirSize(f) else f.length()
                val ok = if (f.isDirectory) f.deleteRecursively() else f.delete()
                if (ok) { freed += size; count++; scanned.add(f.absolutePath) } else failed++
            }
            if (scanned.isNotEmpty()) MediaScannerConnection.scanFile(ctx, scanned.toTypedArray(), null, null)
            val res = JSONObject().put("freed", freed).put("count", count).put("failed", failed).put("trashed", 0)
            if (media.isEmpty() || Build.VERSION.SDK_INT < 30) act.emit("deleted", res.toString())
            else act.requestTrash(media, mediaBytes, res)
        } catch (e: Throwable) {
            act.emit("deleted", JSONObject().put("error", e.toString()).toString())
        }
    } }

    private fun mediaUri(path: String): Uri? {
        val base = MediaStore.Files.getContentUri("external")
        ctx.contentResolver.query(base, arrayOf(MediaStore.MediaColumns._ID), "${MediaStore.MediaColumns.DATA}=?", arrayOf(path), null)?.use {
            if (it.moveToFirst()) return Uri.withAppendedPath(base, it.getLong(0).toString())
        }
        return null
    }

    // ---------- 앱 ----------
    private fun isUserApp(ai: ApplicationInfo) =
        (ai.flags and ApplicationInfo.FLAG_SYSTEM) == 0 || (ai.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0

    @Suppress("DEPRECATION")
    private fun installer(pkg: String): String? = try {
        if (Build.VERSION.SDK_INT >= 30) pm.getInstallSourceInfo(pkg).installingPackageName else pm.getInstallerPackageName(pkg)
    } catch (e: Throwable) { null }

    fun sourceOf(ai: ApplicationInfo) = source(ai)
    private val mal by lazy { Malware(ctx, this) }

    // ---------- 악성앱 검사 ----------
    /** 사용자가 정한 '내가 만든 앱' 목록 저장 ({"add":[...],"remove":[...]}) */
    @JavascriptInterface
    fun setMine(json: String) {
        try { JSONObject(json); ctx.getSharedPreferences("sig", 0).edit().putString("myApps", json).apply() } catch (e: Throwable) { }
    }

    @JavascriptInterface
    fun sigInfo() { bg("siginfo") { mal.info() } }

    @JavascriptInterface
    fun sigUpdate(force: Boolean) { bg("sigupdate") { mal.update(force) } }

    @JavascriptInterface
    fun malwareScan() { bg("malware") {
        mal.update(false)   // 하루 넘었으면 먼저 새 데이터 받기
        mal.scan { stage, n, t -> progress(stage, n, t) }
    } }

    private fun source(ai: ApplicationInfo): String {
        if ((ai.flags and ApplicationInfo.FLAG_SYSTEM) != 0) return "system"
        return when (installer(ai.packageName)) {
            "com.android.vending" -> "play"
            "com.sec.android.app.samsungapps" -> "galaxy"
            null, "com.android.packageinstaller", "com.google.android.packageinstaller", "com.samsung.android.packageinstaller" -> "unknown"
            else -> "other"
        }
    }

    private fun iconB64(ai: ApplicationInfo): String = try {
        val d = pm.getApplicationIcon(ai)
        val b = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888)
        d.setBounds(0, 0, 96, 96); d.draw(Canvas(b))
        val o = ByteArrayOutputStream(); b.compress(Bitmap.CompressFormat.PNG, 100, o)
        Base64.encodeToString(o.toByteArray(), Base64.NO_WRAP)
    } catch (e: Throwable) { "" }

    private fun userApps(): List<ApplicationInfo> =
        pm.getInstalledApplications(0).filter { isUserApp(it) && it.packageName != ctx.packageName }

    @JavascriptInterface
    fun scanApps() { bg("apps") {
        val arr = JSONArray()
        val ssm = ctx.getSystemService(Context.STORAGE_STATS_SERVICE) as StorageStatsManager
        val usm = ctx.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager
        val now = System.currentTimeMillis()
        val usage = try { usm.queryAndAggregateUsageStats(now - 365 * DAY, now) } catch (e: Throwable) { emptyMap() }
        for (ai in userApps()) {
            val o = JSONObject().put("pkg", ai.packageName).put("label", pm.getApplicationLabel(ai).toString())
            try {
                val st = ssm.queryStatsForPackage(ai.storageUuid, ai.packageName, Process.myUserHandle())
                o.put("appB", st.appBytes).put("dataB", st.dataBytes - st.cacheBytes).put("cacheB", st.cacheBytes)
            } catch (e: Throwable) { o.put("appB", 0).put("dataB", 0).put("cacheB", 0) }
            val u = usage[ai.packageName]
            var last = u?.lastTimeUsed ?: 0L
            if (Build.VERSION.SDK_INT >= 29 && u != null) last = maxOf(last, u.lastTimeVisible)
            o.put("lastUsed", if (last > 946684800000L) last else 0)
            try { o.put("installed", pm.getPackageInfo(ai.packageName, 0).firstInstallTime) } catch (e: Throwable) { }
            o.put("source", source(ai)).put("icon", iconB64(ai))
            arr.put(o)
        }
        JSONObject().put("apps", arr)
    } }

    // ---------- 보안 점검 (읽기만 함) ----------
    @JavascriptInterface
    fun security() { bg("security") {
        val cr = ctx.contentResolver
        val o = JSONObject()
        val km = ctx.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
        o.put("secure", km.isDeviceSecure)
        o.put("patch", Build.VERSION.SECURITY_PATCH).put("release", Build.VERSION.RELEASE).put("sdk", Build.VERSION.SDK_INT)
        o.put("dev", Settings.Global.getInt(cr, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0) == 1)
        o.put("adb", Settings.Global.getInt(cr, Settings.Global.ADB_ENABLED, 0) == 1)
        o.put("wifi", wifi())
        val apps = userApps()
        fun lab(pkg: String) = try { pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString() } catch (e: Throwable) { pkg }
        val unknown = JSONArray()
        apps.filter { source(it) == "unknown" }.forEach { unknown.put(JSONObject().put("pkg", it.packageName).put("label", pm.getApplicationLabel(it).toString())) }
        o.put("unknownApps", unknown)
        val access = JSONArray()
        (Settings.Secure.getString(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: "").split(':')
            .mapNotNull { ComponentName.unflattenFromString(it)?.packageName }.distinct()
            .forEach { access.put(JSONObject().put("pkg", it).put("label", lab(it))) }
        o.put("access", access)
        val dpm = ctx.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
        val admins = JSONArray()
        (dpm.activeAdmins ?: emptyList()).map { it.packageName }.distinct().filter { p ->
            try { isUserApp(pm.getApplicationInfo(p, 0)) && (pm.getApplicationInfo(p, 0).flags and ApplicationInfo.FLAG_SYSTEM) == 0 } catch (e: Throwable) { false }
        }.forEach { admins.put(JSONObject().put("pkg", it).put("label", lab(it))) }
        o.put("admins", admins)
        val risky = JSONArray()
        val watch = mapOf(Manifest.permission.READ_SMS to "SMS", Manifest.permission.RECEIVE_SMS to "SMS",
            Manifest.permission.READ_CALL_LOG to "CALL_LOG")
        for (ai in apps) try {
            if ((ai.flags and ApplicationInfo.FLAG_SYSTEM) != 0) continue
            val pi = pm.getPackageInfo(ai.packageName, PackageManager.GET_PERMISSIONS)
            val req = pi.requestedPermissions ?: continue; val fl = pi.requestedPermissionsFlags ?: continue
            val got = mutableSetOf<String>()
            for (i in req.indices) if ((fl[i] and PackageInfo.REQUESTED_PERMISSION_GRANTED) != 0) watch[req[i]]?.let { got.add(it) }
            if (got.isNotEmpty()) risky.put(JSONObject().put("pkg", ai.packageName).put("label", pm.getApplicationLabel(ai).toString()).put("perms", JSONArray(got.toList())))
        } catch (e: Throwable) { }
        o.put("risky", risky)
        val su = listOf("/system/bin/su", "/system/xbin/su", "/sbin/su", "/su/bin/su", "/data/local/xbin/su", "/system/sd/xbin/su")
        o.put("rooted", su.any { File(it).exists() } || (Build.TAGS ?: "").contains("test-keys"))
        val enc = dpm.storageEncryptionStatus
        o.put("encrypted", enc == DevicePolicyManager.ENCRYPTION_STATUS_ACTIVE || enc == DevicePolicyManager.ENCRYPTION_STATUS_ACTIVE_PER_USER || enc == DevicePolicyManager.ENCRYPTION_STATUS_ACTIVE_DEFAULT_KEY)
        o
    } }

    private fun wifi(): JSONObject {
        val o = JSONObject().put("connected", false).put("security", "unknown")
        try {
            val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return o
            if (!caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) return o
            o.put("connected", true)
            if (Build.VERSION.SDK_INT >= 31) {
                val wi = caps.transportInfo as? WifiInfo
                val t = wi?.currentSecurityType ?: -1
                o.put("security", when (t) {
                    0 -> "OPEN"; 1 -> "WEP"; 2 -> "WPA2"; 3, 5, 9 -> "WPA-기업용"; 4 -> "WPA3"; 6 -> "OWE"; 7, 8 -> "WAPI"; else -> "unknown"
                })
            }
        } catch (e: Throwable) { }
        return o
    }

    // ---------- 설정 화면 열기 (바꾸지는 않음) ----------
    @JavascriptInterface
    fun open(name: String, pkg: String) { act.runOnUiThread {
        val me = Uri.parse("package:" + ctx.packageName)
        val list: List<Intent> = when (name) {
            "usage" -> listOf(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
            "allfiles" -> if (Build.VERSION.SDK_INT >= 30) listOf(
                Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, me),
                Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)) else {
                act.requestPermissions(arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE), 31); emptyList()
            }
            "app" -> listOf(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg")))
            "storage" -> listOf(Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS))
            "devicecare" -> listOfNotNull(Intent("com.samsung.android.sm.ACTION_DASHBOARD"),
                pm.getLaunchIntentForPackage("com.samsung.android.lool"), Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS))
            "lock", "security" -> listOf(Intent(Settings.ACTION_SECURITY_SETTINGS))
            "update" -> listOf(Intent("android.settings.SYSTEM_UPDATE_SETTINGS"), Intent(Settings.ACTION_DEVICE_INFO_SETTINGS))
            "dev" -> listOf(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS))
            "wifi" -> listOf(Intent(Settings.ACTION_WIFI_SETTINGS))
            "protect" -> listOf(Intent().setComponent(ComponentName("com.google.android.gms", "com.google.android.gms.security.settings.VerifyAppsSettingsActivity")),
                Intent(Settings.ACTION_SECURITY_SETTINGS))
            "unknown" -> listOf(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES))
            "accessibility" -> listOf(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            "admin" -> listOf(Intent().setComponent(ComponentName("com.android.settings", "com.android.settings.Settings\$DeviceAdminSettingsActivity")), Intent(Settings.ACTION_SECURITY_SETTINGS))
            "perms" -> listOf(Intent("android.settings.PRIVACY_SETTINGS"), Intent(Settings.ACTION_SECURITY_SETTINGS))
            else -> emptyList()
        }
        for (i in list + Intent(Settings.ACTION_SETTINGS)) {
            if (list.isEmpty() && name == "allfiles") break
            try { act.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); break } catch (e: Throwable) { }
        }
    } }

    /** 앱 삭제: 휴대폰 시스템의 삭제 확인창을 띄운다. */
    @JavascriptInterface
    @Suppress("DEPRECATION")
    fun uninstall(pkg: String) { act.runOnUiThread {
        try { act.startActivity(Intent(Intent.ACTION_DELETE, Uri.parse("package:$pkg"))) } catch (e: Throwable) { }
    } }
}

/**
 * 웹앱에서 사진·스크린샷을 보여 주기 위한 읽기 전용 통로.
 * /thumb/<경로> → 작은 미리보기(JPEG), /media/<경로> → 원본. 공용 저장소 안의 파일만 열고, 쓰기·삭제는 하지 않는다.
 */
class LocalFileHandler(private val thumb: Boolean) : WebViewAssetLoader.PathHandler {
    private val root = Environment.getExternalStorageDirectory().absolutePath
    private val vid = Regex("\\.(mp4|mov|3gp|mkv|webm)$", RegexOption.IGNORE_CASE)

    override fun handle(path: String): WebResourceResponse? {
        val f = File("/" + path.trimStart('/'))
        val p = f.absolutePath
        if (p.contains("/../") || !p.startsWith("$root/") || !f.isFile) return null
        return try {
            if (!thumb) {
                val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(f.extension.lowercase()) ?: "application/octet-stream"
                WebResourceResponse(mime, null, FileInputStream(f))
            } else {
                val bmp: Bitmap = if (Build.VERSION.SDK_INT >= 29) {
                    if (vid.containsMatchIn(f.name)) ThumbnailUtils.createVideoThumbnail(f, Size(360, 360), null)
                    else ThumbnailUtils.createImageThumbnail(f, Size(360, 360), null)
                } else {
                    val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeFile(p, o)
                    var s = 1; while (o.outWidth / (s * 2) >= 360 && o.outHeight / (s * 2) >= 360) s *= 2
                    BitmapFactory.decodeFile(p, BitmapFactory.Options().apply { inSampleSize = s }) ?: return null
                }
                val out = ByteArrayOutputStream(); bmp.compress(Bitmap.CompressFormat.JPEG, 80, out)
                WebResourceResponse("image/jpeg", null, ByteArrayInputStream(out.toByteArray())).apply {
                    responseHeaders = mapOf("Cache-Control" to "max-age=86400")
                }
            }
        } catch (e: Throwable) { null }
    }
}

class MainActivity : Activity() {
    private lateinit var web: WebView
    private var loaded = false
    private var pendingTrash: Pair<Long, JSONObject>? = null
    private var pendingCount = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = 0xFF14161B.toInt()
        val loader = WebViewAssetLoader.Builder()
            .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(this))
            .addPathHandler("/thumb/", LocalFileHandler(true))
            .addPathHandler("/media/", LocalFileHandler(false))
            .build()
        web = WebView(this)
        web.settings.javaScriptEnabled = true
        web.settings.domStorageEnabled = true   // 정리 기록 저장(localStorage)
        web.addJavascriptInterface(CleanBridge(this), "Clean")
        web.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(v: WebView, r: WebResourceRequest) =
                loader.shouldInterceptRequest(r.url)
            override fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest): Boolean {
                val u = r.url
                if (u.host == "appassets.androidplatform.net") return false
                return try { startActivity(Intent(Intent.ACTION_VIEW, u)); true } catch (e: Exception) { true }
            }
            override fun onPageFinished(view: WebView?, url: String?) { loaded = true }
        }
        setContentView(web)
        if (savedInstanceState != null) web.restoreState(savedInstanceState)
        else web.loadUrl("https://appassets.androidplatform.net/assets/index.html")
    }

    fun emit(kind: String, json: String) = runOnUiThread {
        web.evaluateJavascript("window.onNative&&window.onNative(${JSONObject.quote(kind)},${JSONObject.quote(json)})", null)
    }

    /** 사진·동영상은 시스템 휴지통으로 (갤러리에서 30일 안에 복원 가능) */
    fun requestTrash(uris: List<Uri>, bytes: Long, res: JSONObject) = runOnUiThread {
        try {
            if (Build.VERSION.SDK_INT >= 30) {
                val pi = MediaStore.createTrashRequest(contentResolver, uris, true)
                pendingTrash = bytes to res; pendingCount = uris.size
                startIntentSenderForResult(pi.intentSender, 21, null, 0, 0, 0)
            } else emit("deleted", res.toString())
        } catch (e: Throwable) { emit("deleted", res.put("failed", res.optInt("failed") + uris.size).toString()) }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(req: Int, resCode: Int, data: Intent?) {
        super.onActivityResult(req, resCode, data)
        if (req != 21) return
        val (bytes, res) = pendingTrash ?: return
        pendingTrash = null
        if (resCode == RESULT_OK) {
            res.put("freed", res.optLong("freed") + bytes).put("count", res.optInt("count") + pendingCount).put("trashed", pendingCount)
        } else res.put("failed", res.optInt("failed") + pendingCount)
        emit("deleted", res.toString())
    }

    override fun onResume() {
        super.onResume()
        if (loaded) emit("resume", "{}")   // 설정 화면에서 돌아오면 권한·상태 다시 읽기
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState); web.saveState(outState)
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (web.canGoBack()) web.goBack() else super.onBackPressed()
    }
}
