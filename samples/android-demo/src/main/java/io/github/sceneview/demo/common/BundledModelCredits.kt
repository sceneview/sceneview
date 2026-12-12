package io.github.sceneview.demo.common

internal data class BundledModelCredit(
    val path: String,
    val title: String,
    val source: String,
    val author: String,
    val license: String,
)

/** Read only generated model attribution rows; engineering notes are not product copy. */
internal fun bundledModelCredits(markdown: String): List<BundledModelCredit> {
    val row = Regex("""^- `((?:models/[^`]+)|(?:procedural/[^`]+\.glb))` — \*\*\[([^]]+)]\(([^)]+)\)\*\* by (.+) — \[([^]]+)]\(""")
    return markdown.lineSequence().mapNotNull { line ->
        row.find(line)?.destructured?.let { (path, title, source, author, license) ->
            BundledModelCredit(path, title.removeSuffix(" (Android demo)"), source, author, license)
        }
    }.toList()
}
