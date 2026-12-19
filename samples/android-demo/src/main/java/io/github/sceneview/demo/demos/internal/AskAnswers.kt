package io.github.sceneview.demo.demos.internal

import java.util.Locale
import java.text.Normalizer
import io.github.sceneview.demo.R
import io.github.sceneview.demo.common.DemoStrings
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * An answer to write in the room.
 *
 * @param text   Short enough for one or two handwritten lines. Words wrapped in `*asterisks*`
 *               are what [doodle] marks.
 * @param doodle The hand-drawn mark made once the words are written.
 * @param plan   A drawing laid out in the room itself — lines on a wall, a footprint on the
 *               floor — drawn instead of the floating block. [text] then says in words what the
 *               drawing says (the note, the verdict).
 * @param reply  The answer as said in the conversation on screen, in full sentences; by
 *               default [text] without its marks.
 */
internal data class AskAnswer(
    val text: String,
    val doodle: Doodle,
    val plan: DrawingPlan? = null,
    val reply: String = text.replace("*", ""),
) {
    override fun toString(): String = "AskAnswer(textLength=${text.length}, replyLength=${reply.length})"
}

/** What the room tells the answer, read from ARCore when the question is asked. */
internal data class AskContext(
    /** Distance from the phone to the surface it points at, in metres, if one was hit. */
    val distanceAheadMeters: Float? = null,
    /** The wall ahead, the floor, the room either side of a sofa: for answers drawn in the room. */
    val room: AskRoom? = null,
)

/**
 * Where answers come from.
 *
 * The prototype answers from [ScriptedAnswerProvider], on the phone, with no network. A
 * server-side model is meant to slot in here: an implementation that posts the question (and
 * [AskContext]) to a backend that holds the key, and returns its short reply with an
 * emphasised phrase and a doodle. The app never holds a model key.
 */
internal fun interface AnswerProvider {
    suspend fun answer(question: String, context: AskContext): AskAnswer
}

/**
 * Fixed, playful answers to a handful of questions, picked by fuzzy keyword match so a
 * transcript that is slightly off still lands on the right one.
 */
internal object ScriptedAnswerProvider {

    /**
     * One scripted answer and the words that call it. A question scores one point per
     * keyword group it contains (any spelling in the group, give or take a typo), and only
     * counts for a script if it contains the first group, the topic itself. The highest
     * score at or above [minScore] wins.
     */
    internal class Script(
        val id: String,
        val keywords: List<Set<String>>,
        val minScore: Int,
        val answer: (AskContext, DemoStrings) -> AskAnswer,
    )

    internal val SCRIPTS: List<Script> = listOf(
        Script(
            id = "best-sdk",
            keywords = listOf(
                setOf("meilleur", "meilleure", "best", "greatest", "favorite", "favourite", "top", "coolest"),
                setOf("sdk", "library", "framework", "engine", "toolkit"),
                setOf("ar", "augmented", "3d"),
            ),
            minScore = 2,
        ) { _, strings -> AskAnswer(strings.get(R.string.ask_script_sdk), Doodle.Circle) },
        Script(
            id = "sceneview",
            keywords = listOf(
                setOf("sceneview", "scene"),
                setOf("view", "you", "this", "app"),
                setOf("quoi", "que", "what", "who"),
            ),
            minScore = 2,
        ) { _, strings -> AskAnswer(strings.get(R.string.ask_script_kit), Doodle.Arrow) },
        Script(
            id = "wall",
            keywords = listOf(
                setOf("quelle", "loin", "far", "distance", "close", "meters", "metres", "away"),
                setOf("mur", "porte", "fenetre", "wall", "that", "door", "window"),
            ),
            minScore = 2,
        ) { context, strings -> wallAnswer(context.distanceAheadMeters, strings) },
        Script(
            id = "hang",
            keywords = listOf(
                setOf("accrocher", "tableau", "cadre", "hang", "hanging", "picture", "frame", "painting", "print", "poster"),
                setOf("ou", "hauteur", "where", "should", "wall", "high", "height", "put"),
            ),
            minScore = 1,
        ) { context, strings -> hangAnswer(context.room, strings) },
        Script(
            id = "sofa",
            keywords = listOf(
                setOf("canape", "tient", "sofa", "couch", "settee", "fit", "fits"),
                setOf("ici", "place", "here", "space", "room", "enough", "will", "would", "does"),
            ),
            minScore = 1,
        ) { context, strings -> sofaAnswer(context.room, strings) },
        Script(
            id = "radiator",
            keywords = listOf(
                setOf("purger", "bleed", "bleeding", "radiator", "radiators", "purge", "radiateur"),
                setOf("how", "do", "should", "this"),
            ),
            minScore = 1,
        ) { context, strings -> radiatorAnswer(context.room, strings) },
        Script(
            id = "cook",
            keywords = listOf(
                setOf("cuisiner", "manger", "cook", "cooking", "dinner", "eat", "food", "recipe", "meal"),
                setOf("tonight", "today", "evening", "should"),
            ),
            minScore = 1,
        ) { _, strings -> AskAnswer(strings.get(R.string.ask_script_pasta), Doodle.Underline) },
        Script(
            id = "weather",
            keywords = listOf(
                setOf("temps", "meteo", "weather", "rain", "raining", "sunny", "umbrella", "cold", "forecast", "temperature"),
                setOf("today", "tomorrow", "outside", "will", "need", "like"),
            ),
            minScore = 1,
        ) { _, strings -> AskAnswer(strings.get(R.string.ask_script_sky), Doodle.Underline, reply = strings.get(R.string.ask_script_sky_reply)) },
        Script(
            id = "foosball",
            keywords = listOf(
                setOf("baby", "foosball", "fussball", "babyfoot", "foos"),
                setOf("winning", "win", "winner", "score", "who", "whos"),
            ),
            minScore = 1,
        ) { _, strings -> AskAnswer(strings.get(R.string.ask_script_win), Doodle.Circle) },
        Script(
            id = "lawn",
            keywords = listOf(
                setOf("tondre", "pelouse", "lawn", "grass", "mow", "mowing"),
                setOf("should", "today", "cut"),
            ),
            minScore = 1,
        ) { _, strings -> AskAnswer(strings.get(R.string.ask_script_lawn), Doodle.Underline) },
        Script(
            id = "keys",
            keywords = listOf(
                setOf("cles", "keys", "key"),
                setOf("where", "leave", "left", "lost", "find"),
            ),
            minScore = 1,
        ) { _, strings -> AskAnswer(strings.get(R.string.ask_script_keys), Doodle.Arrow) },
        Script(
            id = "paris",
            keywords = listOf(
                setOf("haut", "grand", "tallest", "highest", "tall", "high", "biggest"),
                setOf("building", "tower", "monument"),
                setOf("paris", "france"),
            ),
            minScore = 2,
        ) { _, strings -> AskAnswer(strings.get(R.string.ask_script_eiffel, formatMeasureLength(330f, strings.locale)), Doodle.Arrow) },
    )

    /** The questions the example button asks, in turn: one per script. */
    internal fun examples(strings: DemoStrings): List<String> = listOf(
        strings.get(R.string.ask_example_0),
        strings.get(R.string.ask_example_1),
        strings.get(R.string.ask_example_2),
        strings.get(R.string.ask_example_3),
        strings.get(R.string.ask_example_4),
        strings.get(R.string.ask_example_5),
        strings.get(R.string.ask_example_6),
        strings.get(R.string.ask_example_7),
        strings.get(R.string.ask_example_8),
        strings.get(R.string.ask_example_9),
        strings.get(R.string.ask_example_10, SofaFit.lengthLabel(strings)),
        strings.get(R.string.ask_example_11),
    )

    /** For anything the script does not know. */
    internal fun fallback(strings: DemoStrings) = AskAnswer(strings.get(R.string.ask_script_fallback), Doodle.Underline, reply = strings.get(R.string.ask_script_fallback_reply))

    fun provider(strings: DemoStrings): AnswerProvider = AnswerProvider { question, context ->
        answer(question, context, strings)
    }

    suspend fun answer(question: String, context: AskContext, strings: DemoStrings): AskAnswer =
        match(question)?.answer?.invoke(context, strings) ?: fallback(strings)

    /** The script [question] calls, or `null` when none scores enough. */
    internal fun match(question: String): Script? {
        val words = tokens(question)
        if (words.isEmpty()) return null
        fun heard(group: Set<String>) = group.any { key -> words.any { fuzzyEquals(it, key) } }
        return SCRIPTS
            .filter { script -> heard(script.keywords.first()) }
            .map { script -> script to script.keywords.count(::heard) }
            .filter { (script, score) -> score >= script.minScore }
            // Ties go to the script listed first: the specific ones come before the broad ones.
            .maxWithOrNull(compareBy<Pair<Script, Int>> { it.second }.thenByDescending { SCRIPTS.indexOf(it.first) })
            ?.first
    }

    internal fun tokens(text: String): List<String> =
        Normalizer.normalize(text.lowercase(Locale.ROOT), Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"), "")
            .replace("'", "")
            .split(Regex("[^\\p{L}\\p{N}]+"))
            .filter { it.isNotBlank() }

    /**
     * Same word, give or take what a speech transcript gets wrong: one edit for a word of
     * five letters or more, two from nine. Short words must match exactly.
     */
    internal fun fuzzyEquals(heard: String, keyword: String): Boolean {
        if (heard == keyword) return true
        val longest = max(heard.length, keyword.length)
        val allowed = when {
            longest >= 9 -> 2
            longest >= 5 -> 1
            else -> 0
        }
        return allowed > 0 && editDistance(heard, keyword, allowed) <= allowed
    }

    /** Levenshtein distance, giving up once it is past [limit]. */
    internal fun editDistance(a: String, b: String, limit: Int = Int.MAX_VALUE): Int {
        if (kotlin.math.abs(a.length - b.length) > limit) return limit + 1
        var previous = IntArray(b.length + 1) { it }
        var current = IntArray(b.length + 1)
        for (i in 1..a.length) {
            current[0] = i
            var rowMin = current[0]
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                current[j] = min(min(current[j - 1] + 1, previous[j] + 1), previous[j - 1] + cost)
                rowMin = min(rowMin, current[j])
            }
            if (rowMin > limit) return limit + 1
            val swap = previous
            previous = current
            current = swap
        }
        return previous[b.length]
    }

    /**
     * "About 8 ft away!" from what ARCore measured, with an arrow down to the spot it
     * measured; a round guess, circled, when it measured nothing.
     */
    internal fun wallAnswer(distance: Float?, strings: DemoStrings): AskAnswer {
        val metres = distance?.takeIf { it in MIN_DISTANCE..MAX_DISTANCE }
        return if (metres == null) {
            AskAnswer(strings.get(R.string.ask_script_point_wall), Doodle.Underline, reply = strings.get(R.string.ask_script_no_distance))
        } else {
            val shown = when (MeasureUnitSystem.forLocale(strings.locale)) {
                MeasureUnitSystem.Imperial -> wholeFeet(metres.toDouble())
                MeasureUnitSystem.Metric -> {
                    val halves = (metres * 2f).roundToInt().coerceAtLeast(1)
                    formatMeasureLength(halves / 2f, strings.locale)
                }
            }
            AskAnswer(strings.get(R.string.ask_script_distance, shown), Doodle.Pointer, reply = strings.get(R.string.ask_script_distance_reply, shown))
        }
    }

    /**
     * A level line at eye level on the wall ahead, its nails and a note, drawn on the wall ARCore
     * found. With no wall to draw on, it says so.
     */
    internal fun hangAnswer(room: AskRoom?, strings: DemoStrings): AskAnswer {
        val wall = room?.wall ?: return AskAnswer(strings.get(R.string.ask_script_point_wall), Doodle.Underline)
        return AskAnswer(
            HangPicture.note(strings), Doodle.Underline, HangPicture.plan(wall, room.floor.y, strings = strings),
            reply = strings.get(R.string.ask_script_hang_reply, HangPicture.heightLabel(strings),
                formatMeasureLength(HangPicture.NAIL_SPACING, strings.locale)),
        )
    }

    /**
     * A sofa's footprint on the floor ahead and whether it fits, from what ARCore hit either side
     * of it. Nothing hit (and the QA stage, which measures nothing) gets "Lots of room": never a
     * number that was not measured.
     */
    internal fun sofaAnswer(room: AskRoom?, strings: DemoStrings): AskAnswer {
        val spot = room?.sofa ?: return AskAnswer(strings.get(R.string.ask_script_point_floor), Doodle.Underline)
        val verdict = SofaFit.verdict(spot.left, spot.right, strings)
        val measured = spot.left != null || spot.right != null
        return AskAnswer(
            verdict, Doodle.Underline, SofaFit.plan(spot, room.heading, strings = strings),
            reply = strings.get(R.string.ask_script_sofa_reply, verdict.replace("*", ""),
                SofaFit.lengthLabel(strings), SofaFit.depthLabel(strings)) + if (measured) "" else strings.get(R.string.ask_script_sofa_unmeasured),
        )
    }

    /**
     * A circle round the bleed screw the phone is centred on, a quarter-turn arrow and the four
     * steps. With nothing hit at the centre of the screen, it asks for the screw.
     */
    internal fun radiatorAnswer(room: AskRoom?, strings: DemoStrings): AskAnswer {
        val spot = room?.wall ?: return AskAnswer(strings.get(R.string.ask_script_point_screw), Doodle.Underline)
        return AskAnswer(
            strings.get(R.string.ask_script_quarter), Doodle.Underline, RadiatorBleed.plan(spot, room.camera, strings = strings),
            reply = strings.get(R.string.ask_script_radiator_reply),
        )
    }

    private const val MIN_DISTANCE = 0.3f
    private const val MAX_DISTANCE = 30f
}
