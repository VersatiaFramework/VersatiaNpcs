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

    /** The node the player is at; null for the conditions of `start`, asked before any node. */
    val node: String?

    /** The id of the choice the player sees or picked; null for the actions of a node and the conditions of `start`. */
    val choice: String?
}

internal data class TalkAt(
    override val player: Player,
    override val npc: NPC,
    override val dialogue: String,
    override val node: String?,
    override val choice: String?,
    /** Whose progress the conversation uses: the player, or the character they play. */
    val owner: UUID,
) : Talk
