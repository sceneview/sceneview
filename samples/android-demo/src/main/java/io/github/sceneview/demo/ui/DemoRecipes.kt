package io.github.sceneview.demo.ui

import org.json.JSONArray

/**
 * Concise, CI-compiled Jetpack Compose recipes sourced from the `samples/recipes` directory
 * (packaged in `demo_recipes.json`). Displayed in-app by [DemoCodeSheet] so developers can
 * inspect and copy the Compose snippet or AI prompt, and open the recipe page on sceneview.dev.
 */
internal data class DemoRecipe(
    val demoId: String,
    val slug: String,
    val artifact: String,
    val prompt: String,
    val kotlinCode: String,
) {
    val docsUrl: String get() = "https://sceneview.dev/docs/recipes/$slug/"

    fun dependencyLine(versionName: String): String {
        val version = versionName.substringBefore('-').ifBlank { "4.82.1" }
        return "implementation(\"io.github.sceneview:$artifact:$version\")"
    }
}

internal object DemoRecipes {
    val all: List<DemoRecipe> by lazy { loadRecipes() }

    private val byDemoId: Map<String, DemoRecipe> by lazy { all.associateBy { it.demoId } }

    fun forDemo(demoId: String?): DemoRecipe? = demoId?.let(byDemoId::get)

    private fun loadRecipes(): List<DemoRecipe> {
        val stream = DemoRecipes::class.java.classLoader?.getResourceAsStream("demo_recipes.json")
            ?: return emptyList()
        val json = stream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        val array = JSONArray(json)
        return List(array.length()) { index ->
            val obj = array.getJSONObject(index)
            DemoRecipe(
                demoId = obj.getString("demoId"),
                slug = obj.getString("slug"),
                artifact = obj.getString("artifact"),
                prompt = obj.getString("prompt"),
                kotlinCode = obj.getString("kotlinCode"),
            )
        }
    }
}
