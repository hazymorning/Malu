package io.github.hazymorning.malu.ui.dashboard

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.activity.compose.LocalActivity
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.core.graphics.createBitmap
import androidx.core.graphics.scale
import io.github.hazymorning.malu.web.PageHost
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.io.IOException

/**
 * The dashboard's start view out of focus, for a cold start to show at once: it looks like the dashboard about to come and
 * says nothing of how the home was. A picture holds only for the window, configuration and page it was taken with, and each
 * night mode keeps one.
 */
class StartPicture(private val folder: File, private val scope: CoroutineScope) {
    private val lock = Mutex()
    private val main = Handler(Looper.getMainLooper())
    @Volatile private var page: String? = null
    // Counts the times the pictures were forgotten, so that one taken before cannot be saved after.
    @Volatile private var forgotten = 0
    @Volatile private var saved: String? = null

    fun load(activity: Activity): Bitmap? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        val name = matching(names(), keyOf(activity)) ?: return null
        return BitmapFactory.decodeFile(File(folder, name).path)?.let(::smoothed)
    }

    /** Once in each run, as out of focus a page hardly ever looks different. */
    fun take(activity: Activity, page: String) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R || page != this.page) return
        val key = keyOf(activity)
        if (saved == key.name(page)) return
        val window = activity.window
        if (window.decorView.width != key.width || window.decorView.height != key.height) return
        val spots = key.width * DP_PER_INCH / key.density / SPOT
        val copy = createBitmap(spots shl HALVINGS, (spots * key.height / key.width) shl HALVINGS)
        val forgotten = forgotten
        try {
            PixelCopy.request(window, copy, { result -> if (result == PixelCopy.SUCCESS) save(copy, key, page, forgotten) }, main)
        } catch (e: IllegalArgumentException) {
            // The window has no surface to copy: it is not shown yet, or no longer.
        }
    }

    fun keepOnly(page: String) {
        if (page == this.page) return
        this.page = page
        saved = null
        scope.launch(Dispatchers.IO) {
            lock.withLock { otherPages(names(), page).forEach { File(folder, it).delete() } }
        }
    }

    suspend fun forget() = lock.withLock {
        forgotten++
        saved = null
        names().forEach { File(folder, it).delete() }
    }

    private fun save(copy: Bitmap, key: PictureKey, page: String, forgotten: Int) {
        scope.launch(Dispatchers.IO) {
            val picture = blurred(copy)
            val name = key.name(page)
            lock.withLock {
                if (forgotten != this@StartPicture.forgotten || page != this@StartPicture.page) return@withLock
                val part = File(folder, name + PART)
                val kept = try {
                    folder.mkdirs()
                    part.outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) } && part.renameTo(File(folder, name))
                } catch (e: IOException) {
                    false
                }
                if (kept) {
                    saved = name
                    superseded(names(), name).forEach { File(folder, it).delete() }
                } else {
                    part.delete()
                }
            }
        }
    }

    private fun names(): List<String> = folder.list()?.toList().orEmpty()

    @RequiresApi(Build.VERSION_CODES.R)
    private fun keyOf(activity: Activity): PictureKey {
        val bounds = activity.windowManager.currentWindowMetrics.bounds
        val configuration = activity.resources.configuration
        return PictureKey(
            night = configuration.isNightModeActive,
            width = bounds.width(),
            height = bounds.height(),
            density = configuration.densityDpi,
            fontScale = configuration.fontScale,
            language = configuration.locales[0].toLanguageTag(),
        )
    }

    private companion object {
        const val PART = ".part"
        const val DP_PER_INCH = 160
    }
}

/** The means of spots so large that no word or number can be read in them; halving takes in every pixel. */
internal fun blurred(copy: Bitmap): Bitmap =
    (1..HALVINGS).fold(copy) { picture, _ -> picture.scale(picture.width / 2, picture.height / 2) }

/** Spots stretched over a window at once would show as a grid. */
internal fun smoothed(spots: Bitmap): Bitmap =
    (1..HALVINGS).fold(spots) { picture, _ -> picture.scale(picture.width * 2, picture.height * 2) }

internal data class PictureKey(
    val night: Boolean,
    val width: Int,
    val height: Int,
    val density: Int,
    val fontScale: Float,
    val language: String,
) {
    val prefix: String get() = "${if (night) "night" else "day"}_${width}x${height}_${density}_${fontScale}_${language}_"

    fun name(page: String): String = prefix + page + PICTURE
}

internal fun matching(names: List<String>, key: PictureKey): String? = names.firstOrNull { it.startsWith(key.prefix) && it.endsWith(PICTURE) }

internal fun otherPages(names: List<String>, page: String): List<String> = names.filterNot { it.endsWith("_$page$PICTURE") }

internal fun superseded(names: List<String>, kept: String): List<String> =
    names.filter { it != kept && (!it.endsWith(PICTURE) || it.substringBefore('_') == kept.substringBefore('_')) }

/** Keeps the start view as the picture for the next start once [atStart] has held a while. */
@Composable
internal fun KeepStartPicture(pictures: StartPicture, host: PageHost, page: String?, atStart: Boolean) {
    val activity = LocalActivity.current ?: return
    LaunchedEffect(host, page, atStart) {
        if (!atStart || page == null) return@LaunchedEffect
        delay(START_SETTLE)
        if (host.webView?.scrollY == 0) pictures.take(activity, page)
    }
}

private const val PICTURE = ".png"
private const val START_SETTLE = 1_500L
private const val SPOT = 16
private const val HALVINGS = 3
