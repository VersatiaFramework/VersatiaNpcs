package dev.versatia.npcs.editor

import dev.versatia.VersatiaEngine
import dev.versatia.di.LocalBean
import dev.versatia.onlinePlayers
import java.util.UUID
import net.citizensnpcs.api.CitizensAPI
import net.citizensnpcs.api.event.NPCRemoveEvent
import net.citizensnpcs.api.npc.NPC
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.Listener
import org.bukkit.event.player.PlayerQuitEvent

/**
 * The NPC each builder selected. Citizens selects an NPC clicked with its own selection item, which would make a first
 * click on an NPC look like a second one, so the plugin keeps its own selection, copies it into Citizens' so its `/npc`
 * commands act on the same NPC, and falls back to Citizens' selection (`/npc select`) while it has none.
 */
@LocalBean
internal class NpcSelection : Listener {
    private val selected = HashMap<UUID, Int>()

    /** The NPC [player] selected with the tool, leaving Citizens' selection aside. */
    fun own(player: Player) = selected[player.uniqueId]?.let(CitizensAPI.getNPCRegistry()::getById)

    fun of(player: Player): NPC? = own(player) ?: CitizensAPI.getDefaultNPCSelector().getSelected(player)

    fun select(player: Player, npc: NPC) {
        selected[player.uniqueId] = npc.id
        CitizensAPI.getDefaultNPCSelector().select(player, npc)
    }

    fun clear(player: Player) {
        selected -= player.uniqueId
        CitizensAPI.getDefaultNPCSelector().deselect(player)
    }

    /** The online players allowed to edit NPCs, who see the routes every one of them selected. */
    fun editors() = VersatiaEngine.onlinePlayers.filter { it.hasPermission(PERMISSION) }

    /** The NPCs editors selected, each once. */
    fun watched() = editors().mapNotNullTo(LinkedHashSet(), ::of).toList()

    @EventHandler
    fun onQuit(event: PlayerQuitEvent) {
        selected -= event.player.uniqueId
    }

    @EventHandler
    fun onRemove(event: NPCRemoveEvent) {
        selected.values.removeIf { it == event.npc.id }
    }

    companion object {
        const val PERMISSION = "versatia.npcs.command.npcs"
    }
}
