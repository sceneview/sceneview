<!-- category: Fixed -->
- **Web model node ownership.** Multiple model nodes loading the same URL now keep independent assets. Destroying a node releases only its own asset and invalidates pending callbacks, preventing access to freed Filament handles.
- **Web canvas and video texture updates.** A failed texture upload now retries with one new texture and propagates a persistent error instead of recursively blocking the main thread.
