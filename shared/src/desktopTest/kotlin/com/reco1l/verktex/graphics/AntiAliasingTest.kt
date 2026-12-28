package com.reco1l.verktex.graphics

import com.reco1l.verktex.VerktexOptions
import com.reco1l.verktex.settings.Settings
import com.reco1l.verktex.settings.VerktexSettings
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test

class AntiAliasingTest {

    @After
    fun tearDown() {
        Settings.remove(VerktexSettings.AntiAliasing)
    }

    @Test
    fun itIsOffByDefault() {
        assertEquals(AntiAliasing.Off, AntiAliasing.choose(VerktexOptions()))
    }

    @Test
    fun theSettingIsFollowedUnlessTheOptionsForceAMode() {
        Settings[VerktexSettings.AntiAliasing] = "MSAA4x"
        assertEquals(AntiAliasing.MSAA4x, AntiAliasing.choose(VerktexOptions()))
        assertEquals(AntiAliasing.Off, AntiAliasing.choose(VerktexOptions(antiAliasing = AntiAliasing.Off)))
    }

    @Test
    fun anUnknownNameIsOff() {
        assertEquals(AntiAliasing.Off, AntiAliasing.fromName("MSAA3x"))
    }
}
