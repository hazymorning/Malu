package io.github.hazymorning.malu.ui

import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.core.graphics.createBitmap

/** Draws the window, which Robolectric never does by itself. */
internal fun AndroidComposeTestRule<*, out ComponentActivity>.draw() {
    runOnUiThread { activity.window.decorView.draw(Canvas(createBitmap(100, 100))) }
    waitForIdle()
}
