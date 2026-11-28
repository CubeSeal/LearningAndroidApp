package com.example.learning

import com.example.learning.repos.FakeFileRepository
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

// The fake models a directory, so it has to behave like one where callers rely on it.
class FakeFileRepositoryTest {
    @Test
    fun `a deleted file can't be read back`() = runTest {
        val files = FakeFileRepository(mapOf("timestamp" to "2026-03-10T00:00:00Z"), "dir")

        files.deleteFile("timestamp")

        assertNull(files.readFile("timestamp"))
    }

    @Test
    fun `a file written after being deleted can be read again`() = runTest {
        val files = FakeFileRepository(emptyMap(), "dir")
        files.writeFile("timestamp", "old")
        files.deleteFile("timestamp")

        files.writeFile("timestamp", "new")

        assertEquals("new", files.readFile("timestamp"))
    }
}
