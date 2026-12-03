// view_tone_map_inverse.fs — analytic inverse of the View's colour grading after the
// material, including the sRGB OETF. Shared by every material that has to display a
// colour unchanged (#4595, #5102, #5219), through matc's `#include`, relative to the .mat:
//
//   sceneview/src/main/materials/   video_texture.mat, video_texture_chroma_key.mat,
//                                   view_texture_lit.mat, view_texture_unlit.mat,
//                                   semantics_overlay.mat, splat.mat (vertex stage)
//   arsceneview/src/main/materials/ camera_stream_flat.mat, camera_stream_depth.mat,
//                                   camera_stream_person_occlusion.mat
//
// matc resolves the include when it compiles the blob, so editing this file changes all nine
// blobs: regenerate them with tools/GenerateFilamat.sh. ToneMapInverseContractTest holds the
// colour model, and checks every material includes this file instead of a copy.
//
// Plain GLSL with no Filament built-in, so it compiles in a vertex block as well (splat.mat
// pre-distorts one colour per splat there).
//
// The Filmic analytic round trip before buffer clipping is exact (up to matrix / floating-point
// rounding). D65 can require a tiny negative scene channel at the gamut boundary: the buffer
// clamp alone adds 1.37/255 red on pure cyan. The rendered result also goes through Filament's
// default 32^3 RGB10_A2 grading LUT, indexed in
// LogC and trilinearly interpolated. The EVILS knee at max = 1 makes near-255 channels less
// accurate. Camera round-trip simulation: max channel <= 225 gives p95 <= 0.85/255; at 240,
// p95 = 2.9/255; at 255, p95 = 19.6/255, max = 103/255 (255,255,0 -> 250,252,104).
// The LUT is also present on main; its error adds to rounding and buffer clipping, so analytic
// precision is not a guarantee for rendered pixels. Keep the existing grading quality.

// Exact sRGB EOTF (IEC 61966-2-1). The View's output stage is the exact OETF; Filament's
// inverseTonemapSRGB() decodes with pow(c, 2.2), which left an S-curve on the round trip (#3338).
vec3 viewInverseSrgbToLinear(vec3 srgb) {
    vec3 s = clamp(srgb, 0.0, 1.0);
    return mix(s * (1.0 / 12.92), pow((s + 0.055) * (1.0 / 1.055), vec3(2.4)),
            step(vec3(0.04045), s));
}

// Filament's ColorGrading tone-maps in its Rec.2020 working space, not in Rec.709: the View
// converts the scene colour to Rec.2020, applies the tone mapper there and converts back.
// Inverted channel by channel in Rec.709, the curve is exact for greys only: a #66B0F5 sky came
// out #93B2FA under Filmic (#5102, #5219). Column-major, the constants of Filament's
// sRGB_to_REC2020 / REC2020_to_sRGB. Keep these legacy rounded matrices for PBR Neutral:
// createView changes only toneMapper, excluded from BuilderDetails::operator==, so
// hasAdjustments stays false and hdrColorAt skips adaptationTransform (Filament v1.77.3).
const mat3 VIEW_INVERSE_REC709_TO_REC2020 = mat3(
    0.6274040, 0.0690970, 0.0163916,
    0.3292820, 0.9195400, 0.0880132,
    0.0433136, 0.0113612, 0.8955950
);
const mat3 VIEW_INVERSE_REC2020_TO_REC709 = mat3(
     1.6604910, -0.1245505, -0.0181508,
    -0.5876411,  1.1328999, -0.1005789,
    -0.0728499, -0.0083494,  1.1187297
);

// Filmic + luminanceScaling(true) instead sets hasAdjustments, even at default white balance.
// From Filament v1.77.3 filament/src/ColorSpaceUtils.h and details/ColorGrading.cpp
// (adaptationTransform, combinedInTransform, hdrColorAt): let
// A = XYZ_to_Rec2020 * sRGB_to_XYZ, B = XYZ_to_sRGB * Rec2020_to_XYZ,
// D = LMS_CAT16_to_Rec2020 * diag(ILLUMINANT_D65_LMS_CAT16 / lms) * Rec2020_to_LMS_CAT16,
// lms = XYZ_to_CIECAT16 * xyY_to_XYZ({x, 2.87*x - 3*x*x - 0.275, 1}), x = 0.31271.
// D is not identity: the polynomial's y ~= 0.329115 differs from D65's 0.32902.
// Forward grading is B * EVILS(D*A*scene), so invert B on input and D*A on output.
// Recomputed from those source constants, column-major below; A and B are not exact inverses
// either. Reusing the rounded PBR matrices would ignore D and exceed 1/255 for some cyans.
const mat3 VIEW_INVERSE_DISPLAY_TO_GRADING = mat3(
    0.6275090311, 0.0691069117, 0.0163965054,
    0.3292816697, 0.9195031211, 0.0880244447,
    0.0433031338, 0.0113593537, 0.8955135968
);
const mat3 VIEW_INVERSE_GRADING_TO_MATERIAL = mat3(
     1.6600041764, -0.1245027266, -0.0181635781,
    -0.5879012355,  1.1330567652, -0.1006472438,
    -0.0728521080, -0.0082730677,  1.1182294839
);

// Exact analytic inverse of ToneMapper.Filmic (the Narkowicz ACES fit), per channel: Filament's
// Inverse_Tonemap_Filmic, spelled out so the vertex stage has it.
vec3 viewInverseFilmic(vec3 x) {
    return (0.03 - 0.59 * x - sqrt(0.0009 + 1.3702 * x - 1.0127 * x * x)) / (-5.02 + 4.86 * x);
}

// Filament v1.77.3: filament/src/details/ColorGrading.cpp, luminanceScaling / hdrColorAt,
// and filament/src/ColorSpaceUtils.h, LUMINANCE_Rec2020. Builder.toneMapper(Filmic) leaves
// the legacy toneMapping selector at ACES_LEGACY: Rec.709 -> D*A -> EVILS -> B
// -> clamp -> exact sRGB OETF. Grading exposure defaults to 0 EV; no extra scale to undo.
const vec3 VIEW_INVERSE_LUMINANCE_REC2020 = vec3(0.2627002, 0.6779981, 0.0593017);

// Exact inverse of Filmic + luminanceScaling(true) for displayable working-space colour o.
// EVILS sets chromaRatio = x / max(x), then adds white reserves only when
// F(L(x)) > L(chromaRatio). For x = o * Finv(L(o)) / L(o), F(L(x)) = L(o), whereas
// L(chromaRatio) = L(o) / max(o) >= L(o), since 0 <= max(o) <= 1. Thus reserves are
// zero and EVILS reduces to x * F(L(x)) / L(x), proving this inverse (black by continuity).
// A black translucent shadow scales x uniformly and stays in this no-reserves branch.
vec3 viewInverseFilmicLuminance(vec3 o) {
    float luminance = dot(o, VIEW_INVERSE_LUMINANCE_REC2020);
    if (luminance <= 0.0) {
        return vec3(0.0);
    }
    return o * (viewInverseFilmic(vec3(luminance)).x / luminance);
}

// ---- Inverse of ToneMapper.PBRNeutralToneMapper (Khronos PBR Neutral, #4595) ----

// The forward curve's highlight compression at scene peak p: (new peak, desaturation).
vec2 pbrNeutralCompression(float p) {
    float np = 1.0 - 0.0576 / (p - 0.52);
    return vec2(np, 1.0 - 1.0 / (0.15 * (p - np) + 1.0));
}

// Undoes the toe offset the forward curve subtracts from every channel.
vec3 inversePbrNeutralToe(vec3 c) {
    float m = min(c.r, min(c.g, c.b));
    float offset = m < 0.04 ? sqrt(max(m, 0.0) / 6.25) - m : 0.04;
    return c + offset;
}

// Display-linear colour -> scene-linear colour that PBR Neutral maps back onto it.
// Exact for every colour the curve can produce. The peak is capped at 0.99143 (252.8/255),
// whose inverse is 7.24, the value Filmic's inverse gives white: PBR Neutral's inverse is
// unbounded as the peak nears 1. A bright saturated colour (#FF0000) has no preimage, since
// the curve desaturates highlights: the scene peak is then bisected so the peak shortfall
// equals the unavoidable desaturation lift in display (gamma) space, red -> (235, 13, 13)
// instead of a pink (255, 212, 212).
vec3 inversePbrNeutral(vec3 o) {
    float peak = max(o.r, max(o.g, o.b));
    if (peak < 0.76) {
        return inversePbrNeutralToe(o);
    }
    float np = min(peak, 0.99143);
    float p = 0.0576 / (1.0 - np) + 0.52;
    vec2 ng = pbrNeutralCompression(p);
    vec3 c = (o - ng.x * ng.y) / (1.0 - ng.y) * (p / ng.x);
    if (min(c.r, min(c.g, c.b)) >= -1e-4) {
        return inversePbrNeutralToe(c);
    }
    float omin = max(min(o.r, min(o.g, o.b)), 0.0);
    float encPeak = pow(peak, 1.0 / 2.2);
    float encMin = pow(omin, 1.0 / 2.2);
    float lo = 0.76;
    float hi = p;
    for (int i = 0; i < 12; i++) {
        float mid = 0.5 * (lo + hi);
        ng = pbrNeutralCompression(mid);
        if (encPeak - pow(ng.x, 1.0 / 2.2) > pow(omin + ng.x * ng.y, 1.0 / 2.2) - encMin) {
            lo = mid;
        } else {
            hi = mid;
        }
    }
    p = 0.5 * (lo + hi);
    ng = pbrNeutralCompression(p);
    vec3 ratio = clamp((o - ng.x * ng.y) / (ng.x * (1.0 - ng.y)), 0.0, 1.0);
    return inversePbrNeutralToe(ratio * p);
}

// sRGB-encoded colour -> scene-linear Rec.709 colour that the View displays as that colour.
// `filmic`: Filmic + luminanceScaling(true) (createARView), otherwise PBR Neutral
// (createView, the default).
//
// Analytically exact for in-gamut colours; see the LUT limitation above. The buffer must
// never hold a negative Rec.709 channel.
//  - Filmic + EVILS: the max below removes tiny gamut-boundary negatives from the rounded
//    transforms, including D65 adaptation. Before this buffer clamp and the LUT, the analytic
//    17^3 grid stays within 1/255; pure cyan needs negative red and is clipped as noted above.
//  - PBR Neutral: clipping alone did worse than the per-channel Rec.709 inverse there, which
//    falls back on #4595's bisection for those colours (#00FFFF showed (150, 254, 254) instead
//    of (0, 233, 233)). So the result blends toward that inverse, fully once the negative channel
//    reaches a tenth of the peak: in-gamut colours are untouched, vivid ones match it.
vec3 inverseViewTonemapSRGB(vec3 srgb, bool filmic) {
    vec3 linear = viewInverseSrgbToLinear(srgb);
    if (filmic) {
        vec3 working = VIEW_INVERSE_DISPLAY_TO_GRADING * linear;
        return max(VIEW_INVERSE_GRADING_TO_MATERIAL * viewInverseFilmicLuminance(working), vec3(0.0));
    }
    vec3 working = VIEW_INVERSE_REC709_TO_REC2020 * linear;
    vec3 scene = VIEW_INVERSE_REC2020_TO_REC709 * inversePbrNeutral(working);
    float lowest = min(scene.r, min(scene.g, scene.b));
    if (lowest >= 0.0) {
        return scene;
    }
    float highest = max(scene.r, max(scene.g, scene.b));
    float toward709 = clamp(-lowest / (0.1 * max(highest, 1e-4)), 0.0, 1.0);
    return mix(max(scene, vec3(0.0)), inversePbrNeutral(linear), toward709);
}
