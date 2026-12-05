package com.josiskino.fieldops.data.local

import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal class EvidenceFiles(private val directory: File) {
    suspend fun store(bytes: ByteArray, extension: String): String = withContext(Dispatchers.IO) {
        require(bytes.isNotEmpty() && bytes.size <= MAX_BYTES)
        if (!directory.isDirectory) directory.mkdirs()
        check(directory.isDirectory)
        val name = "${UUID.randomUUID()}.$extension"
        val staged = File.createTempFile("evidence-", ".tmp", directory)
        try {
            staged.outputStream().use { output ->
                output.write(bytes)
                output.fd.sync()
            }
            check(staged.renameTo(directory.resolve(name)))
            name
        } finally {
            staged.delete()
        }
    }

    suspend fun read(name: String): ByteArray? = withContext(Dispatchers.IO) {
        require(isEvidenceId(name))
        directory.resolve(name).takeIf { it.isFile }?.readBytes()
    }

    suspend fun delete(name: String) = withContext(Dispatchers.IO) {
        require(isEvidenceId(name))
        directory.resolve(name).delete()
    }

    /** Deletes files older than [cutoffMillis] that are not in [referenced], including stale staging files. */
    suspend fun deleteUnreferenced(referenced: Set<String>, cutoffMillis: Long): Int = withContext(Dispatchers.IO) {
        directory.listFiles().orEmpty().count { file ->
            file.isFile && file.name !in referenced && file.lastModified() < cutoffMillis && file.delete()
        }
    }

    suspend fun deleteQuietly(name: String) {
        if (isEvidenceId(name)) delete(name)
    }

    private companion object {
        const val MAX_BYTES = 8 * 1024 * 1024
        fun isEvidenceId(name: String) = name.matches(Regex("[a-f0-9-]{36}\\.(jpg|png)"))
    }
}
