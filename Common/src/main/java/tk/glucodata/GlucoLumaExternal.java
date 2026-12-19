/* GlucoLuma Sensor — based on Juggluco. GPL-3.0-or-later. */
package tk.glucodata;

/**
 * Glucose that did not come from a sensor the engine reads itself (companion mode).
 * It goes through the engine's normal path: alarms, notification, watches, broadcasts, widget.
 */
public final class GlucoLumaExternal {
    private GlucoLumaExternal() {}

    /**
     * A full "low glucose" alarm for testing: real sound, notification with Stop, through Do Not Disturb.
     * Only the alarm path: nothing is stored, uploaded or sent to watches.
     */
    public static boolean testAlarm() {
        try {
            if (Notify.onenot == null) Notify.init(Applic.app);
            final boolean mmol = Applic.unit == 1;
            final float gl = mmol ? 3.0f : 54f;
            final notGlucose g = new notGlucose(System.currentTimeMillis(),
                String.format(java.util.Locale.US, mmol ? "%.1f" : "%.0f", gl), -2f, 0);
            Notify.onenot.lowglucose(g, gl, -2f, true);
            return true;
        } catch (Throwable e) {
            Log.stack("GlucoLumaExternal", e);
            return false;
        }
    }

    /** [mgdl] in mg/dL, [rate] in mg/dL per minute (NaN when unknown). */
    public static void glucose(String source, float mgdl, float rate, long timmsec) {
        try {
            if (mgdl < 20f || mgdl > 600f) return;
            SuperGattCallback.initAlarmTalk();
            final boolean mmol = Applic.unit == 1;
            final float gl = mmol ? mgdl / 18.0182f : mgdl;
            int alarm = 0;
            if (Natives.hasalarmverylow() && gl <= Natives.alarmverylow()) alarm = 17;
            else if (Natives.hasalarmlow() && gl <= Natives.alarmlow()) alarm = 7;
            else if (Natives.hasalarmveryhigh() && gl >= Natives.alarmveryhigh()) alarm = 16;
            else if (Natives.hasalarmhigh() && gl >= Natives.alarmhigh()) alarm = 6;
            SuperGattCallback.dowithglucose(source, Math.round(mgdl), gl, rate, alarm, timmsec, 0L, timmsec, 0);
        } catch (Throwable e) {
            Log.stack("GlucoLumaExternal", e);
        }
    }
}
