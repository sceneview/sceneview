/** Spatial answer v1: metres, Y-up, box dimensions in width/height/depth order. */
export interface SpatialAnswerSpec {
  v: 1;
  object: { kind: "box"; sizeM: [number, number, number] };
  dimensionSource: "user" | "estimated";
  placement: "floor" | "table";
  label: string;
}

/** Checks the arguments of `show_in_space`, in centimetres, and returns what the app reads. */
export function buildSpatialAnswerSpec(input: Record<string, unknown>): SpatialAnswerSpec {
  const { widthCm, heightCm, depthCm, label } = input;
  const { placement = "floor", dimensionSource = "user" } = input;
  const metres = [widthCm, heightCm, depthCm].map((cm) => {
    if (typeof cm === "number" && cm > 1 && cm <= 1000) return cm / 100;
    throw new Error(
      "widthCm, heightCm and depthCm must each be a finite number greater than 1 and at most 1000 cm."
    );
  });
  if (dimensionSource !== "user" && dimensionSource !== "estimated") {
    throw new Error('dimensionSource must be "user" or "estimated".');
  }
  if (typeof label !== "string" || Array.from(label).length > 60) {
    throw new Error("label must be a string of at most 60 characters.");
  }
  if (placement !== "floor" && placement !== "table") {
    throw new Error('placement must be "floor" or "table".');
  }
  const sizeM = metres as [number, number, number];
  return { v: 1, object: { kind: "box", sizeM }, dimensionSource, placement, label };
}

/** The link that opens the answer: its JSON in base64url, without padding. */
export function spatialAnswerUrl(spec: SpatialAnswerSpec): string {
  const answer = Buffer.from(JSON.stringify(spec)).toString("base64url");
  return `https://sceneview.dev/open?demo=spatial-answer&answer=${answer}`;
}
