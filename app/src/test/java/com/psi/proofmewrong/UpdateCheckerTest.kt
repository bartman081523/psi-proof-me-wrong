package com.psi.proofmewrong

import com.psi.proofmewrong.utils.UpdateChecker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateCheckerTest {

    @Test
    fun `parseLatestRelease ignores drafts and prereleases and extracts version`() {
        assertNull(UpdateChecker.parseLatestRelease("""{"tag_name":"v0.2.0","draft":true,"prerelease":false}"""))
        assertNull(UpdateChecker.parseLatestRelease("""{"tag_name":"v0.2.0","draft":false,"prerelease":true}"""))

        val info = UpdateChecker.parseLatestRelease("""{"tag_name":"v0.2.1","draft":false,"prerelease":false}""")
        assertEquals("v0.2.1", info?.tagName)
        assertEquals("0.2.1", info?.versionName)
    }

    @Test
    fun `isNewerVersion compares semantic versions numerically`() {
        assertTrue(UpdateChecker.isNewerVersion("0.1.0", "0.1.1"))
        assertTrue(UpdateChecker.isNewerVersion("0.1.9", "0.1.10"))
        assertFalse(UpdateChecker.isNewerVersion("0.2.0", "0.1.9"))
        assertFalse(UpdateChecker.isNewerVersion("0.1.0", "0.1.0"))
    }
}
