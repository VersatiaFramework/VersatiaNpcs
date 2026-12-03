package dev.versatia.npcs.editor

import dev.versatia.VersatiaEngine
import dev.versatia.npcs.NpcsPlugin
import dev.versatia.npcs.route.NpcFile
import dev.versatia.onlinePlayers
import dev.versatia.task.BackgroundTask
import dev.versatia.task.everyTicks
import java.util.UUID
import kotlin.math.floor
import org.bukkit.Color
import org.bukkit.DyeColor
import org.bukkit.Location
import org.bukkit.Material
import org.bukkit.entity.BlockDisplay
import org.bukkit.entity.Display
import org.bukkit.util.Transformation
import org.joml.Quaternionf
import org.joml.Vector3f

/**
 * Outlines the block each point of a watched route was clicked on, seen by editors: `editor.point-block`, or
 * `editor.too-far-block` where a leg through the point is too long for the pathfinder (the hologram names its length),
 * glowing through the terrain while `editor.mark-glow` is on. Each outline is a block display only editors see, a little
 * larger than the block it covers.
 */
internal class WaypointGlow(
    private val plugin: NpcsPlugin,
    private val file: NpcFile,
    private val selection: NpcSelection,
    private val settings: EditorSettings,
) : BackgroundTask {
    private class Box(val display: BlockDisplay, var tooFar: Boolean)

    private val boxes = HashMap<Location, Box>()
    private val shownTo = HashMap<UUID, MutableSet<BlockDisplay>>()

    override suspend fun run() = try {
        everyTicks(PERIOD_TICKS) { refresh() }
    } finally {
        boxes.values.forEach { it.display.remove() }
        boxes.clear()
        shownTo.clear()
    }

    private fun refresh() {
        val planned = plan()
        boxes.keys.filterNot(planned::containsKey).forEach { boxes.remove(it)?.display?.remove() }
        planned.forEach { (cell, tooFar) ->
            val box = boxes[cell]
            when {
                // A display that is not persistent is gone once its chunk unloads
                box == null || box.display.isDead -> boxes[cell] = Box(spawn(cell, tooFar), tooFar)
                box.tooFar != tooFar -> {
                    box.display.block = blockOf(tooFar).createBlockData()
                    box.display.glowColorOverride = colourOf(blockOf(tooFar))
                    box.tooFar = tooFar
                }
            }
        }
        updateVisibility()
    }

    /** The cells to outline, each flagged when a leg too long for the pathfinder goes through its point. */
    private fun plan(): Map<Location, Boolean> {
        val cells = HashMap<Location, Boolean>()
        selection.watched().forEach { npc ->
            val route = file.waypoints(npc.id)
            val warnings = RouteWarnings.of(npc, route)
            route.forEachIndexed { index, point ->
                val location = point.toLocation() ?: return@forEachIndexed
                // The point stands on the block clicked, one below it
                val cell = Location(location.world, floor(location.x), floor(location.y) - 1, floor(location.z))
                cells[cell] = cells[cell] == true || warnings.distanceOf(index + 1) != null
            }
        }
        return cells
    }

    private fun spawn(cell: Location, tooFar: Boolean) = cell.world.spawn(cell, BlockDisplay::class.java) {
        it.isPersistent = false
        it.isVisibleByDefault = false
        it.block = blockOf(tooFar).createBlockData()
        it.transformation = Transformation(Vector3f(-GROWTH / 2), Quaternionf(), Vector3f(1 + GROWTH), Quaternionf())
        it.brightness = Display.Brightness(15, 15)
        it.isGlowing = settings.markGlow
        it.glowColorOverride = colourOf(blockOf(tooFar))
    }

    private fun blockOf(tooFar: Boolean) = if (tooFar) settings.tooFarBlock else settings.pointBlock

    /** The colour of the dye [block] is made with, white for a block made with none. */
    private fun colourOf(block: Material): Color = DyeColor.entries.firstOrNull { block.name.startsWith("${it.name}_") }?.color ?: Color.WHITE

    private fun updateVisibility() {
        val visible = boxes.values.mapTo(HashSet()) { it.display }
        val editors = selection.editors().toSet()
        VersatiaEngine.onlinePlayers.forEach { player ->
            val shown = shownTo.getOrPut(player.uniqueId, ::HashSet)
            val target = if (player in editors) visible else emptySet()
            (target - shown).forEach { player.showEntity(plugin, it) }
            (shown - target).forEach { player.hideEntity(plugin, it) }
            shown.retainAll(target)
            shown += target
        }
        shownTo.keys.retainAll(VersatiaEngine.onlinePlayers.mapTo(HashSet()) { it.uniqueId })
    }

    private companion object {
        const val PERIOD_TICKS = 10L
        const val GROWTH = 0.02f
    }
}
