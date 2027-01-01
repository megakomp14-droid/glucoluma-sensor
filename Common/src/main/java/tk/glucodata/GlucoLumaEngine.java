/* GlucoLuma Sensor — based on Juggluco. GPL-3.0-or-later. */
package tk.glucodata;

/** Small public doorway from the GlucoLuma screens to package-private engine actions. */
public final class GlucoLumaEngine {
    private GlucoLumaEngine() {}

    /** Opens the camera to read the code on a sensor box (Dexcom, SIBIONICS, Libre 3 and others). */
    public static boolean scanCode(MainActivity activity) {
        return scanCode(activity, true);
    }

    /** [google]: the Google code scanner (as in Juggluco); otherwise the built-in camera scanner. */
    public static boolean scanCode(MainActivity activity, boolean google) {
        if (BuildConfig.SiBionics != 1) return false;
        try { Natives.setGoogleScan(google); } catch (Throwable ignored) {}
        PhotoScan.scan(activity, MainActivity.REQUEST_BARCODE);
        return true;
    }

    /** A code scanned in the GlucoLuma app (sensor box QR / Data Matrix) handed to the engine. */
    public static boolean connectCode(MainActivity activity, String code) {
        try {
            java.lang.reflect.Method m = PhotoScan.class.getDeclaredMethod("connectSensor", String.class, MainActivity.class, int.class, long.class);
            m.setAccessible(true);
            m.invoke(null, code, activity, MainActivity.REQUEST_BARCODE, 0L);
            return true;
        } catch (Throwable e) {
            Log.stack("GlucoLumaEngine", e);
            return false;
        }
    }

    /**
     * Adds a sensor from a code scanned in the GlucoLuma app, without engine windows.
     * Returns {status, name, extra}; status is added, subtype (SIBIONICS GS1: region needed),
     * gs3 (needs the engine window), mirror, meter or unknown.
     */
    public static String[] addCode(String code) {
        try {
            if (code.endsWith("MirrorJuggluco")) return new String[]{"mirror", "", ""};
            int[] idx = {-1};
            String name = Natives.addSIscangetName(code, idx);
            if (name != null && name.length() > 0) tk.glucodata.glucoluma.SiLibs.rememberCode(Applic.app, code);
            if (name != null && name.length() > 0) {
                long p = Natives.str2sensorptr(name);
                int type = Natives.getSensorptrLibreVersion(p);
                if (type == 0x10) return new String[]{"subtype", name, String.valueOf(Natives.getSensorptrSiSubtype(p))};
                if (type == 0x15) return new String[]{"gs3", name, ""};
                deviceAdded();
                tk.glucodata.glucoluma.Claim.claimNow(name);
                return new String[]{"added", name, ""};
            }
            if (idx[0] >= 0) return new String[]{"meter", "", String.valueOf(idx[0])};
        } catch (Throwable e) {
            Log.stack("GlucoLumaEngine", e);
        }
        return new String[]{"unknown", "", ""};
    }

    /** GS3: the engine window that asks for the SIBIONICS account id. */
    public static boolean gs3Number(MainActivity act, String name) {
        try {
            Class<?> c = Class.forName("tk.glucodata.GetGS3ID");
            java.lang.reflect.Method m = c.getDeclaredMethod("gs3Number", String.class, MainActivity.class);
            m.setAccessible(true);
            m.invoke(null, name, act);
            return true;
        } catch (Throwable e) {
            Log.stack("GlucoLumaEngine", e);
            return false;
        }
    }

    /** SIBIONICS GS1 region: 0 Europe, 1 Hematonix, 2 China, 3 SIBIONICS 2 (needs the transmitter code). */
    public static String setSiSubtype(String name, int subtype) {
        try {
            long p = Natives.str2sensorptr(name);
            if (p == 0L) return "unknown";
            Natives.setSensorptrSiSubtype(p, subtype);
            tk.glucodata.glucoluma.SiLibs.rememberSubtype(Applic.app, subtype);
            if (subtype == 3) return "transmitter";
            deviceAdded();
            tk.glucodata.glucoluma.Claim.claimNow(name);
            return "added";
        } catch (Throwable e) {
            Log.stack("GlucoLumaEngine", e);
            return "unknown";
        }
    }

    /** SIBIONICS 2: the code on the transmitter. */
    public static String siTransmitter(String name, String code, boolean reset) {
        try {
            long p = Natives.str2sensorptr(name);
            if (p == 0L) return "unknown";
            Natives.setSensorptrResetSibionics2(p, reset);
            if (Natives.siSensorptrTransmitterScan(p, code)) { deviceAdded(); tk.glucodata.glucoluma.Claim.claimNow(name); return "added"; }
            Natives.finishfromSensorptr(p);
            SensorBluetooth.sensorEnded(name);
        } catch (Throwable e) {
            Log.stack("GlucoLumaEngine", e);
        }
        return "unknown";
    }

    /** Same as after a scan in the engine, without its permission windows (GlucoLuma asks for those). */
    static void deviceAdded() {
        if (Natives.getusebluetooth()) {
            SensorBluetooth.updateDevices();
            if (SuperGattCallback.glucosealarms != null) SuperGattCallback.glucosealarms.setLossAlarm();
        } else {
            Natives.updateUsedSensors();
        }
        Applic.wakemirrors();
        MainActivity.tocalendarapp = true;
    }

    /** Lets an engine panel (opened on top of everything) handle Back first. */
    public static boolean back(MainActivity activity) {
        return activity.backinapp();
    }

    /** Sensors on this phone: {name, details text, "1" when active}. */
    public static String[][] sensors() {
        try {
            long[] ptrs = Natives.activeSensorPtrs();
            if (ptrs == null) return new String[0][];
            String[][] out = new String[ptrs.length][];
            for (int i = 0; i < ptrs.length; i++) {
                String name = Natives.namefromSensorptr(ptrs[i]);
                String text = Natives.sensortextfromSensorptr(ptrs[i]);
                String plain = text == null ? "" : (android.os.Build.VERSION.SDK_INT >= 24
                        ? android.text.Html.fromHtml(text, android.text.Html.FROM_HTML_MODE_COMPACT).toString()
                        : android.text.Html.fromHtml(text).toString());
                // The sensor name is already the card title.
                if (name != null && plain.startsWith(name)) plain = plain.substring(name.length());
                out[i] = new String[]{name == null ? "?" : name, plain.trim(), Natives.activeSensor(ptrs[i]) ? "1" : "0"};
            }
            return out;
        } catch (Throwable e) {
            Log.stack("GlucoLumaEngine", e);
            return new String[0][];
        }
    }

    /** Ends the sensor with this serial (same as the engine's "Finish sensor"). */
    public static boolean finishSensor(String serial) {
        try {
            java.util.ArrayList<SuperGattCallback> gatts = SensorBluetooth.mygatts();
            if (gatts == null) return false;
            for (SuperGattCallback gat : gatts) {
                if (serial.equals(gat.SerialNumber)) {
                    gat.finishSensor();
                    SensorBluetooth.sensorEnded(serial);
                    return true;
                }
            }
        } catch (Throwable e) {
            Log.stack("GlucoLumaEngine", e);
        }
        return false;
    }

    /**
     * Bluetooth ("Nearby devices") permission is needed to read a sensor. Asks with the system dialog,
     * which shows above the GlucoLuma screen; the engine continues by itself once it is granted.
     * Returns true when the permission is already there.
     */
    public static boolean ensureBluetooth(MainActivity act) {
        try {
            if (android.os.Build.VERSION.SDK_INT < 23) return true;
            String[] noperm = Applic.refreshBluetoothPermissions(act);
            if (noperm == null || noperm.length == 0) return true;
            act.requestPermissions(noperm, MainActivity.BLUETOOTH_PERMISSION_REQUEST_CODE);
        } catch (Throwable e) {
            Log.stack("GlucoLumaEngine", e);
        }
        return false;
    }

    private static String tm(java.text.SimpleDateFormat f, long t) { return t == 0L ? "—" : f.format(new java.util.Date(t)); }

    /** Keep reconnecting to the sensor at once after every drop (Juggluco's "Autoconnect"). */
    /** Whether the engine reads sensors over Bluetooth at all. */
    public static boolean usesBluetooth() {
        try { return Natives.getusebluetooth(); } catch (Throwable e) { return false; }
    }

    public static void keepConnected() {
        try {
            if (!Natives.getAndroid13()) {
                SensorBluetooth.setAutoconnect(true);
                SensorBluetooth.goscan();
            }
        } catch (Throwable e) {
            Log.stack("GlucoLumaEngine", e);
        }
    }

    /** Turns Bluetooth use on and rebuilds the list of sensors to connect to. */
    public static void restartBluetooth(MainActivity act) {
        try {
            if (!Natives.getusebluetooth()) act.setbluetoothmain(true);
            SensorBluetooth blue = SensorBluetooth.blueone;
            if (blue == null) { SensorBluetooth.start(true); return; }
            // Only rebuild the list when a sensor is missing from it; never tear down a working connection.
            String[] act2 = Natives.activeSensors();
            int want = act2 == null ? 0 : act2.length;
            if (blue.gattcallbacks.size() < want) SensorBluetooth.updateDevices();
            else SensorBluetooth.goscan();
        } catch (Throwable e) {
            Log.stack("GlucoLumaEngine", e);
        }
    }

    /** Plain-text Bluetooth state of every sensor, for support. */
    public static String bluetoothReport() {
        StringBuilder b = new StringBuilder();
        java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.US);
        try {
            SensorBluetooth blue = SensorBluetooth.blueone;
            android.bluetooth.BluetoothAdapter ad = android.bluetooth.BluetoothAdapter.getDefaultAdapter();
            b.append("Bluetooth: ").append(ad != null && ad.isEnabled() ? "ON" : "OFF");
            b.append("\nUse Bluetooth (app): ").append(Natives.getusebluetooth() ? "yes" : "NO");
            String[] act = Natives.activeSensors();
            if (act != null) for (String n : act) {
                long dp = n == null ? 0L : Natives.getdataptr(n);
                b.append("\nActive: ").append(n).append(dp == 0L ? " (no data file!)" : " type=0x" + Integer.toHexString(Natives.getLibreVersion(dp)));
            }
            try {
                String e = Natives.siLibError();
                if (e != null && !e.isEmpty()) b.append("\nSIBIONICS libs: ").append(e.trim());
            } catch (Throwable ignored) {}
            try {
                java.io.File d = new java.io.File(Applic.app.getFilesDir(), "silibs");
                String[] l = d.list();
                b.append("\nCopied libs: ").append(l == null ? "none" : String.join(", ", l));
            } catch (Throwable ignored) {}
            if (blue == null) { b.append("\nBLE engine: not started"); return b.toString(); }
            b.append("\nSearch: ").append(blue.mScanning ? "running" : "stopped").append(", last ").append(tm(f, blue.scantime));
            java.util.ArrayList<SuperGattCallback> list = blue.gattcallbacks;
            b.append("\nSensors on Bluetooth: ").append(list.size());
            for (SuperGattCallback g : list) {
                b.append("\n\n• ").append(g.SerialNumber).append(" (").append(g.getClass().getSimpleName()).append(")");
                b.append("\n  address: ").append(g.mActiveDeviceAddress == null ? "not found yet" : g.mActiveDeviceAddress);
                b.append("\n  found: ").append(tm(f, g.foundtime));
                b.append("\n  connected: ").append(tm(f, g.connectTime)).append(g.mBluetoothGatt != null ? " (gatt open)" : "");
                b.append("\n  status: ").append(g.constatstatusstr == null || g.constatstatusstr.isEmpty() ? "—" : g.constatstatusstr);
                b.append("\n  last value: ").append(tm(f, g.charcha[0])).append(", last failure: ").append(tm(f, g.charcha[1]));
            }
        } catch (Throwable e) {
            b.append("\nerror: ").append(e);
        }
        return b.toString();
    }

    /** The engine's main window when it exists (for actions that need it). */
    public static MainActivity main() { return MainActivity.thisone; }

    /** Opens one engine panel (mobile only, via GlucoLumaPanels). */
    public static boolean panel(MainActivity act, String id) {
        try {
            Object r = Class.forName("tk.glucodata.GlucoLumaPanels").getMethod("open", MainActivity.class, String.class).invoke(null, act, id);
            return r instanceof Boolean && (Boolean) r;
        } catch (Throwable e) {
            Log.stack("GlucoLumaEngine", e);
            return false;
        }
    }

    /** Number of engine panels currently stacked in the window. */
    public static int openPanels() {
        return MainActivity.onbacknr();
    }
}
