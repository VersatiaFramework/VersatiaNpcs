package dev.versatia.npcs.skin

import dev.versatia.di.ExposePrototype
import org.bukkit.plugin.Plugin

/** The [NpcSkins] of one consuming [plugin]: the sources it registers are its own, and go when it stops. */
@ExposePrototype
internal class NpcSkinsImpl(private val plugin: Plugin, private val registry: SkinRegistry) : NpcSkins, AutoCloseable {
    override fun register(name: String, source: NpcSkinSource) = registry.register(plugin, name, source)

    override fun close() = registry.dropAllOf(plugin)
}
