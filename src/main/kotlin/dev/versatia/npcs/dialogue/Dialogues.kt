package dev.versatia.npcs.dialogue

import dev.versatia.text.ArgumentTag
import java.util.UUID
import net.citizensnpcs.api.npc.NPC
import org.bukkit.entity.Player

/**
 * The dialogues NPCs speak, from `plugins/VersatiaNpcs/dialogues/`. Inject it: every plugin gets its own, and what it
 * registers goes when it stops. Register in a `PLUGIN_START_ONLY` function, so the dialogues, read once the server has
 * started, find it. A name belongs to one plugin: registering one another plugin registered fails, naming that plugin;
 * registering it again replaces it. Call it on the server thread.
 */
interface Dialogues {
    /** Adds the action [name] (`give: friend_sword`), a word of lower-case letters, digits, `_` and `-`. */
    fun <T : Any> action(name: String, action: DialogueAction<T>)

    /** Adds the condition [name] (`if: {quest: ...}`), a word of lower-case letters, digits, `_` and `-`. */
    fun <T : Any> condition(name: String, condition: DialogueCondition<T>)

    /** Adds the tag `<name:...>` to the texts of dialogues, resolved with the arguments `player` and `npc` in hand. */
    fun tag(name: String, tag: ArgumentTag)

    /**
     * Decides whose progress a player's conversations use: [owner] gives the UUID of the character they play, null while
     * they play none, which keeps them from talking. Without it the progress is the player's. One plugin decides.
     */
    fun owner(owner: (Player) -> UUID?)

    /** Forgets the progress of [owner], a character of the player [account] that is no more, whether they are online or not. */
    fun forget(account: UUID, owner: UUID)

    /** Starts the conversation of [npc] with [player], as a right click does; false when the NPC speaks no dialogue or it did not start. */
    fun open(player: Player, npc: NPC): Boolean
}
