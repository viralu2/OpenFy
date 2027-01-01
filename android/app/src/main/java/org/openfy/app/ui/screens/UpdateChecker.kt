package org.openfy.app.ui.screens

import androidx.compose.ui.res.stringResource
import org.openfy.app.R
import org.openfy.app.NetworkAccess

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.*
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URI
import java.security.MessageDigest

private const val REPO = "https://github.com/viralu2/OpenFy/"
private const val API = "https://api.github.com/repos/viralu2/OpenFy/releases/latest"

internal fun newer(candidate: String, installed: String): Boolean {
    fun parts(value: String): List<String> {
        val version = value.removePrefix("v").substringBefore('+')
        val core = version.substringBefore('-').split('.')
        require(core.size in 2..3 && core.all { it.matches(Regex("0|[1-9][0-9]*")) })
        val suffix = if ('-' in version) version.substringAfter('-').split('.') else emptyList()
        require(suffix.all { it.matches(Regex("[a-zA-Z0-9-]+")) })
        return core + List(3 - core.size) { "0" } + suffix
    }
    val left = parts(candidate)
    val right = parts(installed)
    for (i in 0 until minOf(left.size, right.size)) {
        val a = left[i]
        val b = right[i]
        if (a == b) continue
        val numericA = a.all { it.isDigit() }
        val numericB = b.all { it.isDigit() }
        if (numericA != numericB) return numericB
        if (numericA && a.length != b.length) return a.length > b.length
        return a > b
    }
    if (left.size == 3 || right.size == 3) return left.size < right.size
    return left.size > right.size
}

private fun trusted(url: String): Boolean = runCatching {
    val uri = URI(url)
    uri.scheme == "https" && when (uri.rawAuthority) {
        "github.com" -> uri.normalize().rawPath.startsWith("/viralu2/OpenFy/") &&
            '%' !in uri.rawPath
        "objects.githubusercontent.com", "release-assets.githubusercontent.com",
        "github-releases.githubusercontent.com" -> true
        else -> false
    }
}.getOrDefault(false)

private fun <T> request(url: String, read: (HttpURLConnection) -> T): T {
    val connection = URI(url).toURL().openConnection() as HttpURLConnection
    org.openfy.app.NetworkAccess.register(connection)
    try {
        connection.instanceFollowRedirects = false
        connection.connectTimeout = 5000
        connection.readTimeout = 10000
        connection.setRequestProperty("User-Agent", "OpenFy-Android")
        connection.setRequestProperty("Accept", if (url == API) "application/vnd.github+json" else "*/*")
        connection.setRequestProperty("Accept-Encoding", "identity")
        return read(connection)
    } finally {
        org.openfy.app.NetworkAccess.release(connection)
        connection.disconnect()
    }
}

internal data class Release(val current: String, val tag: String, val notes: String,
                            val page: String, val apk: String?, val manifest: String? = null, val apkSize: Long = 0L)

private fun latest(context: Context, json: JSONObject): Release? {
    val current = context.packageManager.getPackageInfo(context.packageName, 0).versionName
        ?: return null
    val tag = json.getString("tag_name")
    if (!newer(tag, current)) return null
    val assets = json.optJSONArray("assets")
    var apkSize = 0L
    var apk: String? = null
    var manifest: String? = null
    for (index in 0 until (assets?.length() ?: 0)) {
        val asset = assets?.optJSONObject(index) ?: continue
        val url = asset.optString("browser_download_url")
        val name = asset.optString("name").ifBlank { url.substringAfterLast('/') }
        if (name == "update-manifest.json") {
            require(manifest == null && trusted(url))
            manifest = url
        } else if (trusted(url) && URI(url).path.endsWith(".apk", true) &&
            (apk == null || name == "OpenFy.apk")) {
            apk = url
            apkSize = asset.optLong("size").coerceAtLeast(0L)
        }
    }
    val page = json.getString("html_url")
    require(page.startsWith(REPO) && trusted(page))
    val notes = if (json.isNull("body")) "" else json.optString("body").trim().take(400)
    return Release(current, tag, notes, page, apk, manifest, apkSize)
}

private suspend fun download(url: String, file: File, expected: String? = null, fallbackSize: Long = 0L,
                             progress: (Long, Long) -> Unit = { _, _ -> }) {
    val digest = expected?.let { MessageDigest.getInstance("SHA-256") }
    var target = url
    val job = currentCoroutineContext()
    file.parentFile?.mkdirs()
    val partial = File(file.parentFile, "download.part")
    try {
        repeat(5) {
            require(trusted(target))
            val redirect = request(target) { response ->
                when (response.responseCode) {
                    301, 302, 303, 307, 308 -> response.getHeaderField("Location") ?: error("Missing redirect")
                    200 -> {
                        val total = response.contentLengthLong.takeIf { it > 0 } ?: fallbackSize
                        var count = 0L
                        response.inputStream.use { input ->
                            partial.outputStream().use { output ->
                                val buffer = ByteArray(65536)
                                while (true) {
                                    job.ensureActive()
                                    check(!NetworkAccess.offline)
                                    val size = input.read(buffer)
                                    if (size < 0) break
                                    output.write(buffer, 0, size)
                                    digest?.update(buffer, 0, size)
                                    count += size
                                    if (file.extension == "json") check(count <= 65536)
                                    progress(count, total)
                                }
                            }
                        }
                        check(count > 0 && (total == 0L || count == total))
                        if (digest != null) {
                            val actual = digest.digest().joinToString("") { "%02x".format(it) }
                            check(actual.equals(expected, ignoreCase = true))
                        }
                        check(partial.renameTo(file))
                        null
                    }
                    else -> error("Download failed")
                }
            } ?: return
            target = redirect
        }
        error("Too many redirects")
    } finally {
        partial.delete()
    }
}

internal enum class Stage { Hidden, Offer, Download, Permission, Failed, Checking, Checked }

internal class UpdateChecker(app: Application) : AndroidViewModel(app) {
    private val prefs = app.getSharedPreferences("updates", Context.MODE_PRIVATE)
    private val file = File(app.cacheDir, "updates/OpenFy-update.apk")
    var release by mutableStateOf<Release?>(null)
        private set
    var stage by mutableStateOf(if (prefs.getBoolean("pending", false) && file.isFile) Stage.Permission else Stage.Hidden)
        private set
    var transfer by mutableStateOf(Transfer())
        private set
    private var checking = false

    fun checkForUpdates(silent: Boolean) {
        if (silent && release == null && !NetworkAccess.offline) {
            prefs.getString("release", null)?.let { cached ->
                release = runCatching { latest(getApplication(), JSONObject(cached)) }.getOrNull()
            }
        }
        if (NetworkAccess.offline || (stage != Stage.Hidden && silent)) return
        if (stage == Stage.Download) return
        if (checking) {
            if (!silent) stage = Stage.Checking
            return
        }
        checking = true
        if (!silent) stage = Stage.Checking
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    request(API) { response ->
                        if (response.responseCode != 200) return@request null
                        val data = response.inputStream.bufferedReader().use { it.readText() }
                        val update = latest(getApplication(), JSONObject(data))
                        prefs.edit().putString("release", if (update == null) null else data).apply()
                        update
                    }
                }.getOrNull()
            }
            checking = false
            if (NetworkAccess.offline) {
                dismiss()
                return@launch
            }
            if (!prefs.contains("release")) release = null
            if (result != null) {
                release = result
                if (silent && stage == Stage.Hidden && prefs.getString("ignored", "") != result.tag) stage = Stage.Offer
            }
            if (stage == Stage.Checking) stage = if (release == null) Stage.Checked else Stage.Offer
        }
    }

    fun open() {
        if (release == null || checking) checkForUpdates(false) else stage = Stage.Offer
    }

    fun dismiss() {
        prefs.edit().remove("pending").apply()
        if (stage != Stage.Download) stage = Stage.Hidden
    }

    fun ignore() {
        prefs.edit().putString("ignored", release?.tag).apply()
        dismiss()
    }

    fun start(context: Context) {
        if (NetworkAccess.offline || stage == Stage.Download) return
        val update = release ?: return
        val url = update.apk ?: return
        stage = Stage.Download
        transfer = Transfer()
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    val expected = update.manifest?.let { source ->
                        val manifest = File(file.parentFile, "update-manifest.json")
                        try {
                            download(source, manifest)
                            val json = JSONObject(manifest.readText())
                            if (json.has("sha256")) json.getString("sha256").also {
                                require(it.matches(Regex("[a-fA-F0-9]{64}")))
                            } else null
                        } finally {
                            manifest.delete()
                        }
                    }
                    download(url, file, expected, update.apkSize) { received, total ->
                        transfer = Transfer(received, total)
                    }
                }
                if (NetworkAccess.offline) stage = Stage.Hidden else install(context.applicationContext)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                stage = if (NetworkAccess.offline) Stage.Hidden else Stage.Failed
            }
        }
    }

    fun install(context: Context) {
        if (!file.isFile) {
            dismiss()
            stage = Stage.Failed
            return
        }
        prefs.edit().putBoolean("pending", true).apply()
        stage = Stage.Permission
        runCatching {
            if (!context.packageManager.canRequestPackageInstalls()) return
            val uri = FileProvider.getUriForFile(context, context.packageName + ".updates", file)
            context.startActivity(Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK))
            dismiss()
        }.onFailure { stage = Stage.Failed }
    }

    fun external(context: Context, settings: Boolean) {
        runCatching {
            if (settings) {
                context.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:" + context.packageName)))
            } else {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(release?.page)))
                dismiss()
            }
        }.onFailure { stage = Stage.Failed }
    }
}

@Composable
internal fun UpdateAction(visible: Boolean, checker: UpdateChecker = viewModel()) {
    val context = LocalContext.current
    val update = checker.release
    val stage = checker.stage
    if (org.openfy.app.ui.theme.LocalDisplay.current.offline) return
    if (visible) {
        IconButton(onClick = checker::open) {
            BadgedBox(badge = {
                if (update != null) Badge(containerColor = MaterialTheme.colorScheme.primary)
            }) {
                Icon(Icons.Default.SystemUpdate,
                    if (update == null) stringResource(R.string.check_for_updates) else stringResource(R.string.update_available),
                    Modifier.size(22.dp))
            }
        }
    }
    if (visible || stage == Stage.Hidden) return
    AlertDialog(
        onDismissRequest = checker::dismiss,
        title = { Text(stringResource(if (stage == Stage.Permission) R.string.permission_title else R.string.openfy_update)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (update != null) {
                    Text("${update.current} â†’ ${update.tag.removePrefix("v")}")
                    if (update.notes.isNotBlank()) Text(update.notes, maxLines = 6,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                }
                when (stage) {
                    Stage.Checking -> Text(stringResource(R.string.checking))
                    Stage.Checked -> Text(stringResource(R.string.no_updates_found))
                    Stage.Download -> DownloadProgress(checker.transfer)
                    Stage.Permission -> Text(stringResource(R.string.permission_body))
                    Stage.Failed -> Text(stringResource(R.string.update_failed_try_github))
                    Stage.Offer -> if (update?.apk == null) Text(stringResource(R.string.no_apk_available_in_the_app_view_the_release_on_github))
                    else -> Unit
                }
            }
        },
        confirmButton = {
            when {
                stage == Stage.Permission -> {
                    TextButton({ checker.external(context, true) }) { Text(stringResource(R.string.open_settings)) }

                }
                stage == Stage.Failed || (stage == Stage.Offer && update?.apk == null) ->
                    TextButton({ checker.external(context, false) }) { Text(stringResource(R.string.open_on_github)) }
                stage == Stage.Offer ->
                    TextButton({ checker.start(context) }) { Text(stringResource(R.string.update)) }
                else -> Unit
            }
        },
        dismissButton = {
            if (stage == Stage.Offer) {
                TextButton(checker::ignore) { Text(stringResource(R.string.ignore)) }
                TextButton({ checker.checkForUpdates(false) }) { Text(stringResource(R.string.check_again)) }
            }
            if (stage != Stage.Download) {
                TextButton(checker::dismiss) { Text(if (update == null) stringResource(R.string.close) else stringResource(R.string.later)) }
            }
        }
    )
}
