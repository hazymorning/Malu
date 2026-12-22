package io.github.hazymorning.malu.web

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityNodeProvider
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputConnectionWrapper
import android.view.inputmethod.TextAttribute
import android.webkit.WebView
import androidx.annotation.RequiresApi

/** Touches, keys, keyboard edits and the actions of services such as TalkBack all count as the user's input. */
@SuppressLint("ViewConstructor")
internal class PageView(context: Context, private val input: InputGate) : WebView(context) {
    private var own: AccessibilityNodeProvider? = null
    private var counting: AccessibilityNodeProvider? = null

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        input.note(startsInput(event.actionMasked))
        return super.dispatchTouchEvent(event)
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN && reachesPage(event.keyCode)) input.note(event.repeatCount == 0)
        return super.dispatchKeyEvent(event)
    }

    override fun onCreateInputConnection(outAttrs: EditorInfo): InputConnection? =
        super.onCreateInputConnection(outAttrs)?.let { connection -> TypingConnection(connection) { input.note(true) } }

    override fun getAccessibilityNodeProvider(): AccessibilityNodeProvider? {
        val provider = super.getAccessibilityNodeProvider() ?: return null
        if (provider !== own) {
            own = provider
            counting = Counting(provider)
        }
        return counting
    }

    private inner class Counting(private val provider: AccessibilityNodeProvider) : AccessibilityNodeProvider() {
        override fun createAccessibilityNodeInfo(virtualViewId: Int): AccessibilityNodeInfo? =
            provider.createAccessibilityNodeInfo(virtualViewId)

        override fun addExtraDataToAccessibilityNodeInfo(
            virtualViewId: Int,
            info: AccessibilityNodeInfo,
            extraDataKey: String,
            arguments: Bundle?,
        ) = provider.addExtraDataToAccessibilityNodeInfo(virtualViewId, info, extraDataKey, arguments)

        override fun findAccessibilityNodeInfosByText(text: String?, virtualViewId: Int): List<AccessibilityNodeInfo>? =
            provider.findAccessibilityNodeInfosByText(text, virtualViewId)

        override fun findFocus(focus: Int): AccessibilityNodeInfo? = provider.findFocus(focus)

        override fun performAction(virtualViewId: Int, action: Int, arguments: Bundle?): Boolean {
            val adjusts = action in SCROLLS && provider.createAccessibilityNodeInfo(virtualViewId)?.rangeInfo != null
            if (action in INPUT_ACTIONS || adjusts) input.note(true)
            return provider.performAction(virtualViewId, action, arguments)
        }
    }

    private companion object {
        val INPUT_ACTIONS = setOf(
            AccessibilityNodeInfo.ACTION_CLICK,
            AccessibilityNodeInfo.ACTION_LONG_CLICK,
            AccessibilityNodeInfo.ACTION_SET_TEXT,
            android.R.id.accessibilityActionSetProgress,
        )
        val SCROLLS = setOf(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD, AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD)
    }
}

/** Whether a key with [keyCode] reaches the page; the volume, back, call and camera keys, among others, never do. */
internal fun reachesPage(keyCode: Int): Boolean = keyCode !in NOT_FOR_PAGE

private val NOT_FOR_PAGE = setOf(
    KeyEvent.KEYCODE_MENU, KeyEvent.KEYCODE_HOME, KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_CALL, KeyEvent.KEYCODE_ENDCALL,
    KeyEvent.KEYCODE_POWER, KeyEvent.KEYCODE_HEADSETHOOK, KeyEvent.KEYCODE_CAMERA, KeyEvent.KEYCODE_FOCUS,
    KeyEvent.KEYCODE_VOLUME_DOWN, KeyEvent.KEYCODE_VOLUME_MUTE, KeyEvent.KEYCODE_VOLUME_UP,
)

internal class TypingConnection(private val connection: InputConnection, private val onInput: () -> Unit) :
    InputConnectionWrapper(connection, false) {
    override fun commitText(text: CharSequence?, newCursorPosition: Int): Boolean {
        onInput()
        return connection.commitText(text, newCursorPosition)
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    override fun commitText(text: CharSequence, newCursorPosition: Int, textAttribute: TextAttribute?): Boolean {
        onInput()
        return connection.commitText(text, newCursorPosition, textAttribute)
    }

    override fun setComposingText(text: CharSequence?, newCursorPosition: Int): Boolean {
        onInput()
        return connection.setComposingText(text, newCursorPosition)
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    override fun setComposingText(text: CharSequence, newCursorPosition: Int, textAttribute: TextAttribute?): Boolean {
        onInput()
        return connection.setComposingText(text, newCursorPosition, textAttribute)
    }

    override fun deleteSurroundingText(beforeLength: Int, afterLength: Int): Boolean {
        onInput()
        return connection.deleteSurroundingText(beforeLength, afterLength)
    }

    override fun deleteSurroundingTextInCodePoints(beforeLength: Int, afterLength: Int): Boolean {
        onInput()
        return connection.deleteSurroundingTextInCodePoints(beforeLength, afterLength)
    }

    override fun sendKeyEvent(event: KeyEvent?): Boolean {
        onInput()
        return connection.sendKeyEvent(event)
    }

    override fun performEditorAction(editorAction: Int): Boolean {
        onInput()
        return connection.performEditorAction(editorAction)
    }
}
