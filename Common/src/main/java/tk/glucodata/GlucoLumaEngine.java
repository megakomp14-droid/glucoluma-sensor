/* GlucoLuma Sensor — based on Juggluco. GPL-3.0-or-later. */
package tk.glucodata;

/** Small public doorway from the GlucoLuma screens to package-private engine actions. */
public final class GlucoLumaEngine {
    private GlucoLumaEngine() {}

    /** Opens the camera to read the code on a sensor box (Dexcom, SIBIONICS, Libre 3 and others). */
    public static boolean scanCode(MainActivity activity) {
        if (BuildConfig.SiBionics != 1) return false;
        PhotoScan.scan(activity, MainActivity.REQUEST_BARCODE);
        return true;
    }

    /** Lets an engine panel (opened on top of everything) handle Back first. */
    public static boolean back(MainActivity activity) {
        return activity.backinapp();
    }

    /** Number of engine panels currently stacked in the window. */
    public static int openPanels() {
        return MainActivity.onbacknr();
    }
}
