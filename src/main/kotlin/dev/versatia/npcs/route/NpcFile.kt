package dev.versatia.npcs.route

import dev.versatia.Phase
import dev.versatia.di.LocalBean
import dev.versatia.lifecycle.AutoInvoke
import dev.versatia.npcs.NpcsPlugin
import dev.versatia.npcs.skin.ChosenSkin
import dev.versatia.task.PluginScope
import java.util.logging.Level
import java.util.logging.Logger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.bukkit.Location
import org.bukkit.configuration.file.YamlConfiguration

/**
 * npcs.yml of the data folder: per Citizens NPC, by its number, the points of its patrol, the skin chosen for it and the
 * dialogue it speaks. A
 * file that does not parse fails the start or the reload, keeping what was read before. Every change is written at
 * once, off the server thread. Server thread only.
 */
@LocalBean
internal class NpcFile(plugin: NpcsPlugin, private val scope: PluginScope, private val logger: Logger) {
    private val file = plugin.dataFolder.resolve(FILE)
    private val writing = Mutex()
    private var yaml = YamlConfiguration()

    /** Reads the file again; [dev.versatia.npcs.patrol.NpcPatrols] calls it at start and at every reload. */
    fun load() {
        yaml = if (file.exists()) YamlConfiguration().apply { loadFromString(file.readText()) } else YamlConfiguration()
    }

    fun waypoints(npc: Int): List<Waypoint> = yaml.getMapList(waypointsOf(npc)).mapNotNull(Waypoint::read)

    fun add(npc: Int, location: Location) = insert(npc, waypoints(npc).size + 1, location)

    /** Puts a point at [location] as the [position]th of the route (1 to one past its last), moving the later ones on. */
    fun insert(npc: Int, position: Int, location: Location): WaypointChange {
        val route = waypoints(npc)
        if (position !in 1..route.size + 1) return WaypointChange.OUT_OF_RANGE
        if (route.any { it.world != location.world.name }) return WaypointChange.OTHER_WORLD
        write(npc, route.subList(0, position - 1) + Waypoint.of(location) + route.subList(position - 1, route.size))
        return WaypointChange.DONE
    }

    fun move(npc: Int, position: Int, location: Location): WaypointChange {
        val route = waypoints(npc)
        if (position !in 1..route.size) return WaypointChange.OUT_OF_RANGE
        if (route.any { it.world != location.world.name }) return WaypointChange.OTHER_WORLD
        write(npc, route.mapIndexed { index, point -> if (index == position - 1) Waypoint.of(location) else point })
        return WaypointChange.DONE
    }

    fun remove(npc: Int, position: Int): Boolean {
        val route = waypoints(npc)
        if (position !in 1..route.size) return false
        write(npc, route.filterIndexed { index, _ -> index != position - 1 })
        return true
    }

    fun clear(npc: Int) = write(npc, emptyList())

    fun skin(npc: Int) = yaml.getConfigurationSection(skinOf(npc))?.let(ChosenSkin::read)

    fun setSkin(npc: Int, skin: ChosenSkin?) {
        yaml.set(skinOf(npc), skin?.toMap())
        save()
    }

    /** The id of the dialogue [npc] speaks, when it speaks one. */
    fun dialogue(npc: Int): String? = yaml.getString(dialogueOf(npc))

    fun setDialogue(npc: Int, dialogue: String?) {
        yaml.set(dialogueOf(npc), dialogue)
        save()
    }

    /** Forgets everything about an NPC that is no more. */
    fun forget(npc: Int) {
        if (!yaml.contains("npcs.$npc")) return
        yaml.set("npcs.$npc", null)
        save()
    }

    private fun write(npc: Int, route: List<Waypoint>) {
        yaml.set(waypointsOf(npc), route.map(Waypoint::toMap).ifEmpty { null })
        save()
    }

    private fun save() {
        val text = yaml.saveToString()
        scope.launch {
            writing.withLock {
                runCatching { withContext(Dispatchers.IO) { file.parentFile.mkdirs(); file.writeText(text) } }
                    .onFailure { logger.log(Level.SEVERE, "Could not write \"$file\"", it) }
            }
        }
    }

    private fun waypointsOf(npc: Int) = "npcs.$npc.patrol"

    private fun skinOf(npc: Int) = "npcs.$npc.skin"

    private fun dialogueOf(npc: Int) = "npcs.$npc.dialogue"

    private companion object {
        const val FILE = "npcs.yml"
    }
}
