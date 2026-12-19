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
