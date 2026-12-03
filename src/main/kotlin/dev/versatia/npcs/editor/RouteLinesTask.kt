package dev.versatia.npcs.editor

import dev.versatia.VersatiaEngine
import dev.versatia.npcs.route.NpcFile
import dev.versatia.onlinePlayers
import dev.versatia.task.BackgroundTask
import dev.versatia.task.everyTicks
import kotlin.math.max
import net.citizensnpcs.api.npc.NPC
import org.bukkit.Location
import org.bukkit.Particle
import org.bukkit.World

/**
 * Shows the route of a selected Citizens NPC: end-rod markers on its waypoints, visible to the player holding the
 * selection, and a continuous line of sparkles along the path Citizens actually measured for each leg, visible to
 * every editor, who see the waypoint holograms too. A leg whose search ended without
 * a route, or one too long for the pathfinder's range, burns instead of sparkling.
 */
internal class RouteLinesTask(
    private val file: NpcFile,
    private val selection: NpcSelection,
    private val preview: RoutePathPreview,
) : BackgroundTask {
    override suspend fun run() = everyTicks(PERIOD_TICKS) {
        highlightWaypoints()
        highlightLegs()
    }

    private fun highlightWaypoints() {
        VersatiaEngine.onlinePlayers.forEach { player ->
            val npc = selection.of(player) ?: return@forEach
            file.waypoints(npc.id).forEach { waypoint ->
                val location = waypoint.toLocation() ?: return@forEach
                if (location.world != player.world) return@forEach
                player.spawnParticle(Particle.END_ROD, location, WAYPOINT_PARTICLES, 0.15, 0.15, 0.15, 0.0)
            }
        }
    }

    private fun highlightLegs() {
        val audience = selection.editors()
        if (audience.isEmpty()) return
        val watched = audience.mapNotNullTo(LinkedHashSet<NPC>(), selection::of)
        watched.forEach { npc ->
            val waypoints = file.waypoints(npc.id)
            if (waypoints.size < 2) return@forEach
            val warnings = RouteWarnings.of(npc, waypoints)
            waypoints.indices.forEach { from ->
                val to = (from + 1) % waypoints.size
                val start = waypoints[from].toLocation() ?: return@forEach
                val end = waypoints[to].toLocation() ?: return@forEach
                val viewers = audience.filter { it.world == start.world }
                if (viewers.isEmpty()) return@forEach
                val (points, particle) = legOf(npc, start, end, from, to, warnings)
                points.forEach { point ->
                    viewers.forEach { viewer -> viewer.spawnParticle(particle, point, 1, 0.0, 0.0, 0.0, 0.0) }
                }
            }
        }
    }

    /**
     * The line one leg is drawn with. Sparks follow the measured path; fire follows a leg Citizens will not walk.
     * A leg that has not been measured yet, that could not be measured because its chunks are unloaded, or that
     * returned less than two positions keeps the straight line, so a route never loses a piece while being edited.
     */
    private fun legOf(
        npc: NPC,
        start: Location,
        end: Location,
        from: Int,
        to: Int,
        warnings: RouteWarnings,
    ): Pair<List<Location>, Particle> {
        if (warnings.isOverlong(from + 1, to + 1)) return straight(start, end) to Particle.FLAME
        val leg = preview.leg(npc.id, from, to)
        if (leg is RoutePathPreview.Leg.Walked && leg.points.size > 1) return walked(leg.points) to Particle.HAPPY_VILLAGER
        val particle = if (leg is RoutePathPreview.Leg.Unwalkable) Particle.FLAME else Particle.HAPPY_VILLAGER
        return straight(start, end) to particle
    }

    /** The measured route of a leg: sparkles PATH_SPACING apart, lifted onto the block each position stands on. */
    private fun walked(points: List<Location>): List<Location> =
        densify(points.map { Location(it.world, it.x, it.y + PATH_LIFT, it.z) })

    /** The straight guess between two waypoints, sitting on the surface so height differences are not buried. */
    private fun straight(from: Location, to: Location): List<Location> {
        val world = from.world ?: return emptyList()
        return densify(listOf(from, to)).map { atSurface(world, it.x, it.y, it.z) }
    }

    /**
     * Breaks a polyline into points PATH_SPACING apart. The pathfinder returns nodes about a block from each other,
     * so the line is filled in between them rather than sampled down. A leg so long that even that would flood the
     * client is thinned to [MAX_LEG_PARTICLES] points instead of being cut short.
     */
    private fun densify(points: List<Location>): List<Location> {
        if (points.size < 2) return points
        val length = points.zipWithNext { from, to -> from.distance(to) }.sum()
        val spacing = max(PATH_SPACING, length / MAX_LEG_PARTICLES)
        val result = mutableListOf(points.first())
        var since = 0.0
        for (index in 0 until points.size - 1) {
            val from = points[index]
            val to = points[index + 1]
            val segment = from.distance(to)
            if (segment <= 0.0) continue
            var travelled = 0.0
            var needed = spacing - since
            while (travelled + needed <= segment + SPACING_TOLERANCE) {
                travelled += needed
                result.add(between(from, to, travelled / segment))
                needed = spacing
            }
            since += segment - travelled
        }
        return result
    }

    private fun between(from: Location, to: Location, ratio: Double): Location = Location(
        from.world,
        from.x + (to.x - from.x) * ratio,
        from.y + (to.y - from.y) * ratio,
        from.z + (to.z - from.z) * ratio,
    )

    /** The surface at (x, z): the block at the line's height if that column is open, its top if something stands there. */
    private fun atSurface(world: World, x: Double, y: Double, z: Double): Location {
        val block = world.getBlockAt(x.toInt(), y.toInt(), z.toInt())
        val surfaceY = if (block.lightFromSky > 0) block.y + 1 else block.y
        return Location(world, x, surfaceY + PATH_LIFT, z)
    }

    private companion object {
        const val PERIOD_TICKS = 20L
        const val WAYPOINT_PARTICLES = 2
        const val PATH_SPACING = 0.5
        const val MAX_LEG_PARTICLES = 600
        const val SPACING_TOLERANCE = 1e-6
        const val PATH_LIFT = 0.2
    }
}
