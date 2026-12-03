package dev.versatia.npcs.dialogue

import java.util.UUID
import org.bukkit.entity.Player

/**
 * What a player's conversations left, per owner, the player or a character of theirs, and per dialogue and NPC, so that
 * each NPC speaking one dialogue remembers on its own: the node the conversation goes on at next time and the flags
 * set in it. It lives in the database, so dialogues need VersatiaModule-Database; without it
 * the progress is [NoProgress] and no dialogue is read.
 */
internal interface DialogueProgress {
    fun place(player: Player, owner: UUID, dialogue: String, npc: Int): String?

    fun setPlace(player: Player, owner: UUID, dialogue: String, npc: Int, node: String)

    fun has(player: Player, owner: UUID, dialogue: String, npc: Int, flag: String): Boolean

    fun flag(player: Player, owner: UUID, dialogue: String, npc: Int, flag: String)

    /** Forgets [dialogue] with every NPC for [player] and every character of theirs, so it starts anew. */
    fun reset(player: Player, dialogue: String)

    /** Forgets everything of [owner], a character of [account] that is no more, whether they are online or not. */
    fun forget(account: UUID, owner: UUID)
}

/** Without VersatiaModule-Database: nothing is kept, and dialogues are not read at all. */
internal object NoProgress : DialogueProgress {
    override fun place(player: Player, owner: UUID, dialogue: String, npc: Int) = null

    override fun setPlace(player: Player, owner: UUID, dialogue: String, npc: Int, node: String) = Unit

    override fun has(player: Player, owner: UUID, dialogue: String, npc: Int, flag: String) = false

    override fun flag(player: Player, owner: UUID, dialogue: String, npc: Int, flag: String) = Unit

    override fun reset(player: Player, dialogue: String) = Unit

    override fun forget(account: UUID, owner: UUID) = Unit
}
