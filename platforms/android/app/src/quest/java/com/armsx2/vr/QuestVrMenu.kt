package com.armsx2.vr

import android.app.Presentation
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.ColorDrawable
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.os.Bundle
import android.os.SystemClock
import android.view.Display
import android.view.InputDevice
import android.view.MotionEvent
import android.view.Surface
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.setViewTreeOnBackPressedDispatcherOwner
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color as ComposeColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.unit.dp
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.armsx2.ui.WindowImpl

/** Presents the ordinary Android in-game UI into an OpenXR surface. */
internal class QuestVrMenu(private val activity: ComponentActivity, surface: Surface) {
    private val display: VirtualDisplay
    private val presentation: MenuPresentation

    init {
        val manager = activity.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
        display = checkNotNull(manager.createVirtualDisplay(
            "ARMSX2 VR menu", 1920, 1080, 160, surface,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY or DisplayManager.VIRTUAL_DISPLAY_FLAG_PRESENTATION,
        ))
        presentation = try {
            MenuPresentation(activity, display.display).also { it.show() }
        } catch (e: Exception) {
            display.release()
            throw e
        }
    }

    fun close() {
        presentation.dismiss()
        display.release()
    }

    fun updatePointer(hand: Int, x: Float, y: Float, down: Boolean, valid: Boolean) {
        presentation.updatePointer(hand, x, y, down, valid)
    }

    private class MenuPresentation(private val owner: ComponentActivity, display: Display) : Presentation(owner, display) {
        private data class Pointer(val x: Float = 0f, val y: Float = 0f, val down: Boolean = false, val valid: Boolean = false)
        private val pointers = mutableStateListOf(Pointer(), Pointer())
        private var gestureHand = -1
        private var gestureStartedAt = 0L
        private lateinit var composeView: ComposeView

        override fun onCreate(savedInstanceState: Bundle?) {
            super.onCreate(savedInstanceState)
            window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            window?.setFormat(PixelFormat.TRANSLUCENT)
            composeView = ComposeView(context).apply {
                setViewTreeLifecycleOwner(owner)
                setViewTreeViewModelStoreOwner(owner)
                setViewTreeSavedStateRegistryOwner(owner)
                setViewTreeOnBackPressedDispatcherOwner(owner)
                setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
                setContent {
                    CompositionLocalProvider(LocalActivityResultRegistryOwner provides owner) {
                        com.armsx2.ui.theme.Armsx2Theme {
                            Box(Modifier.fillMaxSize()) {
                                WindowImpl.Window(vrHost = true) {}
                                com.armsx2.ui.ScaledUi {
                                    Box(Modifier.fillMaxSize()) {
                                        com.armsx2.ui.common.PadModalHost()
                                        com.armsx2.ui.home.LibraryKeyboard.Overlay(this)
                                    }
                                }
                                Canvas(Modifier.fillMaxSize()) {
                                    pointers.forEach { pointer ->
                                        if (pointer.valid) {
                                            val center = Offset(pointer.x * size.width, pointer.y * size.height)
                                            drawCircle(ComposeColor.Black.copy(alpha = 0.8f), 13.dp.toPx(), center)
                                            drawCircle(ComposeColor.White, 9.dp.toPx(), center, style = Stroke(width = 2.dp.toPx()))
                                            if (pointer.down) drawCircle(ComposeColor.White, 4.dp.toPx(), center)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            setContentView(composeView)
        }

        fun updatePointer(hand: Int, x: Float, y: Float, down: Boolean, valid: Boolean) {
            if (hand !in pointers.indices || !::composeView.isInitialized) return
            val previous = pointers[hand]
            pointers[hand] = Pointer(x, y, down, valid)
            val now = SystemClock.uptimeMillis()
            val action = when {
                gestureHand == hand && !valid -> MotionEvent.ACTION_CANCEL
                gestureHand == hand && !down -> MotionEvent.ACTION_UP
                gestureHand == hand -> MotionEvent.ACTION_MOVE
                gestureHand == -1 && valid && down && !previous.down -> {
                    gestureHand = hand
                    gestureStartedAt = now
                    MotionEvent.ACTION_DOWN
                }
                else -> return
            }
            val event = MotionEvent.obtain(gestureStartedAt, now, action,
                x.coerceIn(0f, 1f) * composeView.width, y.coerceIn(0f, 1f) * composeView.height, 0)
            event.source = InputDevice.SOURCE_TOUCHSCREEN
            if (action == MotionEvent.ACTION_DOWN) com.armsx2.ui.common.PadInput.onTouch(event)
            composeView.dispatchTouchEvent(event)
            event.recycle()
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) gestureHand = -1
        }
    }
}
