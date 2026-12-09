import { describe, it, expect } from "vitest";
import { generatePythonSidecar, pythonStringLiteral } from "./python-sidecar.js";
import { spawnSync } from "node:child_process";
import { mkdtempSync, realpathSync, rmSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { fileURLToPath } from "node:url";
describe("generatePythonSidecar", () => {
    it("emits a script that uses rerun-sdk", () => {
        const src = generatePythonSidecar();
        expect(src).toContain("import rerun as rr");
        expect(src).toContain("rr.init(");
        expect(src).toContain("rr.Transform3D");
        expect(src).toContain("rr.Points3D");
        expect(src).toContain("rr.LineStrips3D");
    });
    it("defaults to port 9876", () => {
        const src = generatePythonSidecar();
        expect(src).toContain("PORT = 9876");
    });
    it("honours a custom port", () => {
        const src = generatePythonSidecar({ port: 12345 });
        expect(src).toContain("PORT = 12345");
    });
    it("rejects out-of-range ports", () => {
        expect(() => generatePythonSidecar({ port: 0 })).toThrow(/invalid port/i);
        expect(() => generatePythonSidecar({ port: 70000 })).toThrow(/invalid port/i);
    });
    it("defaults to spawning the viewer", () => {
        const src = generatePythonSidecar();
        expect(src).toContain("DEFAULT_SPAWN = True");
    });
    it("disables default spawn when spawnViewer=false", () => {
        const src = generatePythonSidecar({ spawnViewer: false });
        expect(src).toContain("DEFAULT_SPAWN = False");
        expect(src).not.toContain("DEFAULT_SPAWN = True");
    });
    it("supports save mode + control protocol", () => {
        const src = generatePythonSidecar();
        expect(src).toContain("--save");
        expect(src).toContain('cmd == "save_now"');
        expect(src).toContain("rr.save(");
        expect(src).toContain('"ack": "saved"');
    });
    it("includes share base URL", () => {
        const src = generatePythonSidecar();
        expect(src).toContain('SHARE_BASE_URL = "https://sceneview.dev/rerun/"');
    });
    it("honours a custom share base URL", () => {
        const src = generatePythonSidecar({ shareBaseUrl: "https://example.dev/v/" });
        expect(src).toContain('SHARE_BASE_URL = "https://example.dev/v/"');
    });
    it("defaults application id to sceneview-bridge", () => {
        const src = generatePythonSidecar();
        expect(src).toContain('APPLICATION_ID = "sceneview-bridge"');
    });
    it("honours a custom recordingName", () => {
        const src = generatePythonSidecar({ recordingName: "robot-lab" });
        expect(src).toContain('APPLICATION_ID = "robot-lab"');
    });
    it("rejects an empty recordingName", () => {
        expect(() => generatePythonSidecar({ recordingName: "  " })).toThrow(/cannot be empty/i);
    });
    it("rejects a port that is not an integer instead of writing it as code", () => {
        for (const port of ["9876\nimport os", 9876.5, Number.NaN]) {
            expect(() => generatePythonSidecar({ port: port })).toThrow(/Invalid port/);
        }
    });
    it("preserves apostrophes and Unicode in the viewer URL outside the module docstring", () => {
        const shareBaseUrl = "https://example.org/O'Brien/été/";
        const source = generatePythonSidecar({ shareBaseUrl });
        expect(parseWithPython(source).SHARE_BASE_URL).toBe(shareBaseUrl);
        expect(source.slice(0, source.indexOf("from __future__"))).not.toContain(shareBaseUrl);
    });
    it("rejects raw control characters and line separators in the viewer URL", () => {
        for (const ch of ["\n", "\r", "\t", "\0", "\x1b", "\x7f", "\x85", "\u2028", "\u2029"]) {
            expect(() => generatePythonSidecar({ shareBaseUrl: "https://example.org/" + ch }))
                .toThrow(/shareBaseUrl cannot contain control characters/);
        }
    });
    it("dispatches all 5 event types", () => {
        const src = generatePythonSidecar();
        expect(src).toContain('kind == "camera_pose"');
        expect(src).toContain('kind == "plane"');
        expect(src).toContain('kind == "point_cloud"');
        expect(src).toContain('kind == "anchor"');
        expect(src).toContain('kind == "hit_result"');
    });
});
/** Parses a generated script with Python's own parser and reads its constants back. */
function parseWithPython(source) {
    const result = spawnSync("python3", [
        "-c",
        [
            "import ast, json, sys",
            "tree = ast.parse(sys.stdin.read())",
            "wanted = ('APPLICATION_ID', 'SHARE_BASE_URL', 'PORT')",
            "print(json.dumps({n.targets[0].id: ast.literal_eval(n.value) for n in tree.body",
            "    if isinstance(n, ast.Assign) and getattr(n.targets[0], 'id', None) in wanted}))",
        ].join("\n"),
    ], { input: source, encoding: "utf8" });
    expect(result.stderr).toBe("");
    expect(result.status).toBe(0);
    return JSON.parse(result.stdout);
}
describe("recordingName is data, never Python code", () => {
    const names = [
        'Salon "Nord"',
        "back\\slash",
        "trailing backslash\\",
        "line one\nline two\r\nline three",
        `quotes ' " """ and \\" mixed`,
        '"\nimport os\nos.system("true")\n#',
        "tab\there \u0000 nul",
        "Séjour 客厅 \u2028 🛋️",
        "${not} {a} %s template",
    ];
    for (const name of names) {
        it(`generates a script Python parses for ${JSON.stringify(name)}`, () => {
            const parsed = parseWithPython(generatePythonSidecar({ recordingName: name }));
            expect(parsed.APPLICATION_ID).toBe(name);
            expect(parsed.PORT).toBe(9876);
            expect(parsed.SHARE_BASE_URL).toBe("https://sceneview.dev/rerun/");
        });
    }
});
describe("pythonStringLiteral", () => {
    it("round-trips arbitrary text through Python's literal parser", () => {
        const value = "O'Brien \"\"\" été 🛋\n\r\t\0\\";
        const result = spawnSync("python3", [
            "-c", "import ast, json, sys; print(json.dumps(ast.literal_eval(sys.stdin.read())))",
        ], { input: pythonStringLiteral(value), encoding: "utf8" });
        expect(result.stderr).toBe("");
        expect(result.status).toBe(0);
        expect(JSON.parse(result.stdout)).toBe(value);
    });
    it("keeps the literal on one ASCII line", () => {
        const literal = pythonStringLiteral('a"b\\c\nd é 🛋');
        expect(literal).toBe('"a\\"b\\\\c\\u000ad \\u00e9 \\U0001f6cb"');
    });
    it("leaves an ordinary name readable", () => {
        expect(pythonStringLiteral("robot-lab")).toBe('"robot-lab"');
    });
});
describe("local save protocol (sample and generated sidecars)", () => {
    function runSave(script, path, mode, env = process.env) {
        const result = spawnSync("python3", [
            fileURLToPath(new URL("../src/__fixtures__/sidecar-save.py", import.meta.url)),
            script, path, mode,
        ], { encoding: "utf8", env });
        expect(result.stderr).toBe("");
        expect(result.status).toBe(0);
        return result.stdout.replaceAll("\r\n", "\n");
    }
    it.each([
        {
            base: "https://example.org/view/?theme=dark#viewer",
            viewer: "https://example.org/view/?theme=dark#viewer",
            share: "https://example.org/view/?theme=dark&url=<encoded-public-url>#viewer",
        },
        {
            base: "https://example.org/展示/%20",
            viewer: "https://example.org/%E5%B1%95%E7%A4%BA/%20",
            share: "https://example.org/%E5%B1%95%E7%A4%BA/%20?url=<encoded-public-url>",
        },
    ])("prints usable links and acknowledges save_now for $base on cp1252", ({ base, viewer, share }) => {
        const dir = realpathSync(mkdtempSync(join(tmpdir(), "rerun-save-")));
        try {
            const generated = join(dir, "rerun-bridge.py");
            writeFileSync(generated, generatePythonSidecar({ shareBaseUrl: base }));
            const path = join(dir, "recording.rrd");
            const stdout = runSave(generated, path, "explicit", { ...process.env, PYTHONIOENCODING: "cp1252" });
            const lines = stdout.split("\n");
            expect(lines).toContain(`[rerun-bridge] view locally -> drop the .rrd file on ${viewer}`);
            expect(stdout).toContain(`then share ${share}\n`);
            const ack = lines.find((line) => line.startsWith("ACK="));
            expect(JSON.parse(ack.slice(4))).toEqual({ type: "control", ack: "saved", path, events: 1 });
        }
        finally {
            rmSync(dir, { recursive: true, force: true });
        }
    });
    for (const mode of ["explicit", "disconnect"]) {
        it(`prints matching usable instructions on ${mode}, without a local viewer URL`, () => {
            const dir = realpathSync(mkdtempSync(join(tmpdir(), "rerun-save-")));
            try {
                const generated = join(dir, "rerun-bridge.py");
                writeFileSync(generated, generatePythonSidecar());
                const path = join(dir, "recording with spaces.rrd");
                const outputs = [
                    fileURLToPath(new URL("../../../../samples/android-demo/tools/rerun-bridge.py", import.meta.url)),
                    generated,
                ].map((script) => {
                    const stdout = runSave(script, path, mode);
                    expect(stdout).toContain(`SDK_SAVE=${path}`);
                    expect(stdout).toContain("saved 1 events");
                    expect(stdout).not.toMatch(/file:|file%3a|open in browser/i);
                    const instructions = stdout.split("\n").filter((line) => line.startsWith("[rerun-bridge] view locally ->") ||
                        line.startsWith("[rerun-bridge] to share ->"));
                    expect(instructions).toHaveLength(2);
                    expect(instructions[0]).toContain("drop the .rrd file on https://sceneview.dev/rerun/");
                    expect(instructions[1]).toContain("public HTTPS address ending in .rrd");
                    expect(instructions[1]).toContain("CORS");
                    expect(instructions[1]).toContain("https://sceneview.dev/rerun/?url=<encoded-public-url>");
                    const ackLine = stdout.split("\n").find((line) => line.startsWith("ACK="));
                    if (mode === "explicit") {
                        expect(JSON.parse(ackLine.slice(4))).toEqual({
                            type: "control", ack: "saved", path, events: 1,
                        });
                    }
                    else {
                        expect(ackLine).toBeUndefined();
                    }
                    return instructions;
                });
                expect(outputs[0]).toEqual(outputs[1]);
            }
            finally {
                rmSync(dir, { recursive: true, force: true });
            }
        });
    }
});
