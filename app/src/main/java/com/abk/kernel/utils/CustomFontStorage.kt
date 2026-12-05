package com.abk.kernel.utils

import android.content.Context
import android.net.Uri
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile

/**
 * Stores a user-picked UI typeface as a plain file in app-private storage.
 *
 * The picker hands back a `content://` URI whose provider may be cold at the next launch;
 * reading it then can fail and leave the whole UI on a fallback face. Copying once into
 * app-private storage makes every later launch read a local file, the same reasoning as
 * [BackgroundImageStorage].
 */
object CustomFontStorage {

    private const val FONT_FILE_PREFIX = "abk_custom_font_"
    /** Upper bound on a picked font; CJK faces with a few weights sit well under this. */
    private const val MAX_FONT_BYTES = 32L * 1024 * 1024

    private val FONT_EXTENSIONS = setOf("ttf", "otf", "ttc", "otc")

    /**
     * What the `OpenDocument` picker offers. Fonts arrive as `font/*` on newer providers,
     * as a generic binary elsewhere, and some file managers only recognise the extension —
     * so both are listed. A wrong pick still fails the signature check below.
     */
    val pickerMimeTypes: Array<String> = arrayOf("font/*", "application/octet-stream", "application/x-font-ttf")

    /** File name shown to the user, e.g. "LXGWWenKaiLite-Regular.ttf". */
    fun displayName(uri: Uri): String =
        uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() } ?: "font"

    /**
     * Copies [uri] into app-private storage and returns the `file://` URI on success.
     * Null when the source cannot be read, does not start with an SFNT font signature
     * (so an image renamed to `.ttf` cannot reach the text stack), or exceeds
     * [MAX_FONT_BYTES].
     */
    fun copyToInternalStorage(context: Context, uri: Uri): Uri? {
        val extension = displayName(uri).substringAfterLast('.', "").lowercase()
        // The signature check below is the real gate; the picker's MIME type is often
        // generic ("application/octet-stream"), so it only refines the file name.
        val target = File(
            context.filesDir,
            "$FONT_FILE_PREFIX${System.currentTimeMillis()}." +
                (extension.takeIf { it in FONT_EXTENSIONS } ?: "ttf"),
        )
        val temp = File.createTempFile("abk_font", ".tmp", context.filesDir)
        try {
            val input = context.contentResolver.openInputStream(uri) ?: return null
            try {
                FileOutputStream(temp).use { output ->
                    val buffer = ByteArray(8 * 1024)
                    var total = 0L
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        total += read
                        if (total > MAX_FONT_BYTES) return null
                        output.write(buffer, 0, read)
                    }
                    output.flush()
                }
            } finally {
                input.close()
            }
            if (!hasFontSignature(temp)) return null
            if (!temp.renameTo(target)) {
                temp.copyTo(target, overwrite = true)
            }
            deleteStale(context, keep = target)
            return Uri.fromFile(target)
        } catch (e: Exception) {
            return null
        } finally {
            runCatching { temp.delete() }
        }
    }

    /**
     * The path to hand to Compose for [storedPath], or null when the file has gone missing
     * (cleared storage, an update that dropped it) so the host can fall back to a built-in
     * face instead of drawing nothing.
     */
    fun resolveFontPath(storedPath: String?): String? {
        if (storedPath.isNullOrBlank()) return null
        val file = File(storedPath)
        return if (file.isFile && file.length() in 1..MAX_FONT_BYTES) file.absolutePath else null
    }

    /** SFNT magic ("true", "OTTO", "ttcf", "typ1") at offset 0. */
    private fun hasFontSignature(file: File): Boolean = runCatching {
        RandomAccessFile(file, "r").use { raf ->
            val tag = ByteArray(4)
            if (raf.read(tag) != 4) return@use false
            val magic = String(tag, Charsets.ISO_8859_1)
            magic == "true" || magic == "OTTO" || magic == "ttcf" || magic == "typ1"
        }
    }.getOrDefault(false)

    private fun deleteStale(context: Context, keep: File) {
        context.filesDir.listFiles { file -> file.name.startsWith(FONT_FILE_PREFIX) }
            ?.filter { it != keep }
            ?.forEach { stale -> runCatching { stale.delete() } }
    }
}
