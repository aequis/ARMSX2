package com.armsx2.vr

import android.app.Presentation
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.ColorDrawable
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.os.Bundle
import android.view.Display
import android.view.Surface
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.setViewTreeOnBackPressedDispatcherOwner
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.armsx2.ui.WindowImpl

/** Presents the ordinary Android in-game UI into an OpenXR surface. */
internal class QuestVrMenu(private val activity: ComponentActivity, surface: Surface) {
    private val display: VirtualDisplay
    private val presentation: Presentation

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

    private class MenuPresentation(private val owner: ComponentActivity, display: Display) : Presentation(owner, display) {
        override fun onCreate(savedInstanceState: Bundle?) {
            super.onCreate(savedInstanceState)
            window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            window?.setFormat(PixelFormat.TRANSLUCENT)
            val view = ComposeView(context).apply {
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
                            }
                        }
                    }
                }
            }
            setContentView(view)
        }
    }
}
