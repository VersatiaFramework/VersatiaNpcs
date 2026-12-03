package dev.versatia.npcs.event

import net.citizensnpcs.api.npc.NPC
import net.kyori.adventure.text.Component
import org.bukkit.entity.Player
import org.bukkit.event.Cancellable
import org.bukkit.event.Event
import org.bukkit.event.HandlerList

/**
 * A dialogue event another plugin may [deny], such as a combat tag or a rule of a server: what it announces does not
 * happen, and the player reads [reason], a whole sentence from the denying plugin's messages, or VersatiaNpcs' own
 * sentence when a plugin cancels the event without one. All events: docs/events.md.
 */
abstract class DeniableDialogueEvent : Event(), Cancellable {
    private var cancelled = false

    /** Why it was denied; null while it is not, or when a plugin cancelled it without a reason. */
    var reason: Component? = null
        private set

    fun deny(reason: Component) {
        this.reason = reason
        cancelled = true
    }

    override fun isCancelled() = cancelled

    override fun setCancelled(cancel: Boolean) {
        cancelled = cancel
        if (!cancel) reason = null
    }
}

/**
 * Before [player] starts talking to [npc] in [dialogue], the id of its file, at [node], where their last checkpoint with
 * [npc] or the dialogue's `start` leads. Denied, no window opens and the player reads the reason.
 */
class DialogueStartEvent(val player: Player, val npc: NPC, val dialogue: String, val node: String) : DeniableDialogueEvent() {
    override fun getHandlers() = handlerList

    companion object {
        private val handlerList = HandlerList()

        @JvmStatic
        fun getHandlerList() = handlerList
    }
}

/**
 * Before the actions of [choice] of [node] run, once [player] clicked it and none of its actions refused. Denied, nothing
 * of the choice happens, the window shows [node] again and the player reads the reason.
 */
class DialogueChooseEvent(val player: Player, val npc: NPC, val dialogue: String, val node: String, val choice: String) :
    DeniableDialogueEvent() {
    override fun getHandlers() = handlerList

    companion object {
        private val handlerList = HandlerList()

        @JvmStatic
        fun getHandlerList() = handlerList
    }
}

/** After the actions of [choice] of [node] ran: [next] is the node it leads to, null when the conversation ends with it. */
class DialogueChoiceMadeEvent(val player: Player, val npc: NPC, val dialogue: String, val node: String, val choice: String, val next: String?) :
    Event() {
    override fun getHandlers() = handlerList

    companion object {
        private val handlerList = HandlerList()

        @JvmStatic
        fun getHandlerList() = handlerList
    }
}

/** After the conversation of [player] with [npc] in [dialogue] ended at [node], the last node shown, for [cause]. */
class DialogueEndedEvent(val player: Player, val npc: NPC, val dialogue: String, val node: String, val cause: Cause) : Event() {
    enum class Cause {
        /** A choice leading to no node. */
        CHOICE,

        /**
         * The window's button, or Escape, which the server learns of only when the player next talks to an NPC; also a
         * click after the player came to use other progress (another character), or after a plugin forgot theirs.
         */
        CLOSED,

        /** The player left the server. */
        LEFT,

        /** VersatiaNpcs reloaded or stopped, which closes every window. */
        INTERRUPTED,

        /** An action, a condition or a text failed; the log says why. */
        FAILED,
    }

    override fun getHandlers() = handlerList

    companion object {
        private val handlerList = HandlerList()

        @JvmStatic
        fun getHandlerList() = handlerList
    }
}
