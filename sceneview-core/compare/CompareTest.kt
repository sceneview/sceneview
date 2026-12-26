// Runs the scenarios of Scenarios.kt on the old and the new code with the same inputs, and fails on
// the first value that is not the same down to the last bit. See run.py.
package comparison

import kotlin.math.abs
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlin.test.fail

internal typealias Scenario = (In, Out) -> Unit

/** Browsers run Kotlin's Float as a 64-bit number, and print 1f as "1". */
internal val isBrowser = 1f.toString() == "1"

/** Draws the inputs of one case. The same [seed] always gives the same inputs. */
internal class In(seed: Int) {
    private val random = Random(seed)
    private val mode = seed and 3
    private val odd = floatArrayOf(
        0f, -0f, 1f, -1f, 0.5f, 1e-7f, -1e-7f, 1e-6f, 9.9e-7f, 1e-20f, 1e20f, 3.4028235e38f, -3.4028235e38f,
        1.4e-45f, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY, Float.NaN
    )

    /** Half of the cases are ordinary; a quarter sits on a coarse grid (ties, parallels); a quarter has odd values. */
    fun f(scale: Float = 5f): Float = when {
        mode == 2 && chance(4) -> random.nextInt(-4, 5) * 0.5f
        mode == 3 && chance(8) -> odd[random.nextInt(odd.size)]
        else -> (random.nextFloat() - 0.5f) * 2f * scale
    }

    fun size(scale: Float = 3f): Float = if (chance(25)) f(scale) else abs(f(scale))
    fun int(from: Int, until: Int): Int = random.nextInt(from, until)
    fun chance(oneIn: Int): Boolean = random.nextInt(oneIn) == 0
    fun fraction(): Float = if (chance(10)) int(0, 2).toFloat() else random.nextFloat() * 1.4f - 0.2f
}

/** Collects everything the code under test answers. */
internal class Out {
    private var numbers = DoubleArray(256)
    private var labels = arrayOfNulls<String>(256)
    private val texts = ArrayList<String>()
    var count = 0
        private set

    /** How often each yes/no answer was no and yes: an answer that never varies proves nothing. */
    val answers = LinkedHashMap<String, IntArray>()
    var thrown = 0
        private set

    fun reset() {
        count = 0
        texts.clear()
    }

    private fun put(label: String, value: Double) {
        if (count == numbers.size) {
            numbers = numbers.copyOf(count * 2)
            labels = labels.copyOf(count * 2)
        }
        numbers[count] = value
        labels[count++] = label
    }

    fun f(label: String, value: Float) = put(label, value.toDouble())
    fun i(label: String, value: Int) = put(label, value.toDouble())

    fun b(label: String, value: Boolean): Boolean {
        answers.getOrPut(label) { IntArray(2) }[if (value) 1 else 0]++
        put(label, if (value) 1.0 else 0.0)
        return value
    }

    /** A yes/no answer that is the same in every case by design. */
    fun fixed(label: String, value: Boolean) = put(label, if (value) 1.0 else 0.0)

    fun s(label: String, value: String?) {
        put(label, texts.size.toDouble())
        texts += value.toString()
    }

    /** Records the exception of [block] as an answer like any other. */
    inline fun attempt(label: String, block: () -> Unit) {
        try {
            block()
        } catch (e: Exception) {
            threw(label, e)
        }
    }

    fun threw(label: String, e: Exception) {
        thrown++
        s("$label throws", "${e::class.simpleName}: ${e.message}")
    }

    fun differenceFrom(old: Out): String? {
        for (k in 0 until maxOf(count, old.count)) {
            if (k >= count || k >= old.count) return "answer $k is only in ${if (k < count) "the new" else "the old"} code"
            if (labels[k] != old.labels[k]) return "answer $k is \"${old.labels[k]}\" in the old code, \"${labels[k]}\" in the new"
            if (!same(numbers[k], old.numbers[k])) return "${labels[k]}: ${old.numbers[k]} in the old code, ${numbers[k]} in the new"
        }
        if (texts != old.texts) return "text: ${old.texts.zip(texts).first { (a, b) -> a != b }}"
        return null
    }

    /** Same bits: +0 and -0 differ, and all NaN are one value. */
    private fun same(a: Double, b: Double) = if (a == b) a != 0.0 || 1 / a == 1 / b else a != a && b != b
}

internal fun run(scenario: Scenario, seed: Int, out: Out) {
    out.reset()
    out.attempt("scenario") { scenario(In(seed), out) }
}

class CompareTest {
    private fun compare(name: String, cases: Int) {
        val old = comparison.old.scenarios.getValue(name)
        val new = comparison.new.scenarios.getValue(name)
        val a = Out()
        val b = Out()
        var values = 0.0
        val total = if (isBrowser) cases / 10 else cases
        for (seed in 0 until total) {
            run(old, seed, a)
            run(new, seed, b)
            b.differenceFrom(a)?.let { fail("$name, case $seed: $it") }
            values += b.count
        }
        val stuck = b.answers.filterValues { (no, yes) -> minOf(no, yes) < 10 }.keys
        println("COMPARE $name: $total cases, ${values.toLong()} answers, ${b.thrown} exceptions, 0 differences")
        assertTrue(stuck.isEmpty(), "$name: these answers never vary, so they prove nothing: $stuck")
    }

    @Test fun vectors() = compare("vectors", 400_000)
    @Test fun quaternions() = compare("quaternions", 300_000)
    @Test fun matrices() = compare("matrices", 300_000)
    @Test fun rays() = compare("rays", 300_000)
    @Test fun shapes() = compare("shapes", 400_000)
    @Test fun responses() = compare("responses", 300_000)
    @Test fun meshes() = compare("meshes", 12_000)
    @Test fun physics() = compare("physics", 100_000)
    @Test fun pendulum() = compare("pendulum", 60_000)
    @Test fun easings() = compare("easings", 100_000)
    @Test fun keyframes() = compare("keyframes", 100_000)
    @Test fun sequences() = compare("sequences", 100_000)
    @Test fun springs() = compare("springs", 60_000)
    @Test fun smoothing() = compare("smoothing", 40_000)
    @Test fun sceneGraph() = compare("sceneGraph", 40_000)
    @Test fun nodeTransforms() = compare("nodeTransforms", 60_000)
}
