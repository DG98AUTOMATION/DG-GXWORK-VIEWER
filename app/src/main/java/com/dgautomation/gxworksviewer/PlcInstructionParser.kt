package com.dgautomation.gxworksviewer

import java.nio.charset.Charset

data class PlcInstruction(
    val step: String,
    val mnemonic: String,
    val operands: String,
    val comment: String
)

object PlcInstructionParser {
    val LADDER_MNEMONICS = setOf(
        "LD", "LDI", "LDP", "LDF", "AND", "ANI", "ANDP", "ANDF",
        "OR", "ORI", "ORP", "ORF", "OUT", "OUTI", "SET", "RST"
    )
    private val known = setOf(
        "LD","LDI","LDP","LDF","AND","ANI","ANDP","ANDF","OR","ORI","ORP","ORF",
        "OUT","OUTI","SET","RST","INV","MPS","MRD","MPP","ANB","ORB","MC","MCR",
        "END","NOP","FEND","RET","IRET","EI","DI","CALL","FOR","NEXT","CJ","JMP",
        "MOV","DMOV","BMOV","FMOV","XCH","ADD","DADD","SUB","DSUB","MUL","DMUL",
        "DIV","DDIV","INC","DEC","CMP","DCMP","ZCP","FROM","TO","KFROM","KTO",
        "TMR","TON","TOF","CNT","DCNT","PLS","PLF","SET","RST","SFTL","SFTR"
    )

    fun decode(bytes: ByteArray): String {
        if (bytes.isEmpty()) return ""
        if (bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte())
            return String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
        if (bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte())
            return String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
        if (bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte())
            return String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
        val utf8 = String(bytes, Charsets.UTF_8)
        if (!utf8.contains('\uFFFD')) return utf8
        return try { String(bytes, Charset.forName("MS949")) } catch (_: Exception) { utf8 }
    }

    fun parse(source: String): List<PlcInstruction> {
        val result = ArrayList<PlcInstruction>()
        source.lineSequence().take(10000).forEachIndexed { index, raw ->
            val line = raw.trim().trim('\uFEFF')
            if (line.isBlank() || line.startsWith("//") || line.startsWith(";")) return@forEachIndexed
            val fields = splitFields(line)
            if (fields.isEmpty()) return@forEachIndexed
            val mnemonicIndex = fields.indexOfFirst { it.uppercase() in known }
            if (mnemonicIndex < 0) return@forEachIndexed
            val mnemonic = fields[mnemonicIndex].uppercase()
            val before = fields.take(mnemonicIndex)
            val after = fields.drop(mnemonicIndex + 1)
            val step = before.firstOrNull { it.matches(Regex("\\d+")) } ?: (result.size + 1).toString()
            val operands = after.firstOrNull { it.isNotBlank() && !it.startsWith("//") }.orEmpty()
            val comment = after.drop(if (operands.isBlank()) 0 else 1).joinToString(" ").removePrefix("//").trim()
                .ifBlank { before.firstOrNull { it.startsWith("//") }?.removePrefix("//")?.trim().orEmpty() }
            result.add(PlcInstruction(step, mnemonic, operands, comment))
            if (result.size >= 5000) return result
        }
        return result
    }

    private fun splitFields(line: String): List<String> {
        val delimiter = when {
            line.contains('\t') -> '\t'
            line.count { it == ',' } >= 1 -> ','
            line.contains(';') -> ';'
            else -> ' '
        }
        return if (delimiter == ' ') line.split(Regex("\\s+")).filter { it.isNotBlank() }
        else line.split(delimiter).map { it.trim().trim('"') }
    }
}
