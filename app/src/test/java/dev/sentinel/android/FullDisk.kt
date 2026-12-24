package dev.sentinel.android

import android.system.ErrnoException
import android.system.OsConstants
import android.util.AtomicFile
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.annotation.RealObject
import org.robolectric.shadow.api.Shadow

/** Fail a partial write to one real API 34 AtomicFile. Leave rollback to Android. */
@Implements(AtomicFile::class)
class FullDisk {
    @RealObject private lateinit var file: AtomicFile

    @Implementation
    protected fun startWrite(): FileOutputStream {
        val output = Shadow.directlyOn<FileOutputStream, AtomicFile>(file, AtomicFile::class.java, "startWrite")
        if (file.baseFile != target) return output
        return object : FileOutputStream(output.fd) {
            override fun write(bytes: ByteArray) {
                output.write(bytes, 0, 1)
                throw IOException(ErrnoException("write", OsConstants.ENOSPC))
            }
        }
    }

    companion object {
        private var target: File? = null

        fun expectFailure(destination: File, write: () -> Unit) {
            target = destination
            try {
                val error = assertThrows(IOException::class.java) { write() }
                assertEquals(OsConstants.ENOSPC, (error.cause as ErrnoException).errno)
                assertFalse(File(destination.path + ".new").exists())
            } finally {
                target = null
            }
        }
    }
}
