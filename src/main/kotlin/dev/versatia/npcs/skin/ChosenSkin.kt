package dev.versatia.npcs.skin

import org.bukkit.configuration.ConfigurationSection

/** The skin a builder chose for an NPC: the [path] of a skin of the [source] registered under that name. */
internal data class ChosenSkin(val source: String, val path: String) {
    /** The skin as `/npcs skin set` takes it. */
    override fun toString() = "$source ${path.replace('/', ' ')}"

    fun toMap() = mapOf(SOURCE to source, PATH to path)

    companion object {
        private const val SOURCE = "source"
        private const val PATH = "path"

        fun read(section: ConfigurationSection): ChosenSkin? {
            val source = section.getString(SOURCE)?.takeIf(String::isNotBlank) ?: return null
            val path = section.getString(PATH)?.takeIf(String::isNotBlank) ?: return null
            return ChosenSkin(source, path)
        }
    }
}
