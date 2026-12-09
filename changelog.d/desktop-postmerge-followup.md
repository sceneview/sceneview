<!-- category: Fixed -->
- Desktop model downloads honor session cookies. Cancelling a download closes the connection even when the response has stalled.
- Bundled desktop glTF models resolve buffer and image URIs and preserve metadata URIs. Image MIME detection uses the declared type, then the file signature, then the extension. The viewer reports a WebP-only texture through `onError` when a material references it.
