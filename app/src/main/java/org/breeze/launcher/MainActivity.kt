package org.breeze.launcher

import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import org.breeze.launcher.ui.BreezeHomeScreen
import org.breeze.launcher.ui.IdleTracker

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        // Back must never close the home screen. Settings overlay installs its own
        // BackHandler and consumes Back while it is open.
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = Unit
        })

        setContent {
            BreezeHomeScreen()
        }
    }

    // Game controllers report BUTTON_A / BUTTON_B / BUTTON_START rather than D-pad
    // center / Back / Menu. Translate so Compose for TV focus navigation works on
    // Bluetooth controllers without any per-screen handling.
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (IdleTracker.ambientActive) {
            IdleTracker.touch()
            return true
        }
        IdleTracker.touch()
        val mappedKey = when (event.keyCode) {
            KeyEvent.KEYCODE_BUTTON_A -> KeyEvent.KEYCODE_DPAD_CENTER
            KeyEvent.KEYCODE_BUTTON_B -> KeyEvent.KEYCODE_BACK
            KeyEvent.KEYCODE_BUTTON_START -> KeyEvent.KEYCODE_MENU
            else -> return super.dispatchKeyEvent(event)
        }
        if (event.action != KeyEvent.ACTION_DOWN && event.action != KeyEvent.ACTION_UP) {
            return super.dispatchKeyEvent(event)
        }
        val mapped = KeyEvent(
            event.downTime,
            event.eventTime,
            event.action,
            mappedKey,
            event.repeatCount,
        )
        return super.dispatchKeyEvent(mapped)
    }
}
