package dev.neomeet.app

import dev.neomeet.core.io.EntryFile
import dev.neomeet.core.io.EntryFiles
import java.nio.charset.StandardCharsets
import java.nio.file.Path
import java.util.zip.ZipInputStream
import kotlin.io.path.inputStream
import kotlin.io.path.name
import kotlin.io.path.readBytes

/** Reads an entry file from disk: `.hy3`, `.cl2`/`.sd3`, or a `.zip` from Team Manager holding one of them. */
object EntryFileLoader {
    val extensions = listOf("hy3", "cl2", "sd3", "zip")

    fun load(path: Path): EntryFile = EntryFiles.read(text(path))

    /** The file's text. Hy-Tek and SDIF files are plain 8-bit text (Windows Latin-1). */
    fun text(path: Path): String {
        if (!path.name.endsWith(".zip", ignoreCase = true)) return String(path.readBytes(), StandardCharsets.ISO_8859_1)
        val found = mutableMapOf<String, ByteArray>()
        ZipInputStream(path.inputStream()).use { zip ->
            generateSequence { zip.nextEntry }.filter { !it.isDirectory }.forEach { entry ->
                val ext = entry.name.substringAfterLast('.', "").lowercase()
                if (ext in listOf("hy3", "cl2", "sd3") && ext !in found) found[ext] = zip.readBytes()
            }
        }
        val bytes = found["hy3"] ?: found["cl2"] ?: found["sd3"]
            ?: throw IllegalArgumentException("${path.name} doesn't contain a .hy3 or .cl2 entry file")
        return String(bytes, StandardCharsets.ISO_8859_1)
    }
}
