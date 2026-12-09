package com.obddash.app

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Process

/**
 * Runs in its own process (":restart"). The Python dashboard can only start once per process, so to go
 * back to the start screen (e.g. from the recorded drive to the real car) the main process is ended and
 * this activity opens a fresh MainActivity.
 */
class RestartActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pid = intent.getIntExtra(EXTRA_PID, -1)
        if (pid > 0) Process.killProcess(pid)
        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        finish()
        Runtime.getRuntime().exit(0)
    }

    companion object {
        private const val EXTRA_PID = "pid"

        /** Stop reading and come back to the start screen with a fresh engine. */
        fun restart(ctx: Context) {
            try { EngineService.bridge?.stop() } catch (_: Exception) { }
            ctx.startActivity(
                Intent(ctx, RestartActivity::class.java)
                    .putExtra(EXTRA_PID, Process.myPid())
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }
}
