package io.github.sceneview.demo.demos.internal

import kotlin.math.max

/**
 * Append-only ink, with a fixed four-line framing box so the existing AnswerInk renderer
 * never rescales earlier strokes. Extremely long answers can overflow it.
 *
 * Each line stays centred on the block's middle, the point the phone aimed at: as a word lands,
 * the words already on its line slide left by half its width.
 * Call on one thread (the UI thread in the demo). Complete words alone reach the layout.
 * [HandwritingLayout] still owns glyphs, joins, smoothing, pressure, wrapping and doodles.
 */
internal class IncrementalHandwriting(private val style: HandwritingStyle = HandwritingStyle()) {
    private val unit = style.capHeight / HersheyScriptSimplex.CAP_HEIGHT
    private val lineHeight = style.capHeight * style.lineSpacing
    private val left = -style.blockWidth / 2f
    private val firstBaseline = 1.5f * lineHeight - style.capHeight / 2f
    private val wordStyle = style.copy(minSeconds = 0f, maxSeconds = Float.MAX_VALUE)
    private val pending = StringBuilder()
    private var lines: List<List<String>> = emptyList()
    private val strokes = mutableListOf<InkStroke>()
    private val starts = mutableListOf<Float>()
    private var clock = 0f
    private var separated = true
    private var pendingSeparated = true
    private var complete = false

    /** Where the last line's strokes begin in [strokes], and how far they have slid so far. */
    private var lineStart = 0
    private var lineShift = 0f

    val frameBounds = InkBox(
        left - style.capHeight, -2f * lineHeight - style.capHeight,
        -left + style.capHeight, 2f * lineHeight + style.capHeight,
    )

    fun append(delta: String, elapsedSeconds: Float = 0f): Handwriting {
        check(!complete) { "This answer is already complete" }
        for (raw in delta) {
            val char = HersheyFont.normalize(raw)
            if (char == '*') continue
            // A period after a digit may be a decimal point split across network deltas.
            if (pending.endsWith(".") && pending.length > 1 &&
                pending[pending.lastIndex - 1].isDigit() && !char.isDigit()
            ) release(elapsedSeconds)
            when {
                char.isWhitespace() -> {
                    release(elapsedSeconds)
                    separated = true
                }
                HersheyFont.covers(char) -> {
                    if (pending.isEmpty()) pendingSeparated = separated
                    pending.append(char)
                    separated = false
                    if (char in ",!?;:.)" && !(char == '.' &&
                            pending.length > 1 && pending[pending.lastIndex - 1].isDigit())
                    ) release(elapsedSeconds)
                }
            }
        }
        return snapshot()
    }

    /** Done is the only event that releases the final unterminated word and adds doodles. */
    fun finish(doodle: Doodle, markedPhrase: String, elapsedSeconds: Float = 0f): Handwriting {
        if (complete) return snapshot()
        release(elapsedSeconds)
        complete = true
        val text = lines.flatten().joinToString(" ")
        val phrase = markedPhrase.replace("*", "").trim().split(Regex("\\s+")).joinToString(" ")
        val from = if (phrase.isEmpty()) -1 else text.indexOf(phrase)
        if (from >= 0 && doodle != Doodle.None) {
            var offset = 0
            lines.forEachIndexed { index, line ->
                val lineText = line.joinToString(" ")
                val start = maxOf(from, offset) - offset
                val end = minOf(from + phrase.length, offset + lineText.length) - offset
                if (start < end) {
                    val marked = lineText.substring(0, start) + "*" +
                        lineText.substring(start, end) + "*" + lineText.substring(end)
                    val width = HandwritingLayout.lineWidth(line) * unit
                    val layout = HandwritingLayout.layout(
                        marked, doodle,
                        wordStyle.copy(blockWidth = max(style.blockWidth, width + unit)),
                    )
                    val dy = firstBaseline - index * lineHeight + style.capHeight / 2f
                    val first = layout.strokes.indexOfFirst { it.kind == InkKind.Doodle }
                    if (first >= 0) {
                        val begins = max(clock, elapsedSeconds) + style.doodlePause
                        for (i in first until layout.strokes.size) {
                            addStroke(layout.strokes[i], 0f, dy, begins + layout.starts[i] - layout.starts[first])
                        }
                    }
                }
                offset += lineText.length + 1
            }
        }
        return snapshot()
    }

    fun snapshot(): Handwriting = Handwriting(
        lines = lines,
        strokes = strokes.toList(),
        starts = starts.toFloatArray(),
        bounds = frameBounds,
        textBounds = frameBounds,
    )

    private fun release(elapsed: Float) {
        if (pending.isEmpty()) return
        val word = pending.toString()
        pending.clear()
        val previousLine = lines.lastIndex
        val continuation = !pendingSeparated && lines.isNotEmpty()
        val x = if (continuation) {
            // Punctuation may release before whitespace arrives. Further punctuation or letters
            // attach to that same word, even if it overflows the line.
            val line = lines.last()
            lines = lines.dropLast(1) + listOf(line.dropLast(1) + (line.last() + word))
            HandwritingLayout.lineWidth(line) + HersheyFont.LETTER_GAP
        } else {
            // Ask the existing wrapper whether the word fits, but never rewrap old words
            // (a punctuation continuation may have made their line overflow).
            val tail = lines.lastOrNull().orEmpty() + word
            val fits = HandwritingLayout.wrap(tail, style.blockWidth / unit).size == 1
            lines = if (fits) lines.dropLast(1) + listOf(tail) else lines + listOf(listOf(word))
            val before = lines.last().dropLast(1)
            if (before.isEmpty()) 0f else HandwritingLayout.lineWidth(before) + HersheyFont.SPACE_ADVANCE
        }
        val lineIndex = lines.lastIndex
        if (lineIndex > previousLine) {
            lineStart = strokes.size
            lineShift = 0f
        }
        // The line starts half its width left of the middle; the words already written on it
        // slide by however much further that is.
        val shift = -HandwritingLayout.lineWidth(lines.last()) * unit / 2f - left
        slideLine(shift - lineShift)
        lineShift = shift
        val layout = HandwritingLayout.layout(word, style = wordStyle)
        val dx = left + lineShift + x * unit + HandwritingLayout.wordWidth(word) * unit / 2f
        val dy = firstBaseline - lineIndex * lineHeight + style.capHeight / 2f
        val gap = when {
            strokes.isEmpty() || continuation -> 0f
            lineIndex > previousLine -> style.lineGap
            else -> style.wordGap
        }
        val begins = max(clock, elapsed) + gap
        layout.strokes.forEachIndexed { index, stroke ->
            addStroke(stroke, dx, dy, begins + layout.starts[index])
        }
    }

    /** Moves the strokes already on the last line by [dx] across, keeping their ids and timing. */
    private fun slideLine(dx: Float) {
        if (dx == 0f) return
        for (i in lineStart until strokes.size) strokes[i] = strokes[i].movedBy(dx, 0f)
    }

    private fun addStroke(stroke: InkStroke, dx: Float, dy: Float, start: Float) {
        strokes += stroke.movedBy(dx, dy, id = strokes.size)
        starts += start
        clock = start + stroke.duration
    }
}

/** UI-thread collector state: a replacement after Failed gets fresh ink, never mixed text. */
internal class AskStreamingInk {
    private var writing = IncrementalHandwriting()
    var failureReason: String? = null
        private set

    fun accept(chunk: AnswerChunk, elapsedSeconds: Float): Handwriting = when (chunk) {
        is AnswerChunk.Text -> {
            if (failureReason != null) writing = IncrementalHandwriting()
            failureReason = null
            writing.append(chunk.delta, elapsedSeconds)
        }
        is AnswerChunk.Done -> writing.finish(chunk.doodle, chunk.emphasis, elapsedSeconds)
        is AnswerChunk.Failed -> {
            failureReason = chunk.reason
            writing.snapshot()
        }
    }

    fun snapshot(): Handwriting = writing.snapshot()
}
