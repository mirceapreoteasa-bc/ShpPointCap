package org.shppointcap.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class AtomicWriteSmokeTest {
    @Test
    fun tempFileRenameOnPrivateStorage() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val dir = ctx.filesDir
        val original = File(dir, "atomic_original.txt")
        original.writeText("original")
        val tmp = File(dir, "atomic_tmp.txt")
        tmp.writeText("partial-write-then-fail")
        // Simulate a failed/aborted write: leave original untouched.
        assertThat(original.readText()).isEqualTo("original")
        // Feasibility: rename temp over original (File backend).
        val renamed = tmp.renameTo(File(dir, "atomic_renamed.txt"))
        assertThat(renamed).isTrue()
        File(dir, "atomic_renamed.txt").delete()
        original.delete()
    }
}
