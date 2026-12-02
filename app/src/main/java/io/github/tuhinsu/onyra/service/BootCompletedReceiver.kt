package io.github.tuhinsu.onyra.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import io.github.tuhinsu.corecommunication.core.network.TransportMode
import io.github.tuhinsu.corecommunication.core.security.AuditLogger

/**
 * Starts Onyra's foreground communication service automatically on device boot/reboot
 * or app update whenever Background Mesh and at least one transport mode are enabled.
 */
class BootCompletedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED &&
            action != Intent.ACTION_LOCKED_BOOT_COMPLETED &&
            action != Intent.ACTION_MY_PACKAGE_REPLACED &&
            action != "android.intent.action.QUICKBOOT_POWERON"
        ) return

        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val startOnBoot = prefs.getBoolean(KEY_START_ON_BOOT, true)
        val bgEnabled = prefs.getBoolean(KEY_BG_MESH, true)
        val savedModes = loadSavedModes(prefs.getStringSet(KEY_ENABLED_MODES, emptySet()).orEmpty())

        if (startOnBoot && bgEnabled && savedModes.isNotEmpty()) {
            AuditLogger.i("BootReceiver", "Auto-starting Onyra mesh service on $action (${savedModes.joinToString()})")
            ConnectionForegroundService.start(context)
        }
    }

    companion object {
        const val PREFS_NAME = "onyra_ui_prefs"
        const val KEY_BG_MESH = "bg_mesh"
        const val KEY_START_ON_BOOT = "start_on_boot"
        const val KEY_ENABLED_MODES = "enabled_transport_modes"

        fun loadSavedModes(raw: Set<String>): Set<TransportMode> =
            raw.mapNotNull { name -> runCatching { TransportMode.valueOf(name) }.getOrNull() }.toSet()
    }
}
