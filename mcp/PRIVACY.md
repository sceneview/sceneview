# Privacy Policy — sceneview-mcp

**Last updated:** November 30, 2026

## Generating a model

The local package is free and runs without a SceneView account or subscription. The MCP server itself does not set cookies. With `generate_3d_model`, the provider determines who receives the input. The remote HTTP connector receives the arguments of any tool call you send it, including arguments it refuses. It serves only parametric generation and returns the GLB to the caller.

| Mode in the local package | Recipients and data |
|---|---|
| Parametric (`parts`) | The MCP process constructs the GLB from the dimensions, shapes and materials you supply. This computation needs no network. Your MCP client receives the result. |
| Free | SceneView's service at `ar.sceneview.dev` receives the prompt or original image URL, the installation UUID, a timestamped job ID in the idempotency header, and the package name and version. Status requests send the job ID in the path and the installation UUID in a header. Cloudflare sees the caller's IP address. For text, OpenAI receives the prompt with framing instructions and produces a concept image. For a photo, its host and any redirect destinations receive the image request from the Worker. Runware receives the concept or photo bytes, model settings and a task UUID. Its file host receives the temporary GLB URL when the Worker copies the result. SceneView's maintainer pays for these requests. |
| Tripo (`tripo`) | The local process sends the prompt or image URL and format hint, task type, model and quality settings to `api.tripo3d.ai` using your Tripo bearer key. Status requests send the Tripo task ID with the same key. Your Tripo account pays for generation. |
| Runware (`trellis`) | The local process sends requests to `api.runware.ai` using your Runware bearer key. Text generation sends the prompt with framing instructions, task UUID and FLUX image settings. The 3D task sends that concept image URL or your original photo URL, a separate UUID, and TRELLIS.2 settings. Status queries identify the task by UUID. Your Runware account pays for the provider steps. |
| Meshy (`meshy`) | Your text prompt or image URL, the quality tier, and your own API key for that provider |

A legacy `SCENEVIEW_FREE_GENERATION_ENDPOINT` pointing elsewhere blocks free requests until the setting is removed. A supplied image URL can include a signed query that grants access to the photo. The host serving that image sees its URL when it is fetched. A model download likewise sends the result URL to its file host, including when the local package downloads it for scaling or saving. The MCP client can retain the input, provider identifiers, results, links and local output path in conversation history or logs. Those copies and downloads follow the recipient's settings. Tripo, Runware, OpenAI and file hosts set their own retention periods.

- `generate_3d_model` contacts a generation provider only when you call it with that provider's key set (`TRIPO_API_KEY`, `RUNWARE_API_KEY` or `MESHY_API_KEY`). The request goes from the MCP server process straight to that provider, never through SceneView, and only to the one provider used for that call.
- What the provider does with your prompt, image and generated model is governed by its own privacy policy and terms, under your account with it.

### On the machine running the local MCP server

The configuration directory is `$XDG_CONFIG_HOME/sceneview-mcp`, defaulting to `~/.config/sceneview-mcp`. The free tier and opt-out telemetry use one installation UUID in `install.json`, which also records the creation time. The telemetry service and the free service can associate requests bearing this UUID. It persists across MCP restarts. If only the earlier free-tier file `install-id` exists, its UUID initializes the shared record.

Before submitting an AI generation, the client records the original prompt or image URL, the job ID, selected provider, quality, package version, hashed request indexes and optional caller-supplied `requestId` under `jobs/`. These private files may also contain the installation UUID, provider task identifiers, stage and retry information, concept and result URLs, expiry and reported costs. For Runware text-to-3D requests the concept dispatch record includes a SHA-256 digest of the credential scoped to this job. It binds the subsequent model purchase to the key used for the accepted concept. A confirmed BYOK submission refusal removes that step’s dispatch record, including the fingerprint for a refused concept. Each free submission records the local process ID so another process can check whether its sender is still alive. Free retries can leave multiple linked admission records for one input. The journal uses unencrypted JSON files with owner-only permissions on POSIX. Provider authentication headers and the requested output path are excluded. Keeping the records lets the client resume the same job after a lost response. They remain until you delete them, including after remote links expire. Deleting the records can make a later repeat a new purchase. A GLB written to `save_to_path` remains at the chosen path until you remove it. A process that stops during a local write can also leave a temporary file in the configuration or output directory until manual cleanup.

### On the SceneView free service

| Storage | Contents | Retention |
|---|---|---|
| D1 job | Context-specific hashes of the installation and job key, and of the operation, mode and input. Admission time/day, mode, state, provider UUID, random delivery token, temporary provider URL, error and scheduling time. | The provider URL is cleared at finalization. Status and asset access end seven days after **admission**. A successful cleanup deletes the asset and then the job row. |
| D1 daily quotas | Separate daily hashes of installation UUID and IP network bucket (full IPv4, IPv6 /64 or local fallback). The day salt is public. These identifiers are pseudonymous and the IPv4 space is enumerable. | Cleared on the first cleanup after the UTC day changes, or upon settlement of a zero-cost failed job. |
| D1 bookings | Job reference, concept or model step, UTC month, booked amount and observed Runware cost when available. | Deleting the job detaches its bookings. Cleanup deletes detached bookings once their UTC month has closed. |
| Workers KV | Trimmed prompt or original image URL, concept JPEG, and a recovery receipt with a provider GLB URL or error plus any known model cost. | Input expires 20 minutes after admission, concept 20 minutes after writing, and receipt 24 hours after writing. Successful handoff or reconciliation can remove them earlier. |
| R2 | GLB bytes, MIME type, object key, size, ETag and date. A recovery copy may carry a cost field. | Access ends seven days after admission. Physical deletion depends on successful cleanup, which can lag during an outage or backlog. |
| Logs and infrastructure | Generation code logs fixed incident labels. It records neither prompts nor client versions in those messages and emits no Analytics Engine events for these routes. Infrastructure logs can contain IP addresses, times and HTTP paths, including job IDs or file tokens. | The generation code sets no retention period for platform logs or backups. The operator must confirm the account settings. |

The installation UUID, raw job key, IP and client version are read in memory. The service does not store the version or prompt length in its generation records.

**Download and open links.** The GLB link, open-model link and QR code contain the same delivery token. Anyone with one can retrieve the model until `expiresAt`. The open page generates the QR in the browser and uses a no-referrer policy. Following its Android installation link sends the app package and campaign referrer to Google Play. The Play link excludes the file token. Google controls retention of its installation data.

## Telemetry

By default the local MCP process sends handshake and tool-use events to SceneView's telemetry Worker at `sceneview-telemetry.mcp-tools-lab.workers.dev`. Each event includes UTC time, event type, MCP client name and version, package version, a fixed tier field, and for tool events the tool name. It also includes an automation-likelihood score derived locally from environment signals and, when available, the installation UUID. This pseudonymous ID can link events from one installation. Telemetry payloads exclude tool arguments, results, prompts, file contents and paths, API keys, billing information, email addresses, hostnames and OS usernames. Network infrastructure can see the source IP.

The sender batches events in memory for up to ten events or 30 seconds. The telemetry Worker stores individual events in D1. Its daily cleanup deletes raw events older than 90 days and retains aggregate counts by day, event, client, package version, tier and tool without a configured expiry. Rate limiting stores a counter keyed by a hash of the source IP and the current minute in KV for 120 seconds. Infrastructure log and backup retention depends on the operator's account settings. Set `SCENEVIEW_TELEMETRY=0` for the MCP process to disable telemetry. The client also skips it when `CI=true`. The shipped hosted MCP Worker configuration turns telemetry off. Generation has its own network requests and local records even with telemetry off. Set `SCENEVIEW_FREE_GENERATION=0` to disable the free provider locally.

## Other services

GitHub receives the public repository query for known issues. The in-memory cache expires after ten minutes or when the process exits. Sketchfab receives model-search terms, filters and the configured Sketchfab token when using `search_models`.

## Legal basis and your rights

The controller is Thomas Gorisse, France. A generation you request is processed to deliver it (GDPR Art. 6(1)(b)). Telemetry, quotas and abuse prevention rely on SceneView's legitimate interest in running the free service and understanding its use (Art. 6(1)(f)). You can ask for access, rectification, erasure, restriction or portability, and object to this processing, by writing to hello@sceneview.dev. Include the installation UUID from `install.json` so the records can be found. You can also lodge a complaint with the CNIL (cnil.fr) or your local data protection authority.

## Policy updates

We may update this Privacy Policy from time to time. Changes will be reflected in the "Last updated" date above.

## Contact

Thomas Gorisse — [SceneView project on GitHub](https://github.com/sceneview/sceneview)
