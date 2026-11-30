package com.notesis

import org.junit.Assert.assertEquals
import org.junit.Test

class AppExperienceTest {
    @Test
    fun `defaults to easy mode unless build code is active and expert is chosen`() {
        assertEquals(ExperienceMode.EASY, effectiveExperienceMode(buildCodeActive = false, wantsExpert = false))
        assertEquals(ExperienceMode.EASY, effectiveExperienceMode(buildCodeActive = false, wantsExpert = true))
        assertEquals(ExperienceMode.EASY, effectiveExperienceMode(buildCodeActive = true, wantsExpert = false))
        assertEquals(ExperienceMode.EXPERT, effectiveExperienceMode(buildCodeActive = true, wantsExpert = true))
    }
}
