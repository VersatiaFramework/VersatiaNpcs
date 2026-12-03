package dev.versatia.npcs

import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue
import org.bukkit.configuration.file.YamlConfiguration

/** A key the code reads missing from the shipped messages fails that message on the server, so it fails the build. */
class ShippedFilesTest {
    @Test
    fun `the messages hold every key the code names`() {
        val messages = YamlConfiguration.loadConfiguration(requireNotNull(javaClass.getResourceAsStream("/resources/messages/npcs.yml")).reader())
        val key = Regex("""(?<!Value\()"((?:command|editor|menu|route|skin|hologram|dialogue)(?:\.[a-z-]+)+)"""")
        val named = File("src/main/kotlin").walk().filter { it.extension == "kt" }.flatMap { file -> key.findAll(file.readText()).map { it.groupValues[1] } }.toSet()
        assertTrue(named.size >= 40, "found only $named in the sources")
        for (name in named) assertTrue(messages.isString(name), "messages/npcs.yml lacks $name")
    }
}
