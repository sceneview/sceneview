package io.github.sceneview.collision

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ChangeIdTest {

    @Test
    fun newChangeIdIsEmptyUntilTheFirstUpdate() {
        val id = ChangeId()
        assertTrue(id.isEmpty())
        id.update()
        assertFalse(id.isEmpty())
    }

    @Test
    fun emptyIdConstant() {
        assertEquals(0, ChangeId.EMPTY_ID)
    }

    @Test
    fun updateIncrementsId() {
        val id = ChangeId()
        id.update()
        val first = id.get()
        id.update()
        val second = id.get()
        assertTrue(second > first, "Id should increment: first=$first, second=$second")
    }

    @Test
    fun checkChangedReturnsTrueWhenDifferent() {
        val id = ChangeId()
        id.update()
        val snapshot = id.get()
        id.update()
        assertTrue(id.checkChanged(snapshot))
    }

    @Test
    fun checkChangedReturnsFalseWhenSame() {
        val id = ChangeId()
        id.update()
        val snapshot = id.get()
        assertFalse(id.checkChanged(snapshot))
    }
}
