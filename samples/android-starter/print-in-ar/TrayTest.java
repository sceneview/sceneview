package io.github.sceneview.sample.print;

import io.github.sceneview.core.model.ModelConverter;
import io.github.sceneview.core.model.ModelFormat;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import static org.junit.Assert.*;

/** Check the bundled SceneView tray at the renderer boundary, without a camera or a GPU. */
public class TrayTest {
    @Test public void extensionlessDocumentKeepsTheTrayUprightAndAtFileScale() throws Exception {
        byte[] source;
        try (var stream = getClass().getResourceAsStream("/desk-tray.3mf")) {
            assertNotNull(stream);
            source = stream.readAllBytes();
        }
        var format = ModelFormat.Companion.sniff("content://downloads/document/42", source);
        assertEquals(ModelFormat.THREE_MF, format);
        var glb = ModelConverter.INSTANCE.toGlb(source, format, null);
        var length = ByteBuffer.wrap(glb).order(ByteOrder.LITTLE_ENDIAN).getInt(12);
        var doc = new JSONObject(new String(glb, 20, length, StandardCharsets.UTF_8));

        // This fixture has a single build item, one mesh and one color.
        var nodes = doc.getJSONArray("nodes");
        var scene = doc.getJSONArray("scenes").getJSONObject(doc.getInt("scene"));
        var root = nodes.getJSONObject(scene.getJSONArray("nodes").getInt(0));
        var item = nodes.getJSONObject(root.getJSONArray("children").getInt(0));
        var mesh = doc.getJSONArray("meshes").getJSONObject(item.getInt("mesh"));
        var attributes = mesh.getJSONArray("primitives").getJSONObject(0).getJSONObject("attributes");
        var positions = doc.getJSONArray("accessors").getJSONObject(attributes.getInt("POSITION"));
        assertTrue(positions.getInt("count") > 0);

        // The printer's +Z becomes +Y. The bottom sits at y=0 and depth runs toward -Z.
        var build = item.getJSONArray("matrix");
        var units = root.getJSONArray("matrix");
        assertArrayEquals(new double[]{-0.060, 0, 0.030},
                transform(units, transform(build, corner(positions.getJSONArray("min")))), 1e-6);
        assertArrayEquals(new double[]{0.060, 0.024, -0.030},
                transform(units, transform(build, corner(positions.getJSONArray("max")))), 1e-6);
    }

    private static double[] corner(JSONArray v) throws Exception {
        return new double[]{v.getDouble(0), v.getDouble(1), v.getDouble(2)};
    }

    private static double[] transform(JSONArray matrix, double[] v) throws Exception {
        var out = new double[3];
        for (int i = 0; i < 3; i++) {
            out[i] = matrix.getDouble(i) * v[0] + matrix.getDouble(i + 4) * v[1]
                    + matrix.getDouble(i + 8) * v[2] + matrix.getDouble(i + 12);
        }
        return out;
    }
}
