package io.github.sceneview.demo.demos

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** `TextNode` neither wraps nor shrinks its text: a longer name is cut at both ends, on the surface. */
class ContactShadowNamesTest {

    @Test
    fun `the names painted in front of the twins fit their picture in every language`() {
        val files = File("src/main/res").listFiles().orEmpty()
            .map { it.resolve("strings_demo_contact_shadow_preview.xml") }.filter { it.isFile }
        assertTrue("English and French at least, found $files", files.size >= 2)
        for (file in files) {
            val names = NAME.findAll(file.readText()).map { it.groupValues[1] }.toList()
            assertEquals("$file", 2, names.size)
            for (name in names) assertTrue("$file: \"$name\" is too long", name.length <= LONGEST_NAME)
        }
    }

    private companion object {
        val NAME = Regex("""name="contact_shadow_label_with(?:out)?">([^<]+)<""")

        /** "Ombre de contact": as wide as the 512 px picture takes at the size of these names. */
        const val LONGEST_NAME = 16
    }
}
