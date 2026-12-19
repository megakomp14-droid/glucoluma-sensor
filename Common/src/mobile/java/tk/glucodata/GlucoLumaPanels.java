/* GlucoLuma Sensor — based on Juggluco. GPL-3.0-or-later. */
package tk.glucodata;

import android.view.View;

import tk.glucodata.settings.Broadcasts;
import tk.glucodata.settings.Calibration;

/** Opens one specific engine panel (instead of the whole old settings page). Returns true when a panel is shown. */
public final class GlucoLumaPanels {
    private GlucoLumaPanels() {}

    public static boolean open(MainActivity act, String id) {
        final View dummy = new View(act);
        final boolean[] flag = {true};
        try {
            switch (id) {
                case "settings": tk.glucodata.settings.Settings.set(act); return true;
                case "nightscoutUpload": NightPost.config(act, dummy); return true;
                case "webserver": Nightscout.show(act, dummy); return true;
                case "libreview": Libreview.config(act, dummy, new CheckDirectionBox(act), flag); return true;
                case "clarity": Clarity.show(act, dummy); return true;
                case "xdrip": Broadcasts.setxdripreceivers(act, dummy, new CheckDirectionBox(act), flag); return true;
                case "glucodata": Broadcasts.setglucodatareceivers(act, dummy, new CheckDirectionBox(act), flag); return true;
                case "librelink": Broadcasts.setlibrereceivers(act, dummy, new CheckDirectionBox(act), flag); return true;
                case "eversense": Broadcasts.seteverSensereceivers(act, dummy, new CheckDirectionBox(act), flag); return true;
                case "mirror": new Backup().realmkbackupview(act, false); return true;
                case "export": {
                    GlucoseCurve c = Applic.app.curve;
                    if (c == null) return false;
                    c.dialogs.showexport(act, c.getWidth(), c.getHeight(), dummy);
                    return true;
                }
                case "meters": MeterList.show(act, dummy); return true;
                case "calibration": Calibration.show(act, dummy); return true;
                case "reminders": new setNumAlarm().mkviews(act, dummy); return true;
                case "talk": Talker.config(act); return true;
                case "floatcfg": FloatingConfig.show(act, dummy); return true;
                case "float1": Floating.setfloatglucose(act, true); return false;
                case "float0": Floating.setfloatglucose(act, false); return false;
                case "health1":
                    Natives.sethealthConnect(true);
                    MainActivity.tryHealth = 5;
                    HealthConnection.Companion.init(act);
                    return false;
                case "health0":
                    Natives.sethealthConnect(false);
                    MainActivity.tryHealth = 0;
                    HealthConnection.Companion.stop();
                    return false;
            }
        } catch (Throwable e) {
            Log.stack("GlucoLumaPanels", e);
        }
        return false;
    }
}
