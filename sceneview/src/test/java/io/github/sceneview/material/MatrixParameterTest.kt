package io.github.sceneview.material

import com.google.android.filament.MaterialInstance
import com.google.android.filament.MaterialInstance.FloatElement
import dev.romainguy.kotlin.math.Float2
import dev.romainguy.kotlin.math.Float3
import dev.romainguy.kotlin.math.Float4
import dev.romainguy.kotlin.math.Mat3
import dev.romainguy.kotlin.math.Mat4
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements

/**
 * What a shader reads of a matrix set on a material.
 *
 * A `Mat3` used to be sent as four `float4`: Filament read 16 floats from an array of 9, packed a
 * `mat3` that a uniform buffer pads, and wrote over the parameter declared next. Even the identity
 * drew a texture whose `v` was its `u`.
 */
@RunWith(RobolectricTestRunner::class)
@Config(
    manifest = Config.NONE, sdk = [34],
    instrumentedPackages = ["com.google.android.filament"],
    shadows = [MatrixParameterTest.UniformBuffer::class],
)
class MatrixParameterTest {

    private val material = MaterialInstance.wrap(1L)

    @Before
    fun clear() = uniforms.fill(NEXT_PARAMETER)

    /** `(vec3(uv, 1.0) * materialParams.baseColorUvMatrix).xy`, from gltfio's `base.mat.in`. */
    private fun sampledAt(uv: Float2): Float2 {
        fun column(index: Int) = uniforms.sliceArray(index * 4 until index * 4 + 3)
        fun dot(column: FloatArray) = uv.x * column[0] + uv.y * column[1] + column[2]
        return Float2(dot(column(0)), dot(column(1)))
    }

    @Test
    fun `the identity leaves a texture as it is`() {
        for (set in uvMatrixSetters) {
            clear()
            material.set(Mat3())

            assertEquals(Float2(0.25f, 0.75f), sampledAt(Float2(0.25f, 0.75f)))
        }
    }

    @Test
    fun `a UV matrix repeats and shifts a texture`() {
        material.setBaseColorUvMatrix(
            Mat3(x = Float3(2f, 0f, 0.5f), y = Float3(0f, 2f, 0f), z = Float3(0f, 0f, 1f))
        )

        assertEquals(Float2(1f, 1.5f), sampledAt(Float2(0.25f, 0.75f)))
    }

    @Test
    fun `a Mat3 leaves the next parameter alone`() {
        material.setParameter("matrix", Mat3())

        // std140: three columns, each one padded to four floats. `roughnessFactor` comes next.
        assertEquals(List(4) { NEXT_PARAMETER }, uniforms.drop(12))
    }

    @Test
    fun `a Mat4 is written column by column`() {
        material.setParameter(
            "matrix",
            Mat4(Float4(1f, 2f, 3f, 4f), Float4(5f, 6f, 7f, 8f), Float4(9f, 10f, 11f, 12f), Float4(13f, 14f, 15f, 16f))
        )

        assertEquals(List(16) { it + 1f }, uniforms.toList())
    }

    /**
     * `MaterialInstance.cpp` and `UniformBuffer.cpp` of Filament 1.77.3: `count` elements read one
     * after the other, whatever the length of the array, and each written at a multiple of 16 bytes.
     */
    @Implements(MaterialInstance::class)
    class UniformBuffer {
        @Implementation
        fun setParameter(name: String, type: FloatElement, values: FloatArray, offset: Int, count: Int) {
            val (size, elements) = when (type) {
                FloatElement.FLOAT -> 1 to count
                FloatElement.FLOAT2 -> 2 to count
                FloatElement.FLOAT3 -> 3 to count
                FloatElement.FLOAT4 -> 4 to count
                FloatElement.MAT3 -> 3 to count * 3 // "pretend each mat3 is an array of 3 float3"
                FloatElement.MAT4 -> 4 to count * 4
            }
            repeat(elements * size) { index ->
                uniforms[index / size * 4 + index % size] = values.getOrElse(offset + index) { PAST_THE_ARRAY }
            }
        }
    }

    private companion object {
        const val NEXT_PARAMETER = 0.4f

        /** Whatever the memory after the array holds. */
        const val PAST_THE_ARRAY = Float.NaN

        val uniforms = FloatArray(16)

        val uvMatrixSetters = listOf(
            MaterialInstance::setBaseColorUvMatrix,
            MaterialInstance::setMetallicRoughnessUvMatrix,
            MaterialInstance::setNormalUvMatrix,
            MaterialInstance::setOcclusionUvMatrix,
            MaterialInstance::setemissiveUvMatrix,
            MaterialInstance::setClearCoatUvMatrix,
            MaterialInstance::setClearCoatRoughnessUvMatrix,
            MaterialInstance::setClearCoatNormalUvMatrix,
        )
    }
}
