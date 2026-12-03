package dev.versatia.npcs.skin

import dev.versatia.util.config.ConfigurationValueException
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import org.bukkit.configuration.file.YamlConfiguration

/** skins.yml read into skins by path: groups to any depth, every mistake named with its place. */
class SkinNodesTest {
    private fun read(yaml: String) = SkinNodes.read(YamlConfiguration().apply { loadFromString(yaml) })

    private fun failure(yaml: String) = assertFailsWith<ConfigurationValueException> { read(yaml) }.message.orEmpty()

    @Test
    fun `skins are read under their paths`() = assertEquals(
        mapOf("village/smith" to SkinTexture("dmFsdWU=", "c2ln"), "village/guards/captain" to SkinTexture("YQ==", "Yg==")),
        read("village:\n  smith: {value: dmFsdWU=, signature: c2ln}\n  guards:\n    captain: {value: YQ==, signature: Yg==}\n"),
    )

    @Test
    fun `the shipped file has no skin`() =
        assertEquals(emptyMap(), SkinNodes.read(YamlConfiguration.loadConfiguration(requireNotNull(javaClass.getResourceAsStream("/resources/skins.yml")).reader())))

    @Test
    fun `a skin without a signature fails naming its place`() = assertContains(failure("village:\n  smith: {value: dmFsdWU=}\n"), "village.smith.signature")

    @Test
    fun `a value that is no Base64 fails naming its place`() = assertContains(failure("village:\n  smith: {value: '%%', signature: c2ln}\n"), "village.smith.value")

    @Test
    fun `a name with upper-case letters fails naming it`() = assertContains(failure("Village:\n  smith: {value: dmFsdWU=, signature: c2ln}\n"), "Village")

    @Test
    fun `a plain value fails naming its place`() = assertContains(failure("village:\n  smith: yes\n"), "village.smith")
}
