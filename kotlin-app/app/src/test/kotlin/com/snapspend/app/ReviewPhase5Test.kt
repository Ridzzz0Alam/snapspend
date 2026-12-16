package com.snapspend.app

import com.snapspend.app.data.db.rewriteImagePaths
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Cases found in the Phase 5 review. The import itself was also checked on the OnePlus with the
 * owner's Nov 28 database upgraded through the old app's migrations 0004-0010 plus 600 bulk
 * expenses (607 receipts, 4805 items, every table): every row matched the source.
 */
class ReviewPhase5Test {
    @Test
    fun photoPathUnderALinkedSpellingOfOurFilesDirIsKept() {
        // expo stored file:///data/user/0/<pkg>/files/...; where /data/user/0 links to /data/data,
        // a canonical-path-only check rewrote every path of the same app.
        val real = Files.createTempDirectory("real").toFile()
        File(real, "files").mkdirs()
        val link = File(real.parentFile, "link-${real.name}")
        Files.createSymbolicLink(link.toPath(), real.toPath())
        try {
            val filesDir = File(link, "files")
            val raw = """["file://${filesDir.absolutePath}/receipts/r1/page-1.jpg"]"""
            assertEquals(raw, rewriteImagePaths(raw, filesDir))
            val canonical = """["file://${filesDir.canonicalPath}/receipts/r1/page-1.jpg"]"""
            assertEquals(canonical, rewriteImagePaths(canonical, filesDir))
            val other = """["file:///data/user/0/com.snapspend.app/files/receipts/r1/page-1.jpg"]"""
            assertEquals(
                """["file://${filesDir.absolutePath}/receipts/r1/page-1.jpg"]""",
                rewriteImagePaths(other, filesDir),
            )
        } finally {
            link.delete()
            real.deleteRecursively()
        }
    }
}
