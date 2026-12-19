# Placement-bearing demos

Depth occlusion, people occlusion, image stabilization, iOS recording and Android
local Cloud Anchor setup place the loaded subject automatically. Empty-space
taps do not place anything. Reset arms a new placement without restarting the camera.

On Android, AR Placement and image stabilization prefer a usable horizontal plane.
After 600 ms of tracked search without one, they can show the subject on an estimated
floor. If five seconds of active refinement pass without a match, the subject keeps
its estimated height. Only AR Placement allows dragging beyond a detected floor
polygon. An estimated floor has no polygon.

Pool waits for a detected horizontal plane so the rim sits at ground level.
Only the plane marks use implicit depth. They disappear once the pool is placed
and stay hidden during drags so they never cover the water.

Depth and people occlusion wait for a detected surface because real geometry can
hide the entire subject at an estimated pose. Cloud Anchors also requires a
detected surface for hosting, even if an estimated pose has settled. The plane
guide is available only in the Host step while no blocker is active.

Android feature sessions run on the SDK's `AutoPlacementScene` itself, through its
ARCore hooks (`cameraStream`, `sessionConfiguration`, `onSessionCreated`,
`onSessionUpdated`, `onSessionFailure`); Cloud Anchors renders its resolved anchor
in `sceneContent`. There is no app-side copy of the placement policy.
iOS feature sessions use `ARPlacementExperience` and `ARPlacementController`.

Both Android occlusion comparisons use the AR Placement subject with a 0.3 m
longest axis, grounded after the same authored-axis correction. The toggle changes
renderer options/materials while perception, session, anchor, scale and rotation
remain in place. Capability checks run before exposing comparison controls.
Android checks its ARCore session; iOS routes pass through `ARExperienceContainer`.

The providers differ: Android depth uses Depth API pixels and people occlusion uses
outdoor-trained Scene Semantics; iOS depth uses reconstructed LiDAR mesh occlusion
and people occlusion uses `personSegmentationWithDepth`. Their masks, edge quality
and response to fast movement cannot be described as identical. Unsupported
features are explained honestly. No substitute geometry or simulated camera is
used to demonstrate them.

Host, Resolve and Record require explicit actions. Host stays disabled until the
local pose settles and the room is mapped well enough. Scene gestures are blocked
during upload and while the hosted code is available. Cloud codes share
anchor localization, not local model scale or pivot rotation; the resolving device
starts with the default lantern appearance. iOS records screen video, not an AR
session that can be replayed for tracking.

Measurement keeps its visible center target and exposes one **Add point** action.
The action consumes the exact candidate last computed for that target, without
running a different touch ray. Tracking loss, viewport changes and changing the
surface-source option invalidate the candidate.

`ar-placement` is the single iOS placement entry. The duplicate Automatic Placement
and One-Call AR scenes and their project/registry inputs have been removed. The
cross-platform catalog ledger is `parity-manifest.yml` at the repository root.

Device verification still needs light/dark camera captures, repeated effect toggles
with a moved/scaled subject, Host/Record idle after placement, and measurement
candidate/marker agreement. Simulator launch captures cannot establish AR correctness.
