package io.github.hazymorning.malu.ui.editor

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.text.Editable
import android.text.InputFilter
import android.text.InputType
import android.text.Spanned
import android.text.TextPaint
import android.text.TextWatcher
import android.text.style.CharacterStyle
import android.text.style.UpdateAppearance
import android.util.TypedValue
import android.view.GestureDetector
import android.view.Gravity
import android.view.MotionEvent
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.Scroller
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.Density
import io.github.hazymorning.malu.design.Gutter
import io.github.hazymorning.malu.design.Spacing
import io.github.hazymorning.malu.design.TypeTokens
import io.github.hazymorning.malu.ui.theme.Palette

/**
 * Code in Android's own text field, with line numbers. Its layout follows an edit line by line, so that a script of
 * thousands of lines takes a key as fast as a short one; a text field of Compose lays out all of its text at every key.
 * For the same reason only the lines in sight, and a screenful around them, carry colors.
 */
@SuppressLint("ViewConstructor", "AppCompatCustomView")
class CodeField(context: Context, code: String, selection: TextRange) : EditText(context) {
    /** The code, what of it is selected, and whether an edit can be taken back or made again, for a composition to observe. */
    var code by mutableStateOf(code)
        private set
    var selected by mutableStateOf(selection)
        private set
    var canUndo by mutableStateOf(false)
        private set
    var canRedo by mutableStateOf(false)
        private set

    private val density = Density(context)
    private val history = History()
    private val breaks = LineBreaks(code.count { it == '\n' }) { text }
    private val numbers = TextPaint(Paint.ANTI_ALIAS_FLAG)
    private var numbersEnd = 0f
    private var digits = 0
    private var drawing = false

    private var palette: Palette? = null
    private var highlighted: Highlighted? = null
    private var checked: Checked? = null
    private val tokens = mutableListOf<Ink>()
    private val problems = mutableListOf<Ink>()
    private var colored = IntRange.EMPTY

    private val scroller = Scroller(context)
    private val flings = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onFling(from: MotionEvent?, to: MotionEvent, velocityX: Float, velocityY: Float): Boolean {
            val lines = layout ?: return false
            if (hasSelection()) return false
            scroller.fling(0, scrollY, 0, -velocityY.toInt(), 0, 0, 0, (lines.height + paddingTop + paddingBottom - height).coerceAtLeast(0))
            invalidate()
            return true
        }
    })

    // The constructor of a text field already reports changes, before anything here is there to take them.
    private var listening = false
    private var replaying = false

    init {
        background = null
        gravity = Gravity.TOP
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
        imeOptions = EditorInfo.IME_FLAG_NO_FULLSCREEN
        importantForAutofill = IMPORTANT_FOR_AUTOFILL_NO
        // The drafts hold the code, which can be larger than what the system lets a view save.
        isSaveEnabled = false
        includeFontPadding = false
        // Every line has the height of the font, also one with a letter that comes from another.
        isFallbackLineSpacing = false
        typeface = Typeface.MONOSPACE
        setTextSize(TypedValue.COMPLEX_UNIT_SP, TypeTokens.codeSize.value)
        lineHeight = with(density) { TypeTokens.codeLine.roundToPx() }
        numbers.typeface = typeface
        numbers.textSize = textSize
        numbers.textAlign = Paint.Align.RIGHT
        setScroller(scroller)
        fitGutter()
        setText(code)
        setSelection(selection.start.coerceIn(0, code.length), selection.end.coerceIn(0, code.length))
        filters = arrayOf(InputFilter { typed, start, end, before, at, _ -> if (replaying) null else CodeInput.typed(typed.subSequence(start, end), before, at) })
        addTextChangedListener(Changes())
        listening = true
    }

    /** Colors the code: its tokens and its problems, each once they are found in the code as it stands. */
    fun show(highlighted: Highlighted?, checked: Checked, palette: Palette) {
        if (palette != this.palette) {
            this.palette = palette
            setTextColor(palette.ink.toArgb())
            setHintTextColor(palette.inkFaint.toArgb())
            highlightColor = palette.accentSoft.toArgb()
            numbers.color = palette.inkFaint.toArgb()
            for (mark in arrayOf(textCursorDrawable, textSelectHandle, textSelectHandleLeft, textSelectHandleRight)) mark?.setTint(palette.accent.toArgb())
        } else if (highlighted === this.highlighted && checked === this.checked) {
            return
        }
        this.highlighted = highlighted
        this.checked = checked
        colored = IntRange.EMPTY
        invalidate()
    }

    /** Puts [with] in place of [from] to [to] and the caret at [caret]. */
    fun replace(from: Int, to: Int, with: String, caret: Int = from + with.length) {
        text.replace(from, to, with)
        setSelection(caret)
    }

    fun select(range: TextRange) {
        requestFocus()
        setSelection(range.start, range.end)
    }

    fun undo() = replay(history.undo())

    fun redo() = replay(history.redo())

    private fun replay(edit: Edit?) {
        if (edit == null) return
        clearComposingText()
        replaying = true
        replace(edit.at, edit.at + edit.removed.length, edit.added)
        replaying = false
    }

    override fun onSelectionChanged(start: Int, end: Int) {
        super.onSelectionChanged(start, end)
        if (listening) selected = TextRange(start, end)
    }

    /** The keyboard's own undo and redo take the same steps as those of the screen, and code is pasted without its looks. */
    override fun onTextContextMenuItem(id: Int): Boolean {
        when (id) {
            android.R.id.undo -> undo()
            android.R.id.redo -> redo()
            android.R.id.paste -> return super.onTextContextMenuItem(android.R.id.pasteAsPlainText)
            else -> return super.onTextContextMenuItem(id)
        }
        return true
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) scroller.forceFinished(true)
        flings.onTouchEvent(event)
        return super.onTouchEvent(event)
    }

    /** The caret stays in sight as the keyboard takes its room. */
    override fun onSizeChanged(width: Int, height: Int, oldWidth: Int, oldHeight: Int) {
        super.onSizeChanged(width, height, oldWidth, oldHeight)
        if (isFocused) post { bringPointIntoView(selectionEnd) }
    }

    override fun computeScroll() {
        super.computeScroll()
        if (listening) color()
    }

    private fun color() {
        val lines = layout ?: return
        val palette = palette ?: return
        val start = lines.getLineStart(lines.getLineForVertical(scrollY - paddingTop))
        val end = lines.getLineEnd(lines.getLineForVertical(scrollY - paddingTop + height))
        if (start >= colored.first && end <= colored.last) return
        val around = end - start + 1
        val sight = start - around..end + around
        colored = sight
        // What was found before the last edit no longer fits the code; what lies on the code moves along with it meanwhile.
        highlighted?.takeIf { it.text == code }?.let { lay(tokens, sight, palette, it.spans, emptyList()) }
        checked?.takeIf { it.text == code }?.let { lay(problems, sight, palette, emptyList(), it.problems) }
    }

    private fun lay(on: MutableList<Ink>, sight: IntRange, palette: Palette, spans: List<Span>, problems: List<Diagnostic>) {
        on.forEach(text::removeSpan)
        on.clear()
        Highlighter.styles(text, spans, problems, palette, sight) { style, start, end ->
            on += Ink(style).also { text.setSpan(it, start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE) }
        }
    }

    private fun fitGutter() {
        val needed = (breaks.all + 1).toString().length.coerceAtLeast(2)
        if (needed == digits) return
        digits = needed
        with(density) {
            val gutter = Gutter((numbers.measureText("0") * digits).toDp())
            numbersEnd = gutter.numbersEnd.toPx()
            setPadding(gutter.codeStart.roundToPx(), Spacing.codeTop.roundToPx(), Spacing.codeEnd.roundToPx(), Spacing.codeBottom.roundToPx())
        }
    }

    // Android leaves the room below the last line empty all along; while it draws there is none, so the code runs to the end.
    override fun getExtendedPaddingBottom(): Int = if (drawing) 0 else super.getExtendedPaddingBottom()

    override fun onDraw(canvas: Canvas) {
        drawing = true
        super.onDraw(canvas)
        drawing = false
        val lines = layout ?: return
        for (line in lines.getLineForVertical(scrollY - paddingTop)..lines.getLineForVertical(scrollY - paddingTop + height)) {
            val start = lines.getLineStart(line)
            // Where a long line wraps on, there is no number.
            if (start > 0 && text[start - 1] != '\n') continue
            canvas.drawText("${breaks.before(start) + 1}", numbersEnd, (paddingTop + lines.getLineBaseline(line)).toFloat(), numbers)
        }
    }

    private inner class Changes : TextWatcher {
        private var removed = ""

        override fun beforeTextChanged(text: CharSequence, start: Int, count: Int, after: Int) {
            removed = text.substring(start, start + count)
        }

        override fun onTextChanged(text: CharSequence, start: Int, before: Int, count: Int) {
            val edit = Edit(start, removed, text.substring(start, start + count))
            if (!replaying) history.record(edit)
            breaks.follow(edit)
        }

        override fun afterTextChanged(text: Editable) {
            code = text.toString()
            canUndo = history.canUndo
            canRedo = history.canRedo
            fitGutter()
        }
    }
}

/** Counts the line breaks of [text] up to a place, going on from the last place it was asked about, as scrolling asks step by step. */
internal class LineBreaks(var all: Int, private val text: () -> CharSequence) {
    private var at = 0
    private var count = 0

    fun before(place: Int): Int {
        val text = text()
        while (at < place) if (text[at++] == '\n') count++
        while (at > place) if (text[--at] == '\n') count--
        return count
    }

    /** Takes in [edit], which has just changed the text. */
    fun follow(edit: Edit) {
        val more = edit.added.count { it == '\n' } - edit.removed.count { it == '\n' }
        all += more
        if (edit.at >= at) return
        if (edit.at + edit.removed.length <= at) {
            at += edit.added.length - edit.removed.length
            count += more
        } else {
            at = 0
            count = 0
        }
    }
}

/** A look that changes nothing about the layout: in a monospace font a bold letter is as wide as a regular one. */
private class Ink(private val style: SpanStyle) : CharacterStyle(), UpdateAppearance {
    override fun updateDrawState(paint: TextPaint) {
        if (style.color.isSpecified) paint.color = style.color.toArgb()
        if (style.background.isSpecified) paint.bgColor = style.background.toArgb()
        style.fontWeight?.let { paint.typeface = Typeface.create(paint.typeface, it.weight, false) }
        if (style.textDecoration != null) paint.isUnderlineText = true
    }
}
