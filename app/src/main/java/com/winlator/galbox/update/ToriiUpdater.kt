package com.winlator.galbox.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.core.content.FileProvider
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

/**
 * 应用内更新：GitHub Releases → 下载 APK → 交系统安装器覆盖安装。
 *
 * <p>覆盖安装靠的是同一个签名：只要新 APK 用的是同一把密钥，系统就按「升级」处理，
 * 应用数据、容器、导入的游戏全部保留 —— 和手动装一个同签名的 APK 完全一样。
 *
 * <p>国内网络直连 api.github.com 经常不通，所以这里按候选列表逐个试：
 * 直连优先，失败后退到公共 GitHub 反代。命中哪个就把同一个前缀复用到下载上，
 * 免得「查得到版本、下载却连不上」。
 */
object ToriiUpdater {

    private const val REPO = "Anderwer/Torii"
    private const val USER_AGENT = "Torii-Updater"
    private const val MIN_APK_BYTES = 1L * 1024 * 1024

    /** 反代前缀；空串表示直连。ghfast / ghproxy.net 对 api.github.com 一律 403，别再加。 */
    private val MIRRORS = listOf("", "https://gh-proxy.com/")

    private val main = Handler(Looper.getMainLooper())

    data class Release(
        val version: String,
        val tag: String,
        val downloadUrl: String,
        val sizeBytes: Long,
        val notes: String,
    )

    sealed class CheckResult {
        data class Available(val release: Release, val current: String, val prefix: String) : CheckResult()
        data class Latest(val current: String) : CheckResult()
        data class Failed(val message: String) : CheckResult()
    }

    /* ───────────────── 首次配置：运行环境包（约 208MB，一次性） ───────────────── */

    private const val RUNTIME_PREFIX = "torii-runtime"
    private const val MIN_RUNTIME_BYTES = 100L * 1024 * 1024

    data class RuntimePackAsset(val url: String, val sizeBytes: Long)

    fun interface RuntimePackResult {
        /** [extra] 在成功时是命中的反代前缀（下载要复用），失败时是错误原因。 */
        fun onResult(asset: RuntimePackAsset?, extra: String?)
    }

    fun interface PercentSink {
        fun onPercent(percent: Int)
    }

    fun interface FileSink {
        fun onFile(file: File)
    }

    fun interface ErrorSink {
        fun onError(message: String)
    }

    @JvmStatic
    fun checkRuntimePack(context: Context, callback: RuntimePackResult) {
        Thread {
            var lastError = "连不上 GitHub"
            for (prefix in MIRRORS) {
                try {
                    // 运行环境包挂在单独的 Release（预发布，不参与 /releases/latest），
                    // 所以这里查列表而不是 latest：以后发多少个版本，包都还在原地。
                    // 注意必须按「文本」取：/releases 返回的是数组，fetchJson 走 JSONObject 会直接抛
                    // 「Value [...] cannot be converted to JSONObject」，异常信息里还会把整段 JSON 带进界面。
                    val body = fetchText(prefix + "https://api.github.com/repos/" + REPO + "/releases?per_page=10")
                    val releases = JSONArray(body)
                    var asset: RuntimePackAsset? = null
                    for (i in 0 until releases.length()) {
                        val release = releases.optJSONObject(i) ?: continue
                        asset = pickRuntimePack(release)
                        if (asset != null) break
                    }
                    if (asset != null) {
                        main.post { callback.onResult(asset, prefix) }
                        return@Thread
                    }
                    lastError = "Release 里没有运行环境包（" + RUNTIME_PREFIX + "*.zip）"
                }
                catch (t: Throwable) {
                    lastError = shortMessage(t)
                }
            }
            val message = shortMessage(lastError)
            main.post { callback.onResult(null, message) }
        }.start()
    }

    /** 大文件下载候选反代。直连 github.com 在国内基本不通，所以反代在前、直连兜底。 */
    private val DOWNLOAD_MIRRORS = listOf("https://gh-proxy.com/", "https://ghfast.top/")

    /**
     * 下载运行环境包：多镜像 + 断点续传。
     *
     * <p>一串候选里轮着试（每轮之间留 2 秒），**已下载的部分一直保留**，换镜像时用 `Range` 从断点继续，
     * 所以网络抖一下不会让 208MB 从头再来。服务端不吃 `Range`（回 200）才从头下。
     */
    @JvmStatic
    fun downloadRuntimePack(
        context: Context,
        asset: RuntimePackAsset,
        @Suppress("UNUSED_PARAMETER") prefix: String,
        onProgress: PercentSink,
        onDone: FileSink,
        onFailed: ErrorSink,
    ) {
        val app = context.applicationContext
        Thread {
            val dir = File(app.filesDir, "runtime-download").apply { mkdirs() }
            val target = File(dir, "torii-runtime.zip")
            val candidates = (DOWNLOAD_MIRRORS.map { it + asset.url } + asset.url).distinct()
            var lastError = "下载失败"

            for (round in 0 until 3) {
                for (url in candidates) {
                    try {
                        downloadResumable(url, target, asset.sizeBytes, onProgress::onPercent)
                        if (target.length() < MIN_RUNTIME_BYTES) {
                            throw IllegalStateException("文件不完整：" + target.length() + " 字节")
                        }
                        main.post { onDone.onFile(target) }
                        return@Thread
                    }
                    catch (t: Throwable) {
                        lastError = shortMessage(t)
                    }
                }
                try { Thread.sleep(2000) } catch (ignored: InterruptedException) {}
            }
            val message = lastError
            main.post { onFailed.onError(message) }
        }.start()
    }

    /** 单次下载：已下部分保留，从断点继续；服务端不支持 Range 就从头重来。 */
    private fun downloadResumable(url: String, target: File, sizeHint: Long, onProgress: (Int) -> Unit) {
        var have = if (target.isFile()) target.length() else 0L
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 20000
            readTimeout = 30000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", USER_AGENT)
            setRequestProperty("Accept", "application/octet-stream")
            if (have > 0) setRequestProperty("Range", "bytes=" + have + "-")
        }
        try {
            connection.connect()
            when (val code = connection.responseCode) {
                206 -> Unit
                200 -> {
                    have = 0L
                    target.delete()
                }
                416 -> {
                    target.delete()
                    throw IllegalStateException("HTTP 416（区间无效，已重置）")
                }
                else -> throw IllegalStateException("HTTP " + code)
            }

            val total = when {
                sizeHint > 0 -> sizeHint
                connection.contentLengthLong > 0 -> have + connection.contentLengthLong
                else -> 0L
            }
            connection.inputStream.use { input ->
                FileOutputStream(target, have > 0).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val count = input.read(buffer)
                        if (count <= 0) break
                        output.write(buffer, 0, count)
                        have += count
                        if (total > 0) main.post { onProgress(((have * 100) / total).toInt().coerceIn(0, 99)) }
                    }
                }
            }
            if (total > 0 && have < total) throw IllegalStateException("连接提前结束：" + have + "/" + total + " 字节")
        }
        finally {
            runCatching { connection.disconnect() }
        }
    }
    private fun pickRuntimePack(json: JSONObject): RuntimePackAsset? {
        val assets = json.optJSONArray("assets") ?: return null
        for (i in 0 until assets.length()) {
            val asset = assets.optJSONObject(i) ?: continue
            val name = asset.optString("name", "")
            if (!name.startsWith(RUNTIME_PREFIX, ignoreCase = true)) continue
            if (!name.endsWith(".zip", ignoreCase = true)) continue
            val url = asset.optString("browser_download_url", "")
            if (url.isEmpty()) continue
            return RuntimePackAsset(url, asset.optLong("size", 0L))
        }
        return null
    }

    fun currentVersion(context: Context): String = runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()
    }.getOrDefault("")

    fun check(context: Context, onResult: (CheckResult) -> Unit) {
        val app = context.applicationContext
        val current = currentVersion(app)
        Thread {
            val errors = ArrayList<String>()
            for (prefix in MIRRORS) {
                val label = if (prefix.isEmpty()) "直连" else prefix.removePrefix("https://").removeSuffix("/")
                try {
                    val json = fetchJson(prefix + "https://api.github.com/repos/" + REPO + "/releases/latest")
                    val tag = json.optString("tag_name", "")
                    val version = tag.removePrefix("v").removePrefix("V").trim()
                    val asset = pickApk(json)
                    if (version.isEmpty() || asset == null) {
                        errors.add(label + ": 这个 Release 里没有 APK")
                        continue
                    }
                    val release = Release(version, tag, asset.first, asset.second, json.optString("body", ""))
                    main.post {
                        onResult(
                            if (isNewer(version, current)) CheckResult.Available(release, current, prefix)
                            else CheckResult.Latest(current)
                        )
                    }
                    return@Thread
                }
                catch (t: Throwable) {
                    errors.add(label + ": " + (t.message ?: t.javaClass.simpleName))
                }
            }
            val message = "连不上 GitHub（" + errors.joinToString("，") + "）"
            main.post { onResult(CheckResult.Failed(message)) }
        }.start()
    }

    fun download(
        context: Context,
        release: Release,
        prefix: String,
        onProgress: (Int) -> Unit,
        onDone: (File) -> Unit,
        onFailed: (String) -> Unit,
    ) {
        val app = context.applicationContext
        Thread {
            try {
                val dir = File(app.filesDir, "update").apply { mkdirs() }
                dir.listFiles()?.forEach { it.delete() }

                val target = File(dir, "torii-" + release.version + ".apk")
                var lastError = "下载失败"
                val urls = listOf(prefix + release.downloadUrl, release.downloadUrl)
                    .filter { it.isNotEmpty() }
                    .distinct()

                for (url in urls) {
                    try {
                        downloadOne(url, target, release.sizeBytes, onProgress)
                        if (target.length() < MIN_APK_BYTES) throw IllegalStateException("文件不完整：" + target.length() + " 字节")
                        main.post { onDone(target) }
                        return@Thread
                    }
                    catch (t: Throwable) {
                        lastError = shortMessage(t)
                        target.delete()
                    }
                }
                val message = shortMessage(lastError)
                main.post { onFailed(message) }
            }
            catch (t: Throwable) {
                val message = t.message ?: t.javaClass.simpleName
                main.post { onFailed(message) }
            }
        }.start()
    }

    /** 系统里「安装未知应用」这一项是否已经允许。 */
    fun canInstall(context: Context): Boolean = try {
        Build.VERSION.SDK_INT < 26 || context.packageManager.canRequestPackageInstalls()
    }
    catch (t: Throwable) {
        true
    }

    fun openInstallPermissionSettings(context: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        runCatching {
            context.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + context.packageName))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }

    fun install(context: Context, apk: File) {
        val uri = FileProvider.getUriForFile(context, context.packageName + ".FileProvider", apk)
        context.startActivity(
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }

    /* ───────────────────────────── 内部 ───────────────────────────── */

    private fun downloadOne(url: String, target: File, expectSize: Long, onProgress: (Int) -> Unit) {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15000
            readTimeout = 30000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", USER_AGENT)
            setRequestProperty("Accept", "application/octet-stream")
        }
        try {
            connection.connect()
            if (connection.responseCode !in 200..299) throw IllegalStateException("HTTP " + connection.responseCode)
            val total = connection.contentLengthLong.takeIf { it > 0 } ?: expectSize
            var read = 0L
            connection.inputStream.use { input ->
                target.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val count = input.read(buffer)
                        if (count <= 0) break
                        output.write(buffer, 0, count)
                        read += count
                        if (total > 0) main.post { onProgress(((read * 100) / total).toInt().coerceIn(0, 99)) }
                    }
                }
            }
        }
        finally {
            runCatching { connection.disconnect() }
        }
    }

    /** 取原始响应文本（`/releases` 这种返回数组的接口只能走这里）。 */
    private fun fetchText(url: String): String {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 12000
            readTimeout = 15000
            instanceFollowRedirects = true
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", USER_AGENT)
        }
        try {
            connection.connect()
            if (connection.responseCode != 200) throw IllegalStateException("HTTP " + connection.responseCode)
            return connection.inputStream.bufferedReader().use { it.readText() }
        }
        finally {
            runCatching { connection.disconnect() }
        }
    }

    /** 异常信息可能带整段 JSON（org.json 的报错就是这样），截断后再给用户看。 */
    private fun shortMessage(t: Throwable): String = shortMessage(t.message ?: t.javaClass.simpleName)

    private fun shortMessage(text: String): String {
        val single = text.replace(Regex("\\s+"), " ").trim()
        return if (single.length <= 160) single else single.substring(0, 160) + "…"
    }
    private fun fetchJson(url: String): JSONObject {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 12000
            readTimeout = 15000
            instanceFollowRedirects = true
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", USER_AGENT)
        }
        try {
            connection.connect()
            if (connection.responseCode != 200) throw IllegalStateException("HTTP " + connection.responseCode)
            return JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
        }
        finally {
            runCatching { connection.disconnect() }
        }
    }

    private fun pickApk(json: JSONObject): Pair<String, Long>? {
        val assets = json.optJSONArray("assets") ?: return null
        var fallback: Pair<String, Long>? = null
        for (i in 0 until assets.length()) {
            val asset = assets.optJSONObject(i) ?: continue
            val name = asset.optString("name", "")
            if (!name.endsWith(".apk", ignoreCase = true)) continue
            val url = asset.optString("browser_download_url", "")
            if (url.isEmpty()) continue
            val size = asset.optLong("size", 0L)
            val pair = url to size
            if (name.contains("release", ignoreCase = true)) return pair
            if (fallback == null) fallback = pair
        }
        return fallback
    }

    private fun isNewer(latest: String, current: String): Boolean {
        if (current.isEmpty()) return true
        val a = latest.split('.', '-', '_', '+')
        val b = current.split('.', '-', '_', '+')
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrNull(i)?.toIntOrNull() ?: 0
            val y = b.getOrNull(i)?.toIntOrNull() ?: 0
            if (x != y) return x > y
        }
        return false
    }
}
