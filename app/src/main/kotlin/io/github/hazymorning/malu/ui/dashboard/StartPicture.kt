package io.github.hazymorning.malu.ui.dashboard

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.activity.compose.LocalActivity
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.core.graphics.createBitmap
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.eventFlow
import io.github.hazymorning.malu.web.PageHost
import io.github.hazymorning.malu.web.Passing
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asExecutor
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.util.concurrent.CompletableFuture

/**
 * The dashboard's start view, for a cold start to show at once, also the first one after an update of the app, which takes
 * the longest. A picture holds only for the window, configuration and page it was taken with, and each night mode keeps one.
 */
class StartPicture(private val folder: File, private val scope: CoroutineScope) {
    private val lock = Mutex()
    private val main = Handler(Looper.getMainLooper())
    @Volatile private var page: String? = null
    // Counts the times the pictures were forgotten, so that one taken before cannot be saved after.
    @Volatile private var forgotten = 0

    /** Null if there is none, so that nothing waits for it. */
    fun load(activity: Activity): CompletableFuture<Bitmap?>? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        val key = keyOf(activity)
        val name = matching(names(), key) ?: return null
        return CompletableFuture.supplyAsync({
            readPicture(File(folder, name))?.takeIf { it.width == key.width && it.height == key.height }
        }, Dispatchers.IO.asExecutor()).exceptionally { null }
    }

    /** What is [passing] may be over by the next start, so the picture knows until when to show it. */
    fun take(activity: Activity, page: String, passing: Deferred<List<Passing>?>) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R || page != this.page) return
        val key = keyOf(activity)
        val window = activity.window
        if (window.decorView.width != key.width || window.decorView.height != key.height) return
        val bitmap = createBitmap(key.width, key.height)
        val forgotten = forgotten
        try {
            PixelCopy.request(window, bitmap, { result ->
                if (result == PixelCopy.SUCCESS) save(bitmap, passing, key.name(page), page, forgotten) else bitmap.recycle()
            }, main)
        } catch (e: IllegalArgumentException) {
            // The window has no surface to copy: it is not shown yet, or no longer.
            bitmap.recycle()
        }
    }

    fun keepOnly(page: String) {
        if (page == this.page) return
        this.page = page
        scope.launch(Dispatchers.IO) {
            lock.withLock { otherPages(names(), page).forEach { File(folder, it).delete() } }
        }
    }

    suspend fun forget() = lock.withLock {
        forgotten++
        names().forEach { File(folder, it).delete() }
    }

    private fun save(bitmap: Bitmap, passing: Deferred<List<Passing>?>, name: String, page: String, forgotten: Int) {
        scope.launch(Dispatchers.IO) {
            try {
                val areas = passing.await() ?: return@launch
                lock.withLock {
                    if (forgotten != this@StartPicture.forgotten || page != this@StartPicture.page) return@withLock
                    val part = File(folder, name + PART)
                    val kept = try {
                        folder.mkdirs()
                        writePicture(part, bitmap, areas) && part.renameTo(File(folder, name))
                    } catch (e: IOException) {
                        false
                    }
                    if (kept) superseded(names(), name).forEach { File(folder, it).delete() } else part.delete()
                }
            } finally {
                bitmap.recycle()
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
    }
}

/** The file tells first until when parts of the [picture] hold. */
internal fun writePicture(file: File, picture: Bitmap, areas: List<Passing>): Boolean = DataOutputStream(file.outputStream().buffered()).use {
    it.writeInt(areas.size)
    for ((area, color, until) in areas) {
        for (side in listOf(area.left, area.top, area.right, area.bottom)) it.writeFloat(side)
        it.writeInt(color)
        it.writeLong(until)
    }
    picture.compress(Bitmap.CompressFormat.JPEG, QUALITY, it)
}

/** The picture without what no longer holds. */
internal fun readPicture(file: File): Bitmap? = DataInputStream(file.inputStream().buffered()).use {
    val areas = List(it.readInt()) { _ -> Passing(RectF(it.readFloat(), it.readFloat(), it.readFloat(), it.readFloat()), it.readInt(), it.readLong()) }
    // Not into graphics memory: as the app starts, that takes far longer to get ready than the picture takes to be read.
    val picture = BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inMutable = true }) ?: return null
    val canvas = Canvas(picture)
    val now = System.currentTimeMillis()
    for ((area, color, until) in areas) if (until < now) canvas.drawRect(area, Paint().apply { this.color = color })
    picture
}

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

/**
 * Keeps the start view as the picture for the next start once [atStart] has held a while with the page untouched, and
 * again as the app goes while it still shows.
 */
@Composable
internal fun KeepStartPicture(pictures: StartPicture, host: PageHost, page: String?, atStart: Boolean) {
    val activity = LocalActivity.current ?: return
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(host, page, atStart) {
        if (!atStart || page == null) return@LaunchedEffect
        fun keep() {
            if (host.webView?.scrollY == 0) pictures.take(activity, page, host.passing())
        }
        delay(START_SETTLE)
        if (host.untouchedFor(START_UNTOUCHED)) keep()
        // The swipe that leaves the app is a touch as well, so on leaving only what shows counts.
        lifecycle.eventFlow.filter { it == Lifecycle.Event.ON_PAUSE }.collect { keep() }
    }
}

private const val PICTURE = ".start"
// The picture shows for moments only, and under a fade.
private const val QUALITY = 80
private const val START_SETTLE = 1_500L
private const val START_UNTOUCHED = 1_000L
