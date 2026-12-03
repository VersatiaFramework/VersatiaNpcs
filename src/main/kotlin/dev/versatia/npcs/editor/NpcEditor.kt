package dev.versatia.npcs.editor

import dev.versatia.Phase
import dev.versatia.VersatiaEngine
import dev.versatia.di.LocalBean
import dev.versatia.lifecycle.AutoInvoke
import dev.versatia.messages.Messages
import dev.versatia.npcs.dialogue.DialogueBook
import dev.versatia.npcs.patrol.NpcPatrols
import dev.versatia.npcs.route.NpcFile
import dev.versatia.npcs.route.Waypoint
import dev.versatia.npcs.route.WaypointChange
import dev.versatia.onlinePlayers
import dev.versatia.text.arg
import java.util.UUID
import kotlin.math.floor
import net.citizensnpcs.api.CitizensAPI
import net.citizensnpcs.api.npc.NPC
import net.citizensnpcs.trait.LookClose
import org.bukkit.FluidCollisionMode
import org.bukkit.Location
import org.bukkit.block.Block
import org.bukkit.entity.Player
import org.bukkit.event.Event
import org.bukkit.event.EventHandler
import org.bukkit.event.EventPriority
import org.bukkit.event.Listener
import org.bukkit.event.block.Action
import org.bukkit.event.block.BlockBreakEvent
import org.bukkit.event.block.BlockDamageEvent
import org.bukkit.event.player.PlayerInteractEntityEvent
import org.bukkit.event.player.PlayerInteractEvent
import org.bukkit.event.player.PlayerJoinEvent
import org.bukkit.event.player.PlayerQuitEvent
import org.bukkit.event.player.PlayerTeleportEvent
import org.bukkit.inventory.EquipmentSlot

/**
 * Editing NPCs, as builders edit regions: `/npcs edit` starts it, with the tool in the main hand, and `/npcs stop` ends
 * it, taking the tool away. A right click on an NPC selects it and shows its menu (on the selected one, drops the
 * selection). A left click on a block with no NPC selected offers to create one there; with one selected, it picks the
 * point of its route standing there (cycling through points sharing the block), and sneaking removes it. A right click
 * on a block acts as the [Mode] says. Clicks beyond the client's reach arrive as clicks into the air, so the block is
 * traced up to `editor.reach` blocks.
 */
@LocalBean
internal class NpcEditor(
    private val tool: EditorTool,
    private val settings: EditorSettings,
    private val selection: NpcSelection,
    private val file: NpcFile,
    private val dialogues: DialogueBook,
    private val patrols: NpcPatrols,
    private val holograms: WaypointHolograms,
    private val messages: Messages,
) : Listener {
    /**
     * What a right click on a block does for the selected NPC: nothing ([NONE], an NPC without a route until the
     * builder chooses), teleport the NPC there ([PLACE]), or edit its route ([ROUTE], where an NPC with a route starts):
     * add a point, or move the picked one there, or drop the pick on the picked point's own block.
     */
    enum class Mode { NONE, ROUTE, PLACE }

    private val editing = HashSet<UUID>()

    /** The mode each builder chose, for the NPC they chose it for. */
    private val modes = HashMap<UUID, Pair<Int, Mode>>()
    private val lastClick = HashMap<UUID, Long>()

    /** Where a builder last offered to create an NPC: `/npcs create` puts it there. */
    private val pending = HashMap<UUID, Location>()

    fun isEditing(player: Player) = player.uniqueId in editing

    /** Starts [player] editing, with the tool in their main hand, and selects [npc] when there is one. */
    fun start(player: Player, npc: NPC?) {
        editing += player.uniqueId
        if (player.inventory.contents.none(tool::isTool)) giveTool(player)
        if (npc == null) return messages["editor.started"].send(player)
        select(player, npc)
    }

    fun stop(player: Player) {
        if (!editing.remove(player.uniqueId)) return messages["editor.not-editing"].send(player)
        leave(player)
        messages["editor.stopped"].send(player)
    }

    @AutoInvoke(Phase.PLUGIN_STOP)
    fun stopAll() {
        for (player in VersatiaEngine.onlinePlayers) if (player.uniqueId in editing) leave(player)
        editing.clear()
    }

    private fun leave(player: Player) {
        deselect(player)
        tool.takeFrom(player)
        pending -= player.uniqueId
    }

    fun select(player: Player, npc: NPC) {
        selection.select(player, npc)
        menu(player, npc)
    }

    fun mode(player: Player, npc: NPC) = modes[player.uniqueId]?.takeIf { it.first == npc.id }?.second
        ?: if (file.waypoints(npc.id).isEmpty()) Mode.NONE else Mode.ROUTE

    fun choose(player: Player, npc: NPC, mode: Mode) {
        modes[player.uniqueId] = npc.id to mode
        messages[if (mode == Mode.PLACE) "editor.mode-place" else "editor.mode-route"].send(player, arg("id", npc.id))
        if (mode == Mode.ROUTE) showBar(player, npc)
    }

    fun deselect(player: Player) {
        selection.clear(player)
        modes -= player.uniqueId
    }

    /** Where `/npcs create` puts a new NPC of [player]: the block they offered it on, else where they stand. */
    fun takePlace(player: Player): Location = pending.remove(player.uniqueId) ?: player.location

    /** True at most once per [CLICK_GAP_MS] for a player, so a held button does not flood the chat. */
    private fun clickAllowed(player: Player): Boolean {
        val now = System.currentTimeMillis()
        if (now < (lastClick[player.uniqueId] ?: 0) + CLICK_GAP_MS) return false
        lastClick[player.uniqueId] = now
        return true
    }

    @EventHandler
    fun onJoin(event: PlayerJoinEvent) = tool.takeFrom(event.player)

    @EventHandler
    fun onQuit(event: PlayerQuitEvent) {
        val id = event.player.uniqueId
        editing -= id
        lastClick -= id
        pending -= id
        modes -= id
    }

    @EventHandler(priority = EventPriority.LOW)
    fun onClickEntity(event: PlayerInteractEntityEvent) {
        if (event.hand != EquipmentSlot.HAND) return
        val player = event.player
        if (!isEditing(player) || !tool.isTool(player.inventory.itemInMainHand)) return
        val npc = CitizensAPI.getNPCRegistry().getNPC(event.rightClicked) ?: return
        event.isCancelled = true
        // The same swing arrives as a click into the air too, which must not act on the NPC just (de)selected
        if (!clickAllowed(player)) return
        if (selection.own(player)?.id == npc.id) {
            deselect(player)
            messages["editor.deselected"].send(player, arg("id", npc.id))
        } else {
            select(player, npc)
        }
    }

    @EventHandler(priority = EventPriority.LOW)
    fun onClick(event: PlayerInteractEvent) {
        // The event comes once for each hand; only the main hand edits
        if (event.hand != EquipmentSlot.HAND || !tool.isTool(event.item)) return
        val player = event.player
        if (!isEditing(player)) return
        event.setUseInteractedBlock(Event.Result.DENY)
        event.setUseItemInHand(Event.Result.DENY)
        if (event.action == Action.PHYSICAL || !clickAllowed(player)) return
        val block = target(player, event.clickedBlock) ?: return messages["editor.out-of-reach"].send(player)
        val npc = selection.of(player)
        val left = event.action == Action.LEFT_CLICK_BLOCK || event.action == Action.LEFT_CLICK_AIR
        when {
            npc == null -> if (left) {
                pending[player.uniqueId] = standingOn(block)
                messages["editor.offer-create"].send(player)
            }
            left -> leftClick(player, npc, block)
            else -> rightClick(player, npc, block)
        }
    }

    /** Picks the point of [npc]'s route on [block], or removes it while [player] sneaks; elsewhere drops the pick. */
    private fun leftClick(player: Player, npc: NPC, block: Block) {
        if (mode(player, npc) != Mode.ROUTE) return
        val stack = pointsOn(npc, block)
        when {
            stack.isEmpty() -> holograms.unpick(npc.id)
            player.isSneaking -> {
                // The picked point when it lies on that block, else the first one there
                val position = holograms.selectedIndex(npc.id)?.takeIf { it in stack } ?: stack.first()
                if (file.remove(npc.id, position)) {
                    holograms.waypointRemoved(npc.id, position)
                    patrols.refresh(npc)
                    messages["route.removed"].send(player, arg("id", npc.id), arg("position", position))
                }
            }
            else -> holograms.cycle(npc.id, stack)
        }
        showBar(player, npc)
    }

    private fun rightClick(player: Player, npc: NPC, block: Block) {
        val location = standingOn(block)
        when (mode(player, npc)) {
            Mode.NONE -> messages["editor.no-mode"].send(player, arg("id", npc.id))
            Mode.PLACE -> {
                npc.teleport(location, PlayerTeleportEvent.TeleportCause.COMMAND)
                CitizensAPI.getNPCRegistry().saveToStore()
                messages["editor.moved"].send(player, arg("id", npc.id))
            }
            Mode.ROUTE -> {
                val picked = holograms.selectedIndex(npc.id)
                when {
                    picked != null && picked in pointsOn(npc, block) -> holograms.unpick(npc.id)
                    picked != null -> if (report(player, npc, picked, file.move(npc.id, picked, location))) holograms.unpick(npc.id)
                    else -> {
                        val position = file.waypoints(npc.id).size + 1
                        if (report(player, npc, position, file.add(npc.id, location))) {
                            messages["route.added"].send(player, arg("id", npc.id), arg("position", position))
                        }
                    }
                }
                showBar(player, npc)
            }
        }
    }

    /** The route of [npc] on [player]'s action bar: its points and the one picked. */
    private fun showBar(player: Player, npc: NPC) {
        val count = arg("count", file.waypoints(npc.id).size)
        val picked = holograms.selectedIndex(npc.id)
        val bar = if (picked == null) messages["editor.bar"].get(arg("id", npc.id), count)
        else messages["editor.bar-picked"].get(arg("id", npc.id), count, arg("position", picked))
        player.sendActionBar(bar)
    }

    /** Tells [player] how a change of the [position]th point of [npc]'s route went; true when it was made. */
    fun report(player: Player, npc: NPC, position: Int, change: WaypointChange): Boolean {
        when (change) {
            WaypointChange.DONE -> patrols.refresh(npc)
            WaypointChange.OUT_OF_RANGE -> messages["route.no-point"].send(player, arg("id", npc.id), arg("position", position))
            WaypointChange.OTHER_WORLD -> messages["route.other-world"].send(player, arg("id", npc.id))
        }
        return change == WaypointChange.DONE
    }

    @EventHandler(ignoreCancelled = true)
    fun onBreak(event: BlockBreakEvent) {
        if (isEditing(event.player) && tool.isTool(event.player.inventory.itemInMainHand)) event.isCancelled = true
    }

    @EventHandler(ignoreCancelled = true)
    fun onDamage(event: BlockDamageEvent) {
        if (isEditing(event.player) && tool.isTool(event.itemInHand)) event.isCancelled = true
    }

    /** The block clicked, or the one under the crosshair within reach when the click went into the air. */
    fun target(player: Player, clicked: Block? = null) = clicked ?: player.getTargetBlockExact(settings.reach, FluidCollisionMode.NEVER)

    /** The NPC under [player]'s crosshair within reach. */
    fun npcInSight(player: Player) = player.getTargetEntity(settings.reach)?.let(CitizensAPI.getNPCRegistry()::getNPC)

    private fun standingOn(block: Block) = block.location.add(0.5, 1.0, 0.5)

    /** The one-based numbers of the points of [npc]'s route standing on [block]. */
    private fun pointsOn(npc: NPC, block: Block): List<Int> {
        val route = file.waypoints(npc.id)
        return route.indices.filter { stands(route[it], block) }.map { it + 1 }
    }

    /** Whether [point] stands on [block] or inside it. */
    private fun stands(point: Waypoint, block: Block): Boolean {
        val location = point.toLocation() ?: return false
        val y = floor(location.y).toInt()
        return location.world == block.world && floor(location.x).toInt() == block.x && floor(location.z).toInt() == block.z &&
            (y == block.y || y == block.y + 1)
    }

    private fun giveTool(player: Player) {
        val inventory = player.inventory
        val held = inventory.itemInMainHand
        inventory.setItemInMainHand(tool.create())
        if (!held.isEmpty) inventory.addItem(held).values.forEach { player.world.dropItem(player.location, it) }
    }

    /** The menu of a selected NPC, each line a click. */
    fun menu(player: Player, npc: NPC) {
        val id = arg("id", npc.id)
        messages["menu.heading"].send(player, id, arg("name", npc.name))
        messages["menu.rename"].send(player, id)
        messages["menu.type"].send(player, id)
        messages[if (npc.getOrAddTrait(LookClose::class.java).isEnabled) "menu.look-on" else "menu.look-off"].send(player, id)
        val skin = file.skin(npc.id)
        if (skin == null) messages["menu.skin-none"].send(player, id) else messages["menu.skin"].send(player, id, arg("skin", skin.toString()))
        val dialogue = file.dialogue(npc.id)
        val named = dialogues.fileDialogueOf(npc)?.id
        when {
            dialogue != null -> messages["menu.dialogue"].send(player, id, arg("dialogue", dialogue))
            named != null -> messages["menu.dialogue-file"].send(player, id, arg("dialogue", named))
            else -> messages["menu.dialogue-none"].send(player, id)
        }
        if (file.waypoints(npc.id).isEmpty()) {
            messages["menu.route-edit"].send(player, id)
            messages["menu.place"].send(player, id)
        } else {
            messages["menu.route-clear"].send(player, id)
        }
        messages["menu.delete"].send(player, id)
        messages["menu.stop"].send(player)
    }

    private companion object {
        const val CLICK_GAP_MS = 500L
    }
}
