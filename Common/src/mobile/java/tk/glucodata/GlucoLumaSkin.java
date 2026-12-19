/* GlucoLuma Sensor — based on Juggluco. GPL-3.0-or-later. */
package tk.glucodata;

import tk.glucodata.settings.AppTheme;

/** Keeps the engine's own windows in the GlucoLuma colours (light or dark, like the GlucoLuma screens). */
public final class GlucoLumaSkin {
    private GlucoLumaSkin() {}

    /** Returns true when the theme changed and the window must be recreated to show it. */
    public static boolean sync(boolean dark) {
        try {
            int want = (dark ? AppTheme.GLUCOLUMA_DARK : AppTheme.GLUCOLUMA_LIGHT).ordinal();
            boolean changed = Natives.getTheme() != want;
            if (changed) Natives.setTheme(want);
            if (Natives.getradius() != 16) Natives.setradius(16);
            return changed;
        } catch (Throwable e) {
            Log.stack("GlucoLumaSkin", e);
            return false;
        }
    }
}
