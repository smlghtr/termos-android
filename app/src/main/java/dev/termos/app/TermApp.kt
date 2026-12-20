package dev.termos.app

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build

class TermApp : Application() {

    override fun onCreate() {
        super.onCreate()
        CrashGuard.install(this)
        TermSession.prepare(this)

        // Warm the app index off the main thread so the first `!app` is instant.
        Thread({
            try {
                AppIndex.scan(this)
            } catch (_: Throwable) {
            }
        }, "termos-appscan").start()

        registerPackageWatcher()
    }

    private fun registerPackageWatcher() {
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_REPLACED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addDataScheme("package")
        }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                Thread({
                    try {
                        AppIndex.scan(this@TermApp)
                    } catch (_: Throwable) {
                    }
                }, "termos-appscan").start()
            }
        }
        try {
            if (Build.VERSION.SDK_INT >= 33) {
                registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                registerReceiver(receiver, filter)
            }
        } catch (_: Throwable) {
        }
    }
}
