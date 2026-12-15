package io.github.sceneview.demo

/** One cold link only. The first list entry is the NavHost start destination, not a return. */
internal enum class ColdCosmosReturn {
    AwaitingLink, Opening, OnCosmos, Returning, Finished;

    val keepBackground: Boolean get() = this == OnCosmos || this == Returning

    fun destinationChanged(isHome: Boolean, demoId: String?): ColdCosmosReturn = when {
        this == AwaitingLink && isHome -> AwaitingLink
        this == AwaitingLink && demoId == "cosmos" -> Opening
        isHome && (this == Opening || keepBackground) -> Returning
        else -> Finished
    }

    // Predictive Back can seek the fades before Navigation commits the pop.
    fun cosmosSettled() = if (this == Opening) OnCosmos else this

    fun homeDrawn() = if (this == Returning) Finished else this

    companion object {
        fun start(pendingId: String?) = if (pendingId == "cosmos") AwaitingLink else Finished
    }
}
