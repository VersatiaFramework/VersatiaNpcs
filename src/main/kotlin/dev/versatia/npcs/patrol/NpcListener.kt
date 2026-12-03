package dev.versatia.npcs.patrol

import dev.versatia.di.LocalBean
import dev.versatia.npcs.skin.SkinRegistry
import net.citizensnpcs.api.ai.event.CancelReason
import net.citizensnpcs.api.ai.event.NavigationCancelEvent
import net.citizensnpcs.api.ai.event.NavigationCompleteEvent
import net.citizensnpcs.api.event.NPCDespawnEvent
import net.citizensnpcs.api.event.NPCRemoveEvent
import net.citizensnpcs.api.event.NPCSpawnEvent
import org.bukkit.event.EventHandler
import org.bukkit.event.Listener

/** Follows Citizens' NPCs: a spawned one puts on its skin and starts its patrol, a removed one stops. */
@LocalBean
internal class NpcListener(private val patrols: NpcPatrols, private val skins: SkinRegistry) : Listener {
    @EventHandler
    fun onSpawn(event: NPCSpawnEvent) {
        skins.dress(event.npc)
        patrols.start(event.npc)
    }

    @EventHandler
    fun onDespawn(event: NPCDespawnEvent) = patrols.forget(event.npc.id)

    // npcs.yml forgets an NPC only through /npcs delete: Citizens may fire its removal while it unloads its NPCs
    @EventHandler
    fun onRemove(event: NPCRemoveEvent) = patrols.forget(event.npc.id)

    @EventHandler
    fun onComplete(event: NavigationCompleteEvent) {
        // Citizens' cancel event extends the completion one
        if (event !is NavigationCancelEvent) patrols.advance(event.npc)
    }

    @EventHandler
    fun onCancel(event: NavigationCancelEvent) {
        // A replaced target is no failure, and a despawned NPC starts its patrol again when it spawns
        if (event.cancelReason != CancelReason.REPLACE && event.cancelReason != CancelReason.NPC_DESPAWNED) patrols.retry(event.npc)
    }
}
