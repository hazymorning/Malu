package io.github.hazymorning.malu.appupdate

import androidx.annotation.StringRes
import io.github.hazymorning.malu.R
import io.github.hazymorning.malu.ha.HaJson
import io.github.hazymorning.malu.ha.text
import io.github.hazymorning.malu.util.attempt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.ResponseBody
import java.io.File
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean

sealed interface UpdateState {
    data object Unknown : UpdateState

    data object Checking : UpdateState

    data object Newest : UpdateState

    data class Available(val version: String, val url: String, val size: Long) : UpdateState

    data class Downloading(val update: Available, val progress: Float) : UpdateState

    data object Failed : UpdateState
}

class UpdateMessage(@StringRes val text: Int, val version: String, val action: UpdateAction?)

class UpdateAction(@StringRes val label: Int, val run: () -> Unit)

/** Never in the background: only when asked in the settings, and once at the app's start if turned on. */
class UpdateController(
    private val http: Lazy<OkHttpClient>,
    private val current: String,
    private val scope: CoroutineScope,
    private val folder: File,
    private val refusal: (File) -> Int?,
    private val installApk: (File, String) -> Unit,
) {
    val state: StateFlow<UpdateState>
        field = MutableStateFlow<UpdateState>(UpdateState.Unknown)

    val messages: StateFlow<List<UpdateMessage>>
        field = MutableStateFlow(emptyList<UpdateMessage>())

    private val inFront = MutableStateFlow(false)
    private val checkedAtStart = AtomicBoolean(false)

    @Volatile private var downloaded: Pair<String, File>? = null

    fun setInFront(front: Boolean) = synchronized(this) {
        inFront.value = front
        if (!front) messages.value = emptyList()
    }

    fun seen(message: UpdateMessage) = messages.update { it - message }

    fun checkAtStart(enabled: Boolean) {
        if (!checkedAtStart.compareAndSet(false, true)) return
        scope.launch {
            withContext(Dispatchers.IO) { folder.deleteRecursively() }
            if (!enabled) return@launch
            val found = fetchLatest()
            if (found is UpdateState.Available) {
                show(
                    R.string.updates_available,
                    found.version,
                    UpdateAction(R.string.update_install) {
                        show(R.string.updates_downloading, found.version)
                        install(found)
                    },
                )
            }
        }
    }

    fun checkNow() {
        if (state.value == UpdateState.Checking || state.value is UpdateState.Downloading) return
        scope.launch { fetchLatest() }
    }

    fun install(update: UpdateState.Available) {
        if (state.value is UpdateState.Downloading) return
        state.value = UpdateState.Downloading(update, 0f)
        scope.launch {
            val apk =
                downloaded?.takeIf { (version, file) -> version == update.version && file.isFile }?.second
                    ?: try {
                        download(update).also { downloaded = update.version to it }
                    } catch (_: IOException) {
                        null
                    }
            state.value = update
            val refused = apk?.let { withContext(Dispatchers.IO) { refusal(it) } }
            if (apk == null) {
                show(R.string.update_not_downloaded, update.version, retry(update))
            } else if (refused != null) {
                downloaded = null
                withContext(Dispatchers.IO) { folder.deleteRecursively() }
                show(refused, update.version)
            } else {
                inFront.first { it }
                try {
                    withContext(Dispatchers.IO) { installApk(apk, update.version) }
                } catch (_: IOException) {
                    show(R.string.update_not_installed, update.version, retry(update))
                }
            }
        }
    }

    fun confirm(version: String, open: () -> Boolean) {
        scope.launch {
            inFront.first { it }
            if (!open()) show(R.string.update_no_installer, version)
        }
    }

    fun notInstalled(version: String) {
        val update = (state.value as? UpdateState.Available)?.takeIf { it.version == version }
        show(R.string.update_not_installed, version, update?.let(::retry))
    }

    private fun retry(update: UpdateState.Available) = UpdateAction(R.string.action_try_again) { install(update) }

    private fun show(@StringRes text: Int, version: String, action: UpdateAction? = null) = synchronized(this) {
        if (inFront.value) messages.update { (it + UpdateMessage(text, version, action)).takeLast(MAX_MESSAGES) }
    }

    private suspend fun download(update: UpdateState.Available): File = withContext(Dispatchers.IO) {
        if (!isRelease(update.url)) throw IOException("Not one of Malu's releases: ${update.url}")
        folder.deleteRecursively()
        if (!folder.isDirectory && !folder.mkdirs()) throw IOException("No room for the update in the cache")
        val part = File(folder, "malu.apk.part")
        try {
            http.value.newCall(Request.Builder().url(update.url).build()).execute().use { response ->
                if (!response.isSuccessful) throw IOException("GitHub answered ${response.code}")
                val done = save(response.body, part, update)
                if (update.size > 0 && done != update.size) {
                    throw IOException("Cut short at $done of ${update.size} bytes")
                }
            }
            File(folder, "malu.apk").also { if (!part.renameTo(it)) throw IOException("The update could not be kept") }
        } catch (e: IOException) {
            folder.deleteRecursively()
            throw e
        }
    }

    private fun CoroutineScope.save(body: ResponseBody, file: File, update: UpdateState.Available): Long {
        val total = body.contentLength().takeIf { it > 0 } ?: update.size
        var done = 0L
        var told = 0f
        body.byteStream().use { input ->
            file.outputStream().use { output ->
                val buffer = ByteArray(BUFFER_BYTES)
                while (true) {
                    ensureActive()
                    val read = input.read(buffer)
                    if (read < 0) break
                    output.write(buffer, 0, read)
                    done += read
                    if (done > MAX_BYTES) throw IOException("The update is larger than Malu can be")
                    val progress = if (total > 0) (done.toFloat() / total).coerceAtMost(1f) else 0f
                    if (progress - told >= PROGRESS_STEP) {
                        told = progress
                        state.value = UpdateState.Downloading(update, progress)
                    }
                }
            }
        }
        return done
    }

    private suspend fun fetchLatest(): UpdateState {
        state.value = UpdateState.Checking
        val found = attempt { latest() }.getOrDefault(UpdateState.Failed)
        state.update { if (it is UpdateState.Downloading) it else found }
        return found
    }

    private suspend fun latest(): UpdateState = withContext(Dispatchers.IO) {
        val request = Request.Builder().url(LATEST).header("Accept", "application/vnd.github+json").build()
        http.value.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("GitHub answered ${response.code}")
            val release = HaJson.decodeFromString(Release.serializer(), response.body.text(MAX_RELEASE_BYTES))
            val version = release.tag.removePrefix("v")
            val apk = release.assets.firstOrNull { it.name.endsWith(".apk") }
            if (apk != null && isNewer(version, current)) {
                UpdateState.Available(version, apk.url, apk.size)
            } else {
                UpdateState.Newest
            }
        }
    }

    @Serializable
    private data class Release(@SerialName("tag_name") val tag: String, val assets: List<Asset> = emptyList())

    @Serializable
    private data class Asset(val name: String, @SerialName("browser_download_url") val url: String, val size: Long = 0)

    private companion object {
        const val LATEST = "https://api.github.com/repos/hazymorning/Malu/releases/latest"

        val RELEASE_PATH = listOf("hazymorning", "Malu", "releases", "download")

        fun isRelease(url: String): Boolean {
            val parsed = url.toHttpUrlOrNull() ?: return false
            return parsed.isHttps &&
                parsed.host == "github.com" &&
                parsed.pathSegments.take(RELEASE_PATH.size) == RELEASE_PATH
        }

        const val MAX_RELEASE_BYTES = 1024L * 1024
        const val MAX_BYTES = 64L * 1024 * 1024
        const val BUFFER_BYTES = 64 * 1024
        const val PROGRESS_STEP = 0.02f
        const val MAX_MESSAGES = 4
    }
}

internal fun isNewer(candidate: String, current: String): Boolean {
    val new = numbers(candidate) ?: return false
    val old = numbers(current) ?: return false
    for (i in 0 until maxOf(new.size, old.size)) {
        val order = new.getOrElse(i) { 0 }.compareTo(old.getOrElse(i) { 0 })
        if (order != 0) return order > 0
    }
    return false
}

private fun numbers(version: String): List<Int>? = version.split('.').map { it.toIntOrNull() ?: return null }
