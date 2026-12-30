package io.github.hazymorning.malu.ui.editor

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.text.Editable
import android.text.InputFilter
import android.text.InputType
import android.text.Layout
import android.text.Spanned
import android.text.TextPaint
import android.text.TextWatcher
import android.text.style.CharacterStyle
import android.text.style.LeadingMarginSpan
import android.text.style.UpdateAppearance
import android.text.style.UpdateLayout
import android.util.TypedValue
import android.view.GestureDetector
import android.view.Gravity
import android.view.InputDevice
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.inputmethod.EditorInfo
import android.view.textclassifier.TextClassifier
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
 *
 * Only a tap, a key or a handle moves the caret. Android's field also moves it along with a finger that scrolls a little
 * askew, so the field scrolls by itself.
 */
@SuppressLint("ViewConstructor", "AppCompatCustomView")
internal class CodeField(context: Context, code: String, selection: TextRange) : EditText(context) {
    var code by mutableStateOf(code)
        private set
    var selected by mutableStateOf(selection)
        private set
    var canUndo by mutableStateOf(false)
        private set
    var canRedo by mutableStateOf(false)
        private set

    val lines: Int get() = breaks.all + 1

    private val density = Density(context)
    private val history = History()
    private val breaks = LineBreaks(code.count { it == '\n' }) { text }
    private val numbers = TextPaint(Paint.ANTI_ALIAS_FLAG)
    private var numbersEnd = 0f
    private var digits = 0
    private var columns = 0
    private var drawing = false

    private var palette: Palette? = null
    private var highlighted: Highlighted? = null
    private var checked: Checked? = null
    private var found: Found? = null
    private val tokens = Inks(priority = 2)
    private val problems = Inks(priority = 1)
    private val places = Inks(priority = 0)
    private var colored = IntRange.EMPTY
    private val activeLine = Paint()

    private val scroller = Scroller(context)
    private val slop = ViewConfiguration.get(context).scaledTouchSlop.toFloat()
    private var scrolling = false
    private var selecting = false
    private var stopping = false
    private var rest = 0f

    /** What the app selected, until someone selects or types something else. */
    private var revealed: TextRange? = null

    /** Whether someone scrolled on from what is selected. The code then stays there, also as the keyboard or the preview comes and goes. */
    private var away = false
    private val gestures = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onScroll(from: MotionEvent?, to: MotionEvent, distanceX: Float, distanceY: Float): Boolean {
            // The first step holds the way a finger takes before it counts as moving, and all it went on meanwhile.
            rest += if (scrolling) distanceY else distanceY - distanceY.coerceIn(-slop, slop)
            scrolling = true
            val step = rest.toInt()
            rest -= step
            scrollTo(0, (scrollY + step).coerceIn(0, furthest()))
            return true
        }

        override fun onFling(from: MotionEvent?, to: MotionEvent, velocityX: Float, velocityY: Float): Boolean {
            if (!scrolling) return false
            scroller.fling(0, scrollY, 0, -velocityY.toInt(), 0, 0, 0, furthest())
            invalidate()
            return true
        }
    }).apply {
        // It would not see a finger move that it takes for a long touch, as one that comes late while the app is busy, or for
        // a second tap, as one that stops the code and goes on at once.
        setIsLongpressEnabled(false)
        setOnDoubleTapListener(null)
    }

    // The constructor of a text field already reports changes, before anything here is there to take them.
    private var listening = false

    /** The app puts code in as it is, with nothing typed about it to complete; what undo brings back is no step of its own. */
    private var verbatim = false
    private var replaying = false

    init {
        background = null
        gravity = Gravity.TOP
        // Nobody completes, corrects or spell-checks code. Some keyboards leave a field alone only when it is one for
        // readable passwords: in any other they send the word at the caret again with each letter.
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or
            InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
        imeOptions = EditorInfo.IME_FLAG_NO_FULLSCREEN
        setTextClassifier(TextClassifier.NO_OP)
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
        filters = arrayOf(InputFilter { typed, start, end, before, at, _ -> if (verbatim) null else CodeInput.typed(typed.subSequence(start, end), before, at) })
        addTextChangedListener(Changes())
        listening = true
    }

    fun show(highlighted: Highlighted?, checked: Checked, found: Found?, palette: Palette) {
        if (palette != this.palette) {
            this.palette = palette
            setTextColor(palette.ink.toArgb())
            setHintTextColor(palette.inkFaint.toArgb())
            highlightColor = palette.accentSoft.toArgb()
            activeLine.color = palette.sunken.toArgb()
            for (mark in arrayOf(textCursorDrawable, textSelectHandle, textSelectHandleLeft, textSelectHandleRight)) mark?.setTint(palette.accent.toArgb())
        } else if (highlighted === this.highlighted && checked === this.checked && found == this.found) {
            return
        }
        this.highlighted = highlighted
        this.checked = checked
        this.found = found
        colored = IntRange.EMPTY
        invalidate()
    }

    fun replace(from: Int, to: Int, with: String, caret: Int = from + with.length) = apply(Rewrite(from, to, with, TextRange(caret)))

    fun apply(rewrite: Rewrite) {
        clearComposingText()
        verbatim = true
        text.replace(rewrite.from, rewrite.to, rewrite.with)
        verbatim = false
        setSelection(rewrite.selected.start, rewrite.selected.end)
    }

    /** Selects [range] and brings it into sight; of one longer than the screen, the start. */
    fun reveal(range: TextRange) {
        revealed = null
        setSelection(range.min.coerceAtMost(length()), range.max.coerceAtMost(length()))
        revealed = selected
        away = false
        post { revealed?.let(::bringIntoSight) }
    }

    private fun topOf(range: TextRange, lines: Layout): Int = paddingTop + lines.getLineTop(lines.getLineForOffset(range.min))

    private fun bottomOf(range: TextRange, lines: Layout): Int = paddingTop + lines.getLineBottom(lines.getLineForOffset(range.max))

    private fun bringIntoSight(range: TextRange) {
        val lines = layout ?: return
        val top = topOf(range, lines)
        val bottom = bottomOf(range, lines)
        val inSight = top < scrollY + height && bottom > scrollY
        val to = when {
            inSight && (bottom - top > height || (top >= scrollY && bottom <= scrollY + height)) -> return
            // From far away it comes with some of what stands before it.
            !inSight -> top - height / 4
            top < scrollY -> top - lineHeight
            else -> bottom + lineHeight - height
        }
        scroller.forceFinished(true)
        scrollTo(0, to.coerceIn(0, furthest()))
    }

    /** Android calls this whenever it measures the field, and would go to the end of a selection, which can lie far from where it starts. */
    override fun bringPointIntoView(offset: Int): Boolean {
        if (away) return false
        val range = revealed ?: return super.bringPointIntoView(offset)
        bringIntoSight(range)
        return true
    }

    fun select(range: TextRange) {
        requestFocus()
        reveal(range)
    }

    fun step(by: Int) {
        requestFocus()
        setSelection((selectionEnd + by).coerceIn(0, length()))
    }

    private fun furthest(): Int = ((layout?.height ?: 0) + paddingTop + paddingBottom - height).coerceAtLeast(0)

    fun undo() = replay(history.undo())

    fun redo() = replay(history.redo())

    private fun replay(edit: Edit?) {
        if (edit == null) return
        replaying = true
        replace(edit.at, edit.at + edit.removed.length, edit.added)
        replaying = false
    }

    override fun onSelectionChanged(start: Int, end: Int) {
        super.onSelectionChanged(start, end)
        if (!listening) return
        selected = TextRange(start, end)
        if (selected != revealed) revealed = null
        away = false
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
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            // A finger that stops the code where it is does not tap on it.
            stopping = !scroller.isFinished
            scroller.forceFinished(true)
            scrolling = false
            selecting = event.isFromSource(InputDevice.SOURCE_MOUSE)
            rest = 0f
        }
        if (selecting) return super.onTouchEvent(event)
        val before = scrolling
        gestures.onTouchEvent(event)
        if (stopping || before) return true
        if (scrolling) event.action = MotionEvent.ACTION_CANCEL
        // Of a finger on its way the field hears nothing, as it would take the caret along.
        if (event.actionMasked == MotionEvent.ACTION_MOVE) return true
        val last = selected
        val taken = super.onTouchEvent(event)
        // The second of two taps selects a word as it comes down, and more of them as it goes on.
        if (event.actionMasked == MotionEvent.ACTION_DOWN) selecting = selected != last && !selected.collapsed
        return taken
    }

    /** A finger that stays selects a word, and more of them as it goes on. */
    override fun performLongClick(): Boolean {
        selecting = true
        return super.performLongClick()
    }

    /** What is in sight of the selection stays in sight as the keyboard takes its room. */
    override fun onSizeChanged(width: Int, height: Int, oldWidth: Int, oldHeight: Int) {
        super.onSizeChanged(width, height, oldWidth, oldHeight)
        when {
            away -> scrollTo(0, scrollY.coerceAtMost(furthest()))
            isFocused || found != null -> post {
                away = false
                bringPointIntoView(selectionEnd)
            }
        }
    }

    override fun computeScroll() {
        super.computeScroll()
        if (!listening) return
        color()
        val lines = layout ?: return
        val range = revealed ?: TextRange(selectionEnd)
        away = topOf(range, lines) >= scrollY + height || bottomOf(range, lines) <= scrollY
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
        highlighted?.takeIf { it.text == code }?.let { now -> tokens.lay { Highlighter.tokens(text, now.spans, palette, sight, it) } }
        checked?.takeIf { it.text == code }?.let { now -> problems.lay { Highlighter.problems(text, now.problems, palette, sight, it) } }
        if (found == null || found?.text == code) places.lay { found?.styles(palette, sight, it) }
    }

    /** Looks on the code of which a new set takes the place of the last one: what stays is left as it is. */
    private inner class Inks(private val priority: Int) {
        private var on = emptyList<Ink>()

        fun lay(looks: (add: (SpanStyle, Int, Int) -> Unit) -> Unit) {
            val before = on.groupByTo(HashMap()) { Triple(text.getSpanStart(it), text.getSpanEnd(it), it.style) }
            on = buildList {
                looks { style, start, end ->
                    add(before[Triple(start, end, style)]?.removeLastOrNull() ?: Ink(style).also {
                        text.setSpan(it, start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE or (priority shl Spanned.SPAN_PRIORITY_SHIFT))
                    })
                }
            }
            before.values.forEach { it.forEach(text::removeSpan) }
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val room = MeasureSpec.getSize(widthMeasureSpec) - paddingLeft - paddingRight
        val fits = (room / numbers.measureText("0")).toInt()
        if (fits != columns) {
            columns = fits
            hang(0, code.length)
        }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }

    /**
     * Where a line is too long for the screen, what wraps on starts below its words, a step further in. Such a margin does not
     * tell the layout about itself, as Android would then lay out every line that a key moves on; a line that gets or loses
     * one is laid out again by hand.
     */
    private fun hang(from: Int, to: Int) {
        var start = from
        while (start <= to && start < code.length) {
            val end = code.indexOfOrEnd("\n", start)
            val indent = code.skipWhile(start, end) { it == ' ' } - start + CodeInput.INDENT.length
            val margin = if (end - start > columns && indent < columns / 2) (numbers.measureText("0") * indent).toInt() else 0
            val before = text.getSpans(start, end, Hanging::class.java)
            if (before.singleOrNull()?.takeIf { it.margin == margin && text.getSpanStart(it) == start && text.getSpanEnd(it) == end } == null &&
                (margin > 0 || before.isNotEmpty())
            ) {
                before.forEach(text::removeSpan)
                if (margin > 0) text.setSpan(Hanging(margin), start, end, Spanned.SPAN_INCLUSIVE_INCLUSIVE)
                if (layout != null) {
                    text.setSpan(Relayout, start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    text.removeSpan(Relayout)
                }
            }
            start = end + 1
        }
    }

    private fun fitGutter() {
        val needed = lines.toString().length.coerceAtLeast(2)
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
        val active = drawActiveLine(canvas)
        drawing = true
        super.onDraw(canvas)
        drawing = false
        val lines = layout ?: return
        val palette = palette ?: return
        for (line in lines.getLineForVertical(scrollY - paddingTop)..lines.getLineForVertical(scrollY - paddingTop + height)) {
            val start = lines.getLineStart(line)
            // Where a long line wraps on, there is no number.
            if (start > 0 && text[start - 1] != '\n') continue
            numbers.color = (if (line == active) palette.ink else palette.inkFaint).toArgb()
            canvas.drawText("${breaks.before(start) + 1}", numbersEnd, (paddingTop + lines.getLineBaseline(line)).toFloat(), numbers)
        }
    }

    /** Lays a tone under the line of the caret, and returns the first row of that line. */
    private fun drawActiveLine(canvas: Canvas): Int {
        val lines = layout ?: return -1
        if (selectionStart != selectionEnd || (!isFocused && found == null)) return -1
        val line = Lines.touched(text, TextRange(selectionStart))
        val first = lines.getLineForOffset(line.min)
        val top = (paddingTop + lines.getLineTop(first)).toFloat()
        canvas.drawRect(0f, top, width.toFloat(), (paddingTop + lines.getLineBottom(lines.getLineForOffset(line.max))).toFloat(), activeLine)
        return first
    }

    private inner class Changes : TextWatcher {
        private var removed = ""
        private var changed = TextRange.Zero

        override fun beforeTextChanged(text: CharSequence, start: Int, count: Int, after: Int) {
            removed = text.substring(start, start + count)
        }

        override fun onTextChanged(text: CharSequence, start: Int, before: Int, count: Int) {
            val edit = Edit(start, removed, text.substring(start, start + count))
            if (!replaying) history.record(edit)
            breaks.follow(edit)
            changed = TextRange(start, start + count)
        }

        override fun afterTextChanged(text: Editable) {
            code = text.toString()
            canUndo = history.canUndo
            canRedo = history.canRedo
            if (columns > 0) Lines.touched(code, changed).let { hang(it.min, it.max) }
            fitGutter()
        }
    }
}

internal class LineBreaks(var all: Int, private val text: () -> CharSequence) {
    private var at = 0
    private var count = 0

    fun before(place: Int): Int {
        val text = text()
        while (at < place) if (text[at++] == '\n') count++
        while (at > place) if (text[--at] == '\n') count--
        return count
    }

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

private object Relayout : UpdateLayout

private class Hanging(val margin: Int) : LeadingMarginSpan {
    override fun getLeadingMargin(first: Boolean): Int = if (first) 0 else margin

    override fun drawLeadingMargin(
        canvas: Canvas?, paint: Paint?, x: Int, direction: Int, top: Int, baseline: Int, bottom: Int, text: CharSequence?, start: Int, end: Int,
        first: Boolean, layout: Layout?,
    ) = Unit
}

/** A look that changes nothing about the layout: in a monospace font a bold letter is as wide as a regular one. */
private class Ink(val style: SpanStyle) : CharacterStyle(), UpdateAppearance {
    override fun updateDrawState(paint: TextPaint) {
        if (style.color.isSpecified) paint.color = style.color.toArgb()
        if (style.background.isSpecified) paint.bgColor = style.background.toArgb()
        style.fontWeight?.let { paint.typeface = Typeface.create(paint.typeface, it.weight, false) }
        if (style.textDecoration != null) paint.isUnderlineText = true
    }
}
