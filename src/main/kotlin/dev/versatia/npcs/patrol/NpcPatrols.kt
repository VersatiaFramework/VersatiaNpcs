package dev.versatia.npcs.patrol

import dev.versatia.Phase
import dev.versatia.di.LocalBean
import dev.versatia.lifecycle.AutoInvoke
import dev.versatia.npcs.route.NpcFile
import java.util.logging.Logger
import net.citizensnpcs.api.CitizensAPI
import net.citizensnpcs.api.ai.PathfinderType
import net.citizensnpcs.api.npc.NPC
import org.bukkit.entity.Mob

/**
 * Walks every spawned NPC along its route of npcs.yml, point after point and round again. A route is entered at its
 * point nearest to the NPC, so the first leg stays within Citizens' pathfinding range. Server thread only.
 */
@LocalBean
internal class NpcPatrols(private val file: NpcFile, private val logger: Logger) {
    /** The zero-based point each patrolling NPC heads for. */
    private val heading = HashMap<Int, Int>()
    private val failures = HashMap<Int, Int>()

    @AutoInvoke(Phase.PLUGIN_RELOAD_OR_START)
    fun restart() {
        file.load()
        stopAll()
        CitizensAPI.getNPCRegistry().forEach(::start)
    }

    @AutoInvoke(Phase.PLUGIN_STOP)
    fun stopAll() = heading.keys.toList().forEach { id -> CitizensAPI.getNPCRegistry().getById(id)?.let(::stop) ?: forget(id) }

    fun start(npc: NPC) {
        val entity = npc.entity ?: return
        // Citizens' default navigation drives a vanilla mob's pathfinder, which a player-shaped NPC lacks
        if (entity !is Mob) npc.navigator.defaultParameters.pathfinderType(PathfinderType.CITIZENS)
        val route = file.waypoints(npc.id).ifEmpty { return }
        if (route.any { it.world != route.first().world }) return
        val entry = route.indices.minBy { route[it].toLocation()?.distanceSquared(entity.location) ?: Double.MAX_VALUE }
        val target = route[entry].toLocation() ?: return
        heading[npc.id] = entry
        failures -= npc.id
        npc.navigator.setTarget(target)
    }

    /** Heads [npc] for the next point once it reached one. */
    fun advance(npc: NPC) {
        val current = heading[npc.id] ?: return
        failures -= npc.id
        val route = file.waypoints(npc.id)
        val next = if (route.isEmpty() || !npc.isSpawned) null else (current + 1) % route.size
        val target = next?.let { route[it].toLocation() } ?: return forget(npc.id)
        heading[npc.id] = next
        npc.navigator.setTarget(target)
    }

    /**
     * Aims [npc] at its point again after Citizens gave up a leg (a point out of reach, an unloaded chunk). A leg that
     * fails [RETRIES] times in a row never succeeds by itself: the NPC stands until its route changes.
     */
    fun retry(npc: NPC) {
        val current = heading[npc.id] ?: return
        if (!npc.isSpawned) return
        val attempts = failures.merge(npc.id, 1, Int::plus)!!
        if (attempts > RETRIES) {
            if (attempts == RETRIES + 1) {
                logger.warning("NPC ${npc.id} cannot reach point ${current + 1} of its route; it stands until the route changes (/npcs route list)")
            }
            return
        }
        file.waypoints(npc.id).getOrNull(current)?.toLocation()?.let(npc.navigator::setTarget)
    }

    /** Starts [npc]'s patrol anew after its route changed. */
    fun refresh(npc: NPC) {
        stop(npc)
        start(npc)
    }

    fun stop(npc: NPC) {
        if (heading.containsKey(npc.id) && npc.isSpawned) npc.navigator.cancelNavigation()
        forget(npc.id)
    }

    fun forget(id: Int) {
        heading -= id
        failures -= id
    }

    private companion object {
        const val RETRIES = 3
    }
}
