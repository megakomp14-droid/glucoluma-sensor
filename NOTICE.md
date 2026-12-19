# GlucoLuma Sensor

GlucoLuma Sensor is a free Android app that reads CGM sensors and sends the
readings to the GlucoLuma cloud, so family members can follow them in GlucoLuma
on iPhone and Android.

It is based on **Juggluco** by Jaap Korthals Altes
(https://github.com/j-kaltes/Juggluco), used under the GNU General Public
License version 3. Changes © 2026 CWLL «SC.MEGAKOMP»:

- application id `ua.megakomp.glucoluma.sensor` and name "GlucoLuma Sensor";
- first-run screen that signs in to GlucoLuma and configures the Nightscout
  uploader automatically (`Common/src/main/java/tk/glucodata/glucoluma/`);
- build without third-party SIBIONICS algorithm libraries.

GlucoLuma Sensor is not affiliated with or endorsed by the author of Juggluco,
Abbott, Dexcom or any sensor manufacturer. It is not a medical device: keep the
sensor manufacturer's official app and alarms for treatment decisions.

The full license text is in LICENSE.txt.

## Editions

- **Site edition** (GitHub releases, our website): SIBIONICS GS1 support uses the vendor's algorithm
  libraries copied on the user's own phone from an installed SIBIONICS or Juggluco app
  (`SiLibs.kt`, `sibionics/start.cpp` fallback to `files/silibs`). No vendor library is stored in this
  repository or distributed by us.
- **Google Play edition** (planned): this copy step will be removed until SIBIONICS gives written
  permission. Google Play does not allow downloading or loading executable code from outside Play.

## Gluco Glance (SIBIONICS GS1 frame parsing)

`Common/src/main/java/tk/glucodata/glucoluma/gs1/Gs1Protocol.kt` is adapted from
[Gluco Glance](https://github.com/mohasi/gluco-glance) by Mohammed Asif,
Copyright (c) 2025, GPL-3.0-or-later (commit c8d924f). Used for the GS1 double-check
(official vendor value vs open calculation), written to `files/glucoluma/gs1_accuracy.csv`.

## xDrip+ (Dexcom G6 direct connection)

`Common/src/main/java/tk/glucodata/glucoluma/dexcom/` adapts message formats, the CRC table,
the authentication scheme and the G6 sensor-code table from
[xDrip+](https://github.com/NightscoutFoundation/xDrip) (package `com.eveningoutpost.dexdrip.g5model`,
jamorham, joeginley and contributors), GPL-3.0-or-later.

## Trademarks — additional term under GPL-3.0 section 7(e)

"GlucoLuma", "GlucoLuma Sensor", "GlucoLuma Plus" and the GlucoLuma logo and app icons are
trademarks of CWLL «SC.MEGAKOMP». As permitted by section 7(e) of the GNU General Public License
version 3, no rights are granted to use these names, logos or icons. Anyone who distributes a
modified version of this program must give it a different name and remove the GlucoLuma logo and
icons. The code itself remains free software under GPL-3.0-or-later; copyright notices of
Juggluco (Jaap Korthals Altes), xDrip+, Gluco Glance and CWLL «SC.MEGAKOMP» must be kept.
