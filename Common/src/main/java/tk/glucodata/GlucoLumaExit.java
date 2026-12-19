/* GlucoLuma Sensor — based on Juggluco. GPL-3.0-or-later. */
package tk.glucodata;

import android.app.Activity;

/** Fully stops the sensor engine and the app (used by the GlucoLuma menu "Exit"). */
public final class GlucoLumaExit {
    private GlucoLumaExit() {}
    public static void exit(Activity activity) {
        activity.finishAffinity();
        keeprunning.stop();
        System.exit(0);
    }
}
