package dev.versatia.npcs.editor

import dev.versatia.npcs.route.Waypoint
import net.citizensnpcs.api.npc.NPC

/**
 * The legs of a route longer than the NPC's pathfinding range, which Citizens will not walk, by the one-based points
 * they join in walking order. Reported to builders instead of raising the range, which would load the server.
 */
internal class RouteWarnings(val legs: Map<Leg, Double>) {
    data class Leg(val from: Int, val to: Int)

    fun isOverlong(from: Int, to: Int) = Leg(from, to) in legs || Leg(to, from) in legs

    /** The longest overlong leg through the [point]th point, null when every leg through it fits the range. */
    fun distanceOf(point: Int) = legs.filterKeys { it.from == point || it.to == point }.values.maxOrNull()

    companion object {
        fun of(npc: NPC, route: List<Waypoint>): RouteWarnings {
            val range = npc.navigator.defaultParameters.range().toDouble()
            val legs = HashMap<Leg, Double>()
            for (from in route.indices) {
                val to = (from + 1) % route.size
                // A route of two points walks there and back: the way back is the same leg
                if (route.size < 2 || route.size == 2 && from == 1) continue
                val start = route[from].toLocation() ?: continue
                val end = route[to].toLocation() ?: continue
                val distance = start.distance(end)
                if (distance > range) legs[Leg(from + 1, to + 1)] = distance
            }
            return RouteWarnings(legs)
        }
    }
}
