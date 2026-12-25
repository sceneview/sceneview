package io.github.sceneview.demo.ui

import io.github.sceneview.demo.DemoEntry
import org.json.JSONArray

/**
 * The Jetpack Compose recipes shown in the app by [DemoCodeSheet]: the Kotlin file and the prompt of
 * `samples/recipes/<slug>.md`. `demo_recipes.json` is generated from these files by
 * `tools/generate-recipes-index.mjs`. Which demo shows which recipe is [DemoEntry.recipe].
 */
internal data class DemoRecipe(
    val slug: String,
    val artifact: String,
    val extraDependencies: List<String>,
    val prompt: String,
    val kotlinCode: String,
) {
    fun dependencyLine(versionName: String): String {
        val version = versionName.substringBefore('-').ifBlank { "4.82.1" }
        return "implementation(\"io.github.sceneview:$artifact:$version\")"
    }

    /** Every line that the Kotlin file needs in Gradle, one per line: SceneView, then the extras. */
    fun dependencyBlock(versionName: String): String =
        (listOf(dependencyLine(versionName)) + extraDependencies).joinToString("\n")
}

internal object DemoRecipes {
    val all: List<DemoRecipe> by lazy { loadRecipes() }

    private val bySlug: Map<String, DemoRecipe> by lazy { all.associateBy { it.slug } }

    /** The recipe that the app carries for [demo], or null: "Get the code" then opens its page. */
    fun forDemo(demo: DemoEntry?): DemoRecipe? = demo?.recipe?.let(bySlug::get)

    private fun loadRecipes(): List<DemoRecipe> {
        val stream = DemoRecipes::class.java.classLoader?.getResourceAsStream("demo_recipes.json")
            ?: return emptyList()
        val json = stream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        val array = JSONArray(json)
        return List(array.length()) { index ->
            val obj = array.getJSONObject(index)
            DemoRecipe(
                slug = obj.getString("slug"),
                artifact = obj.getString("artifact"),
                extraDependencies = obj.getJSONArray("extraDependencies").let { lines ->
                    List(lines.length()) { lines.getString(it) }
                },
                prompt = obj.getString("prompt"),
                kotlinCode = obj.getString("kotlinCode"),
            )
        }
    }
}
