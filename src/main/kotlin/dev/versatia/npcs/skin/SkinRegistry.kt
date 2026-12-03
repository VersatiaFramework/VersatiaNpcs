package dev.versatia.npcs.skin

import dev.versatia.di.LocalBean
import dev.versatia.npcs.route.NpcFile
import java.util.logging.Level
import java.util.logging.Logger
import net.citizensnpcs.api.CitizensAPI
import net.citizensnpcs.api.event.DespawnReason
import net.citizensnpcs.api.event.SpawnReason
import net.citizensnpcs.api.npc.NPC
import net.citizensnpcs.trait.SkinTrait
import org.bukkit.plugin.Plugin

/**
 * The registered skin sources, each with the plugin that registered it, and the skins NPCs wear from them. A chosen skin
 * is kept in npcs.yml and its texture goes onto the Citizens skin trait with its signature, so Citizens never asks
 * Mojang for it and the NPC keeps it while its source is away. Server thread only.
 */
@LocalBean
internal class SkinRegistry(private val file: NpcFile, private val logger: Logger) {
    private class Registered(val owner: Plugin, val source: NpcSkinSource)

    private val sources = HashMap<String, Registered>()

    fun register(owner: Plugin, name: String, source: NpcSkinSource) {
        require(NAME.matches(name)) { "\"$name\" is no skin source name; a name is lower-case letters, digits, _ and -, such as characters" }
        val holder = sources[name]?.owner
        require(holder == null || holder == owner) { "The skin source \"$name\" is registered by \"${holder?.name}\"; register yours under another name" }
        sources[name] = Registered(owner, source)
        for (npc in CitizensAPI.getNPCRegistry()) if (file.skin(npc.id)?.source == name) dress(npc)
    }

    fun dropAllOf(owner: Plugin) {
        sources.values.removeIf { it.owner == owner }
    }

    /** The paths of every source by its name. */
    fun paths(): Map<String, Collection<String>> = sources.mapValues { it.value.source.paths() }

    /** Gives [npc] [skin] and keeps the choice; false, with nothing changed, when its source gives no usable texture. */
    fun choose(npc: NPC, skin: ChosenSkin): Boolean {
        val texture = sources[skin.source]?.source?.texture(skin.path) ?: return false
        if (!wear(npc, skin, texture)) return false
        file.setSkin(npc.id, skin)
        CitizensAPI.getNPCRegistry().saveToStore()
        return true
    }

    /**
     * Forgets the skin of [npc] and takes the texture off it. A spawned NPC is spawned anew, since the entity keeps the
     * texture it was spawned with when the trait is emptied.
     */
    fun clear(npc: NPC) {
        file.setSkin(npc.id, null)
        npc.getTraitNullable(SkinTrait::class.java)?.clearTexture()
        CitizensAPI.getNPCRegistry().saveToStore()
        if (!npc.isSpawned) return
        val location = npc.entity.location
        npc.despawn(DespawnReason.PENDING_RESPAWN)
        npc.spawn(location, SpawnReason.RESPAWN)
    }

    /** Puts on [npc] the skin chosen for it, while its source is registered. */
    fun dress(npc: NPC) {
        val skin = file.skin(npc.id) ?: return
        val source = sources[skin.source]?.source ?: return
        val texture = source.texture(skin.path)
            ?: return logger.warning("NPC ${npc.id} wears the skin \"$skin\", which the source \"${skin.source}\" no longer gives; it keeps the skin it has")
        wear(npc, skin, texture)
    }

    private fun wear(npc: NPC, skin: ChosenSkin, texture: SkinTexture): Boolean {
        val trait = npc.getOrAddTrait(SkinTrait::class.java)
        val name = "${skin.source}/${skin.path}"
        // setSkinPersistent respawns a spawned NPC even when nothing changes, and the spawn dresses it again: setting the
        // texture it holds would loop within one tick
        if (holds(trait.skinName, trait.texture, trait.signature, name, texture)) return true
        return try {
            trait.setSkinPersistent(name, texture.signature, texture.value)
            true
        } catch (exception: IllegalArgumentException) {
            logger.log(Level.WARNING, "The skin \"$skin\" is no valid texture", exception)
            false
        }
    }

    companion object {
        private val NAME = Regex("[a-z0-9_-]+")

        /** Whether a skin trait reporting [name], [value] and [signature] holds [texture] as [wanted]; Citizens lower-cases the name. */
        fun holds(name: String?, value: String?, signature: String?, wanted: String, texture: SkinTexture) =
            name.equals(wanted, ignoreCase = true) && value == texture.value && signature == texture.signature
    }
}
