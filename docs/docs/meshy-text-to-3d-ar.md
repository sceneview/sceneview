---
title: From a text prompt to a 3D model on my floor in AR, with Meshy and SceneView
description: A native Android app that turns a sentence into a textured 3D model with the Meshy API and places it in AR with SceneView. Real numbers, real costs, and what didn't work.
---

# How I turned a text prompt into a 3D model standing on my floor in AR, with Meshy and SceneView

*Thomas Gorisse, December 2026*

I maintain SceneView, an open-source 3D and AR library for Android. One of the questions I hear most from developers has nothing to do with rendering: "Where do I get a 3D model?" Most apps that want a "view it in your room" button have no 3D artist and no budget for one. So I built a small Android app that turns a sentence into an AR object: type what you want, get a textured model, and stand it on your floor at the size Meshy estimates.

This guide is the story of that build: what I did in the Meshy web app, what I moved to the [Meshy API](https://www.meshy.ai/api), and what surprised me along the way. The complete code is open source under Apache 2.0 at [github.com/sceneview/sceneview-meshy-ar](https://github.com/sceneview/sceneview-meshy-ar).

<video controls muted playsinline preload="metadata" width="360" poster="../assets/images/meshy/guide1-step6-ar-pixel4a.jpg">
  <source src="../assets/images/meshy/guide1-pixel4a.mp4" type="video/mp4">
</video>

*On a Pixel 4a, 29 s: the prompt, the preview mesh, Add textures, then the model the app has just generated, placed in a room at Meshy's 1.80 m estimate and brought down to 25 cm with one tap. The phone renders the model and its shadow live over a recorded ARCore session; the room and the camera movement come from that recording.*

## What is the project?

A sample Android app in Kotlin and Jetpack Compose, for developers who want generated 3D in their own app:

1. The user types a prompt, for example "a wooden dining chair".
2. The app shows an untextured preview mesh in a 3D viewer.
3. **Add textures** starts a PBR texture pass, while **Discard** stops there and saves credits.
4. The textured GLB is downloaded, and its estimated height is shown in meters.
5. The camera opens, the floor is detected, and a tap places the model at scale 1:1.

It has three parts: the Android app (with a plain-Kotlin Meshy client), a small Cloudflare Worker that holds the API key, and the same client in TypeScript for server-side use. SceneView does the rendering: the 3D viewer and the AR placement.

## Why Meshy, and what was hard before?

Before this, my AR samples shipped with the same few CC0 models: a chair, a helmet and a fox. They prove the renderer works, but "bring your own model" stops most developers at the first step: they don't have one.

I needed three things from a generator: a GLB that a mobile renderer loads as-is, PBR materials (so the model reacts to real-world lighting in AR), and a size in meters, so the model doesn't land on the floor as a 40 cm chair or a 3 m mug. Meshy covers all three: GLB output, PBR textures, and an `auto_size` option that estimates the real-world size from the prompt. It also has a public REST API with documented task states, which matters on mobile, where an app can go to the background at any moment.

## How I did it with Meshy

### Step 1: Explore in the web app first (Text to Image, then Image to 3D)

I started in the Meshy web app, to see what Meshy 7.5 produces before writing any code. In the workspace, I wrote a prompt, generated a reference image with **Text to Image**, and sent it to **Image to 3D** with textures on. The three models I kept:

- "a stylized chibi astronaut toy with a glossy orange suit, reflective gold visor and small backpack, vinyl collectible figure";
- "a small coiled dragon carved from translucent green jade with gold inlays, sitting on a round stone base";
- "a retro-futuristic hover scooter, cream and teal paint, chrome trim, 1960s space age design".

I picked them to stress a renderer (a glossy visor, translucent-looking stone, chrome). Each took a couple of minutes.

![The astronaut in the Meshy workspace](assets/images/meshy/step1-meshy-workspace-astronaut.jpg)

*The astronaut in the Meshy workspace: Meshy 7.5, 1,429,956 triangles, straight out of Image to 3D.*

### Step 2: Remesh for a phone

Meshy 7.5 is generous with geometry: the astronaut came out at 1.43 million triangles, the dragon at 2.86 million and the scooter at 1.54 million, with GLB files from 46 to 95 MB. That's plenty of detail, but far too heavy for a mobile app.

**Remesh** fixed it in about a minute per model in the web app, with no extra credits (through the API, a Remesh task costs 5 credits). With a fixed target of 30,000 triangles, the textured GLBs dropped to 9.1 MB (astronaut), 11.8 MB (scooter) and 15.8 MB (dragon). In the viewer, the silhouettes and materials held up: the textures carry most of the detail, and most of the remaining file size.

![Remesh with a fixed 30K-triangle target](assets/images/meshy/step2-meshy-remesh-30k.jpg)

*Remesh: a fixed 30K-triangle target, about a minute, 0 credits in the web app.*

One more setting matters for AR: **size**. A model exported from the web app may not come out at the size you want. My first AR test put a 1.90 m astronaut in the room, a vinyl toy taller than me. The download dialog has a **Resize** option to set the height you want; through the API, `auto_size` does it for you. At 25 cm, the toy is toy-sized.

![The same astronaut at 1.90 m and at 25 cm, next to an office chair](assets/images/meshy/ar-size-1-90-m-vs-25-cm.jpg)

*The same Meshy astronaut in one frame, on one anchor: 1.90 m as exported from the web app, and 25 cm after resizing, with a real office chair for scale (Pixel 4a, replaying a recorded ARCore session).*

### Step 3: Move generation to the API, behind a proxy

For the app, I moved to the API. The first rule is that the API key never ships in the APK: anything in an APK can be extracted. A small Cloudflare Worker holds the key and accepts four routes only: create a Text to 3D task, create a Retexture task, read a task, delete a task. It also rebuilds every generation request from the prompt alone, so a client can't ask my endpoint for 8K textures or extra formats.

![Architecture: the app, the Worker that holds the key, and Meshy](assets/images/meshy/architecture.png)

*The app never sees the Meshy key: a Worker holds it, and the GLB comes straight from Meshy's signed URL.*

### Step 4: Two tasks, Text to 3D then Retexture

The app uses **Text to 3D** with Smart Topology (`ai_model: meshy-t2.5`, `target_polycount: 30000`) and `should_texture: false` for an untextured preview mesh (5 credits), and the user reviews it in a 3D viewer. Smart Topology builds the mesh at a phone-friendly face count from the start, so models made through the API skip the Remesh step. If it looks right, **Add textures** starts a **Retexture** task on that mesh (10 credits, PBR, 2K). If not, **Discard** costs nothing more. Meshy's docs describe this split as a way "to check the mesh before you texture it", and it works well on a phone screen.

On the phone, a coroutine polls the task until it ends and shows Meshy's progress. A preview can still be textured for three days; after that, Retexture fails with `input_task_expired`, and the app says so.

In my test runs, the preview took 28 to 56 seconds and the texture pass 29 seconds to 2 minutes, with no wait in the queue.

<div class="grid" markdown>

![The untextured preview with Add textures and Discard](assets/images/meshy/guide1-step4-preview-pixel4a.jpg){ width="300" }

![The textured model with Meshy's estimated height](assets/images/meshy/guide1-step4-textured-pixel4a.jpg){ width="300" }

</div>

*On a Pixel 4a: the untextured preview with Add textures and Discard, then the textured model with Meshy's estimated height.*

### Step 5: Show the model with SceneView

A downloaded GLB is just a local file, so SceneView loads it like a bundled asset. In Compose, it's a `SceneView` with a `ModelNode`, `autoFitContent` to frame any size, a studio HDR light so the gold visor and the glossy paint catch highlights, and a soft contact shadow under the model so it looks grounded. The estimated height on the stage comes from the model's bounding box, in meters, which is where Meshy's `auto_size` estimate pays off.

<video controls muted playsinline loop preload="metadata" width="480">
  <source src="/assets/meshy/astronaut-turntable.mp4" type="video/mp4">
</video>

*Bonus: the full-detail astronaut from Step 1 rendered by SceneView's Filament engine, as a studio turntable.*

### Step 6: Place it in AR at Meshy's estimated size

The AR screen is an `ARSceneView` with horizontal plane detection. A tap hit-tests the camera frame, keeps only hits on a tracked floor plane, and anchors the model there. Two choices make placement look right: Meshy's scale stays as is (one unit is one meter), and the origin moves to the bottom of the bounding box so the model rests on the floor. Gestures are split between the anchor (drag) and the model (pinch and twist). A dock at the bottom shows the size: **25 cm** shrinks the model to desk-toy size in one tap, and **100%** brings back Meshy's estimate. One catch: SceneView's `centerOrigin` is a one-time offset, so scaling the model node afterwards lifts it off the floor. The app scales a parent node instead, and the feet stay on the anchor.

![The generated astronaut on the floor at 25 cm, after one tap](assets/images/meshy/guide1-step6-ar-pixel4a.jpg){ width="360" }

*The astronaut the app has just generated. Meshy estimated it at 1.80 m, as tall as a person; one tap on 25 cm makes it the desk toy it is. See "What didn't" below.*

## Results

- Three showcase models from three prompts, and a mobile version of each with Remesh: 30,000 triangles, 9 to 16 MB.
- A generation flow that costs 15 credits for each model you keep through the API (5 for the preview, 10 for the textures), and 5 for a discarded one.
- A sample with unit tests, and a CI job that places a Meshy model on a replayed ARCore floor in an Android emulator, without spending credits.

<div class="grid" markdown>

![The astronaut rendered by SceneView](/assets/meshy/astronaut-hero.webp)

![The jade dragon rendered by SceneView](/assets/meshy/dragon-jade-hero.webp)

</div>

*Two of the three Meshy models after Remesh, rendered by SceneView. More on the [Meshy showcase page](https://sceneview.dev/meshy/).*

## What worked and what didn't

**What worked.** PBR textures look right under SceneView's lighting, in the viewer and in AR, with no material tweaks. When the size estimate is right, AR placement feels natural: a chair is chair-sized.

**What didn't, and the workarounds.**

- The size is an estimate from the prompt, not a measurement, and it can be wrong. In my last run, Meshy estimated the "vinyl collectible figure" astronaut at 1.80 m, so it stood on my floor as tall as a person. The app shows the estimate on screen and lets the user pinch to scale or tap 25 cm; putting the size in the prompt ("a 25 cm vinyl figure") also helps.
- The Retexture pass can move the model's origin to its center. In AR, that put half the model under the floor. The fix is one line on the SceneView side: move the origin to the bottom of the bounding box at display time. The GLB file keeps Meshy's origin.
- A web export comes in at an arbitrary size (my astronaut stood 1.90 m tall in AR). Use Resize in the download dialog, or `auto_size` through the API.
- Two tasks mean two waits in Meshy's queue. The review step is worth it, but the app has to make the wait clear.
- The API doesn't offer GLB compression yet. If download size matters, compress on your server.
- One API key serves every user, and on the Pro plan an account can have at most 10 tasks pending or running at once. A public app needs its own queue and a quota per user on the server; a monthly credit limit on the key caps the worst case.

## Tips for someone starting out

1. Try your prompts in the web app before you write code.
2. Keep the key on a server from day one. A small Worker is enough.
3. Split preview and texture if a human can review the mesh: it saves credits on the models nobody keeps.
4. Remesh before you ship to phones. 30,000 triangles is a good start for a single hero model.
5. Don't normalize the model's size in AR. Meshy's estimate is the point, but let the user correct it.
6. Cache the GLB under your own file name. The download URLs are signed, they expire, and Meshy keeps API results for three days.

## What I'd like Meshy to improve

- A compressed GLB option (Meshopt or Draco geometry, KTX2 textures) for mobile apps.
- A concurrency cap per API key. Each key can already have its own monthly credit limit, but all keys share the account's task queue, so a busy test environment can fill the queue and block production requests.
- An option to keep the bottom-center origin after Retexture, like the Text to 3D output.

## Run it yourself

The sample, its Worker and its tests are at [github.com/sceneview/sceneview-meshy-ar](https://github.com/sceneview/sceneview-meshy-ar). The README covers the mock mode (no Meshy account needed), running with a real key behind the Worker, and the AR bench that replays a recorded room. For SceneView itself, start with the [Quickstart](quickstart.md) and [AR Recording & Playback](ar-recording.md).

## About me

I'm Thomas Gorisse, an Android developer and the creator of SceneView, an open-source 3D and AR library for Android and Jetpack Compose. The sample is at [github.com/sceneview/sceneview-meshy-ar](https://github.com/sceneview/sceneview-meshy-ar) and the library at [github.com/sceneview/sceneview](https://github.com/sceneview/sceneview).

*Meshy provided the API credits and a Pro plan used to build and test this guide.*
