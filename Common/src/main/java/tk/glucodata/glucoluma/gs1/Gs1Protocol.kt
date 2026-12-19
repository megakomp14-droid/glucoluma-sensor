/*
 * SIBIONICS GS1 (legacy, siType 0) plain-text Bluetooth frames.
 *
 * Adapted from Gluco Glance by Mohammed Asif, https://github.com/mohasi/gluco-glance
 * (app/src/main/java/com/mohasi/glucoglance/protocol/Gs1Protocol.kt, commit c8d924f),
 * Copyright (c) 2025 Mohammed Asif, GPL-3.0-or-later.
 * Changes for GlucoLuma Sensor: package name, only the parsing and temperature parts kept.
 * Copyright (C) 2026 CWLL «SC.MEGAKOMP». GPL-3.0-or-later.
 */
package tk.glucodata.glucoluma.gs1

private const val FRAME_START_FIRST = 0xAA.toByte()
private const val FRAME_START_SECOND = 0x55.toByte()
private const val COMMAND_GLUCOSE = 0x09.toByte()
const val RECORD_LENGTH = 14

/** Raw figure drifts about 0.27 mmol/L per °C; neutral at 33 °C (Gluco Glance measurement on one sensor). */
private const val TEMPERATURE_DRIFT_MMOL_PER_C = 0.27
private const val NEUTRAL_TEMPERATURE_C = 33.0

/** Rough gap between the raw figure and real glucose, measured by Gluco Glance (641 pairs). */
const val ROUGH_CALIBRATION_GAP_MMOL = 3.0

fun isPlausibleGlucose(mmol: Double) = mmol > 1.8 && mmol < 30.0

fun temperatureCorrectedMmol(rawMmol: Double, temperatureC: Double) =
    rawMmol - TEMPERATURE_DRIFT_MMOL_PER_C * (temperatureC - NEUTRAL_TEMPERATURE_C)

/** One record as the sensor sends it. [electricalRaw] has no unit; [glucoseTenths] is the firmware's raw figure ×10 mmol/L. */
data class Gs1Reading(
    val index: Int, val temperatureTenths: Int, val electricalRaw: Int, val glucoseTenths: Int,
    val status: Int, val unreceivedCount: Int, val addTimeSeconds: Int,
) {
    val rawMmol get() = glucoseTenths / 10.0
    val temperatureC get() = temperatureTenths / 10.0
}

fun isGlucoseFrame(frame: ByteArray) =
    frame.size >= 4 && frame[0] == FRAME_START_FIRST && frame[1] == FRAME_START_SECOND && frame[2] == COMMAND_GLUCOSE

fun isChecksumValid(frame: ByteArray): Boolean {
    var sum = 0
    for (b in frame) sum += b.toInt() and 0xFF
    return sum and 0xFF == 0
}

/** Null when this isn't a plain GS1 glucose frame or it is too short. */
fun parseGlucoseFrame(frame: ByteArray): List<Gs1Reading>? {
    if (!isGlucoseFrame(frame)) return null
    val count = frame[3].toInt() and 0xFF
    if (frame.size < 4 + count * RECORD_LENGTH + 1) return null
    return (0 until count).map { i ->
        val offset = 4 + i * RECORD_LENGTH
        fun word(p: Int): Int { val at = offset + p * 2; return ((frame[at].toInt() and 0xFF) shl 8) or (frame[at + 1].toInt() and 0xFF) }
        Gs1Reading(word(0), word(1), word(2), word(3), word(4), word(5), word(6))
    }
}
