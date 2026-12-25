/**
 * The two tools that show a 3D file from the user, as opposed to the public URL of `view_3d_model`.
 *
 * - `open_3d_file` is a file entrypoint of ChatGPT desktop
 *   (https://github.com/openai/mcp-extensions/blob/main/docs/spec.md): the person clicks an STL, a
 *   3MF or a GLB and picks SceneView as its viewer. No model is involved, so it stays out of the
 *   assistant's list.
 * - `view_3d_file` is what the assistant calls, with a file attached to the conversation or without
 *   one: the view then asks the person to choose the file.
 *
 * Neither tool reads the file. The server sees a name and an address, and the view does the rest:
 * see `widget-file.ts`.
 */

import type { ToolDefinition, ToolResult } from "./tools/types.js";
import { OPENABLE_EXTENSIONS } from "./widget-file.js";
import { WIDGET_3D_FILE_URI } from "./widgets.js";

const FORMATS = "STL, 3MF, GLB, OBJ or PLY";

export const MODEL_FILE_TOOLS: ToolDefinition[] = [
  {
    name: "view_3d_file",
    description: `Shows a 3D file of the user (${FORMATS}) in the conversation: the part in 3D with its width, depth and height, volume and mesh state, and a way to see its size in AR on a phone. Pass the file attached to the conversation when there is one. Without a file, the view asks the user to choose or drop it, so call it with no arguments when someone wants to look at, measure or check a 3D file they have. The file is read inside the view and never uploaded to SceneView. For a public URL use \`view_3d_model\`.`,
    inputSchema: {
      type: "object",
      properties: {
        file: {
          type: "object",
          description: `The attached 3D file (${FORMATS}). Leave out when the conversation has none.`,
          properties: {
            download_url: { type: "string", description: "Temporary address of the file." },
            file_id: { type: "string", description: "Identifier of the file." },
            mime_type: { type: "string", description: "Media type of the file." },
            file_name: { type: "string", description: "Name of the file, with its extension." },
          },
          required: ["download_url", "file_id"],
          additionalProperties: false,
        },
      },
      additionalProperties: false,
    },
    annotations: {
      readOnlyHint: true,
      openWorldHint: false,
      destructiveHint: false,
      title: "View a 3D file",
    },
    _meta: {
      ui: { resourceUri: WIDGET_3D_FILE_URI },
      "openai/outputTemplate": WIDGET_3D_FILE_URI,
      "openai/fileParams": ["file"],
      "openai/toolInvocation/invoking": "Opening the 3D viewer",
      "openai/toolInvocation/invoked": "3D viewer ready",
    },
  },
  {
    name: "open_3d_file",
    description: `Opens a ${FORMATS} file in the SceneView viewer when the user picks it in the app. The app calls this tool; to show a file from the conversation use \`view_3d_file\`.`,
    inputSchema: {
      type: "object",
      properties: {
        file: {
          type: "object",
          description: "The file the user opened.",
          properties: {
            name: { type: "string", description: "Name of the file, with its extension." },
            resourceUri: {
              type: "string",
              description:
                "Opaque address the app gives to the view, which reads the file with it.",
            },
          },
          required: ["name", "resourceUri"],
        },
      },
      required: ["file"],
    },
    annotations: {
      readOnlyHint: true,
      openWorldHint: false,
      destructiveHint: false,
      title: "3D file viewer",
    },
    _meta: {
      ui: { resourceUri: WIDGET_3D_FILE_URI, visibility: ["app"] },
      "openai/outputTemplate": WIDGET_3D_FILE_URI,
      "openai/ui": {
        entrypoints: [{ type: "file", extensions: [...OPENABLE_EXTENSIONS] }],
      },
    },
  },
];

type FileArgument = Record<string, unknown> | undefined;

function fileArgument(args: Record<string, unknown> | undefined): FileArgument {
  const file = args?.file;
  return file && typeof file === "object" && !Array.isArray(file)
    ? (file as Record<string, unknown>)
    : undefined;
}

const text = (value: unknown): string => (typeof value === "string" ? value.trim() : "");

/** Answers both tools. The addresses are never echoed: the view gets them from the app. */
export function showModelFile(
  toolName: string,
  args: Record<string, unknown> | undefined
): ToolResult {
  const file = fileArgument(args);
  const _meta = { ui: { resourceUri: WIDGET_3D_FILE_URI } };

  if (toolName === "open_3d_file") {
    if (!text(file?.resourceUri)) {
      return {
        content: [
          {
            type: "text",
            text: "open_3d_file opens the file that the app hands over (`file.name`, `file.resourceUri`). To show a file from the conversation, call view_3d_file.",
          },
        ],
        isError: true,
      };
    }
    return {
      content: [
        {
          type: "text",
          text: `${text(file?.name) || "The file"} is open in the SceneView viewer.`,
        },
      ],
      _meta,
    };
  }

  const name = text(file?.file_name);
  const attached = Boolean(text(file?.download_url) || text(file?.file_id));
  return {
    content: [
      {
        type: "text",
        text: attached
          ? `The 3D viewer is opening ${name || "the attached file"}. It reads the size from the file itself, so do not state dimensions until the view has reported them or the user has read them out.`
          : `The 3D viewer is on screen and waits for the user to choose or drop a ${FORMATS} file. Nothing has been read yet.`,
      },
    ],
    _meta,
  };
}
