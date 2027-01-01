package com.uphill.app.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.uphill.app.platform.Blocked
import com.uphill.app.platform.Blocking
import com.uphill.app.platform.PhoneApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** In the Focus tab: which apps to keep closed. While a session is [running], only that it does. */
@Composable
fun BlockSettings(running: Boolean) {
    if (!Blocking.AVAILABLE) return
    val context = LocalContext.current
    val choice by remember { Blocking.choice(context) }.collectAsState()
    var sees by remember { mutableStateOf(Blocking.canSee(context)) }
    var covers by remember { mutableStateOf(Blocking.canCover(context)) }
    LifecycleResumeEffect(Unit) {
        sees = Blocking.canSee(context)
        covers = Blocking.canCover(context)
        Blocking.follow(context)
        onPauseOrDispose { }
    }
    val ready = sees && covers
    if (running) {
        if (choice.on && choice.apps.isNotEmpty()) Text(
            if (ready) "${count(choice.apps.size)} blocked until you're done" else "Apps aren't blocked. When this session is over, look under Block apps.",
            style = Type.caption, color = P.textSecondary, textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 14.dp),
        )
        return
    }

    var picking by remember { mutableStateOf(false) }
    Fold("Block apps", if (choice.on && choice.apps.isNotEmpty()) count(choice.apps.size) else "Off", if (choice.on) "Only while the timer runs. A pause or a break opens them again." else "Keep distracting apps closed while you focus.") {
        Segmented(listOf(false, true), choice.on, { if (it) "On" else "Off" }, { on ->
            Blocking.choose(context, choice.copy(on = on))
            if (on && choice.apps.isEmpty()) picking = true
        })
        if (!choice.on) return@Fold
        VSpace(8.dp)
        SecondaryButton(if (choice.apps.isEmpty()) "Choose apps" else "${count(choice.apps.size)} chosen") { picking = true }
        if (choice.apps.isNotEmpty() && !ready) Permissions(sees, covers)
    }
    if (picking) AppPicker(choice) { apps ->
        picking = false
        Blocking.choose(context, Blocked(on = apps.isNotEmpty(), apps = apps))
    }
}

private fun count(n: Int) = if (n == 1) "1 app" else "$n apps"

/** The two switches only the user can turn on, in the phone's own settings. */
@Composable
private fun Permissions(sees: Boolean, covers: Boolean) {
    val context = LocalContext.current
    Column(Modifier.padding(top = 18.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("Your phone has to allow this first", style = Type.body.copy(fontWeight = FontWeight.SemiBold), color = P.text)
        Permission("Usage access", "To see which app is open. Uphill only looks during a session, and it stays on this phone.", sees) {
            context.open(Settings.ACTION_USAGE_ACCESS_SETTINGS)
        }
        Permission("Display over other apps", "To show Uphill in place of a blocked app. Tap ${context.applicationInfo.loadLabel(context.packageManager)} in the list.", covers) { context.open(Settings.ACTION_MANAGE_OVERLAY_PERMISSION) }
        // Android's rule for apps that don't come from a store.
        if (Build.VERSION.SDK_INT >= 33) {
            Text("If your phone says the setting is restricted: open app info, tap ⋮ at the top and choose Allow restricted settings. Then try again.", style = Type.caption, color = P.textSecondary)
            PillButton("Open app info", primary = false) { context.open(Settings.ACTION_APPLICATION_DETAILS_SETTINGS) }
        }
    }
}

@Composable
private fun Permission(name: String, why: String, given: Boolean, onAllow: () -> Unit) = Row(verticalAlignment = Alignment.CenterVertically) {
    Column(Modifier.weight(1f).padding(end = 12.dp)) {
        Text(name, style = Type.body, color = P.text)
        Text(why, style = Type.caption, color = P.textSecondary)
    }
    if (given) Icon(Icons.Check, "Allowed", tint = P.text, modifier = Modifier.size(24.dp)) else PillButton("Allow", primary = true, onClick = onAllow)
}

/** Straight to Uphill's own switch where the phone can do that, else to the list of all apps. */
private fun Context.open(settings: String) {
    if (runCatching { startActivity(Intent(settings, Uri.parse("package:$packageName"))) }.isFailure) runCatching { startActivity(Intent(settings)) }
}

@Composable
private fun AppPicker(choice: Blocked, onClose: (Set<String>) -> Unit) {
    val context = LocalContext.current
    var picked by remember { mutableStateOf(choice.apps) }
    var apps by remember { mutableStateOf<List<PhoneApp>?>(null) }
    LaunchedEffect(Unit) {
        val all = withContext(Dispatchers.IO) { Blocking.apps(context) }
        picked = picked intersect all.map { it.id }.toSet() // without those that were removed since
        apps = all
    }
    fun close() = onClose(if (apps == null) choice.apps else picked)
    Dialog(onDismissRequest = ::close) {
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(CARD_CORNER)).background(P.surface).padding(vertical = 20.dp)) {
            Text("Block while you focus", style = Type.title, color = P.text, modifier = Modifier.padding(horizontal = 20.dp))
            val (tempting, others) = apps.orEmpty().partition { it.tempting }
            LazyColumn(Modifier.padding(vertical = 12.dp).weight(1f, fill = false).heightIn(max = 460.dp)) {
                section("Often distracting", tempting, picked) { picked = it }
                section(if (tempting.isEmpty()) "Apps" else "Other apps", others, picked) { picked = it }
            }
            Box(Modifier.padding(horizontal = 20.dp)) {
                PrimaryButton(if (picked.isEmpty()) "Done" else "Block ${count(picked.size)}", onClick = ::close)
            }
        }
    }
}

private fun LazyListScope.section(title: String, apps: List<PhoneApp>, picked: Set<String>, onPick: (Set<String>) -> Unit) {
    if (apps.isEmpty()) return
    item(title) { Text(title, style = Type.caption, color = P.textSecondary, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) }
    items(apps, key = { it.id }) { app ->
        val on = app.id in picked
        Row(
            Modifier.fillMaxWidth().toggleable(on, role = Role.Checkbox) { onPick(if (it) picked + app.id else picked - app.id) }.padding(horizontal = 20.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AppIcon(app.id)
            Text(app.name, style = Type.body, color = P.text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(horizontal = 14.dp))
            Box(Modifier.size(24.dp).clip(RoundedCornerShape(7.dp)).background(if (on) P.primary else P.surfaceStrong), contentAlignment = Alignment.Center) {
                if (on) Icon(Icons.Check, null, tint = P.onPrimary, modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
private fun AppIcon(app: String) {
    val context = LocalContext.current
    val icon by produceState<ImageBitmap?>(null, app) {
        value = withContext(Dispatchers.IO) { runCatching { context.packageManager.getApplicationIcon(app).toBitmap(96, 96).asImageBitmap() }.getOrNull() }
    }
    Box(Modifier.size(36.dp)) { icon?.let { Image(it, null, Modifier.size(36.dp)) } }
}
