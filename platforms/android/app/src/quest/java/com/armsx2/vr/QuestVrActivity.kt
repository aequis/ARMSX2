package com.armsx2.vr

import android.app.PendingIntent
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.Surface
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.annotation.Keep
import com.armsx2.EmuState
import com.armsx2.Main
import com.armsx2.runtime.MainActivityRuntime
import com.armsx2.ui.InGameOverlay
import com.armsx2.ui.WindowImpl

/**
 * Immersive half of the Quest build: the running game on an OpenXR virtual screen.
 *
 * The VM keeps living in [MainActivityRuntime] (now a stopped panel behind us). All this activity
 * does is start the native OpenXR thread (cpp/xr/QuestXr.cpp), which hands the GS a new render
 * Surface and feeds the Touch controllers into Player 1. The Android in-game UI is composited over
 * that screen on a second surface; ending the game returns to the panel.
 */
class QuestVrActivity : ComponentActivity() {
    private val handler = Handler(Looper.getMainLooper())
    private var pausedForFocus = false
    private var heldPauseBeforeMenu = false
    private var menuHost: QuestVrMenu? = null

    private val frontendWatch = object : Runnable {
        override fun run() {
            if (MainActivityRuntime.eState.value == EmuState.STOPPED ||
                (menuHost == null && (WindowImpl.overlayVisible.value || WindowImpl.inGameScreen.value != null))) {
                returnToPanel()
                return
            }
            nativeSetAndroidMenuState(menuHost != null, menuHost != null && WindowImpl.frontendCovers)
            handler.postDelayed(this, 50)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        QuestVr.active = true
        nativeStart()
        handler.postDelayed(frontendWatch, 250)
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        nativeSetAndroidMenuState(false, false)
        QuestVr.menuHosted.value = false
        menuHost?.close()
        menuHost = null
        nativeStop()
        QuestVr.active = false
        // Whatever route we left by (Menu + right grip, Back, the runtime ending the session), the
        // panel must not come back to a game running with nobody watching it. A no-op when the
        // pause menu is what sent us back, and when the game has ended.
        if (MainActivityRuntime.eState.value != EmuState.STOPPED) InGameOverlay.open()
        super.onDestroy()
    }

    /**
     * Horizon OS only shows a panel from Home, so going back is "launch Home, and have Home open
     * the panel" rather than a plain startActivity. Main is singleTop and already alive, so this
     * just brings it back; its onNewIntent finds no game URI in the intent and ignores it.
     */
    private fun returnToPanel() {
        if (isFinishing) return
        val panel = Intent(applicationContext, Main::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val pendingPanel = PendingIntent.getActivity(
            applicationContext, 0, panel,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val home = Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_HOME)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            .putExtra("extra_launch_in_home_pending_intent", pendingPanel)
        runCatching { startActivity(home) }
        finish()
    }

    // Called from the native XR thread.

    @Keep
    fun onXrFocusChanged(focused: Boolean) = runOnUiThread {
        if (!focused && MainActivityRuntime.eState.value == EmuState.RUNNING) {
            // The system menu is up or the headset came off. userHeldPause stops the panel's
            // stuck-paused backstop from resuming a game that nobody can see.
            MainActivityRuntime.userHeldPause.value = true
            MainActivityRuntime.pause()
            pausedForFocus = true
        } else if (focused && pausedForFocus) {
            pausedForFocus = false
            if (!nativeIsMenuActive() && !WindowImpl.frontendCovers) MainActivityRuntime.resume()
        }
    }

    @Keep
    fun onXrExitRequested() = runOnUiThread { returnToPanel() }

    @Keep
    fun onXrMenuSurface(surface: Surface) = runOnUiThread {
        if (isFinishing || isDestroyed) return@runOnUiThread
        runCatching { QuestVrMenu(this, surface) }
            .onSuccess {
                menuHost = it
                QuestVr.menuHosted.value = true
                nativeSetAndroidMenuState(true, WindowImpl.frontendCovers)
            }
            .onFailure { android.util.Log.e("ARMSX2-XR", "Android menu surface unavailable", it) }
    }

    @Keep
    fun onXrAndroidMenuRequested() = runOnUiThread {
        if (menuHost == null) {
            nativeMenuCommand()
        } else {
            InGameOverlay.open()
            nativeSetAndroidMenuState(true, WindowImpl.frontendCovers)
        }
    }

    @Keep
    fun onXrAndroidMenuInput(code: Int, down: Boolean) = runOnUiThread {
        val now = SystemClock.uptimeMillis()
        val event = KeyEvent(now, now, if (down) KeyEvent.ACTION_DOWN else KeyEvent.ACTION_UP,
            code, 0, 0, -1, 0, 0, InputDevice.SOURCE_GAMEPAD)
        MainActivityRuntime.instance?.dispatchKeyEvent(event)
        nativeSetAndroidMenuState(menuHost != null, menuHost != null && WindowImpl.frontendCovers)
    }

    @Keep
    fun onXrAndroidMenuScroll(velocity: Float) = runOnUiThread {
        val blocked = !WindowImpl.frontendCovers || com.armsx2.ui.common.PadModals.visible ||
            com.armsx2.ui.home.LibraryKeyboard.visible.value || com.armsx2.ui.common.ShaderParamsEditor.visible
        com.armsx2.ui.settings.SettingsControllerNav.setScrollVelocity(if (blocked) 0f else velocity)
    }

    @Keep
    fun onXrMenuPointer(hand: Int, x: Float, y: Float, down: Boolean, valid: Boolean) = runOnUiThread {
        menuHost?.updatePointer(hand, x, y, down, valid)
    }

    @Keep
    fun onXrMenuStateChanged(open: Boolean) = runOnUiThread {
        if (open) {
            heldPauseBeforeMenu = MainActivityRuntime.userHeldPause.value
            MainActivityRuntime.userHeldPause.value = true
        } else {
            MainActivityRuntime.userHeldPause.value = heldPauseBeforeMenu
        }
    }

    @Keep
    fun onXrFailed(reason: String) = runOnUiThread {
        QuestVr.markUnavailable()
        Toast.makeText(applicationContext, "VR mode unavailable: $reason", Toast.LENGTH_LONG).show()
        returnToPanel()
    }

    // A Bluetooth gamepad paired to the headset still arrives as Android input, here rather than
    // in the stopped panel. Hand it to the panel's normal controller path (mapping, PadRouter).

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode == KeyEvent.KEYCODE_MENU) {
            if (event.action == KeyEvent.ACTION_UP) {
                if (menuHost != null && WindowImpl.frontendCovers) {
                    onXrAndroidMenuInput(KeyEvent.KEYCODE_BUTTON_B, true)
                    onXrAndroidMenuInput(KeyEvent.KEYCODE_BUTTON_B, false)
                } else onXrAndroidMenuRequested()
            }
            return true
        }
        if (nativeIsMenuActive()) {
            val code = when (event.keyCode) {
                KeyEvent.KEYCODE_DPAD_UP -> 19
                KeyEvent.KEYCODE_DPAD_DOWN -> 20
                KeyEvent.KEYCODE_DPAD_LEFT -> 21
                KeyEvent.KEYCODE_DPAD_RIGHT -> 22
                KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_BUTTON_A -> 96
                KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_BUTTON_B -> 97
                KeyEvent.KEYCODE_BUTTON_X -> 99
                KeyEvent.KEYCODE_BUTTON_Y -> 100
                KeyEvent.KEYCODE_BUTTON_L1 -> 102
                KeyEvent.KEYCODE_BUTTON_R1 -> 103
                else -> 0
            }
            if (code != 0) {
                if (event.repeatCount == 0) nativeMenuInput(code, event.action == KeyEvent.ACTION_DOWN)
                return true
            }
        }
        val main = MainActivityRuntime.instance
        if (main != null && isGamepad(event.source)) return main.dispatchKeyEvent(event)
        return super.dispatchKeyEvent(event)
    }

    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
        val main = MainActivityRuntime.instance
        if (main != null && isGamepad(event.source)) return main.dispatchGenericMotionEvent(event)
        return super.dispatchGenericMotionEvent(event)
    }

    private fun isGamepad(source: Int): Boolean =
        (source and InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD ||
            (source and InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK

    private external fun nativeStart()
    private external fun nativeStop()
    private external fun nativeMenuCommand()
    private external fun nativeIsMenuActive(): Boolean
    private external fun nativeMenuInput(code: Int, down: Boolean)
    private external fun nativeSetAndroidMenuState(ready: Boolean, visible: Boolean)
}
