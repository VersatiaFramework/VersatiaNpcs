package dev.versatia.npcs.dialogue

import java.util.UUID
import net.citizensnpcs.api.npc.NPC
import org.bukkit.entity.Player

/** A conversation where an action or a condition is asked: who talks to which NPC, in which dialogue, at which node and choice. */
interface Talk {
    val player: Player
    val npc: NPC

    /** The dialogue's id, its path under `dialogues/` without `.yml`: `talmeria/guard`. */
    val dialogue: String

    /** The node the player is at, or opens; null for the conditions of `start`, asked before any node. */
    val node: String?

    /** The id of the choice the player sees or picked; null for the actions of a node, of `on-open` and the conditions of `start`. */
    val choice: String?

    /**
     * What the checks of one list of actions share under [key], a key of your plugin's own, such as the class of what
     * it holds: [start] makes it at the first check asking for [key], and each later check of the same actions gets it as
     * the checks before left it. A check that passes records there what its action will change, the items it takes or
     * gives, so the next check sees the inventory as it will be. Every list is checked anew: the actions of a node, of
     * `on-open`, and of each choice, when the window shows it and when it is clicked.
     */
    fun <T : Any> plan(key: Any, start: () -> T): T
}

internal data class TalkAt(
    override val player: Player,
    override val npc: NPC,
    override val dialogue: String,
    override val node: String?,
    override val choice: String?,
    /** Whose progress the conversation uses: the player, or the character they play. */
    val owner: UUID,
) : Talk {
    private val plans = HashMap<Any, Any>()

    @Suppress("UNCHECKED_CAST")
    override fun <T : Any> plan(key: Any, start: () -> T) = plans.getOrPut(key, start) as T
}
