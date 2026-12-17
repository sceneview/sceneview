package io.github.sceneview.demo.common

import java.util.Locale
import android.content.res.Resources
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalResources

/** Resource access injected into presentation models so their decisions remain JVM-testable. */
interface DemoStrings {
    val locale: Locale

    fun get(@StringRes id: Int, vararg arguments: Any): String
}

fun Resources.demoStrings(): DemoStrings = object : DemoStrings {
    override val locale: Locale = configuration.locales[0]

    override fun get(id: Int, vararg arguments: Any): String =
        if (arguments.isEmpty()) getString(id) else getString(id, *arguments)
}

@Composable
fun demoStrings(): DemoStrings {
    // Recreate the adapter on locale changes even when Resources retains its identity.
    val configuration = LocalConfiguration.current
    val resources = LocalResources.current
    return remember(resources, configuration) { resources.demoStrings() }
}
