package org.shppointcap.app

import android.app.Activity
import android.app.ProgressDialog

/**
 * Run long work off the main thread behind a blocking "working" box, so Android
 * never sees a frozen screen and accidental taps cannot start a second job.
 * [work] gets a `report` function to change the box's text as it goes (safe to
 * call from the worker thread). [onDone] runs back on the main thread, unless
 * the screen has been closed meanwhile.
 */
object ProgressRun {
    @Suppress("DEPRECATION")
    fun <T> run(
        activity: Activity,
        title: String,
        firstMessage: String,
        work: (report: (String) -> Unit) -> T,
        onDone: (Result<T>) -> Unit,
    ) {
        val progress = ProgressDialog(activity).apply {
            setTitle(title)
            setMessage(firstMessage)
            isIndeterminate = true
            setCancelable(false)
            setCanceledOnTouchOutside(false)
            show()
        }
        val report: (String) -> Unit = { text ->
            android.util.Log.i("ProgressRun", "$title: ${text.replace('\n', ' ')}")
            activity.runOnUiThread {
                if (!activity.isFinishing && !activity.isDestroyed && progress.isShowing) progress.setMessage(text)
            }
        }
        Thread {
            // Throwable, not Exception: an out-of-memory must become a message, not a crash.
            val result = try { Result.success(work(report)) } catch (t: Throwable) {
                android.util.Log.e("ProgressRun", "$title failed", t)
                Result.failure(t)
            }
            activity.runOnUiThread {
                if (!activity.isFinishing && !activity.isDestroyed) {
                    if (progress.isShowing) progress.dismiss()
                    onDone(result)
                }
            }
        }.start()
    }
}
