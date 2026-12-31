// Checks the comparison itself: every deliberate error of mutants.txt must be seen. See run.py.
package comparison

import kotlin.test.Test
import kotlin.test.assertTrue

class MutantTest {
    @Test
    fun everyDeliberateErrorIsSeen() {
        val a = Out()
        val b = Out()
        val missed = mutants.filter { (mutant, scenarios) ->
            val seen = scenarios.entries.firstNotNullOfOrNull { (name, scenario) ->
                (0 until 4_000).firstNotNullOfOrNull { seed ->
                    run(comparison.old.scenarios.getValue(name), seed, a)
                    run(scenario, seed, b)
                    b.differenceFrom(a)?.let { "$name, case $seed: $it" }
                }
            }
            println("COMPARE deliberate error in $mutant: ${seen?.let { "seen by $it" } ?: "MISSED"}")
            seen == null
        }.keys
        assertTrue(missed.isEmpty(), "Not seen: $missed")
    }
}
