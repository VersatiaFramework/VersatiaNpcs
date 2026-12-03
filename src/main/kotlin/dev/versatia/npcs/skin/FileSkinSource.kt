package dev.versatia.npcs.skin

import dev.versatia.Phase
import dev.versatia.di.LocalBean
import dev.versatia.lifecycle.AutoInvoke
import dev.versatia.npcs.NpcsPlugin
import dev.versatia.util.config.ConfigurationValueException
import dev.versatia.util.config.getStringOrThrow
import dev.versatia.util.config.pathOf
import java.util.Base64
import org.bukkit.configuration.ConfigurationSection
import org.bukkit.configuration.file.YamlConfiguration

/**
 * skins.yml of the data folder as the skin source `npcs`: skins in groups to any depth, each under its path such as
 * `guards/talmeria/captain`. Read at start and at every reload; a mistake fails them, naming its place.
 */
@LocalBean
internal class FileSkinSource(private val plugin: NpcsPlugin, private val registry: SkinRegistry) : NpcSkinSource {
    private var skins = emptyMap<String, SkinTexture>()

    @AutoInvoke(Phase.PLUGIN_RELOAD_OR_START)
    fun load() {
        val file = plugin.dataFolder.resolve(FILE)
        skins = if (file.exists()) SkinNodes.read(YamlConfiguration().apply { loadFromString(file.readText()) }) else emptyMap()
        registry.register(plugin, NAME, this)
    }

    override fun paths() = skins.keys

    override fun texture(path: String) = skins[path]

    private companion object {
        const val FILE = "skins.yml"
        const val NAME = "npcs"
    }
}

/** Skins in groups: an entry with a `value` or a `signature` is a skin, which needs both; any other entry is a group. */
internal object SkinNodes {
    private val ID = Regex("[a-z0-9_-]{1,64}")

    fun read(root: ConfigurationSection): Map<String, SkinTexture> {
        val skins = LinkedHashMap<String, SkinTexture>()

        fun entry(parent: ConfigurationSection, id: String, path: String) {
            val place = parent.pathOf(id)
            if (!ID.matches(id)) {
                throw ConfigurationValueException("Value at \"$place\" is under $id; a group or a skin is 1 to 64 lower-case letters, digits, _ or -")
            }
            val section = parent.getConfigurationSection(id)
                ?: throw ConfigurationValueException("Value at \"$place\" is neither a group of skins nor a skin with a value and a signature")
            val keys = section.getKeys(false)
            if (VALUE !in keys && SIGNATURE !in keys) return keys.forEach { entry(section, it, "$path/$it") }
            if (keys.any(section::isConfigurationSection)) {
                throw ConfigurationValueException("Value at \"$place\" is a skin and holds a group too; a skin holds only its value and signature")
            }
            skins[path] = SkinTexture(base64(section, VALUE), base64(section, SIGNATURE))
        }

        root.getKeys(false).forEach { entry(root, it, it) }
        return skins
    }

    private fun base64(section: ConfigurationSection, key: String): String {
        val text = section.getStringOrThrow(key).trim()
        val bytes = runCatching { Base64.getDecoder().decode(text) }.getOrNull()
        if (bytes == null || bytes.isEmpty()) {
            throw ConfigurationValueException("Value at \"${section.pathOf(key)}\" is not Base64; copy the texture $key of the skin from mineskin.org whole")
        }
        return text
    }

    private const val VALUE = "value"
    private const val SIGNATURE = "signature"
}
