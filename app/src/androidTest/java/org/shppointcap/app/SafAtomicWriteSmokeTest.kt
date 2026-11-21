package org.shppointcap.app

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import org.junit.Assume
import org.junit.Test
import org.junit.runner.RunWith
import org.shppointcap.app.map.SafMapDir

/**
 * SAF atomic-write feasibility spike (DI-04, closes Phase 1 gap 2).
 *
 * Findings (recorded for Phase 3 SEC-02):
 *  - Provider rename semantics are provider-dependent: MediaDocumentsProvider and
 *    ExternalStorageProvider typically back DocumentFile.renameTo(), but some
 *    providers (and the emulator's default DocumentsProvider) may return false or
 *    throw. This test records the outcome on whatever persisted grant is present.
 *  - Without a persisted SAF tree grant in the test harness the spike cannot run
 *    and skips (see Assume below). Obtain a grant on the AVD via
 *    Layer settings -> Change... (pick a writable folder, e.g. Documents/SHP_CAP)
 *    before running; the grant is persisted in CollectorApp prefs.
 *  - Full atomic strategy (temp file + rename + re-read validation) for the SAF
 *    backend is NOT implemented here; that is Phase 3 scope. This spike only
 *    gathers evidence.
 */
@RunWith(AndroidJUnit4::class)
class SafAtomicWriteSmokeTest {

    @Test
    fun safTreeRenameFeasibility() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val app = ApplicationProvider.getApplicationContext<CollectorApp>()
        // Skip gracefully when no persisted SAF grant is available.
        Assume.assumeNotNull("no SAF grant; run manual procedure (Layer settings -> Change...)", app.safTreeUri)

        val uri: Uri = app.safTreeUri!!
        val root = DocumentFile.fromTreeUri(ctx, uri)
        Assume.assumeNotNull("DocumentFile.fromTreeUri returned null for $uri", root)
        Assume.assumeTrue("tree URI not writable", root!!.canWrite())

        // Re-read validation target: if an "original" file exists, capture its bytes
        // so we can verify it survives an aborted write.
        val originalName = "atomic_original.txt"
        val originalFile = root.findFile(originalName)
        val originalBytes: ByteArray? = originalFile?.let { f ->
            ctx.contentResolver.openInputStream(f.uri)?.use { it.readBytes() }
        }

        // 1) Create a temp file with partial bytes (mirrors an aborted write).
        val tmpName = "atomic_tmp.tmp"
        val renamedName = "atomic_renamed.tmp"
        // Clean any leftover from a previous run.
        root.findFile(tmpName)?.delete()
        root.findFile(renamedName)?.delete()

        val tmpDoc = root.createFile("application/octet-stream", tmpName)
        assertThat(tmpDoc).isNotNull()
        ctx.contentResolver.openOutputStream(tmpDoc!!.uri, "wt")?.use { os ->
            os.write("partial-write-then-fail".toByteArray())
        }

        // Confirm the partial bytes landed.
        val tmpBytes = ctx.contentResolver.openInputStream(tmpDoc.uri)?.use { it.readBytes() }
        assertThat(tmpBytes).isNotNull()
        assertThat(String(tmpBytes!!)).isEqualTo("partial-write-then-fail")

        // 2) Attempt rename (provider-dependent).
        var renameSucceeded = false
        var renameThrew: Throwable? = null
        try {
            renameSucceeded = tmpDoc.renameTo(renamedName)
        } catch (t: Throwable) {
            renameThrew = t
        }

        // Record outcome for the findings (printed to logcat).
        android.util.Log.i(
            "SafAtomicWriteSmokeTest",
            "SAF rename attempt: tmp=$tmpName -> $renamedName succeeded=$renameSucceeded " +
                "threw=${renameThrew?.javaClass?.simpleName} provider=${uri.authority}"
        )

        // 3) Verify state after the attempt: no exception escaped.
        // (renameThrew is reported but does not fail the spike; provider may throw.)
        // Re-read validation: original target file (if present) must remain readable.
        if (originalFile != null && originalFile.exists()) {
            val afterBytes = ctx.contentResolver.openInputStream(originalFile.uri)?.use { it.readBytes() }
            assertThat(afterBytes).isNotNull()
            if (originalBytes != null) {
                assertThat(afterBytes).isEqualTo(originalBytes)
            }
        }

        // 4) Clean up temp files.
        root.findFile(tmpName)?.delete()
        root.findFile(renamedName)?.delete()

        // Minimum assertion: the spike completed without an unhandled exception.
        // renameSucceeded is recorded, not asserted, because provider support varies.
        assertThat(renameThrew).isNull()
    }

    @Test
    fun safMapDirCreateFileRoundTrip() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val app = ApplicationProvider.getApplicationContext<CollectorApp>()
        Assume.assumeNotNull("no SAF grant; run manual procedure (Layer settings -> Change...)", app.safTreeUri)

        val uri: Uri = app.safTreeUri!!
        // Construct SafMapDir as the plan prescribes; exercise createFile + readFile
        // to confirm the SAF backend path works end-to-end on this provider.
        val saf = SafMapDir(ctx, uri)
        val name = "atomic_spike_roundtrip.tmp"
        // Remove any leftover.
        try { saf.createFile(name, "x".toByteArray()) } catch (_: Exception) { }
        val ok = saf.createFile(name, "roundtrip-bytes".toByteArray())
        // If the layer folder cannot be resolved (no GPS_MAP / no .shp), createFile
        // returns false; record but do not fail the whole suite.
        android.util.Log.i(
            "SafAtomicWriteSmokeTest",
            "SafMapDir.createFile($name) = $ok on ${uri.authority}"
        )
        if (ok) {
            val read = saf.readFile(name)
            assertThat(read).isNotNull()
            assertThat(String(read!!)).isEqualTo("roundtrip-bytes")
        }
        // Clean up best-effort via root listing.
        val root = DocumentFile.fromTreeUri(ctx, uri)
        root?.findFile(name)?.delete()
        // layerFolder caches children; clear not exposed, but instance is throwaway.
    }
}
