/* GlucoLuma Sensor — based on Juggluco by Jaap Korthals Altes. GPL-3.0-or-later. */
package tk.glucodata;

import static android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED;
import static android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_ENABLED;
import static android.content.pm.PackageManager.DONT_KILL_APP;

import android.content.ComponentName;
import android.content.Context;

/**
 * The engine's watch outputs (the same ones Juggluco's "Watch" panel switches),
 * opened up for the GlucoLuma "Watches" screen.
 */
public final class GlucoLumaWatch {
    private GlucoLumaWatch() {}

    /** Glucose in a phone notification: any watch or band that mirrors notifications shows it. */
    public static boolean notifyOn() { return Notify.alertwatch; }
    public static void setNotify(boolean on) { Applic.app.setnotify(on); }

    /** Wear OS watches (needs the GlucoLuma app on the watch). */
    public static boolean wearOs() { return Applic.useWearos(); }
    public static void setWearOs(boolean on) {
        try {
            ComponentName c = new ComponentName(Applic.app, tk.glucodata.MessageReceiver.class);
            Applic.app.getPackageManager().setComponentEnabledSetting(c,
                on ? COMPONENT_ENABLED_STATE_ENABLED : COMPONENT_ENABLED_STATE_DISABLED, DONT_KILL_APP);
        } catch (Throwable e) { Log.stack("GlucoLumaWatch", e); }
        if (on) {
            if (MessageSender.getMessageSender() == null) MessageSender.initwearos(Applic.app);
            else MessageSender.getMessageSender().finddevices();
        }
        Natives.switchSync();
    }

    /** Garmin through the Kerfstok watch face / data field. */
    public static boolean garmin() { return Natives.getusegarmin(); }
    public static void setGarmin(Context context, boolean on) {
        boolean was = Natives.getusegarmin();
        if (on == was) return;
        if (on) {
            Applic.app.numdata.reinit(context);
            Natives.setusegarmin(true);
        } else {
            Natives.setusegarmin(false);
            Natives.sethasgarmin(false);
            Applic.app.numdata.stop();
        }
    }

    /** Local xDrip-compatible web server: Garmin xDrip faces, Fitbit, Pebble and others read it. */
    public static boolean webServer() { return Natives.getusexdripwebserver(); }
    public static void setWebServer(boolean on) { Natives.setusexdripwebserver(on); }

    /** Xiaomi / Amazfit / Mi Band through the Watchdrip+ app. */
    public static boolean watchdrip() { return SuperGattCallback.doWearInt; }
    public static void setWatchdrip(boolean on) { Natives.setwatchdrip(on); watchdrip.set(on); }

    /** Bands and watches paired through Gadgetbridge. */
    public static boolean gadgetbridge() { return SuperGattCallback.doGadgetbridge; }
    public static void setGadgetbridge(boolean on) { Natives.setgadgetbridge(on); SuperGattCallback.doGadgetbridge = on; }
}
