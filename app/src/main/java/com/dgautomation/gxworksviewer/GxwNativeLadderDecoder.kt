package com.dgautomation.gxworksviewer

import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Bounded reader for the simple Ladder token body observed in GX Works2 .Program.pou.
 * Unknown instruction families are retained as visible OP_xx entries; bytes are never
 * guessed across a broken token boundary.
 */
object GxwNativeLadderDecoder {
    private val names = mapOf(
        0x00 to "LD", 0x01 to "LDI", 0x02 to "LDP", 0x03 to "LDF",
        0x04 to "LDPI", 0x05 to "LDFI", 0x06 to "OR", 0x07 to "ORI",
        0x08 to "ORP", 0x09 to "ORF", 0x0A to "ORPI", 0x0B to "ORFI",
        0x0C to "AND", 0x0D to "ANI", 0x0E to "ANDP", 0x0F to "ANDF",
        0x15 to "ANDPI", 0x16 to "ANDFI", 0x18 to "ORB", 0x19 to "ANB",
        0x1A to "MPS", 0x1B to "MRD", 0x1C to "MPP",
        0x20 to "OUT", 0x21 to "OUT", 0x22 to "OUTH", 0x23 to "SET",
        0x24 to "RST", 0x25 to "PLS", 0x26 to "PLF", 0x2C to "MC",
        0x30 to "MCR", 0x33 to "FEND", 0x34 to "END", 0x3B to "NOP",
        0x40 to "CMP", 0x48 to "CMP", 0x49 to "ADD", 0x4A to "INC",
        0x4B to "BCD", 0x4C to "MOV", 0x4D to "CJ", 0x4F to "WAND",
        0x50 to "ROR", 0x51 to "SFT", 0x52 to "BSET", 0x53 to "SER",
        0x54 to "CALL", 0x56 to "FROM", 0x57 to "LEDR", 0x58 to "TIMCHK",
        0x5A to "SIN", 0x5B to "LIMIT", 0x5C to "RSET", 0x5D to "DATERD",
        0x5E to "PIDINIT", 0x60 to "PSTOP", 0x61 to "WDT", 0x62 to "TSET",
        0x63 to "UDCNT", 0x64 to "WORKR", 0x65 to "UNIRD", 0x68 to "JMP",
        0x69 to "DI", 0x6A to "FOR", 0x6C to "SFCP"
    )
    private val devices = mapOf(
        0x90 to "M", 0x91 to "SM", 0x92 to "L", 0x93 to "F", 0x94 to "V",
        0x98 to "S", 0x99 to "TR", 0x9C to "X", 0x9D to "Y", 0x9E to "FX",
        0x9F to "FY", 0xA0 to "B", 0xA1 to "SB", 0xA2 to "DX", 0xA3 to "DY",
        0xA8 to "D", 0xA9 to "SD", 0xAA to "FD", 0xAB to "G", 0xAC to "SG",
        0xAD to "VD", 0xAE to "A", 0xAF to "R", 0xB0 to "ZR", 0xB4 to "W",
        0xB5 to "SW", 0xBF to "Q", 0xC0 to "T", 0xC1 to "T", 0xC2 to "T",
        0xC3 to "C", 0xC4 to "C", 0xC5 to "C", 0xC6 to "ST", 0xC7 to "ST",
        0xC8 to "ST", 0xCC to "Z", 0xCF to "SZ", 0xD0 to "P", 0xD1 to "I",
        0xD2 to "N", 0xD8 to "U", 0xD9 to "J", 0xDC to "BL"
    )
    private val hexDevices = setOf(0x9C,0x9D,0x9E,0x9F,0xA0,0xA1,0xA2,0xA3,0xB4,0xB5,0xBF)

    fun decode(raw: ByteArray): List<PlcInstruction> {
        require(raw.size >= 103) { "Program.pou is too short" }
        val payload = 54
        require(raw[payload].toInt() and 0xFF == 1) { "Unsupported GXW Ladder source envelope" }
        val expected = raw.size - payload - 29
        val a = u32(raw, payload + 1)
        val b = u32(raw, payload + 5)
        require(a == b && a == expected.toLong()) { "GXW Ladder source length fields do not match" }
        val prefix = raw.copyOfRange(payload + 9, payload + 25)
        require(prefix.contentEquals(hex("010000000c00000000000000ffffffff")) ||
                prefix.contentEquals(hex("000000000c00000000000000ffffffff"))) {
            "Unsupported GXW Ladder source prefix"
        }
        val bodyStart = payload + 25
        val bodyEnd = raw.size - 24
        val tokens = ArrayList<ByteArray>()
        var offset = bodyStart
        while (offset < bodyEnd) {
            val size = raw[offset].toInt() and 0xFF
            require(size >= 2 && offset + size <= bodyEnd) { "Invalid GXW token boundary at 0x${offset.toString(16)}" }
            require((raw[offset + size - 1].toInt() and 0xFF) == size) {
                "GXW token length marker mismatch at 0x${offset.toString(16)}"
            }
            tokens.add(raw.copyOfRange(offset, offset + size))
            offset += size
        }
        require(offset == bodyEnd && tokens.isNotEmpty()) { "GXW Ladder body is empty or truncated" }

        val result = ArrayList<PlcInstruction>()
        var i = 0
        while (i < tokens.size) {
            val header = tokens[i]
            val family = header.getOrNull(1)?.toInt()?.and(0xFF) ?: 0
            val mnemonic = names[family] ?: "OP_${family.toString(16).uppercase().padStart(2, '0')}"
            var j = i + 1
            while (j < tokens.size && (tokens[j].getOrNull(1)?.toInt()?.and(0xFF) ?: 0) >= 0x90) j++
            val operands = decodeOperands(tokens.subList(i + 1, j))
            result.add(PlcInstruction((result.size + 1).toString(), mnemonic, operands.joinToString(" "), ""))
            i = j
            if (result.size >= 5000) break
        }
        return result
    }

    private fun decodeOperands(tokens: List<ByteArray>): List<String> {
        val result = ArrayList<String>()
        val modifiers = ArrayList<Pair<Int, Long>>()
        tokens.forEach { token ->
            val code = token[1].toInt() and 0xFF
            val value = token.copyOfRange(2, token.size - 1)
            if (code in setOf(0xF0,0xF1,0xF2,0xF3,0xF6,0xF8,0xF9,0xFC,0xFD,0xFE,0xFF)) {
                modifiers.add(code to unsigned(value))
                return@forEach
            }
            val base = when {
                devices.containsKey(code) -> {
                    val number = unsigned(value)
                    devices.getValue(code) + if (code in hexDevices) number.toString(16).uppercase() else number.toString()
                }
                code == 0xE8 || code == 0xE9 -> "K" + signedOrUnsigned(value, code == 0xE9)
                code == 0xEA || code == 0xEB -> "H" + unsigned(value).toString(16).uppercase()
                code == 0xEC || code == 0xED -> "E" + value.joinToString("") { "%02X".format(it) }
                code == 0xEE -> "\"" + value.toString(Charsets.UTF_8).trimEnd('\u0000') + "\""
                else -> "?%02X:%s".format(code, value.joinToString("") { "%02X".format(it) })
            }
            var text = base
            modifiers.forEach { (modifier, number) ->
                text = when (modifier) {
                    0xF1 -> "K$number$text"
                    0xF2 -> "$text.${number.toString(16).uppercase()}"
                    0xF0 -> "$text" + "Z$number"
                    0xF6 -> "$text" + "ZZ$number"
                    0xF3 -> "@$text"
                    0xF8 -> "U$number\\$text"
                    0xF9 -> "J$number\\$text"
                    0xFC,0xFD,0xFE,0xFF -> "$text"
                    else -> text
                }
            }
            result.add(text)
            modifiers.clear()
        }
        if (modifiers.isNotEmpty()) result.add("?" + modifiers.joinToString { it.first.toString(16) })
        return result
    }

    private fun unsigned(bytes: ByteArray): Long {
        var value = 0L
        bytes.forEachIndexed { index, byte ->
            if (index < 8) value = value or ((byte.toLong() and 0xFFL) shl (index * 8))
        }
        return value
    }
    private fun signedOrUnsigned(bytes: ByteArray, signed: Boolean): Long {
        if (!signed || bytes.isEmpty()) return unsigned(bytes)
        return when (bytes.size) {
            2 -> ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).short.toLong()
            4 -> ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).int.toLong()
            else -> unsigned(bytes)
        }
    }
    private fun u32(bytes: ByteArray, offset: Int): Long =
        ByteBuffer.wrap(bytes, offset, 4).order(ByteOrder.LITTLE_ENDIAN).int.toLong() and 0xFFFFFFFFL
    private fun hex(value: String): ByteArray = ByteArray(value.length / 2) { index ->
        value.substring(index * 2, index * 2 + 2).toInt(16).toByte()
    }
}
