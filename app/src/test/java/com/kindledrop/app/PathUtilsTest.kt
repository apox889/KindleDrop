package com.kindledrop.app

import com.kindledrop.app.network.PathUtils
import com.kindledrop.app.ui.formatBytes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PathUtilsTest {

    @Test
    fun sanitizeFileName_stripsPathsAndBadChars() {
        assertEquals("Dune_ Frank Herbert.epub", PathUtils.sanitizeFileName("/storage/emulated/0/Download/Dune: Frank Herbert.epub"))
        assertEquals("book_name_.pdf", PathUtils.sanitizeFileName("..\\folder\\book*name?.pdf"))
        assertEquals("日本語の本.epub", PathUtils.sanitizeFileName("日本語の本.epub"))
    }

    @Test
    fun sanitizeFileName_emptyFallsBack() {
        assertTrue(PathUtils.sanitizeFileName("   ").startsWith("book_"))
    }

    @Test
    fun normalizeRemoteDir_handlesSlashesAndDefaults() {
        assertEquals("/mnt/us/books", PathUtils.normalizeRemoteDir(""))
        assertEquals("/mnt/us/books", PathUtils.normalizeRemoteDir("mnt/us/books/"))
        assertEquals("/mnt/us/books", PathUtils.normalizeRemoteDir("/mnt/us/books///"))
        assertEquals("/", PathUtils.normalizeRemoteDir("/"))
    }

    @Test
    fun shellQuote_escapesSingleQuotesSafely() {
        assertEquals("'simple.epub'", PathUtils.shellQuote("simple.epub"))
        assertEquals("'Reader'\\''s Digest.pdf'", PathUtils.shellQuote("Reader's Digest.pdf"))
        assertEquals("'/mnt/us/books/a; rm -rf /'", PathUtils.shellQuote("/mnt/us/books/a; rm -rf /"))
    }

    @Test
    fun formatBytes_formatsUnits() {
        assertEquals("Unknown size", formatBytes(0L))
        assertEquals("512 B", formatBytes(512L))
        assertEquals("42 KB", formatBytes(42 * 1024L))
        assertEquals("2.5 MB", formatBytes((2.5 * 1024 * 1024).toLong()))
    }
}
