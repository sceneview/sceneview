package io.github.sceneview.node

import android.graphics.Bitmap
import androidx.annotation.DrawableRes
import com.google.android.filament.MaterialInstance
import com.google.android.filament.RenderableManager
import com.google.android.filament.Texture
import com.google.android.filament.TextureSampler
import com.google.android.filament.utils.TextureType
import dev.romainguy.kotlin.math.normalize
import io.github.sceneview.EngineDestroyQueue
import io.github.sceneview.geometries.Plane
import io.github.sceneview.geometries.UvScale
import io.github.sceneview.loaders.MaterialLoader
import io.github.sceneview.math.Direction
import io.github.sceneview.math.Position
import io.github.sceneview.math.Size
import io.github.sceneview.texture.ImageTexture
import io.github.sceneview.texture.TextureSampler2D
import io.github.sceneview.texture.setBitmap

/**
 * A node that renders a [Bitmap] image on a flat textured plane in 3D space.
 *
 * Unless you specify [size], the plane keeps the image's aspect ratio with a diagonal of one
 * world unit. Assigning a new [bitmap] re-uploads the texture to the
 * GPU, rebuilds its mip levels from it, and optionally re-sizes the geometry.
 *
 * Multiple constructors are provided for loading from a [Bitmap], an asset file path, or a
 * drawable resource ID.
 *
 * @see PlaneNode
 * @see io.github.sceneview.texture.ImageTexture
 */
open class ImageNode private constructor(
    val materialLoader: MaterialLoader,
    bitmap: Bitmap,
    val texture: Texture,
    textureSampler: TextureSampler = TextureSampler2D(),
    size: Size? = null,
    center: Position = Plane.DEFAULT_CENTER,
    normal: Direction = Plane.DEFAULT_NORMAL,
    uvScale: UvScale = UvScale(1.0f),
    builderApply: RenderableManager.Builder.() -> Unit = {},
    /**
     * The instance [materialLoader] created and tracks, kept so [destroy] hands that very object
     * back. Never passed by a caller: the default runs once, ahead of the `PlaneNode` call.
     */
    private val imageMaterialInstance: MaterialInstance =
        materialLoader.createImageInstance(texture, textureSampler)
) : PlaneNode(
    engine = materialLoader.engine,
    size = size ?: bitmap.planeSize(),
    center = center,
    normal = normal,
    uvScale = uvScale,
    materialInstance = imageMaterialInstance,
    builderApply = builderApply
) {
    private var requestedSize = size

    /** The explicit plane size, or `null` to follow the bitmap's aspect ratio. */
    val size: Size? get() = requestedSize

    @JvmSynthetic
    internal fun updateImageGeometry(size: Size?, center: Position, normal: Direction) {
        requestedSize = size
        updateGeometry(size = size ?: bitmap.planeSize(), center = center, normal = normal)
    }

    var bitmap = bitmap
        set(value) {
            field = value
            texture.setBitmap(engine, value.sizedFor(texture))
            // The upload writes level 0 only. A quad drawn smaller than its bitmap (a label a few
            // centimetres wide) is sampled from the lower mip levels, which would keep the image
            // the texture was built with: rebuild them from the new one, as the build did.
            if (texture.levels > 1) texture.generateMipmaps(engine)
            if (requestedSize == null) updateGeometry(size = value.planeSize())
        }

    constructor(
        materialLoader: MaterialLoader,
        bitmap: Bitmap,
        /**
         * `null` to adjust size on the normalized image size
         */
        size: Size? = null,
        center: Position = Plane.DEFAULT_CENTER,
        normal: Direction = Plane.DEFAULT_NORMAL,
        uvScale: UvScale = UvScale(1.0f),
        type: TextureType = ImageTexture.DEFAULT_TYPE,
        textureSampler: TextureSampler = TextureSampler2D(),
        builderApply: RenderableManager.Builder.() -> Unit = {},
        textureBuilderApply: ImageTexture.Builder.() -> Unit = {}
    ) : this(
        materialLoader = materialLoader,
        bitmap = bitmap,
        texture = ImageTexture.Builder()
            .bitmap(bitmap)
            .type(type)
            .apply(textureBuilderApply)
            .build(materialLoader.engine),
        textureSampler = textureSampler,
        size = size,
        center = center,
        normal = normal,
        uvScale = uvScale,
        builderApply = builderApply
    )

    constructor(
        materialLoader: MaterialLoader,
        /**
         * `null` to adjust size on the normalized image size
         */
        size: Size? = null,
        center: Position = Plane.DEFAULT_CENTER,
        normal: Direction = Plane.DEFAULT_NORMAL,
        uvScale: UvScale = UvScale(1.0f),
        imageFileLocation: String,
        type: TextureType = ImageTexture.DEFAULT_TYPE,
        textureSampler: TextureSampler = TextureSampler2D(),
        builderApply: RenderableManager.Builder.() -> Unit = {},
        textureBuilderApply: ImageTexture.Builder.() -> Unit = {}
    ) : this(
        materialLoader = materialLoader,
        bitmap = ImageTexture.getBitmap(materialLoader.assets, imageFileLocation, type),
        size = size,
        center = center,
        normal = normal,
        uvScale = uvScale,
        type = type,
        textureSampler = textureSampler,
        builderApply = builderApply,
        textureBuilderApply = textureBuilderApply
    )

    constructor(
        materialLoader: MaterialLoader,
        /**
         * `null` to adjust size on the normalized image size
         */
        size: Size? = null,
        center: Position = Plane.DEFAULT_CENTER,
        normal: Direction = Plane.DEFAULT_NORMAL,
        uvScale: UvScale = UvScale(1.0f),
        @DrawableRes imageResId: Int,
        type: TextureType = ImageTexture.DEFAULT_TYPE,
        textureSampler: TextureSampler = TextureSampler2D(),
        builderApply: RenderableManager.Builder.() -> Unit = {},
        textureBuilderApply: ImageTexture.Builder.() -> Unit = {}
    ) : this(
        materialLoader = materialLoader,
        bitmap = ImageTexture.getBitmap(materialLoader.context, imageResId, type),
        size = size,
        center = center,
        normal = normal,
        uvScale = uvScale,
        type = type,
        textureSampler = textureSampler,
        builderApply = builderApply,
        textureBuilderApply = textureBuilderApply
    )

    fun setBitmap(fileLocation: String, type: TextureType = ImageTexture.DEFAULT_TYPE) {
        bitmap = ImageTexture.getBitmap(materialLoader.assets, fileLocation, type)
    }

    fun setBitmap(@DrawableRes drawableResId: Int, type: TextureType = ImageTexture.DEFAULT_TYPE) {
        bitmap = ImageTexture.getBitmap(materialLoader.context, drawableResId, type)
    }

    /**
     * Releases the [MaterialInstance] and frame-defers destruction of the GPU [Texture].
     *
     * A live [MaterialInstance] must not sample a destroyed texture: `Renderer.beginFrame`
     * commits every instance on the engine, and aborts natively on a dead binding. Destroying
     * the instance removes it from that list synchronously. The per-`Engine`
     * [io.github.sceneview.EngineDestroyQueue] gives other instances disposed later in the same
     * teardown a few engine frames to release their bindings; it does not reclaim live instances
     * for them. See the queue's contract and sceneview/sceneview#874.
     *
     * The instance destroyed is the one this node created, never [materialInstance]: that getter
     * reads back from the `RenderableManager` and builds a new wrapper on every call, and an
     * instance the caller swapped in is theirs to destroy (sceneview/sceneview#4285).
     */
    override fun destroy() {
        // Once only (#4259): a second call would free handles, material instances and an
        // entity id that may already belong to another node.
        if (isDestroyed) return
        super.destroy()
        materialLoader.destroyMaterialInstance(imageMaterialInstance)
        // Leave the teardown margin for any other instances still sampling this texture (#874).
        EngineDestroyQueue.of(engine).enqueueTexture(texture)
    }
}

private fun Bitmap.planeSize() = normalize(Size(width.toFloat(), height.toFloat()))

/**
 * This bitmap at the size [texture] was built with.
 *
 * Filament reads a whole level from the bitmap it is given. With a smaller one it ends the process
 * ("buffer overflow"), and with one of another shape the picture is sheared. The quad already takes
 * the proportions of the new bitmap, so the pixels only have to fill the texture.
 */
private fun Bitmap.sizedFor(texture: Texture): Bitmap {
    val width = texture.getWidth(0)
    val height = texture.getHeight(0)
    return if (this.width == width && this.height == height) {
        this
    } else {
        Bitmap.createScaledBitmap(this, width, height, true)
    }
}
