/*
 * GlucoLuma Sensor — based on Juggluco by Jaap Korthals Altes.
 * Copyright (C) 2026 CWLL «SC.MEGAKOMP». GPL-3.0-or-later.
 */
package tk.glucodata.glucoluma

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import tk.glucodata.Applic
import java.security.MessageDigest
import java.security.SecureRandom

/**
 * Trust between this module and the GlucoLuma app (com.luma.nightscout):
 * - the app's signing certificate is remembered at the first link, and afterwards only an app with
 *   the same certificate receives values or may send commands (a fake app with the same name cannot);
 * - while GlucoLuma confirms every value (ACK), it sounds the alarms itself and the module stays quiet;
 *   when the confirmations stop for 3 minutes, the module's own alarms come back as a backup.
 */
object GlucoLumaLink {
    const val APP = "com.luma.nightscout"
    const val ACK = "ua.megakomp.glucoluma.sensor.ACK"
    private const val PREFS = "glucoluma_link"
    private const val ACK_VALID_MS = 15 * 60_000L
    private const val FRESH_LINK_MS = 30 * 60_000L
    const val STOP_ALARM = "ua.megakomp.glucoluma.sensor.STOP_ALARM"

    /**
     * Signing certificates of the official GlucoLuma builds (SHA-256). These are always trusted and
     * replace a remembered test certificate. Add the Google Play app-signing certificate here once
     * GlucoLuma is published.
     */
    private val OFFICIAL = setOf(
        "c4f2aa42103e470a7434cadfa2e579d816415a7cac66dc9a10c4121b7ba8d061", // GlucoLuma release key (2026-12-20)
    )

    private fun p(c: Context = Applic.app) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    @Suppress("DEPRECATION")
    fun certOf(c: Context, pkg: String): String? = runCatching {
        val pm = c.packageManager
        val sigs = if (Build.VERSION.SDK_INT >= 28) {
            val info = pm.getPackageInfo(pkg, PackageManager.GET_SIGNING_CERTIFICATES).signingInfo ?: return null
            if (info.hasMultipleSigners()) info.apkContentsSigners else info.signingCertificateHistory
        } else pm.getPackageInfo(pkg, PackageManager.GET_SIGNATURES).signatures
        val s = sigs?.firstOrNull() ?: return null
        MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }
    }.getOrNull()

    /** At link time: remember the certificate (first time) and hand out a fresh token. */
    fun link(c: Context): String {
        val cert = certOf(c, APP)
        val pinned = p(c).getString("cert", null)
        val token = ByteArray(16).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }
        p(c).edit().apply { if (cert != null && (pinned == null || cert in OFFICIAL)) putString("cert", cert) }.putString("token", token).putLong("linkedAt", System.currentTimeMillis()).apply()
        return token
    }

    /** The installed GlucoLuma is the one that was linked (or nothing is linked yet). */
    @JvmStatic
    fun trusted(c: Context = Applic.app): Boolean {
        val pinned = p(c).getString("cert", null) ?: return true
        val cert = certOf(c, APP)
        return cert == pinned || cert in OFFICIAL
    }

    /** A new GlucoLuma signature (for example the Google Play version): the user relinks from GlucoLuma. */
    fun forget(c: Context) { p(c).edit().clear().apply(); updateLauncher(c) }

    /**
     * The module has no icon of its own while it is linked to an installed GlucoLuma: people use
     * GlucoLuma only. If GlucoLuma is removed, the icon comes back so the module stays reachable.
     */
    @JvmStatic
    fun updateLauncher(c: Context = Applic.app) { runCatching {
        val linked = c.getSharedPreferences("glucoluma", Context.MODE_PRIVATE).getBoolean("linkedApp", false)
        val app = runCatching { c.packageManager.getPackageInfo(APP, 0); true }.getOrDefault(false)
        val hide = linked && app && trusted(c)
        val pm = c.packageManager
        val alias = android.content.ComponentName(c.packageName, "tk.glucodata.Launcher")
        val want = if (hide) android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED
                   else android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DEFAULT
        if (pm.getComponentEnabledSetting(alias) != want)
            pm.setComponentEnabledSetting(alias, want, android.content.pm.PackageManager.DONT_KILL_APP)
    } }

    fun pinned(c: Context) = p(c).getString("cert", null) != null

    /**
     * This phone's secret owner key. Only the module and GlucoLuma on this phone know it.
     * Every uploaded value carries a fingerprint of it, so the server can tell which phone
     * really has the sensor; relatives see the fingerprint, never the key.
     */
    fun ownerSecret(c: Context = Applic.app): String {
        p(c).getString("owner", null)?.let { return it }
        val s = ByteArray(24).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }
        p(c).edit().putString("owner", s).apply()
        return s
    }

    fun ownerTag(c: Context = Applic.app): String =
        MessageDigest.getInstance("SHA-256").digest(("glucoluma-owner:" + ownerSecret(c)).toByteArray())
            .joinToString("") { "%02x".format(it) }.take(32)

    /** Tells the uploader to mark values with this phone's fingerprint. */
    @JvmStatic
    fun applyOwnerTag() {
        runCatching { tk.glucodata.Natives.setOwnerTag(ownerTag()) }
    }

    fun tokenOk(c: Context, token: String?) = token != null && token == p(c).getString("token", null)

    fun acked(c: Context, token: String?, time: Long) {
        if (token == null || token != p(c).getString("token", null)) return
        p(c).edit().putLong("ack", System.currentTimeMillis()).putLong("ackValue", time).apply()
    }

    /**
     * Since 2026-12-21 the module's engine sounds every alarm on the wearer's phone (configured
     * from GlucoLuma), so it never stays quiet for GlucoLuma. Kept for the old ACK logic.
     */
    @JvmStatic
    fun appHandlesAlarms(): Boolean = runCatching { System.currentTimeMillis() < p(Applic.app).getLong("snoozeUntil", 0L) }.getOrDefault(false)

    /** Snoozed from GlucoLuma (quick tile): glucose alarms stay quiet until then; 0 cancels. */
    fun snooze(c: Context, minutes: Int) =
        p(c).edit().putLong("snoozeUntil", if (minutes > 0) System.currentTimeMillis() + minutes * 60_000L else 0L).apply()

    @JvmStatic
    fun appHandlesAlarmsOld(): Boolean = runCatching {
        val c = Applic.app
        c.getSharedPreferences("glucoluma", Context.MODE_PRIVATE).getBoolean("linkedApp", false) &&
            trusted(c) && System.currentTimeMillis().let { now ->
                // GlucoLuma confirmed values recently, or was linked just now and its first ACK is on its way.
                now - p(c).getLong("ack", 0L) < ACK_VALID_MS || now - p(c).getLong("linkedAt", 0L) < FRESH_LINK_MS
            }
    }.getOrDefault(false)
}

/** GlucoLuma confirms each value it received. */
class AckReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == GlucoLumaLink.ACK)
            GlucoLumaLink.acked(context, intent.getStringExtra("token"), intent.getLongExtra("time", 0L))
        // GlucoLuma saw no values for a while: the process is now awake; let the watchdog look at once.
        if (intent.action == "ua.megakomp.glucoluma.sensor.WAKE") runCatching { tk.glucodata.GlucoLumaWatchdog.start() }
        // "Stop" pressed in GlucoLuma: silence the module's own alarm too.
        if (intent.action == GlucoLumaLink.STOP_ALARM && GlucoLumaLink.tokenOk(context, intent.getStringExtra("token")))
            runCatching {
                tk.glucodata.Notify.stopalarm()
                if (intent.hasExtra("snoozeMin")) GlucoLumaLink.snooze(context, intent.getIntExtra("snoozeMin", 0))
            }
    }
}
