import { readFileSync } from "node:fs";
import { describe, expect, it } from "vitest";
import { ANDROID_STARTER_FILES, AR_STARTER_ACTIVITY } from "./generated/android-starter.js";
import { LATEST_SCENEVIEW_RELEASE } from "./generated/version.js";
import { SAMPLES } from "./samples.js";
import { dispatchTool } from "./tools/index.js";
import { validateCode } from "./validator.js";

const text = async (tool: string, args: Record<string, unknown> = {}) =>
  (await dispatchTool(tool, args)).content[0]?.text ?? "";

describe("Android first project", () => {
  it.each(["3d", "ar"])(
    "includes complete files and the current consumer toolchain for %s",
    async (type) => {
      const result = await text("get_setup", { type });
      for (const path of Object.keys(ANDROID_STARTER_FILES)) expect(result).toContain(path);
      expect(result).toContain("gradle wrapper --gradle-version 9.9.2");
      expect(result).toContain('classpath("org.jetbrains.kotlin:kotlin-gradle-plugin:2.3.20")');
      expect(result).toContain('id("org.jetbrains.kotlin.plugin.compose") version "2.3.20"');
      expect(result).toContain(
        'implementation(platform("androidx.compose:compose-bom:2026.09.00"))'
      );
      expect(result).toContain(
        `implementation("io.github.sceneview:${type === "ar" ? "arsceneview" : "sceneview"}:${LATEST_SCENEVIEW_RELEASE}")`
      );
      expect(result).not.toContain('id("org.jetbrains.kotlin.android")');
      expect(result).not.toContain('implementation(project(":sceneview"))');
      expect(result).toContain("https://sceneview.dev/models/platforms/ToyCar.glb");
      expect(result).toContain("sceneview://api-surface");
      expect(result).toEqual(await text("get_platform_setup", { platform: "android", type }));
    }
  );

  it("embeds the real starter activity and manifest", () => {
    for (const [path, content] of Object.entries(ANDROID_STARTER_FILES)) {
      if (path === "app/build.gradle.kts") continue;
      const source = path.startsWith("app/") ? path.slice(4) : `standalone/${path}`;
      expect(content).toBe(
        readFileSync(
          new URL(`../../samples/android-starter/${source}`, import.meta.url),
          "utf8"
        ).trimEnd()
      );
    }
  });

  it("uses the same optional AR project in every AR setup tool", async () => {
    const ar = await text("get_setup", { type: "ar" });
    expect(ar).toEqual(await text("get_ar_setup"));
    expect(ar).toContain('android:name=".ARMainActivity"');
    expect(ar).toContain(
      AR_STARTER_ACTIVITY.slice(AR_STARTER_ACTIVITY.indexOf("class ARMainActivity"))
    );
    expect(ar).toContain(SAMPLES["ar-model-viewer"].code);
    expect(ar).toContain('android:name="android.hardware.camera.ar" android:required="false"');
    expect(ar).toContain('android:name="android.hardware.camera" android:required="false"');
    expect(ar).toContain('tools:replace="android:value"');
    expect(ar).not.toContain("<uses-permission");
    expect(ar).not.toContain("arcoreApiKey");
    expect(ar).not.toContain("ACCESS_FINE_LOCATION");
    expect(ar).not.toContain("Info.plist");
    expect(ar).toContain("every embedded clip starts");
    for (const code of [AR_STARTER_ACTIVITY, SAMPLES["ar-model-viewer"].code]) {
      expect(validateCode(code).filter((issue) => issue.severity === "error")).toEqual([]);
    }
  });

  it("serves one clip with real pause and resume, without writing state in apply", async () => {
    const animation = SAMPLES["animated-model"].code;
    expect(animation).toContain("autoAnimate = false");
    expect(animation).toContain("playAnimation(clip)");
    expect(animation).toContain(
      "node.playingAnimations[clip] = ModelNodeImpl.PlayingAnimation(startTime = start)"
    );
    expect(animation).toContain("node.animator.applyAnimation(clip, seconds)");
    expect(animation).toContain("node.animator.updateBoneMatrices()");
    expect(animation).toContain("node.requestRender()");
    expect(animation).toContain("nodeRef[0] = this");
    expect(animation).not.toContain("until node.animationCount");
    expect(animation).not.toContain("modelNode = this");
    expect(await text("get_animation_guide")).toContain(animation);
    expect(await text("get_sample", { scenario: "animated-model" })).toContain(animation);
  });
});
