package com.uphill.app.ui

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.uphill.app.BuildConfig

/** What to try in this build of Uphill Test, from app/test-notes.txt: a sentence, then a line for each thing. Empty in Uphill itself. */
private val notes = BuildConfig.TEST_NOTES.lines().map { it.trim().removePrefix("- ") }.filter { it.isNotEmpty() }

/** Opens by itself the first time each build of Uphill Test runs. */
@Composable
fun TestNews() {
    if (notes.isEmpty()) return
    val context = LocalContext.current
    val seen = remember { context.getSharedPreferences("test", Context.MODE_PRIVATE) }
    var open by remember { mutableStateOf(seen.getString("seen", "") != BuildConfig.VERSION_NAME) }
    if (!open) return
    fun close() {
        seen.edit().putString("seen", BuildConfig.VERSION_NAME).apply()
        open = false
    }
    Dialog(onDismissRequest = ::close) {
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(CARD_CORNER)).background(P.surface).padding(20.dp)) {
            Text("New in test ${BuildConfig.VERSION_NAME}", style = Type.body.copy(fontWeight = FontWeight.SemiBold), color = P.text)
            Column(Modifier.padding(vertical = 16.dp).heightIn(max = 420.dp).verticalScroll(rememberScrollState())) { Notes() }
            PillButton("Start testing", primary = true, onClick = ::close)
        }
    }
}

/** The same list, to come back to. */
@Composable
fun TestSettings() {
    if (notes.isEmpty()) return
    Fold("What to test", about = "This is Uphill Test ${BuildConfig.VERSION_NAME}. Its tasks are separate from the ones in Uphill.") { Notes() }
}

@Composable
private fun Notes() {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(notes.first(), style = Type.body, color = P.textSecondary)
        notes.drop(1).forEachIndexed { i, line ->
            Row {
                Text("${i + 1}.", style = Type.body, color = P.textSecondary, modifier = Modifier.padding(end = 10.dp))
                Text(line, style = Type.body, color = P.text)
            }
        }
    }
}
