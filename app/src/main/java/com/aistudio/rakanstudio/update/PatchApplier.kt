package com.aistudio.rakanstudio.update

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.io.BufferedOutputStream
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.security.MessageDigest

/**
 * Rebuilds the *exact* new APK on the device from the installed APK plus the
 * small delta patch published with the release (format documented in
 * `scripts/ci/make_patch.py`).
 *
 * Android cannot install a partial update, so this is how "download only the
 * difference" is possible: unchanged ZIP entries are copied from the APK that is
 * already on the phone, and only the changed bytes travel over the network. The
 * reconstructed file is verified against the release SHA-256 before it is handed
 * to the system installer.
 */
object PatchApplier {

    private val MAGIC = byteArrayOf('R'.code.toByte(), 'K'.code.toByte(), 'D'.code.toByte(), 'P'.code.toByte())
    private const val SUPPORTED_VERSION = 1
    private const val BUFFER = 64 * 1024

    @Serializable
    private data class PatchHeader(
        val format: Int = 1,
        @SerialName("oldSha256") val oldSha256: String = "",
        @SerialName("newSha256") val newSha256: String = "",
        val newSize: Long = 0L,
        val ops: List<List<Long>> = emptyList(),
    )

    /**
     * @param oldApk the currently installed APK
     * @param patchFile the downloaded patch
     * @param target where to write the rebuilt APK
     * @param expectedSha256 SHA-256 advertised by the release manifest (optional)
     * @return the rebuilt file
     * @throws IOException when the patch cannot be applied or verification fails
     */
    fun apply(oldApk: File, patchFile: File, target: File, expectedSha256: String = ""): File {
        if (!oldApk.exists() || oldApk.length() == 0L) throw IOException("ملف التطبيق المثبّت غير مقروء")
        if (!patchFile.exists()) throw IOException("ملف الفرق غير موجود")
        if (target.exists()) target.delete()

        RandomAccessFile(patchFile, "r").use { patch ->
            val magic = ByteArray(4).also { patch.readFully(it) }
            if (!magic.contentEquals(MAGIC)) throw IOException("ملف فرق غير صالح")
            val version = patch.readUnsignedByte()
            if (version != SUPPORTED_VERSION) throw IOException("إصدار فرق غير مدعوم: $version")

            val headerLength = readIntLe(patch)
            if (headerLength <= 0 || headerLength > 8 * 1024 * 1024) throw IOException("ترويسة فرق تالفة")
            val headerBytes = ByteArray(headerLength).also { patch.readFully(it) }
            val header = UpdateJson.decodeFromString<PatchHeader>(headerBytes.toString(Charsets.UTF_8))
            val payloadStart = patch.filePointer

            RandomAccessFile(oldApk, "r").use { old ->
                if (header.oldSha256.isNotBlank()) {
                    val installedHash = sha256(oldApk)
                    if (!installedHash.equals(header.oldSha256, ignoreCase = true)) {
                        throw IOException("النسخة المثبّتة لا تطابق أساس الفرق")
                    }
                }

                val digest = MessageDigest.getInstance("SHA-256")
                var payloadCursor = payloadStart
                var written = 0L
                val buffer = ByteArray(BUFFER)

                BufferedOutputStream(target.outputStream(), BUFFER).use { out ->
                    header.ops.forEachIndexed { index, op ->
                        val type = op.getOrNull(0)?.toInt() ?: throw IOException("عملية فرق تالفة #$index")
                        if (type == 0) {
                            val offset = op.getOrNull(1) ?: throw IOException("عملية نسخ تالفة #$index")
                            val length = op.getOrNull(2) ?: throw IOException("عملية نسخ تالفة #$index")
                            if (offset < 0 || length < 0 || offset + length > old.length()) {
                                throw IOException("مدى نسخ خارج حدود الحزمة #$index")
                            }
                            old.seek(offset)
                            var remaining = length
                            while (remaining > 0) {
                                val read = old.read(buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
                                if (read <= 0) throw IOException("قراءة غير مكتملة من الحزمة المثبّتة")
                                out.write(buffer, 0, read)
                                digest.update(buffer, 0, read)
                                remaining -= read
                                written += read
                            }
                        } else {
                            val length = op.getOrNull(1) ?: throw IOException("عملية حرفية تالفة #$index")
                            if (length < 0 || payloadCursor + length > patch.length()) {
                                throw IOException("حمولة فرق خارج الحدود #$index")
                            }
                            patch.seek(payloadCursor)
                            var remaining = length
                            while (remaining > 0) {
                                val read = patch.read(buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
                                if (read <= 0) throw IOException("حمولة فرق غير مكتملة")
                                out.write(buffer, 0, read)
                                digest.update(buffer, 0, read)
                                remaining -= read
                                written += read
                            }
                            payloadCursor += length
                        }
                    }
                }

                if (header.newSize > 0 && written != header.newSize) {
                    target.delete()
                    throw IOException("حجم الناتج غير مطابق ($written ≠ ${header.newSize})")
                }
                val actual = digest.digest().joinToString("") { "%02x".format(it) }
                val expected = expectedSha256.ifBlank { header.newSha256 }
                if (expected.isNotBlank() && !actual.equals(expected, ignoreCase = true)) {
                    target.delete()
                    throw IOException("بصمة الحزمة المُعاد بناؤها غير مطابقة")
                }
            }
        }
        return target
    }

    suspend fun applyAsync(
        oldApk: File,
        patchFile: File,
        target: File,
        expectedSha256: String = "",
    ): File = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        apply(oldApk, patchFile, target, expectedSha256)
    }

    fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered(BUFFER).use { input ->
            val buffer = ByteArray(BUFFER)
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun readIntLe(file: RandomAccessFile): Int {
        val b0 = file.readUnsignedByte()
        val b1 = file.readUnsignedByte()
        val b2 = file.readUnsignedByte()
        val b3 = file.readUnsignedByte()
        return b0 or (b1 shl 8) or (b2 shl 16) or (b3 shl 24)
    }
}
