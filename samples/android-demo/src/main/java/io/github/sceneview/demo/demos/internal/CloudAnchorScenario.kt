package io.github.sceneview.demo.demos.internal

/**
 * Named visual states of the Cloud Anchor screen (`--es qa_state <name>`), so QA can capture each
 * without a cloud round-trip, or without ARCore at all on the emulator: "hosting", "hosted" and
 * "code not found" otherwise need a live Cloud Anchor service, a mapped room and a second device.
 * `CloudAnchorScenarioTest` pins that each one is the state it is named after.
 */
enum class CloudAnchorScenario {
    /** Host step, tracking, nothing placed — the honest first frame. */
    Placing,

    /** Host step, anchor placed, feature map still too thin to host. */
    Mapping,

    /** Host step, anchor placed, room mapped — Host is live. */
    ReadyToHost,

    /** Host step, upload in flight. */
    Hosting,

    /** Host step, hosted — the code, Copy and Share. */
    Hosted,

    /** Host step, the upload came back with too little room detail. */
    HostFailed,

    /** Resolve step, empty field. */
    ResolveEmpty,

    /** Resolve step, a code pasted and Resolve live. */
    ResolveReady,

    /** Resolve step, lookup in flight. */
    Resolving,

    /** Resolve step, resolved. */
    Resolved,

    /** Resolve step, the code was wrong or has expired. */
    ResolveNotFound,

    /** No ARCore Cloud API key in this build — the explanation card. */
    ApiKeyMissing,

    /** The key was refused — the explanation card. */
    ApiKeyRejected,

    /** Network gone — the shared transient banner, flow still visible. */
    NoNetwork,
}

/**
 * A Cloud Anchor id shaped like ARCore's own, used by every scenario that needs one.
 *
 * Deliberately fixed rather than random: a golden screenshot must be byte-identical
 * between runs, and a code is the one thing on this screen that is otherwise unstable.
 */
const val SAMPLE_CLOUD_ANCHOR_CODE: String = "ua-9f2c41ab77de4b0e8c1d5a3e6f9b2704"

/** The flow state [this] stands for. Pure, so the QA switch cannot drift from its label. */
fun CloudAnchorScenario.state(): CloudAnchorFlowState {
    val placing = CloudAnchorFlowState(step = CloudAnchorStep.Host, tracking = true)
    val mapped = placing.copy(anchorPlaced = true, roomQuality = RoomQuality.Good)
    val empty = CloudAnchorFlowState(step = CloudAnchorStep.Resolve, tracking = true)
    val pasted = empty.copy(codeInput = SAMPLE_CLOUD_ANCHOR_CODE)
    return when (this) {
        CloudAnchorScenario.Placing -> placing
        CloudAnchorScenario.Mapping -> mapped.copy(roomQuality = RoomQuality.Insufficient)
        CloudAnchorScenario.ReadyToHost -> mapped
        CloudAnchorScenario.Hosting -> mapped.copy(host = CloudAnchorTask.Running)
        CloudAnchorScenario.Hosted -> mapped.copy(host = CloudAnchorTask.Succeeded(SAMPLE_CLOUD_ANCHOR_CODE))
        CloudAnchorScenario.HostFailed -> mapped.copy(
            roomQuality = RoomQuality.Sufficient,
            host = CloudAnchorTask.Failed(CloudAnchorFailure.RoomNotMapped),
        )
        CloudAnchorScenario.ResolveEmpty -> empty
        CloudAnchorScenario.ResolveReady -> pasted
        CloudAnchorScenario.Resolving -> pasted.copy(resolve = CloudAnchorTask.Running)
        CloudAnchorScenario.Resolved -> pasted.copy(resolve = CloudAnchorTask.Succeeded(SAMPLE_CLOUD_ANCHOR_CODE))
        CloudAnchorScenario.ResolveNotFound -> pasted.copy(resolve = CloudAnchorTask.Failed(CloudAnchorFailure.CodeNotFound))
        CloudAnchorScenario.ApiKeyMissing -> placing.copy(blocker = CloudAnchorBlocker.ApiKeyMissing)
        CloudAnchorScenario.ApiKeyRejected -> placing.copy(blocker = CloudAnchorBlocker.ApiKeyRejected)
        CloudAnchorScenario.NoNetwork -> mapped.copy(blocker = CloudAnchorBlocker.NoNetwork)
    }
}

/**
 * Resolves a `--es qa_state <name>` value to a scenario, case- and separator-insensitive
 * (`resolve_not_found`, `resolve-not-found` and `ResolveNotFound` all land on the same
 * one), or `null` for an unknown name so a typo leaves the demo in its real state rather
 * than silently capturing the wrong screen.
 */
fun cloudAnchorScenarioOf(name: String?): CloudAnchorScenario? {
    val normalised = name?.replace("_", "")?.replace("-", "")?.lowercase() ?: return null
    return CloudAnchorScenario.entries.firstOrNull { it.name.lowercase() == normalised }
}
