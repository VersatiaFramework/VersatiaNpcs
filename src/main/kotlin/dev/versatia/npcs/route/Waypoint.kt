package dev.versatia.npcs.route

import dev.versatia.VersatiaEngine
import dev.versatia.worldOrNull
import org.bukkit.Location

/** A point of an NPC's patrol, where it walks to before heading for the next one. */
internal data class Waypoint(val world: String, val x: Double, val y: Double, val z: Double) {
    /** The point in its world, null while that world is not loaded. */
    fun toLocation() = VersatiaEngine.worldOrNull(world)?.let { Location(it, x, y, z) }

    fun toMap() = mapOf("world" to world, "x" to x, "y" to y, "z" to z)

    companion object {
        fun of(location: Location) = Waypoint(location.world.name, location.x, location.y, location.z)

        /** The point stored in [raw], null when a value is missing. */
        fun read(raw: Map<*, *>): Waypoint? {
            val world = raw["world"] as? String ?: return null
            val x = (raw["x"] as? Number)?.toDouble() ?: return null
            val y = (raw["y"] as? Number)?.toDouble() ?: return null
            val z = (raw["z"] as? Number)?.toDouble() ?: return null
            return Waypoint(world, x, y, z)
        }
    }
}

/** Why a point did not join a route. */
internal enum class WaypointChange { DONE, OUT_OF_RANGE, OTHER_WORLD }
