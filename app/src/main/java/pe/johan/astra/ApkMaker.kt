package pe.johan.astra

import com.android.apksig.ApkSigner
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.cert.X509Certificate
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** Turns the template APK into the APK of one site. Plain JVM code, so CI can check its output. */
object ApkMaker {
    fun packageFor(url: String) = "pe.johan.astra.site.a" +
        MessageDigest.getInstance("SHA-256").digest(url.toByteArray()).take(8).joinToString("") { "%02x".format(it) }

    fun build(template: InputStream, out: File, url: String, label: String, icon: ByteArray) {
        val values = mapOf(
            "pe.johan.astra.site.template" to packageFor(url),
            "ASTRA_APP_LABEL" to label,
            "ASTRA_APP_URL" to url,
        )
        val written = Counter(out.outputStream())
        ZipOutputStream(written).use { zip ->
            ZipInputStream(template).use { input ->
                generateSequence { input.nextEntry }.forEach { entry ->
                    if (entry.isDirectory || entry.name.startsWith("META-INF/")) return@forEach
                    var data = input.readBytes()
                    if (entry.name == "AndroidManifest.xml") data = replaceStrings(data, values)
                    if (entry.name.endsWith(".png")) data = icon // the template holds a single image
                    write(zip, written, entry.name, data, stored = entry.name == "resources.arsc" || entry.name.endsWith(".png"))
                }
            }
        }
    }

    // Android refuses an APK whose resources.arsc is compressed or not aligned to 4 bytes.
    private fun write(zip: ZipOutputStream, position: Counter, name: String, data: ByteArray, stored: Boolean) {
        val entry = ZipEntry(name)
        entry.time = 1_600_000_000_000L
        if (stored) {
            entry.method = ZipEntry.STORED
            entry.size = data.size.toLong()
            entry.compressedSize = data.size.toLong()
            entry.crc = CRC32().apply { update(data) }.value
            zip.flush()
            val dataStart = position.count + 30 + name.toByteArray().size
            // Alignment extra field: id, length, alignment, then padding.
            val padding = ((4 - (dataStart + 6) % 4) % 4).toInt()
            entry.extra = ByteBuffer.allocate(6 + padding).order(ByteOrder.LITTLE_ENDIAN)
                .putShort(0xd935.toShort()).putShort((2 + padding).toShort()).putShort(4).array()
        }
        zip.putNextEntry(entry)
        zip.write(data)
        zip.closeEntry()
    }

    private class Counter(private val out: OutputStream) : OutputStream() {
        var count = 0L
        override fun write(b: Int) { out.write(b); count++ }
        override fun write(b: ByteArray, off: Int, len: Int) { out.write(b, off, len); count += len }
        override fun flush() = out.flush()
        override fun close() = out.close()
    }

    /** Rewrites the string pool of a compiled Android XML file, swapping whole strings. */
    fun replaceStrings(xml: ByteArray, values: Map<String, String>): ByteArray {
        val b = ByteBuffer.wrap(xml).order(ByteOrder.LITTLE_ENDIAN)
        val pool = 8
        require(b.getShort(0).toInt() == 3 && b.getShort(pool).toInt() == 1) { "No es un XML compilado" }
        val poolSize = b.getInt(pool + 4)
        val count = b.getInt(pool + 8)
        require(b.getInt(pool + 12) == 0) { "Estilos no soportados" }
        val utf8 = b.getInt(pool + 16) and 0x100 != 0
        val data = pool + b.getInt(pool + 20)

        fun read(index: Int): String {
            var at = data + b.getInt(pool + 28 + index * 4)
            if (utf8) {
                fun length(): Int {
                    var n = xml[at++].toInt() and 0xff
                    if (n and 0x80 != 0) n = (n and 0x7f shl 8) or (xml[at++].toInt() and 0xff)
                    return n
                }
                length()
                val bytes = length()
                return String(xml, at, bytes, Charsets.UTF_8)
            }
            var n = b.getShort(at).toInt() and 0xffff
            at += 2
            if (n and 0x8000 != 0) { n = (n and 0x7fff shl 16) or (b.getShort(at).toInt() and 0xffff); at += 2 }
            return String(xml, at, n * 2, Charsets.UTF_16LE)
        }

        val old = List(count) { read(it) }
        require(old.containsAll(values.keys)) { "Plantilla inesperada" }
        val strings = ByteArrayOutputStream()
        val offsets = ByteBuffer.allocate(count * 4).order(ByteOrder.LITTLE_ENDIAN)
        old.forEach {
            val s = values[it] ?: it
            require(s.length < 0x8000)
            offsets.putInt(strings.size())
            strings.write(byteArrayOf(s.length.toByte(), (s.length shr 8).toByte()))
            strings.write(s.toByteArray(Charsets.UTF_16LE))
            strings.write(byteArrayOf(0, 0))
        }
        while (strings.size() % 4 != 0) strings.write(0)

        val newPoolSize = 28 + count * 4 + strings.size()
        val rest = xml.size - pool - poolSize
        val out = ByteBuffer.allocate(pool + newPoolSize + rest).order(ByteOrder.LITTLE_ENDIAN)
        out.putShort(3).putShort(8).putInt(pool + newPoolSize + rest)
        out.putShort(1).putShort(28).putInt(newPoolSize).putInt(count).putInt(0).putInt(0) // UTF-16, unsorted
        out.putInt(28 + count * 4).putInt(0)
        out.put(offsets.array()).put(strings.toByteArray()).put(xml, pool + poolSize, rest)
        return out.array()
    }

    fun sign(unsigned: File, signed: File, key: PrivateKey, certificate: X509Certificate) {
        val signer = ApkSigner.SignerConfig.Builder("astra", key, listOf(certificate)).build()
        ApkSigner.Builder(listOf(signer))
            .setInputApk(unsigned)
            .setOutputApk(signed)
            .setMinSdkVersion(29)
            .setV1SigningEnabled(false)
            .setV2SigningEnabled(true)
            .build()
            .sign()
    }
}
