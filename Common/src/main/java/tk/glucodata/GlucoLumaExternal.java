/* GlucoLuma Sensor — based on Juggluco. GPL-3.0-or-later. */
package tk.glucodata;

/**
 * Glucose that did not come from a sensor the engine reads itself (companion mode).
 * It goes through the engine's normal path: alarms, notification, watches, broadcasts, widget.
 */
public final class GlucoLumaExternal {
    private GlucoLumaExternal() {}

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
