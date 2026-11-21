package org.shppointcap.app.map

import android.net.Uri

/**
 * Pure validity logic for a persisted SAF grant.
 *
 * Kept free of Android context so it can be unit-tested: callers map
 * `ContentResolver.persistedUriPermissions` into [PersistedGrant] and supply a
 * cheap `probeExists` result from a `DocumentFile.exists()` call.
 */
data class PersistedGrant(
    val uri: Uri,
    val read: Boolean,
    val write: Boolean,
)

object GrantValidity {
    /**
     * A grant is valid when [target] is non-null, a persisted grant matches it
     * with both read and write permission, and the probe (e.g. DocumentFile.exists())
     * confirms the URI is still reachable.
     */
    fun isGrantValid(
        grants: List<PersistedGrant>,
        target: Uri?,
        probeExists: Boolean,
    ): Boolean {
        if (target == null) return false
        val grant = grants.firstOrNull { it.uri == target } ?: return false
        if (!grant.read || !grant.write) return false
        return probeExists
    }
}
