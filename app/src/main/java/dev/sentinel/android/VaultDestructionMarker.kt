package dev.sentinel.android

import android.content.Context
import android.util.AtomicFile
import java.io.File
import java.io.FileOutputStream

private fun File.hasAtomicSidecar(): Boolean =
    File(path + ".bak").exists() || File(path + ".new").exists()

internal fun File.hasAtomicFiles(): Boolean = exists() || hasAtomicSidecar()

/** Any trace blocks access. Only unambiguous, committed bytes authorize cleanup. */
internal class VaultDestructionMarker(context: Context) {
    private val file = File(context.noBackupFilesDir, "sentinel-vault-destroyed")

    val present: Boolean get() = file.hasAtomicFiles()

    // AtomicFile.openRead can restore a backup or discard an unfinished write.
    // Inspect the original files without changing the evidence on disk.
    fun isCommitted(): Boolean = file.isFile && !file.hasAtomicSidecar() &&
        file.inputStream().buffered().use { input ->
            CONTENT.all { input.read() == it.toInt() } && input.read() == -1
        }

    fun writeIfAbsent() {
        if (present) return
        val marker = AtomicFile(file)
        var stream: FileOutputStream? = null
        try {
            stream = marker.startWrite()
            stream.write(CONTENT)
            marker.finishWrite(stream)
            stream = null
        } catch (error: Throwable) {
            stream?.let(marker::failWrite)
            throw error
        }
    }

    /** Only for explicit user-confirmed reset after key revocation and cleanup verification. */
    fun clearAfterVerifiedCleanup(): Boolean {
        if (!isCommitted()) return false
        AtomicFile(file).delete()
        return !present
    }

    private companion object {
        val CONTENT = "SENTINEL_DESTROYED_V1".toByteArray(Charsets.US_ASCII)
    }
}
