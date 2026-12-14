<!-- category: Fixed -->
- Up to 64 desktop model downloads can run at once, or fewer if the app sets a lower `kotlinx.coroutines.io.parallelism`. They honor session cookies. Cancelling a download closes the connection even when the response has stalled.
- Bundled desktop glTF models resolve buffer and image URIs and preserve metadata URIs. Image data URIs use the validated base MIME type without parameters, falling back to the file signature and then the extension.
