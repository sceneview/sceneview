package io.github.sceneview.demo.demos.internal

import kotlin.random.Random

/** Offline shuffle-bag casting, shared with the viewer's selectable models. */
internal val SURPRISE_POOL: List<String> = DemoSubjects.surprise.map { it.assetPath }

/**
 * A shuffle bag over [items]: every entry comes up once before any comes up again, and the
 * last entry of one pass never opens the next, so two rolls in a row never show the same model.
 * A plain `random()` showed the same camera three times in six rolls.
 */
internal class SurpriseBag<T>(private val items: List<T>, private val random: Random = Random.Default) {
    private val queue = ArrayDeque<T>()
    private var last: T? = null

    /** The next entry; `null` only when [items] is empty. */
    fun next(): T? {
        if (queue.isEmpty()) refill()
        return queue.removeFirstOrNull()?.also { last = it }
    }

    private fun refill() {
        val pass = items.shuffled(random).toMutableList()
        if (pass.size > 1 && pass.first() == last) pass.add(pass.removeAt(0))
        queue.addAll(pass)
    }
}

/** Preserve a shuffle pass across visits to the viewer. */
internal object SurpriseRolls {
    private val bag = SurpriseBag(SURPRISE_POOL)

    fun next(currentAssetPath: String?): String? {
        val pick = bag.next()
        return if (pick == currentAssetPath) bag.next() else pick
    }
}
