package dev.versatia.npcs.editor

import dev.versatia.VersatiaEngine
import dev.versatia.di.LocalBean
import dev.versatia.messages.Messages
import dev.versatia.npcs.NpcsPlugin
import dev.versatia.npcs.route.NpcFile
import dev.versatia.npcs.route.Waypoint
import dev.versatia.onlinePlayers
import dev.versatia.task.BackgroundTask
import dev.versatia.task.everyTicks
import dev.versatia.text.arg
import java.util.Locale
import java.util.UUID
import kotlin.math.floor
import net.citizensnpcs.api.CitizensAPI
import net.citizensnpcs.api.event.NPCRemoveEvent
import org.bukkit.Location
import org.bukkit.entity.Display
import org.bukkit.entity.Entity
import org.bukkit.entity.TextDisplay
import org.bukkit.event.EventHandler
import org.bukkit.event.Listener

/**
 * Holograms over the points of every NPC an editor selected, which every editor sees; the point picked with the tool
 * reads as `hologram.point-selected`. Points on one block stack, the lowest number on top.
 */
@LocalBean
internal class WaypointHolograms(
    private val plugin: NpcsPlugin,
    private val file: NpcFile,
    private val selection: NpcSelection,
    private val messages: Messages,
) : BackgroundTask, Listener {
    private val selectedByNpc = mutableMapOf<Int, Int>()
    private val entries = mutableMapOf<Point, Entry>()
    private val shownTo = mutableMapOf<UUID, MutableSet<TextDisplay>>()
    private var glowing: Map<Int, Entity> = emptyMap()

    private data class Point(val npcId: Int, val index: Int, val tooFar: Boolean = false)

    private class Planned(val location: Location, val signature: String, val text: net.kyori.adventure.text.Component)

    private class Entry(var display: TextDisplay, var location: Location, var signature: String)

    /** The waypoint currently picked for that NPC, one-based, or none. */
    fun selectedIndex(npcId: Int): Int? = selectedByNpc[npcId]

    /**
     * Moves the picked waypoint through the stack at one block from top to bottom. Returns the newly picked
     * index, or null when the bottom of the stack was reached and the selection was dropped.
     */
    fun cycle(npcId: Int, stack: List<Int>): Int? {
        if (stack.isEmpty()) return null
        val sorted = stack.sorted()
        val current = selectedByNpc[npcId]
        if (current == null || current !in sorted) {
            selectedByNpc[npcId] = sorted.first()
            return sorted.first()
        }
        val position = sorted.indexOf(current)
        return if (position == sorted.lastIndex) {
            selectedByNpc.remove(npcId)
            null
        } else {
            sorted[position + 1].also { selectedByNpc[npcId] = it }
        }
    }

    /** Drops the picked waypoint of an NPC; the route itself stays selected. */
    fun unpick(npcId: Int) {
        selectedByNpc.remove(npcId)
    }

    /** Keeps the picked index correct after a waypoint was removed and the route renumbered. */
    fun waypointRemoved(npcId: Int, index: Int) {
        when {
            selectedByNpc[npcId] == index -> selectedByNpc.remove(npcId)
            (selectedByNpc[npcId] ?: 0) > index -> selectedByNpc[npcId] = selectedByNpc.getValue(npcId) - 1
        }
    }

    @EventHandler
    fun onNpcRemove(event: NPCRemoveEvent) {
        selectedByNpc.remove(event.npc.id)
    }

    override suspend fun run() = try {
        everyTicks(PERIOD_TICKS) { refresh() }
    } finally {
        entries.values.forEach { entry -> entry.display.remove() }
        entries.clear()
        shownTo.clear()
        glowing.values.filter { !it.isDead }.forEach { it.isGlowing = false }
        glowing = emptyMap()
    }

    private fun refresh() {
        val active = selection.watched().mapTo(mutableSetOf()) { it.id }
        selectedByNpc.keys.retainAll(active)

        val planned = plan(active)
        entries.keys.filterNot(planned::contains).forEach { point ->
            entries.remove(point)?.display?.remove()
        }
        planned.forEach { (point, text) -> apply(point, text) }
        updateVisibility()
        updateGlow(active)
    }

    /** Selected NPCs are outlined for everyone; the outline is dropped once nobody has them selected. */
    private fun updateGlow(active: Set<Int>) {
        val current = buildMap {
            active.forEach { npcId ->
                val entity = CitizensAPI.getNPCRegistry().getById(npcId)?.entity?.takeIf { !it.isDead } ?: return@forEach
                put(npcId, entity)
            }
        }
        glowing.forEach { (npcId, entity) ->
            if (current[npcId] !== entity && !entity.isDead) entity.isGlowing = false
        }
        current.values.forEach { entity -> entity.isGlowing = true }
        glowing = current
    }

    private fun plan(npcIds: Set<Int>): Map<Point, Planned> {
        val result = mutableMapOf<Point, Planned>()
        npcIds.forEach { npcId ->
            val npc = CitizensAPI.getNPCRegistry().getById(npcId) ?: return@forEach
            val waypoints = file.waypoints(npcId)
            if (waypoints.isEmpty()) return@forEach
            val warnings = RouteWarnings.of(npc, waypoints)
            waypoints.withIndex().groupBy { (_, waypoint) -> groupKey(waypoint) }.values.forEach { group ->
                var highest: Location? = null
                group.forEachIndexed { stackPosition, waypointEntry ->
                    val (index, waypoint) = waypointEntry
                    val location = waypoint.toLocation() ?: return@forEachIndexed
                    val oneBased = index + 1
                    val y = location.y + LIFT + (group.size - 1 - stackPosition) * STACK_STEP
                    val placed = Location(location.world, location.x, y, location.z)
                    if (placed.y > (highest?.y ?: Double.NEGATIVE_INFINITY)) highest = placed

                    val tooFar = warnings.distanceOf(oneBased)
                    val selected = selectedByNpc[npcId] == oneBased
                    val key = when {
                        tooFar != null && selected -> "hologram.point-too-far-selected"
                        tooFar != null -> "hologram.point-too-far"
                        selected -> "hologram.point-selected"
                        else -> "hologram.point"
                    }
                    val text = messages[key].get(
                        arg("position", oneBased),
                        arg("count", waypoints.size),
                        arg("id", npcId),
                        arg("name", npc.name),
                    )
                    result[Point(npcId, oneBased)] = Planned(placed, "$key|${waypoints.size}|${npc.name}", text)
                }

                // A leg Citizens will not walk is named above the stack of the point it starts from.
                var above = highest
                group.map { it.index + 1 }.forEach { oneBased ->
                    val next = if (oneBased >= waypoints.size) 1 else oneBased + 1
                    if (!warnings.isOverlong(oneBased, next)) return@forEach
                    val placed = above ?: return@forEach
                    val distance = warnings.legs[RouteWarnings.Leg(oneBased, next)] ?: return@forEach
                    val header = placed.clone().add(0.0, STACK_STEP, 0.0)
                    above = header
                    result[Point(npcId, oneBased, tooFar = true)] = Planned(
                        header,
                        "too-far|$distance",
                        messages["hologram.too-far"].get(arg("distance", String.format(Locale.US, "%.1f", distance))),
                    )
                }
            }
        }
        return result
    }

    private fun apply(point: Point, planned: Planned) {
        val entry = entries[point]
        if (entry == null) {
            val display = planned.location.world.spawn(planned.location, TextDisplay::class.java) { spawned ->
                spawned.isPersistent = false
                spawned.isVisibleByDefault = false
                spawned.billboard = Display.Billboard.CENTER
                spawned.alignment = TextDisplay.TextAlignment.CENTER
                spawned.text(planned.text)
            }
            entries[point] = Entry(display, planned.location, planned.signature)
            return
        }
        if (entry.signature != planned.signature) {
            entry.signature = planned.signature
            entry.display.text(planned.text)
        }
        if (entry.location != planned.location) {
            entry.location = planned.location
            entry.display.teleport(planned.location)
        }
    }

    private fun updateVisibility() {
        val visible = entries.values.mapTo(mutableSetOf()) { it.display }
        VersatiaEngine.onlinePlayers.forEach { player ->
            val allowed = player.hasPermission(NpcSelection.PERMISSION)
            val shown = shownTo.getOrPut(player.uniqueId) { mutableSetOf() }
            val target = if (allowed) visible else emptySet()
            (target - shown).forEach { display ->
                player.showEntity(plugin, display)
                shown += display
            }
            (shown - target).forEach { display ->
                player.hideEntity(plugin, display)
                shown -= display
            }
        }
        val online = VersatiaEngine.onlinePlayers.mapTo(mutableSetOf()) { it.uniqueId }
        shownTo.keys.retainAll(online)
    }

    private fun groupKey(waypoint: Waypoint): String =
        "${waypoint.world}|${floor(waypoint.x).toInt()}|${floor(waypoint.y).toInt()}|${floor(waypoint.z).toInt()}"

    internal companion object {
        private const val PERIOD_TICKS = 10L
        private const val LIFT = 0.5
        private const val STACK_STEP = 0.3
    }
}
