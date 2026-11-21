package org.shppointcap.app.map

import android.net.Uri
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class GrantValidityTest {

    private val target = Uri.parse("content://com.example/tree/1")

    @Test
    fun nullTargetIsInvalid() {
        val grants = listOf(PersistedGrant(target, true, true))
        assertFalse(GrantValidity.isGrantValid(grants, null, true))
    }

    @Test
    fun missingPersistedGrantIsInvalid() {
        val other = Uri.parse("content://com.example/tree/2")
        val grants = listOf(PersistedGrant(other, true, true))
        assertFalse(GrantValidity.isGrantValid(grants, target, true))
    }

    @Test
    fun grantWithoutReadWriteIsInvalid() {
        val grants = listOf(PersistedGrant(target, read = true, write = false))
        assertFalse(GrantValidity.isGrantValid(grants, target, true))

        val grants2 = listOf(PersistedGrant(target, read = false, write = true))
        assertFalse(GrantValidity.isGrantValid(grants2, target, true))
    }

    @Test
    fun revokedProbeIsInvalid() {
        val grants = listOf(PersistedGrant(target, true, true))
        assertFalse(GrantValidity.isGrantValid(grants, target, probeExists = false))
    }

    @Test
    fun validGrantAndProbeIsValid() {
        val grants = listOf(PersistedGrant(target, true, true))
        assertTrue(GrantValidity.isGrantValid(grants, target, probeExists = true))
    }
}