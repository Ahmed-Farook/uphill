package com.uphill.app.ui

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.uphill.app.data.TaskStore
import com.uphill.app.data.clockText
import com.uphill.app.data.focusName
import com.uphill.app.platform.Blocking
import kotlinx.coroutines.delay

/** What the user sees in place of a blocked app. It has the app behind it, so closing it gives way to that. */
class BlockedActivity : ComponentActivity() {
    private var blocked by mutableStateOf("")

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        blocked = intent.getStringExtra(APP).orEmpty()
        setContent {
            val state by TaskStore.state.collectAsStateWithLifecycle()
            var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
            LaunchedEffect(Unit) {
                // The session is over, or was paused from its notification: the app is free again.
                while (Blocking.active(this@BlockedActivity)) {
                    now = System.currentTimeMillis()
                    delay(250)
                }
                finish()
            }
            BackHandler { leave() }
            UphillTheme(state.settings.theme) {
                ThemedBars()
                val session = state.focus
                Column(
                    Modifier.fillMaxSize().background(P.bg).safeDrawingPadding().verticalScroll(rememberScrollState()).padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    SceneCard(state, Modifier.fillMaxWidth().aspectRatio(1.25f))
                    VSpace(28.dp)
                    Text("${name(blocked)} can wait", style = Type.title, color = P.text, textAlign = TextAlign.Center)
                    if (session != null) {
                        Text(clockText(session.left(now)), style = Type.display.copy(fontFeatureSettings = "tnum"), color = P.text, modifier = Modifier.padding(top = 16.dp))
                        Text(
                            focusName(state, session), style = Type.body, color = P.textSecondary, textAlign = TextAlign.Center,
                            maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                    Spacer(Modifier.heightIn(min = 32.dp))
                    PrimaryButton("Back to focus") {
                        startActivity(Intent(this@BlockedActivity, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        finish()
                    }
                    VSpace(10.dp)
                    SecondaryButton("Open for ${Blocking.PAUSE_MINUTES} minute") {
                        Blocking.spare(blocked)
                        finish()
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        blocked = intent.getStringExtra(APP).orEmpty()
    }

    private fun leave() {
        startActivity(Blocking.home())
        finish()
    }

    private fun name(app: String) = runCatching { packageManager.run { getApplicationLabel(getApplicationInfo(app, 0)).toString() } }.getOrDefault("This app")

    companion object {
        private const val APP = "app"

        /** Being allowed to show over other apps is what lets Uphill do this while it isn't open. */
        fun show(context: Context, app: String) {
            runCatching { context.startActivity(Intent(context, BlockedActivity::class.java).putExtra(APP, app).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)) }
        }
    }
}
