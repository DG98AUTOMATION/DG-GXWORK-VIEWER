package com.dgautomation.gxworksviewer

import java.nio.ByteBuffer
import java.nio.ByteOrder
import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayInputStream

data class GxwProjectFile(val id: Int, val name: String, val size: Int, val extension: String, val data: ByteArray = ByteArray(0))
data class GxwProject(
    val name: String,
    val cpu: String,
    val files: List<GxwProjectFile>,
    val programs: List<GxwProjectFile>,
    val rawProjectData: Int
)

/** Reader for Microsoft Compound File Binary (OLE/CFB), used as the container in this GXW sample. */
private class CompoundDocument(private val bytes: ByteArray) {
    private val sectorSize = 1 shl u16(30)
    private val miniSectorSize = 1 shl u16(32)
    private val miniCutoff = u32(56).toInt()
    private val end = 0xFFFFFFFEL.toInt()
    private val free = 0xFFFFFFFFL.toInt()
    private val fat = ArrayList<Int>()
    private val entries = ArrayList<Entry>()
    private var rootMiniStream = ByteArray(0)
    private var miniFat = IntArray(0)

    data class Entry(val name: String, val type: Int, val start: Int, val size: Long)

    init {
        require(bytes.size >= 512 && bytes.copyOfRange(0, 8).contentEquals(
            byteArrayOf(0xD0.toByte(),0xCF.toByte(),0x11.toByte(),0xE0.toByte(),0xA1.toByte(),0xB1.toByte(),0x1A,0xE1.toByte())
        )) { "Not a Microsoft Compound Document" }
        loadFat()
        loadDirectory()
        loadMiniStreams()
    }

    private fun u16(off: Int) = ByteBuffer.wrap(bytes, off, 2).order(ByteOrder.LITTLE_ENDIAN).short.toInt() and 0xFFFF
    private fun u32(off: Int) = ByteBuffer.wrap(bytes, off, 4).order(ByteOrder.LITTLE_ENDIAN).int.toLong() and 0xFFFFFFFFL
    private fun u64(off: Int) = ByteBuffer.wrap(bytes, off, 8).order(ByteOrder.LITTLE_ENDIAN).long
    private fun sector(id: Int): ByteArray {
        require(id >= 0)
        val off = (id.toLong() + 1L) * sectorSize
        require(off + sectorSize <= bytes.size) { "Invalid compound sector" }
        return bytes.copyOfRange(off.toInt(), off.toInt() + sectorSize)
    }
    private fun chain(start: Int, table: IntArray): List<Int> {
        val out = ArrayList<Int>(); val seen = HashSet<Int>(); var current = start
        while (current != end && current != free && current >= 0 && current < table.size && seen.add(current) && out.size < 200000) {
            out.add(current); current = table[current]
        }
        return out
    }
    private fun readBig(start: Int, size: Long): ByteArray {
        if (size <= 0) return ByteArray(0)
        val table = fat.toIntArray()
        val out = java.io.ByteArrayOutputStream()
        for (sid in chain(start, table)) {
            val part = sector(sid); out.write(part)
            if (out.size().toLong() >= size) break
        }
        return out.toByteArray().copyOf(minOf(size, out.size().toLong()).toInt())
    }
    private fun loadFat() {
        val numFat = u32(44).toInt()
        val difatStart = u32(68).toInt()
        val difatCount = u32(72).toInt()
        val ids = ArrayList<Int>()
        for (i in 0 until 109) {
            val id = u32(76 + i * 4).toInt()
            if (id != free && id != end) ids.add(id)
        }
        var sid = difatStart
        repeat(difatCount.coerceAtMost(4096)) {
            if (sid == free || sid == end) return@repeat
            val values = ByteBuffer.wrap(sector(sid)).order(ByteOrder.LITTLE_ENDIAN)
            val count = sectorSize / 4
            repeat(count - 1) {
                val v = values.int
                if (v != free && v != end) ids.add(v)
            }
            sid = values.int
        }
        ids.take(numFat).forEach { id ->
            val bb = ByteBuffer.wrap(sector(id)).order(ByteOrder.LITTLE_ENDIAN)
            repeat(sectorSize / 4) { fat.add(bb.int) }
        }
    }
    private fun loadDirectory() {
        val first = u32(48).toInt()
        val ids = chain(first, fat.toIntArray())
        val out = java.io.ByteArrayOutputStream()
        ids.forEach { out.write(sector(it)) }
        val raw = out.toByteArray()
        var off = 0
        while (off + 128 <= raw.size) {
            val nameLen = ByteBuffer.wrap(raw, off + 64, 2).order(ByteOrder.LITTLE_ENDIAN).short.toInt() and 0xFFFF
            val type = raw[off + 66].toInt() and 0xFF
            if (type != 0) {
                val name = if (nameLen >= 2 && nameLen <= 64) String(raw, off, nameLen - 2, Charsets.UTF_16LE) else ""
                val start = ByteBuffer.wrap(raw, off + 116, 4).order(ByteOrder.LITTLE_ENDIAN).int
                val size = ByteBuffer.wrap(raw, off + 120, 8).order(ByteOrder.LITTLE_ENDIAN).long
                entries.add(Entry(name, type, start, size))
            }
            off += 128
        }
    }
    private fun loadMiniStreams() {
        val root = entries.firstOrNull { it.type == 5 } ?: return
        rootMiniStream = readBig(root.start, root.size)
        val firstMiniFat = u32(60).toInt()
        val count = u32(64).toInt()
        if (count <= 0 || firstMiniFat == end || firstMiniFat == free) return
        val raw = readBig(firstMiniFat, count.toLong() * sectorSize)
        val bb = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN)
        miniFat = IntArray(raw.size / 4) { bb.int }
    }
    private fun readMini(start: Int, size: Long): ByteArray {
        if (size <= 0 || miniFat.isEmpty()) return ByteArray(0)
        val out = java.io.ByteArrayOutputStream()
        for (id in chain(start, miniFat)) {
            val off = id.toLong() * miniSectorSize
            if (off >= rootMiniStream.size) break
            val endOff = minOf(rootMiniStream.size.toLong(), off + miniSectorSize).toInt()
            out.write(rootMiniStream, off.toInt(), endOff - off.toInt())
            if (out.size().toLong() >= size) break
        }
        return out.toByteArray().copyOf(minOf(size, out.size().toLong()).toInt())
    }
    fun streams(): Map<String, ByteArray> {
        val result = LinkedHashMap<String, ByteArray>()
        entries.filter { it.type == 2 }.forEach { e ->
            result[e.name] = if (e.size < miniCutoff) readMini(e.start, e.size) else readBig(e.start, e.size)
        }
        return result
    }
}

object GxwProjectParser {
    fun parse(bytes: ByteArray): GxwProject {
        val outer = CompoundDocument(bytes).streams()
        val listXml = outer["projectdatalist.xml"] ?: error("GXW project index is missing")
        val projectXml = outer["projectlist.xml"]
        val nestedBytes = outer["_hdb"] ?: error("GXW project database (_hdb) is missing")
        val inner = CompoundDocument(nestedBytes).streams()
        val name = projectXml?.let { findXmlText(it, "szName") } ?: "GXW Project"
        val cpu = inner.values.asSequence().mapNotNull { findCpuToken(it) }.firstOrNull() ?: "CPU not identified"
        val files = parseFileIndex(listXml, inner)
        val programs = files.filter { it.name.endsWith(".Program.pou", true) }
        return GxwProject(name, cpu, files, programs, nestedBytes.size)
    }

    private fun parseFileIndex(xml: ByteArray, streams: Map<String, ByteArray>): List<GxwProjectFile> {
        // Use Android's native pull parser. DocumentBuilderFactory feature URIs differ
        // across Android XML implementations and can throw SAXNotRecognizedException.
        // Disable document declarations so external entities/DOCTYPE are not processed.
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL, false)
        parser.setInput(ByteArrayInputStream(xml), "UTF-8")

        val result = ArrayList<GxwProjectFile>()
        var inProjectData = false
        var id: Int? = null
        var name: String? = null
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> when (parser.name) {
                    "D_Projectdata" -> {
                        inProjectData = true
                        id = null
                        name = null
                    }
                    "iID" -> if (inProjectData) {
                        id = parser.nextText().trim().toIntOrNull()
                    }
                    "szName" -> if (inProjectData) {
                        name = parser.nextText().trim()
                    }
                }
                XmlPullParser.END_TAG -> if (parser.name == "D_Projectdata" && inProjectData) {
                    val itemId = id
                    val itemName = name
                    if (itemId != null && !itemName.isNullOrBlank()) {
                        val data = streams[itemId.toString()]
                        result.add(GxwProjectFile(
                            itemId, itemName, data?.size ?: 0,
                            itemName.substringAfterLast('.', ""), data ?: ByteArray(0)
                        ))
                    }
                    inProjectData = false
                }
            }
            event = parser.next()
        }
        return result
    }
    private fun findXmlText(bytes: ByteArray, tag: String): String? {
        val text = bytes.toString(Charsets.UTF_8)
        return Regex("<$tag>(.*?)</$tag>", RegexOption.DOT_MATCHES_ALL).find(text)?.groupValues?.get(1)
    }
    private fun findCpuToken(bytes: ByteArray): String? {
        val ascii = bytes.toString(Charsets.ISO_8859_1)
        Regex("Q[A-Z0-9]{3,}CPU").find(ascii)?.value?.let { return it }
        val wide = bytes.toString(Charsets.UTF_16LE)
        return Regex("Q[A-Z0-9]{3,}CPU").find(wide)?.value
    }
}
