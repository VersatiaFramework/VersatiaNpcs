package dev.versatia.npcs.dialogue

import dev.versatia.Phase
import dev.versatia.VersatiaEngine
import dev.versatia.di.LocalBean
import dev.versatia.lifecycle.AutoInvoke
import dev.versatia.messages.Messages
import dev.versatia.npcs.editor.EditorTool
import dev.versatia.npcs.editor.NpcEditor
import dev.versatia.npcs.editor.NpcSelection
import dev.versatia.npcs.event.DeniableDialogueEvent
import dev.versatia.npcs.event.DialogueChoiceMadeEvent
import dev.versatia.npcs.event.DialogueChooseEvent
import dev.versatia.npcs.event.DialogueEndedEvent
import dev.versatia.npcs.event.DialogueStartEvent
import dev.versatia.playerOrNull
import dev.versatia.task.PluginScope
import dev.versatia.text.Text
import dev.versatia.text.arg
import io.papermc.paper.dialog.Dialog
import io.papermc.paper.registry.data.dialog.ActionButton
import io.papermc.paper.registry.data.dialog.DialogBase
import io.papermc.paper.registry.data.dialog.action.DialogAction
import io.papermc.paper.registry.data.dialog.body.DialogBody
import io.papermc.paper.registry.data.dialog.type.DialogType
import java.util.UUID
import java.util.logging.Level
import java.util.logging.Logger
import kotlinx.coroutines.launch
import net.citizensnpcs.api.event.NPCRightClickEvent
import net.citizensnpcs.api.npc.NPC
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.event.ClickCallback
import net.kyori.adventure.text.event.ClickEvent
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.Listener
import org.bukkit.event.player.PlayerQuitEvent

/**
 * Conversations with NPCs. A right click on an NPC that speaks a dialogue opens it at the node the last checkpoint of
 * the player's owner with that NPC names, or where its `start` leads, and runs the dialogue's `on-open` actions; a builder
 * reads why the dialogue files fail while they do. A node runs its actions, then shows in a window: the NPC's name,
 * the node's text and the choices whose gates open, each with the reasons its actions give for refusing under it. A
 * click on a choice that nothing refuses decides where its `next` leads, runs its actions and opens that node; a choice
 * leading nowhere ends the conversation. Only the last window shown to a player answers a click. Fires the events of
 * `dev.versatia.npcs.event`. Server thread only.
 */
@LocalBean
internal class Conversations(
    private val book: DialogueBook,
    private val registry: DialogueRegistry,
    private val editor: NpcEditor,
    private val tool: EditorTool,
    private val text: Text,
    private val messages: Messages,
    private val scope: PluginScope,
    private val logger: Logger,
) : Listener {
    private class Open(val dialogue: Dialogue, val npc: NPC, val owner: UUID, val node: String, val serial: Long)

    private val progress get() = book.progress
    private val open = HashMap<UUID, Open>()
    private var serial = 0L

    @EventHandler(ignoreCancelled = true)
    fun onRightClick(event: NPCRightClickEvent) {
        val player = event.clicker
        // A builder holding the tool selects the NPC instead
        if (!editor.isEditing(player) || !tool.isTool(player.inventory.itemInMainHand)) open(player, event.npc)
    }

    @EventHandler
    fun onQuit(event: PlayerQuitEvent) = end(event.player, DialogueEndedEvent.Cause.LEFT)

    /** Starts the conversation of [npc] with [player]; false when it speaks no dialogue, or it did not start. */
    fun open(player: Player, npc: NPC): Boolean {
        book.refresh()
        book.failure?.takeIf { player.hasPermission(NpcSelection.PERMISSION) }?.let { messages["dialogue.files-failed"].send(player, arg("error", it)) }
        val dialogue = book.dialogueOf(npc) ?: return false
        // A window left with Escape tells the server nothing: that conversation ends now
        end(player, DialogueEndedEvent.Cause.CLOSED)
        return guarded(player, npc, dialogue) {
            val owner = registry.ownerOf(player) ?: return@guarded false.also { messages["dialogue.nobody"].send(player, arg("npc", npc.name)) }
            val saved = progress.place(player, owner, dialogue.id, npc.id)?.takeIf { it in dialogue.nodes }
            val node = saved ?: lead(dialogue.start, TalkAt(player, npc, dialogue.id, null, null, owner))
            if (denied(DialogueStartEvent(player, npc, dialogue.id, node), player, npc)) return@guarded false
            perform(dialogue.onOpen, TalkAt(player, npc, dialogue.id, node, null, owner), node)
            if (player.isOnline) enter(player, npc, dialogue, owner, node)
            true
        } ?: false
    }

    /** Forgets the progress of [owner], a character of [account] that is no more, ending the conversation it holds. */
    fun forget(account: UUID, owner: UUID) {
        if (open[account]?.owner == owner) VersatiaEngine.playerOrNull(account)?.let { end(it, DialogueEndedEvent.Cause.CLOSED, close = true) }
        progress.forget(account, owner)
    }

    /** Ends every conversation, closing the windows, whose clicks would reach dialogues read before. */
    @AutoInvoke(Phase.PLUGIN_RELOAD_ONLY)
    fun endAll() {
        for (id in open.keys.toList()) VersatiaEngine.playerOrNull(id)?.let { end(it, DialogueEndedEvent.Cause.INTERRUPTED, close = true) }
        open.clear()
    }

    @AutoInvoke(Phase.PLUGIN_STOP)
    fun stop() = endAll()

    private fun enter(player: Player, npc: NPC, dialogue: Dialogue, owner: UUID, id: String) {
        val node = dialogue.nodes.getValue(id)
        perform(node.actions, TalkAt(player, npc, dialogue.id, id, null, owner), null)
        if (player.isOnline) show(player, npc, dialogue, owner, node)
    }

    /** Runs [effects] when none refuses, else tells the player every reason; [next] is the node a bare checkpoint names. */
    private fun perform(effects: List<Effect>, talk: TalkAt, next: String?) {
        val reasons = effects.mapNotNull { refusal(it, talk) }
        if (reasons.isEmpty()) effects.forEach { run(it, talk, next) } else reasons.forEach(talk.player::sendMessage)
    }

    private fun show(player: Player, npc: NPC, dialogue: Dialogue, owner: UUID, node: DialogueNode) {
        val shown = ++serial
        open[player.uniqueId] = Open(dialogue, npc, owner, node.id, shown)
        val arguments = arrayOf(arg("player", player), arg("npc", npc.entity))
        val body = mutableListOf<DialogBody>(DialogBody.plainMessage(text.parse(node.text, *arguments), WIDTH))
        for (choice in node.choices) {
            val talk = TalkAt(player, npc, dialogue.id, node.id, choice.id, owner)
            if (!opens(choice.gate, talk)) continue
            val reasons = choice.actions.mapNotNull { refusal(it, talk) }
            val line = messages[if (reasons.isEmpty()) "dialogue.choice" else "dialogue.choice-blocked"].get(arg("choice", text.parse(choice.text, *arguments)))
            val click = ClickEvent.callback({ scope.launch { clicked(player, shown, node, choice) } }, ONCE)
            body += DialogBody.plainMessage(line.clickEvent(click), WIDTH)
            reasons.forEach { body += DialogBody.plainMessage(messages["dialogue.reason"].get(arg("reason", it)), WIDTH) }
        }
        val close = ActionButton.builder(messages["dialogue.close"].get())
            .action(DialogAction.customClick({ _, _ -> scope.launch { if (open[player.uniqueId]?.serial == shown) end(player, DialogueEndedEvent.Cause.CLOSED) } }, ONCE))
            .build()
        player.showDialog(Dialog.create { it.empty().base(DialogBase.builder(Component.text(npc.name)).body(body).build()).type(DialogType.notice(close)) })
    }

    private fun clicked(player: Player, shown: Long, node: DialogueNode, choice: Choice) {
        val current = open[player.uniqueId]?.takeIf { it.serial == shown } ?: return
        val (dialogue, npc, owner) = Triple(current.dialogue, current.npc, current.owner)
        guarded<Unit>(player, npc, dialogue) {
            // A player who plays another character since the window opened talks no more for the one before
            if (registry.ownerOf(player) != owner) return@guarded end(player, DialogueEndedEvent.Cause.CLOSED, close = true)
            val talk = TalkAt(player, npc, dialogue.id, node.id, choice.id, owner)
            // What the window showed may have changed since, or a plugin denies: show the node as it is now
            if (!opens(choice.gate, talk) || choice.actions.any { refusal(it, talk) != null } ||
                denied(DialogueChooseEvent(player, npc, dialogue.id, node.id, choice.id), player, npc)
            ) return@guarded show(player, npc, dialogue, owner, node)
            val next = choice.next?.let { lead(it, talk) }
            choice.actions.forEach { run(it, talk, next) }
            DialogueChoiceMadeEvent(player, npc, dialogue.id, node.id, choice.id, next).callEvent()
            when {
                next == null -> end(player, DialogueEndedEvent.Cause.CHOICE)
                player.isOnline -> enter(player, npc, dialogue, owner, next)
            }
        }
    }

    /** Ends the conversation of [player], if any, closing its window when [close]. */
    private fun end(player: Player, cause: DialogueEndedEvent.Cause, close: Boolean = false) {
        val ended = open.remove(player.uniqueId) ?: return
        if (close) player.closeDialog()
        DialogueEndedEvent(player, ended.npc, ended.dialogue.id, ended.node, cause).callEvent()
    }

    /** Calls [event]; when it is denied, [player] reads its reason, or VersatiaNpcs' own sentence. */
    private fun denied(event: DeniableDialogueEvent, player: Player, npc: NPC): Boolean {
        if (event.callEvent()) return false
        player.sendMessage(event.reason ?: messages["dialogue.denied"].get(arg("npc", npc.name)))
        return true
    }

    private fun lead(route: Route, talk: TalkAt) = route.branches.first { opens(it.gate, talk) }.node

    private fun opens(gate: Gate, talk: TalkAt) = gate.all.all { holds(it, talk) } && gate.none.none { holds(it, talk) }

    private fun holds(check: Check, talk: TalkAt) = when (check) {
        is Check.Npc -> talk.npc.id in check.ids
        is Check.Flag -> check.names.all { progress.has(talk.player, talk.owner, talk.dialogue, talk.npc.id, it) }
        is Check.Registered -> check.test(talk)
    }

    private fun refusal(effect: Effect, talk: Talk) = (effect as? Effect.Registered)?.check?.invoke(talk)

    /** Runs [effect]; a checkpoint without a node of its own names [next], the node its choice leads to or `on-open` opens. */
    private fun run(effect: Effect, talk: TalkAt, next: String?) = when (effect) {
        is Effect.Checkpoint -> progress.setPlace(talk.player, talk.owner, talk.dialogue, talk.npc.id, effect.node ?: requireNotNull(next))
        is Effect.Flag -> progress.flag(talk.player, talk.owner, talk.dialogue, talk.npc.id, effect.name)
        is Effect.Registered -> effect.run(talk)
    }

    // A failing action, condition or text ends the conversation: the player reads that the NPC cannot talk, the log why
    private fun <T> guarded(player: Player, npc: NPC, dialogue: Dialogue, block: () -> T): T? = try {
        block()
    } catch (e: RuntimeException) {
        logger.log(Level.SEVERE, "The dialogue \"${dialogue.id}\" of the NPC ${npc.id} failed for ${player.name}", e)
        end(player, DialogueEndedEvent.Cause.FAILED, close = true)
        messages["dialogue.broken"].send(player, arg("npc", npc.name))
        null
    }

    private companion object {
        const val WIDTH = 250
        val ONCE: ClickCallback.Options = ClickCallback.Options.builder().uses(1).build()
    }
}
