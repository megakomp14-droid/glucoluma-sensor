/*
 * Dexcom G6 transmitter protocol for GlucoLuma Sensor.
 *
 * Message formats, CRC table, authentication and sensor-code table are adapted from xDrip+
 * (NightscoutFoundation/xDrip, package com.eveningoutpost.dexdrip.g5model; jamorham, joeginley
 * and contributors), GPL-3.0-or-later.
 * Copyright (C) 2026 CWLL «SC.MEGAKOMP». GPL-3.0-or-later.
 */
package tk.glucodata.glucoluma.dexcom

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.SecureRandom
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec

object G6Protocol {
    val CGM_SERVICE: UUID = UUID.fromString("F8083532-849E-531C-C594-30F1F86A4EA5")
    val CONTROL: UUID = UUID.fromString("F8083534-849E-531C-C594-30F1F86A4EA5")
    val AUTHENTICATION: UUID = UUID.fromString("F8083535-849E-531C-C594-30F1F86A4EA5")
    val CCCD: UUID = UUID.fromString("00002902-0000-1000-8000-00805F9B34FB")
    val ADVERTISEMENT: UUID = UUID.fromString("0000FEBC-0000-1000-8000-00805F9B34FB")

    const val AUTH_CHALLENGE_RX = 0x03
    const val AUTH_STATUS_RX = 0x05
    const val BOND_REQUEST_RX = 0x08
    const val TIME_RX = 0x25
    const val SESSION_START_RX = 0x27
    const val SESSION_STOP_RX = 0x29
    const val GLUCOSE_RX = 0x31

    private val table = intArrayOf(0x0000, 0x1021, 0x2042, 0x3063, 0x4084, 0x50a5, 0x60c6, 0x70e7, 0x8108, 0x9129, 0xa14a, 0xb16b, 0xc18c, 0xd1ad, 0xe1ce, 0xf1ef, 0x1231, 0x0210, 0x3273, 0x2252, 0x52b5, 0x4294, 0x72f7, 0x62d6, 0x9339, 0x8318, 0xb37b, 0xa35a, 0xd3bd, 0xc39c, 0xf3ff, 0xe3de, 0x2462, 0x3443, 0x0420, 0x1401, 0x64e6, 0x74c7, 0x44a4, 0x5485, 0xa56a, 0xb54b, 0x8528, 0x9509, 0xe5ee, 0xf5cf, 0xc5ac, 0xd58d, 0x3653, 0x2672, 0x1611, 0x0630, 0x76d7, 0x66f6, 0x5695, 0x46b4, 0xb75b, 0xa77a, 0x9719, 0x8738, 0xf7df, 0xe7fe, 0xd79d, 0xc7bc, 0x48c4, 0x58e5, 0x6886, 0x78a7, 0x0840, 0x1861, 0x2802, 0x3823, 0xc9cc, 0xd9ed, 0xe98e, 0xf9af, 0x8948, 0x9969, 0xa90a, 0xb92b, 0x5af5, 0x4ad4, 0x7ab7, 0x6a96, 0x1a71, 0x0a50, 0x3a33, 0x2a12, 0xdbfd, 0xcbdc, 0xfbbf, 0xeb9e, 0x9b79, 0x8b58, 0xbb3b, 0xab1a, 0x6ca6, 0x7c87, 0x4ce4, 0x5cc5, 0x2c22, 0x3c03, 0x0c60, 0x1c41, 0xedae, 0xfd8f, 0xcdec, 0xddcd, 0xad2a, 0xbd0b, 0x8d68, 0x9d49, 0x7e97, 0x6eb6, 0x5ed5, 0x4ef4, 0x3e13, 0x2e32, 0x1e51, 0x0e70, 0xff9f, 0xefbe, 0xdfdd, 0xcffc, 0xbf1b, 0xaf3a, 0x9f59, 0x8f78, 0x9188, 0x81a9, 0xb1ca, 0xa1eb, 0xd10c, 0xc12d, 0xf14e, 0xe16f, 0x1080, 0x00a1, 0x30c2, 0x20e3, 0x5004, 0x4025, 0x7046, 0x6067, 0x83b9, 0x9398, 0xa3fb, 0xb3da, 0xc33d, 0xd31c, 0xe37f, 0xf35e, 0x02b1, 0x1290, 0x22f3, 0x32d2, 0x4235, 0x5214, 0x6277, 0x7256, 0xb5ea, 0xa5cb, 0x95a8, 0x8589, 0xf56e, 0xe54f, 0xd52c, 0xc50d, 0x34e2, 0x24c3, 0x14a0, 0x0481, 0x7466, 0x6447, 0x5424, 0x4405, 0xa7db, 0xb7fa, 0x8799, 0x97b8, 0xe75f, 0xf77e, 0xc71d, 0xd73c, 0x26d3, 0x36f2, 0x0691, 0x16b0, 0x6657, 0x7676, 0x4615, 0x5634, 0xd94c, 0xc96d, 0xf90e, 0xe92f, 0x99c8, 0x89e9, 0xb98a, 0xa9ab, 0x5844, 0x4865, 0x7806, 0x6827, 0x18c0, 0x08e1, 0x3882, 0x28a3, 0xcb7d, 0xdb5c, 0xeb3f, 0xfb1e, 0x8bf9, 0x9bd8, 0xabbb, 0xbb9a, 0x4a75, 0x5a54, 0x6a37, 0x7a16, 0x0af1, 0x1ad0, 0x2ab3, 0x3a92, 0xfd2e, 0xed0f, 0xdd6c, 0xcd4d, 0xbdaa, 0xad8b, 0x9de8, 0x8dc9, 0x7c26, 0x6c07, 0x5c64, 0x4c45, 0x3ca2, 0x2c83, 0x1ce0, 0x0cc1, 0xef1f, 0xff3e, 0xcf5d, 0xdf7c, 0xaf9b, 0xbfba, 0x8fd9, 0x9ff8, 0x6e17, 0x7e36, 0x4e55, 0x5e74, 0x2e93, 0x3eb2, 0x0ed1, 0x1ef0, 0x8616)

    fun crc(bytes: ByteArray, end: Int = bytes.size): ByteArray {
        var crc = 0
        for (i in 0 until end) crc = ((crc shl 8) xor table[((crc ushr 8) xor bytes[i].toInt()) and 0xff]) and 0xffff
        return byteArrayOf((crc and 0xff).toByte(), ((crc shr 8) and 0xff).toByte())
    }

    fun checkCrc(p: ByteArray): Boolean {
        if (p.size < 3) return false
        val c = crc(p, p.size - 2)
        return c[0] == p[p.size - 2] && c[1] == p[p.size - 1]
    }

    private fun withCrc(vararg body: Byte): ByteArray = body + crc(body)

    /** Name the transmitter advertises: "Dexcom" + last two characters of its ID. */
    fun advertisedName(id: String) = "Dexcom" + id.takeLast(2)

    fun authRequest(): Pair<ByteArray, ByteArray> {
        val token = ByteArray(8).also { SecureRandom().nextBytes(it) }
        return token to (byteArrayOf(0x01) + token + byteArrayOf(0x02))
    }

    /** AES-128-ECB of the challenge doubled, key "00"+ID+"00"+ID; first 8 bytes. */
    fun challengeHash(challenge: ByteArray, id: String): ByteArray {
        val key = ("00" + id + "00" + id).toByteArray(Charsets.UTF_8)
        val plain = challenge + challenge
        val c = Cipher.getInstance("AES/ECB/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"))
        return c.doFinal(plain).copyOfRange(0, 8)
    }

    fun authChallengeTx(hash: ByteArray) = byteArrayOf(0x04) + hash
    fun keepAlive(seconds: Int) = byteArrayOf(0x06, seconds.toByte())
    fun bondRequest() = byteArrayOf(0x07)
    fun timeTx() = withCrc(0x24)
    fun glucoseTx() = withCrc(0x30)
    fun disconnectTx() = byteArrayOf(0x09)

    private val CODES = mapOf(
        "0000" to (1 to 0),
        "5915" to (3100 to 3600),
        "9759" to (3100 to 3600),
        "5917" to (3000 to 3500),
        "9357" to (3000 to 3500),
        "5931" to (2900 to 3400),
        "9137" to (2900 to 3400),
        "5937" to (2800 to 3300),
        "7197" to (2800 to 3300),
        "5951" to (3100 to 3500),
        "9517" to (3100 to 3500),
        "5955" to (3000 to 3400),
        "9179" to (3000 to 3400),
        "7171" to (2700 to 3300),
        "7539" to (2700 to 3300),
        "9117" to (2700 to 3200),
        "7135" to (2700 to 3200),
        "9159" to (2600 to 3200),
        "5397" to (2600 to 3200),
        "9311" to (2600 to 3100),
        "5391" to (2600 to 3100),
        "9371" to (2500 to 3100),
        "5375" to (2500 to 3100),
        "9515" to (2500 to 3000),
        "5795" to (2500 to 3000),
        "9551" to (2400 to 3000),
        "5317" to (2400 to 3000),
        "9577" to (2400 to 2900),
        "5177" to (2400 to 2900),
        "9713" to (2300 to 2900),
        "5171" to (2300 to 2900)
    )

    fun validCode(code: String?) = code != null && CODES.containsKey(code)

    /** Start a sensor session; [code] is the 4-digit code printed on the sensor applicator. */
    fun sessionStartTx(startMs: Long, dexTime: Int, code: String): ByteArray {
        val p = CODES[code] ?: throw IllegalArgumentException("code")
        val nullCode = code == "0000"
        val bb = ByteBuffer.allocate(if (nullCode) 13 else 17).order(ByteOrder.LITTLE_ENDIAN)
        bb.put(0x26.toByte()); bb.putInt(dexTime); bb.putInt((startMs / 1000).toInt())
        if (!nullCode) { bb.putShort(p.first.toShort()); bb.putShort(p.second.toShort()) }
        bb.putShort(0)
        val a = bb.array()
        val c = crc(a, a.size - 2)
        a[a.size - 2] = c[0]; a[a.size - 1] = c[1]
        return a
    }

    fun sessionStopTx(dexTime: Int): ByteArray {
        val bb = ByteBuffer.allocate(7).order(ByteOrder.LITTLE_ENDIAN)
        bb.put(0x28.toByte()); bb.putInt(dexTime)
        val a = bb.array(); val c = crc(a, 5); a[5] = c[0]; a[6] = c[1]
        return a
    }

    class Glucose(val status: Int, val sequence: Int, val timestamp: Int, val mgdl: Int, val displayOnly: Boolean, val state: Int, val trend: Int) {
        /** Transmitter calibration state OK (6) or NeedsCalibration (7). */
        val usable get() = state == 0x06 || state == 0x07
        val trendPerMin get() = if (trend == 127) Float.NaN else trend / 10f
    }

    fun parseGlucose(p: ByteArray): Glucose? {
        if (p.size < 14 || (p[0].toInt() and 0xff) != GLUCOSE_RX || !checkCrc(p)) return null
        val b = ByteBuffer.wrap(p).order(ByteOrder.LITTLE_ENDIAN)
        val raw = b.getShort(10).toInt() and 0xffff
        return Glucose(p[1].toInt() and 0xff, b.getInt(2), b.getInt(6), raw and 0xfff, (raw and 0xf000) != 0, p[12].toInt() and 0xff, p[13].toInt())
    }

    class Time(val status: Int, val currentTime: Int, val sessionStartTime: Int) {
        val sessionInProgress get() = sessionStartTime != -1 && currentTime != sessionStartTime
    }

    fun parseTime(p: ByteArray): Time? {
        if (p.size < 10 || (p[0].toInt() and 0xff) != TIME_RX || !checkCrc(p)) return null
        val b = ByteBuffer.wrap(p).order(ByteOrder.LITTLE_ENDIAN)
        return Time(p[1].toInt() and 0xff, b.getInt(2), b.getInt(6))
    }

    fun stateText(state: Int): String = when (state) {
        0x01 -> "stopped"; 0x02 -> "warmup"; 0x03 -> "noise"; 0x04, 0x05 -> "calibration"; 0x06 -> "ok"
        0x07 -> "calibration"; 0x0b, 0x0c, 0x10, 0x13, 0x14, 0x15, 0x16, 0x17, 0x19, 0x1b, 0x1c, 0x1d, 0x1e -> "failed"
        0x0f, 0x18 -> "expired"; 0x11 -> "transmitter"; 0xc1 -> "started"; 0xc2, 0x1a -> "stopped"
        else -> "unknown"
    }
}
