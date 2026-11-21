package org.shppointcap.app.map

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AutosaveCoerceTest {
    @Test
    fun coerce() {
        assertNull(AutosaveCoerce.coerce(null))
        assertNull(AutosaveCoerce.coerce(""))
        assertNull(AutosaveCoerce.coerce("   "))
        assertNull(AutosaveCoerce.coerce("0"))
        assertNull(AutosaveCoerce.coerce("-5"))
        assertEquals(40, AutosaveCoerce.coerce("40"))
    }
}
