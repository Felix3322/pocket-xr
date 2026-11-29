package com.hayeco.flipspaces

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.hayeco.flipspaces.core.Look
import com.hayeco.flipspaces.core.XrHost
import com.hayeco.flipspaces.pcscreen.PcScreenSlots
import com.hayeco.flipspaces.pcscreen.PcScreenStore
import com.hayeco.flipspaces.ui.FlipSpacesTheme

/**
 * Unreleased (Woodboah on Reddit, 29 Nov 2026: Pocket XR on an XREAL Aura puck found no glasses, its tutorial kept
 * asking for them to be plugged into a phone, and PC screens could only be opened with adb): Pocket XR's home on an
 * Android XR device itself ([XrHost]). The system there shows the glasses and makes each app a window, so this screen
 * offers what Pocket XR can do there: its PC screens, each opened as a window of its own the system places, with the
 * computer each is paired with. No glasses steps, no tour. "Phone layout" opens the trackpad and settings as on a phone.
 *
 * On a phone it is also where PC screens open without glasses (the phone screen's PC screens row), each full screen.
 */
class XrHomeActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val androidXr = isAndroidXr(this)
        // Opened again after "Phone layout" (the phone screen's PC screens row): the icon opens this screen again.
        if (androidXr && phoneLayoutChosen(this)) choosePhoneLayout(this, false)
        Log.i(TAG, "XR home opened (${if (androidXr) "Android XR" else "a phone"}: ${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL})")
        setContent {
            FlipSpacesTheme {
                var slots by remember { mutableStateOf(readSlots()) }
                // Back from a PC screen (paired there, or forgotten): read again.
                LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { slots = readSlots() }
                XrHomeScreen(
                    androidXr = androidXr,
                    slots = slots,
                    onOpen = { openPcScreen(it) },
                    onOpenAll = { XrHost.openAll(slots).forEach { openPcScreen(it) } },
                    onGetMac = { openUrl(MAC_URL) },
                    onGetWindows = { openUrl(com.hayeco.flipspaces.pcvr.PcVrHelper.DOWNLOAD_URL) },
                    onSendLogs = { SendLogs.send(this, this) },
                    onPhoneLayout = {
                        if (androidXr) choosePhoneLayout(this, true)
                        startActivity(Intent(this, TrackpadActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))
                        if (androidXr) finish()
                    },
                )
            }
        }
    }

    private fun readSlots(): List<XrHost.Slot> = (0 until PcScreenSlots.COUNT).map { PcScreenStore.summary(this, it) }

    /**
     * PC screen [slot] as a window of its own: each PC screen activity has its own task affinity and process
     * ([PcScreenSlots]), so on Android XR each is a separate window, and one already open comes to the front.
     */
    private fun openPcScreen(slot: Int) {
        Log.i(TAG, "XR home: opens PC screen ${slot + 1}")
        try {
            startActivity(Intent().setClassName(packageName, PcScreenSlots.activity(slot)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: RuntimeException) {
            Log.w(TAG, "XR home: PC screen ${slot + 1} did not open: ${e.message}")
        }
    }

    private fun openUrl(url: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (e: ActivityNotFoundException) {
            Log.w(TAG, "XR home: no browser for $url")
        }
    }

    companion object {
        private const val TAG = "FlipSpaces/XrHome"
        private const val PREFS = "xr_home"
        private const val PHONE_LAYOUT = "phone_layout"
        const val MAC_URL = "https://github.com/pocket-xr/pocket-xr-mac/releases/latest"

        /** Whether this is an Android XR device ([XrHost.isAndroidXr]), such as the Aura's puck. */
        fun isAndroidXr(context: Context): Boolean = XrHost.isAndroidXr { context.packageManager.hasSystemFeature(it) }

        fun phoneLayoutChosen(context: Context): Boolean =
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(PHONE_LAYOUT, false)

        fun choosePhoneLayout(context: Context, on: Boolean) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(PHONE_LAYOUT, on).apply()
            Log.i(TAG, "XR home: phone layout ${if (on) "chosen" else "no longer chosen"}")
        }

        /** What the app's icon opens here ([XrHost.home]). */
        fun home(context: Context): XrHost.Home = XrHost.home(isAndroidXr(context), phoneLayoutChosen(context))
    }
}

@Composable
private fun XrHomeScreen(
    androidXr: Boolean,
    slots: List<XrHost.Slot>,
    onOpen: (Int) -> Unit,
    onOpenAll: () -> Unit,
    onGetMac: () -> Unit,
    onGetWindows: () -> Unit,
    onSendLogs: () -> Unit,
    onPhoneLayout: () -> Unit,
) {
    Scaffold { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(horizontal = 24.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            item {
                Column(Modifier.widthIn(max = 720.dp).fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Image(painterResource(R.drawable.ic_launcher), contentDescription = null, modifier = Modifier.size(56.dp))
                        Spacer(Modifier.width(14.dp))
                        Text(
                            stringResource(if (androidXr) R.string.xr_home_title else R.string.xr_home_title_phone),
                            style = MaterialTheme.typography.headlineMedium,
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        stringResource(if (androidXr) R.string.xr_home_intro else R.string.xr_home_intro_phone),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            item {
                Button(
                    onClick = onOpenAll,
                    modifier = Modifier.widthIn(max = 720.dp).fillMaxWidth().height(56.dp),
                    shape = RoundedCornerShape(28.dp),
                ) {
                    Text(stringResource(if (slots.any { it is XrHost.Slot.Ready }) R.string.xr_home_open_all else R.string.xr_home_set_up_first))
                }
            }
            item { XrSection(stringResource(R.string.xr_home_pc_screens)) }
            item {
                XrCard {
                    slots.forEachIndexed { i, slot ->
                        if (i > 0) HorizontalDivider(color = Color(Look.RIM), modifier = Modifier.padding(horizontal = 16.dp))
                        SlotRow(i, slot) { onOpen(i) }
                    }
                }
            }
            item { XrSection(stringResource(R.string.xr_home_computer_title)) }
            item {
                XrCard {
                    Column(Modifier.padding(16.dp)) {
                        Text(stringResource(R.string.xr_home_computer_help), style = MaterialTheme.typography.bodyMedium)
                        Spacer(Modifier.height(12.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedButton(onClick = onGetMac, shape = RoundedCornerShape(22.dp)) { Text(stringResource(R.string.xr_home_get_mac)) }
                            OutlinedButton(onClick = onGetWindows, shape = RoundedCornerShape(22.dp)) { Text(stringResource(R.string.xr_home_get_windows)) }
                        }
                    }
                }
            }
            item { XrSection(stringResource(R.string.xr_home_more)) }
            item {
                XrCard {
                    XrNavRow(com.hayeco.flipspaces.core.LogBundle.BUTTON, com.hayeco.flipspaces.core.LogBundle.WHAT_IS_SENT, onSendLogs)
                    HorizontalDivider(color = Color(Look.RIM), modifier = Modifier.padding(horizontal = 16.dp))
                    XrNavRow(
                        stringResource(if (androidXr) R.string.xr_home_phone_layout else R.string.home_open_trackpad),
                        stringResource(if (androidXr) R.string.xr_home_phone_layout_detail else R.string.xr_home_trackpad_detail),
                        onPhoneLayout,
                    )
                }
            }
        }
    }
}

@Composable
private fun SlotRow(index: Int, slot: XrHost.Slot, onOpen: () -> Unit) {
    val title = if (index == 0) stringResource(R.string.pc_screen_tile) else stringResource(R.string.pc_screen_tile_n, index + 1)
    val detail = when (slot) {
        is XrHost.Slot.Ready -> stringResource(R.string.xr_home_slot_ready, slot.name)
        is XrHost.Slot.Unpaired -> stringResource(R.string.xr_home_slot_unpaired, slot.address)
        XrHost.Slot.Empty -> stringResource(R.string.xr_home_slot_empty)
    }
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onOpen).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(
                detail,
                style = MaterialTheme.typography.bodySmall,
                color = if (slot is XrHost.Slot.Ready) Color(Look.ACCENT) else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.width(12.dp))
        OutlinedButton(onClick = onOpen, shape = RoundedCornerShape(20.dp)) { Text(stringResource(R.string.xr_home_open)) }
    }
}

@Composable
private fun XrCard(content: @Composable () -> Unit) {
    Card(
        Modifier.widthIn(max = 720.dp).fillMaxWidth(),
        shape = RoundedCornerShape(Look.RADIUS_L.dp),
        colors = CardDefaults.cardColors(containerColor = Color(Look.CARD)),
        border = BorderStroke(1.dp, Color(Look.RIM)),
    ) { Column { content() } }
}

@Composable
private fun XrSection(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.widthIn(max = 720.dp).fillMaxWidth().padding(top = 6.dp),
    )
}

@Composable
private fun XrNavRow(title: String, detail: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text("›", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
