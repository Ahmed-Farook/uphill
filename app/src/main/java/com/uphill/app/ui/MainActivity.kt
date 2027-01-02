package com.uphill.app.ui

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.uphill.app.BuildConfig
import com.uphill.app.data.GoogleCalendar
import com.uphill.app.data.Sync
import com.uphill.app.data.TaskStore
import com.uphill.app.platform.FocusNotice

class MainActivity : ComponentActivity() {
    @OptIn(ExperimentalLayoutApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            val state by TaskStore.state.collectAsStateWithLifecycle()
            UphillTheme(state.settings.theme) {
                ThemedBars()
                LifecycleResumeEffect(Unit) {
                    FocusNotice.hush() // opened to see what is ringing
                    TaskStore.settle()
                    Sync.present(true)
                    GoogleCalendar.present(true)
                    onPauseOrDispose {
                        Sync.present(false)
                        GoogleCalendar.present(false)
                    }
                }
                Box(Modifier.background(P.bg).imePadding()) {
                    App(
                        state,
                        BuildConfig.VERSION_NAME,
                        // The bar steps aside while the keyboard is up, so the field being typed in stays in view.
                        showTabs = !WindowInsets.isImeVisible,
                        widgetSettings = { WidgetSettings(state) },
                        focusExtras = { BlockSettings(running = it) },
                        settingsExtras = { TestSettings(); WallpaperSettings(); TimerSettings() },
                    )
                    TestNews()
                }
            }
        }
    }
}

/** The phone's own icons at the edges follow the app's theme: dark on light, light on dark. */
@Composable
fun ComponentActivity.ThemedBars() {
    val dark = P.dark
    DisposableEffect(dark) {
        // See-through, so that what is dimmed behind "Add a task" is dimmed to the edge.
        val clear = Color.TRANSPARENT
        val style = if (dark) SystemBarStyle.dark(clear) else SystemBarStyle.light(clear, Color.argb(0x80, 0x1b, 0x1b, 0x1b))
        enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
        onDispose { }
    }
}
