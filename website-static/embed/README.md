# SceneView 3D Embed

Embed interactive 3D models on any website — like a YouTube embed, but for 3D.

## Quick Start

```html
<iframe
  src="https://sceneview.dev/embed?model=https://modelviewer.dev/shared-assets/models/Astronaut.glb"
  width="600"
  height="400"
  frameborder="0"
  allow="autoplay; xr-spatial-tracking"
  allowfullscreen
></iframe>
```

For a chrome-less, viewport-sized iframe without the attribution footer, use
[`/preview/embed.html?model=URL_TO_GLB`](https://sceneview.dev/preview/embed.html?model=https%3A%2F%2Fraw.githubusercontent.com%2FKhronosGroup%2FglTF-Sample-Assets%2Fmain%2FModels%2FWaterBottle%2FglTF-Binary%2FWaterBottle.glb)
as the snippet’s `src`. It follows the page theme (`?theme=light` or `?theme=dark`).

## URL Format

```
https://sceneview.dev/embed?model=URL_TO_GLB
```

The `model` parameter is **required** and must be a publicly accessible URL to a `.glb` or `.gltf` file.

## Parameters

| Parameter    | Default  | Description                                      |
|--------------|----------|--------------------------------------------------|
| `model`      | required | URL to a `.glb` or `.gltf` 3D model              |
| `autorotate` | `true`   | Auto-rotate the model (`true` / `false`)          |
| `bg`         | page     | Background color as 3- or 6-digit hex (`ff0000` or `f00`; a raw `#` would start the URL fragment, so write `%23f00` if you need it) for the page, the frame and the 3D; text switches to the light or dark theme to stay readable unless `theme` is set |
| `nofooter`   | —        | Hide the "Powered by SceneView" footer if present |

## Examples

### Basic embed

```html
<iframe
  src="https://sceneview.dev/embed?model=https://modelviewer.dev/shared-assets/models/Astronaut.glb"
  width="100%" height="400" frameborder="0"
></iframe>
```

### Custom background, no rotation

```html
<iframe
  src="https://sceneview.dev/embed?model=https://example.com/shoe.glb&autorotate=false&bg=ffffff"
  width="100%" height="500" frameborder="0"
></iframe>
```

### Black background

```html
<iframe
  src="https://sceneview.dev/embed?model=https://example.com/robot.glb&bg=000000"
  width="400" height="400" frameborder="0"
></iframe>
```

## Tips

- **CORS**: The model URL must allow cross-origin requests. Most CDNs and GitHub raw URLs work out of the box.
- **File size**: Keep models under 10 MB for fast loading. Use [gltf-transform](https://gltf-transform.dev/) to optimize.
- **Responsive**: Use `width="100%"` on the iframe and set a fixed height for responsive layouts.
- **HTTPS**: Both the embed URL and the model URL must use HTTPS.

## Hosting Your Own Models

You can host `.glb` files anywhere that serves them over HTTPS with proper CORS headers:

- **GitHub Pages** — commit to a repo and use the raw URL
- **Cloudflare R2 / AWS S3** — object storage with public access
- **Your own server** — serve with `Access-Control-Allow-Origin: *`

## License

The embed widget is part of [SceneView](https://github.com/sceneview/sceneview), licensed under Apache 2.0.
