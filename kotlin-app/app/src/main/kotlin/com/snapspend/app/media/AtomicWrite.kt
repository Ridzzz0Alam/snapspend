package com.snapspend.app.media

import java.io.File
import java.io.IOException
import java.io.OutputStream

/**
 * Writes the file beside its place and then moves it there, so a crash or a full phone never leaves
 * half a file: either the old one stays or the new one is complete.
 */
fun File.writeAtomically(write: (OutputStream) -> Unit) {
    parentFile?.mkdirs()
    val temp = File(parentFile, "$name.tmp")
    try {
        temp.outputStream().use { out ->
            write(out)
            out.fd.sync()
        }
        if (!temp.renameTo(this)) throw IOException("Could not save $name")
    } catch (e: Exception) {
        temp.delete()
        throw e
    }
}
