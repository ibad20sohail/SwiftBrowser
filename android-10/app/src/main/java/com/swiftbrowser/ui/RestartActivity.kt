package com.swiftbrowser.ui

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.os.Process

/**
 * 3.2.8: restarts Swift (SwiftApp.restart). It shows nothing and runs in a process of its own: it
 * ends Swift's, opens the browser again and goes. Being on screen itself, Android lets it.
 */
class RestartActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        intent.getIntExtra(EXTRA_PID, 0).takeIf { it > 0 }?.let { Process.killProcess(it) }
        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        finish()
        Runtime.getRuntime().exit(0)
    }

    companion object {
        private const val EXTRA_PID = "pid"

        fun start(from: Activity) = from.startActivity(
            Intent(from, RestartActivity::class.java).putExtra(EXTRA_PID, Process.myPid()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }
}
