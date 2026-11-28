package com.example.learning.platform
import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

interface FileSource {
    val directory: File
    suspend fun writeFile(filename: String, content: String): Unit
    suspend fun readFile(filename: String): String?
    suspend fun deleteFile(filename: String): Boolean
}

class FileRepository(val context: Context, private val directoryStr: String): FileSource {
    override val directory = File(context.filesDir, directoryStr)

    init {
        if (!directory.exists()) {
            directory.mkdirs()
        }
    }

    override suspend fun writeFile(filename: String, content: String) = withContext(Dispatchers.IO) {
        File(directory, filename).writeText(content)
    }

    override suspend fun readFile(filename: String): String? = withContext(Dispatchers.IO) {
        try {
            File(directory, filename).readText()
        } catch (e: Exception) {
            null
        }
    }

    override suspend fun deleteFile(filename: String): Boolean = withContext(Dispatchers.IO) {
        File(directory, filename).delete()
    }
}

class FakeFileRepository(files: Map<String, String>, directoryString: String): FileSource {
    // Separate records of what already existed, what was written and what was deleted, so a test can see
    // what happened.
    var existedFiles = files.toMutableMap()
    var createdFiles = mutableMapOf<String, String>()
    var deletedFiles = mutableSetOf<String>()

    override val directory: File = File(directoryString)

    override suspend fun writeFile(filename: String, content: String): Unit {
        createdFiles[filename] = content
        existedFiles.remove(filename)
        deletedFiles.remove(filename)
    }

    override suspend fun readFile(filename: String): String? {
        if (filename in deletedFiles) return null
        return createdFiles[filename] ?: existedFiles[filename]
    }

    override suspend fun deleteFile(filename: String): Boolean {
        deletedFiles.add(filename)

        return true
    }
}
