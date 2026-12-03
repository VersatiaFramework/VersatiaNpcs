package dev.versatia.npcs.editor

import dev.versatia.di.LocalBean
import dev.versatia.npcs.route.NpcFile
import dev.versatia.npcs.route.Waypoint
import dev.versatia.task.BackgroundTask
import dev.versatia.task.everyTicks
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import net.citizensnpcs.Settings
import net.citizensnpcs.api.ai.NavigatorParameters
import net.citizensnpcs.api.astar.AStarMachine
import net.citizensnpcs.api.astar.pathfinder.BlockExaminer
import net.citizensnpcs.api.astar.pathfinder.BlockSource
import net.citizensnpcs.api.astar.pathfinder.ChunkBlockSource
import net.citizensnpcs.api.astar.pathfinder.MinecraftBlockExaminer
import net.citizensnpcs.api.astar.pathfinder.Path
import net.citizensnpcs.api.astar.pathfinder.PathPoint
import net.citizensnpcs.api.astar.pathfinder.VectorGoal
import net.citizensnpcs.api.astar.pathfinder.VectorNode
import net.citizensnpcs.api.npc.NPC
import org.bukkit.Location
import org.bukkit.World

/** A leg of a route, keyed by its waypoint indices in walking order: there and back share one measurement. */
private typealias LegKey = Pair<Int, Int>

/** The key of the leg between two zero-based waypoints, independent of the direction it is asked for. */
private fun legKey(from: Int, to: Int): LegKey = if (from < to) from to to else to to from

/**
 * What Citizens really routes a patrol through, rather than the straight line between two waypoints. Every leg of a
 * watched route is searched with Citizens' own A* machine, its navigator parameters and its iteration budget, so a
 * leg the NPC cannot walk is reported as such instead of quietly drawing an optimistic line. One search slice runs
 * per tick — the work of a single live navigation — and measurements stay cached until the route or the navigation
 * settings change.
 *
 * Only routes an editor has selected are measured, and only walking navigation is modelled:
 * a flyable NPC navigates with a different Citizens strategy, so its legs are left unmeasured.
 */
@LocalBean
internal class RoutePathPreview(
    private val file: NpcFile,
    private val selection: NpcSelection,
) : BackgroundTask {
    /** The result of measuring one leg of a route. */
    internal sealed interface Leg {
        /** The positions Citizens' pathfinder put on the leg, in walking order. */
        data class Walked(val points: List<Location>) : Leg

        /** The search spent Citizens' whole iteration budget without a route: the NPC will not walk this leg. */
        data object Unwalkable : Leg

        /** Chunks along the leg are not loaded, so nothing could be measured without loading the world. */
        data object Unloaded : Leg
    }

    /** A leg waiting to be measured, with its endpoints resolved while the route was in sync. */
    private class Job(val key: LegKey, val from: Location?, val to: Location?)

    /** A leg whose search is running. */
    private class Search(
        val key: LegKey,
        val world: World,
        val state: AStarMachine.AStarState<VectorNode>,
        val slice: Int,
        val budget: Int,
        var iterations: Int = 0,
    )

    /** The measurements of one version of a route, plus the legs still queued or running. */
    private class Route(val signature: String) {
        val legs = mutableMapOf<LegKey, Leg>()
        val queue = ArrayDeque<Job>()
        var running: Search? = null
    }

    private val machine: AStarMachine<VectorNode, Path> = AStarMachine.createWithVectorStorage()
    private val routes = mutableMapOf<Int, Route>()
    private var clock = 0L

    /**
     * The measurement of the leg between two zero-based waypoints, or null while it is unknown: nobody watches that
     * NPC, or its leg is not measured yet.
     */
    fun leg(npcId: Int, from: Int, to: Int): Leg? = routes[npcId]?.legs?.get(legKey(from, to))

    override suspend fun run() = try {
        everyTicks(TICK_PERIOD) { pump() }
    } finally {
        routes.clear()
    }

    private fun pump() {
        val watched = selection.watched()
        if (watched.isEmpty()) {
            routes.clear()
            return
        }
        if (clock++ % SYNC_PERIOD == 0L) sync(watched)
        // A leg in progress is finished before the next one starts, so nothing is left half-measured.
        val npc = watched.firstOrNull { routes[it.id]?.running != null }
            ?: watched.firstOrNull { routes[it.id]?.queue?.isNotEmpty() == true }
            ?: return
        work(npc)
    }

    /** Picks up routes that appeared, changed or lost their watchers, and retries legs blocked on unloaded chunks. */
    private fun sync(watched: List<NPC>) {
        val ids = watched.mapTo(mutableSetOf()) { it.id }
        routes.keys.retainAll(ids)
        watched.forEach { npc ->
            val waypoints = file.waypoints(npc.id)
            if (waypoints.size < 2 || npc.isFlyable) {
                routes.remove(npc.id)
                return@forEach
            }
            val signature = signature(npc, waypoints)
            val current = routes[npc.id]
            when {
                current == null || current.signature != signature -> routes[npc.id] = queue(npc, waypoints, signature)
                else -> retryUnloaded(current, waypoints)
            }
        }
    }

    /** Queues every leg of a route that has no measurement yet. */
    private fun queue(npc: NPC, waypoints: List<Waypoint>, signature: String): Route {
        val route = Route(signature)
        waypoints.indices.forEach { from ->
            val to = (from + 1) % waypoints.size
            val key = legKey(from, to)
            if (key in route.legs) return@forEach
            val start = waypoints[from].toLocation()
            val end = waypoints[to].toLocation()
            if (start == null || end == null) {
                route.legs[key] = Leg.Unloaded
            } else {
                route.queue.addLast(Job(key, start, end))
            }
        }
        return route
    }

    /** Chunks load while players walk around, so a leg that was unreachable for want of them is worth another look. */
    private fun retryUnloaded(route: Route, waypoints: List<Waypoint>) {
        route.legs.filterValues { it == Leg.Unloaded }.keys.toList().forEach { key ->
            val start = waypoints[key.first].toLocation() ?: return@forEach
            val end = waypoints[key.second].toLocation() ?: return@forEach
            if (!chunksLoaded(start, end)) return@forEach
            route.legs.remove(key)
            route.queue.addLast(Job(key, start, end))
        }
    }

    private fun work(npc: NPC) {
        val route = routes[npc.id] ?: return
        val search = route.running ?: begin(npc, route) ?: return
        val plan = try {
            machine.run(search.state, search.slice)
        } catch (exception: RuntimeException) {
            // The leg failed like an exhausted search: Citizens would not route it either.
            null
        }
        if (plan != null) {
            route.legs[search.key] = Leg.Walked(points(plan, search.world))
            route.running = null
            return
        }
        search.iterations += search.slice
        // Citizens abandons a leg the same way: an exhausted frontier or a spent search budget.
        if (search.state.isEmpty() || search.iterations >= search.budget) {
            route.legs[search.key] = Leg.Unwalkable
            route.running = null
        }
    }

    /** Starts the next queued leg, or returns null when nothing can be measured this tick. */
    private fun begin(npc: NPC, route: Route): Search? {
        val job = route.queue.removeFirstOrNull() ?: return null
        val from = job.from
        val to = job.to
        if (from == null || to == null) return null
        if (!chunksLoaded(from, to)) {
            route.legs[job.key] = Leg.Unloaded
            return null
        }
        val world = from.world ?: run {
            route.legs[job.key] = Leg.Unloaded
            return null
        }
        val params = npc.navigator.localParameters.clone()
        params.examiner(waterCost(params))
        val goal = VectorGoal(standable(to), params.pathDistanceMargin().toFloat())
        val node = VectorNode(goal, from, ChunkBlockSource(from, params.range()), params)
        return Search(job.key, world, machine.getStateFor(goal, node), iterationsPerTick(), iterationBudget())
    }

    /**
     * The water penalty Citizens gives every navigation of its own. Reproduced here, because leaving it out would
     * show a route Citizens would not pick.
     */
    private fun waterCost(params: NavigatorParameters): BlockExaminer = object : BlockExaminer {
        override fun getCost(source: BlockSource, point: PathPoint): Float {
            val position = point.vector
            val above = source.getMaterialAt(position.blockX, position.blockY + 1, position.blockZ)
            val flooded = MinecraftBlockExaminer.isLiquid(above) ||
                MinecraftBlockExaminer.isLiquidOrWaterlogged(source.getMaterialAt(position), source.getBlockDataAt(position))
            return if (params.avoidWater() && flooded) 2f else 0f
        }

        override fun isPassable(source: BlockSource, point: PathPoint): BlockExaminer.PassableState =
            BlockExaminer.PassableState.IGNORE
    }

    /** A destination Citizens cannot stand in is lifted exactly as far as it lifts a live one. */
    private fun standable(location: Location): Location {
        val world = location.world ?: return location
        val block = world.getBlockAt(location.blockX, location.blockY, location.blockZ)
        if (MinecraftBlockExaminer.canStandIn(block)) return location
        return MinecraftBlockExaminer.findValidLocationAbove(location, LIFT_SEARCH) ?: location
    }

    /** Chunks along the leg: searching through unloaded ones would load the world just to look at it. */
    private fun chunksLoaded(from: Location, to: Location): Boolean {
        val world = from.world ?: return false
        val steps = max(1, ceil(from.distance(to) / CHUNK_SAMPLE).toInt())
        repeat(steps + 1) { step ->
            val ratio = step.toDouble() / steps
            val x = floor(from.x + (to.x - from.x) * ratio).toInt()
            val z = floor(from.z + (to.z - from.z) * ratio).toInt()
            if (!world.isChunkLoaded(x shr 4, z shr 4)) return false
        }
        return true
    }

    private fun points(plan: Path, world: World): List<Location> =
        plan.path.map { vector -> Location(world, vector.x, vector.y, vector.z) }

    /** Route and navigation settings together: a change of either invalidates the measurements. */
    private fun signature(npc: NPC, waypoints: List<Waypoint>): String {
        val params = npc.navigator.localParameters
        return buildString {
            waypoints.forEach { append(it.world).append(':').append(it.x).append(',').append(it.y).append(',').append(it.z).append(';') }
            append('|').append(params.range())
            append('|').append(params.pathDistanceMargin())
            append('|').append(params.distanceMargin())
            append('|').append(params.avoidWater())
            append('|').append(params.pathfinderType())
            append('|').append(iterationBudget())
        }
    }

    private fun iterationsPerTick(): Int =
        Settings.Setting.CITIZENS_PATHFINDER_ASTAR_ITERATIONS_PER_TICK.asInt().coerceAtLeast(1)

    /** The cap Citizens puts on a single navigation, so the preview fails exactly where the NPC would. */
    private fun iterationBudget(): Int =
        Settings.Setting.CITIZENS_PATHFINDER_MAXIMUM_ASTAR_ITERATIONS.asInt().takeIf { it > 0 } ?: UNBOUNDED_BUDGET

    private companion object {
        private const val TICK_PERIOD = 1L
        private const val SYNC_PERIOD = 20L
        private const val CHUNK_SAMPLE = 12.0
        private const val LIFT_SEARCH = 2
        private const val UNBOUNDED_BUDGET = 8_192
    }
}
