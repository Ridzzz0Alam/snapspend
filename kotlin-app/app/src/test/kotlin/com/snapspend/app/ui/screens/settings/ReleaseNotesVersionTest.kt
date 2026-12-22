package com.snapspend.app.ui.screens.settings

import com.snapspend.app.BuildConfig
import com.snapspend.core.misc.RELEASE_NOTES
import org.junit.Test
import kotlin.test.assertEquals

/** A new version can't ship without its entry in What's new (D148). */
class ReleaseNotesVersionTest {
    @Test
    fun `the newest entry is this version`() = assertEquals(BuildConfig.VERSION_NAME, RELEASE_NOTES.first().version)
}
