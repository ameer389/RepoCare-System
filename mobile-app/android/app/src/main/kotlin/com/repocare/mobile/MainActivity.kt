package com.repocare.mobile

import android.content.Intent
import io.flutter.embedding.android.FlutterActivity
import io.flutter.embedding.engine.FlutterEngine
import io.flutter.plugin.common.MethodChannel

class MainActivity : FlutterActivity() {

    override fun configureFlutterEngine(flutterEngine: FlutterEngine) {
        super.configureFlutterEngine(flutterEngine)
        // Brings RepoCare back to the front, closing a Chrome Custom Tab that RepoCare itself
        // opened on top of it (the tab runs in this app's task). Used once, after the backend
        // has confirmed a new Medtronic connection. Carries and returns no data; Android may
        // refuse it (background activity start limits), in which case the user closes the tab.
        MethodChannel(flutterEngine.dartExecutor.binaryMessenger, APP_FOREGROUND_CHANNEL)
            .setMethodCallHandler { call, result ->
                if (call.method != "returnToApp") {
                    result.notImplemented()
                    return@setMethodCallHandler
                }
                try {
                    startActivity(
                        Intent(this, MainActivity::class.java)
                            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
                    )
                    result.success(true)
                } catch (exception: RuntimeException) {
                    result.success(false)
                }
            }
    }

    private companion object {
        const val APP_FOREGROUND_CHANNEL = "com.repocare.mobile/app_foreground"
    }
}
