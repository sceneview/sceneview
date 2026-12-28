package io.github.sceneview.demo.demos

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import io.github.sceneview.demo.R
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** One ball, one anchor, one light: the counts of the demos agree with their noun. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SingularCountsTest {

    private val resources = ApplicationProvider.getApplicationContext<Context>().resources

    private fun counts(count: Int): List<String> = listOf(
        resources.getQuantityString(R.plurals.demo_rolling_balls_count_balls, count, count),
        resources.getQuantityString(R.plurals.demo_rolling_balls_count_bounces, count, count),
        resources.getQuantityString(R.plurals.demo_ar_depth_ml_waiting, count, count).substringAfter('(').substringBefore(')'),
        resources.getQuantityString(R.plurals.demo_ar_depth_ml_running, count, 40, 5f, count, 3).split(" · ")[2],
        resources.getQuantityString(R.plurals.demo_model_thumbnails_failed, count, count, 6),
        resources.getQuantityString(R.plurals.demo_lighting_status_studio, count, "", 20, count).substringAfterLast(" · "),
        resources.getQuantityString(R.plurals.demo_ar_collaborative_synced, count, count).substringBefore(" · "),
        resources.getQuantityString(R.plurals.ui_1_s_images_remembered, count, count),
        resources.getString(R.string.demo_ar_rerun_plan_scale_bar_feet, count.toString()),
    )

    @Test
    @Config(qualifiers = "fr-rFR")
    fun `French counts`() {
        assertEquals(
            listOf(
                "1 bille", "1 rebond", "1 ancre", "1 ancre", "1 vignette sur 6 n'a pas pu être créée", "1 lumière",
                "1 objet synchronisé", "1 image mémorisée", "1 ft",
            ),
            counts(1),
        )
        assertEquals(
            listOf(
                "2 billes", "2 rebonds", "2 ancres", "2 ancres", "2 vignettes sur 6 n'ont pas pu être créées", "2 lumières",
                "2 objets synchronisés", "2 images mémorisées", "2 ft",
            ),
            counts(2),
        )
        assertEquals(listOf("0 bille", "0 rebond"), counts(0).take(2))
    }

    @Test
    @Config(qualifiers = "en-rUS")
    fun `English counts`() {
        assertEquals(
            listOf(
                "1 ball", "1 bounce", "1 anchor", "1 anchor", "1 of 6 thumbnails could not be rendered", "1 light",
                "1 piece synced", "1 image remembered", "1 ft",
            ),
            counts(1),
        )
        assertEquals(listOf("0 balls", "0 bounces"), counts(0).take(2))
        assertEquals("2 lights", counts(2)[5])
    }
}
