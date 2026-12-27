import io.github.sceneview.core.obj.ObjLoader
import io.github.sceneview.core.ply.PlyLoader
import io.github.sceneview.core.stl.StlLoader
import io.github.sceneview.core.threemf.ThreeMfUnit

// ByteArray is an Int8Array on both sides. No Kotlin objects cross the module boundary.
@JsExport
fun convertMesh(bytes: ByteArray, format: String, unit: String): ByteArray {
    val sourceUnit = when (unit) {
        "mm" -> ThreeMfUnit.MILLIMETER
        "cm" -> ThreeMfUnit.CENTIMETER
        "m" -> ThreeMfUnit.METER
        "in" -> ThreeMfUnit.INCH
        else -> throw IllegalArgumentException("Unknown model unit. Use mm, cm, m or in.")
    }
    return when (format) {
        "STL" -> StlLoader.toGlb(bytes, sourceUnit)
        "OBJ" -> ObjLoader.toGlb(bytes, sourceUnit)
        "PLY" -> PlyLoader.toGlb(bytes, sourceUnit)
        else -> throw IllegalArgumentException("Expected STL, OBJ or a PLY mesh.")
    }
}
