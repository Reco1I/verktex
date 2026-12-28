package com.reco1l.verktex.vulkan

import com.reco1l.verktex.Platform
import com.reco1l.verktex.graphics.GPUBackend
import com.reco1l.verktex.settings.Settings
import com.reco1l.verktex.settings.VerktexSettings
import java.nio.file.Files
import okio.Path
import okio.Path.Companion.toOkioPath
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class VulkanStartupTest {

    private lateinit var directory: Path

    private var attempts = 0

    @Before
    fun setUp() {
        directory = Files.createTempDirectory("settings").toOkioPath()
        Settings.directory = directory
        Settings.reset()
        Settings.isReadOnly = false
        Settings[VerktexSettings.GPUBackend] = GPUBackend.Vulkan.name
    }

    @After
    fun tearDown() {
        Settings.reset()
        Settings.directory = null
        Platform.fileSystem.deleteRecursively(directory)
    }

    private fun startFailing() = startVulkanRenderer(createContext = {
        attempts++
        assertTrue("The guard is set while Vulkan starts", Settings[VerktexSettings.VulkanStarting])
        throw IllegalStateException("No Vulkan here")
    })


    @Test
    fun `after a crash the backend goes back to the default and picking Vulkan retries it`() {
        // What a process that died while starting Vulkan leaves.
        Settings[VerktexSettings.VulkanStarting] = true

        assertNull(startFailing())
        assertEquals(0, attempts)
        assertEquals(GPUBackend.Auto.name, Settings[VerktexSettings.GPUBackend])
        assertFalse(Settings[VerktexSettings.VulkanStarting])

        Settings[VerktexSettings.GPUBackend] = GPUBackend.Vulkan.name
        assertNull(startFailing())
        assertEquals(1, attempts)
    }

    @Test
    fun `a failure that isn't a crash keeps Vulkan picked and is tried again`() {
        assertNull(startFailing())
        assertNull(startFailing())

        assertEquals(2, attempts)
        assertEquals(GPUBackend.Vulkan.name, Settings[VerktexSettings.GPUBackend])
        assertFalse(Settings[VerktexSettings.VulkanStarting])
    }
}
