package dev.versatia.npcs.dialogue

import dev.versatia.Phase
import dev.versatia.di.LocalBean
import dev.versatia.lifecycle.AutoInvoke
import dev.versatia.npcs.NpcsPlugin
import dev.versatia.npcs.route.NpcFile
import dev.versatia.text.Text
import dev.versatia.util.config.ConfigurationValueException
import java.util.logging.Logger
import net.citizensnpcs.api.CitizensAPI
import net.citizensnpcs.api.npc.NPC
import org.bukkit.event.EventHandler
import org.bukkit.event.Listener
import org.bukkit.event.server.ServerLoadEvent

/**
 * The dialogues of the dialogues folder, read once the server has started, when every plugin has registered its actions
 * and conditions and added its server tags, again at every reload, which a mistake fails, and whenever a file changed
 * before a conversation opens ([refresh]); a failed read keeps the dialogues read before, and at the server's start
 * leaves none. Their texts may use the arguments `player` and `npc` and the server's tags, such as `<npc:4>`. Without
 * VersatiaModule-Database, which keeps the players' progress, no dialogue is read. Server thread only.
 */
@LocalBean
internal class DialogueBook(
    private val plugin: NpcsPlugin,
    private val text: Text,
    private val file: NpcFile,
    private val logger: Logger,
    val progress: DialogueProgress = NoProgress,
) : Listener {
    private val folder = plugin.dataFolder.resolve(DialogueFiles.FOLDER)
    private var dialogues = emptyMap<String, Dialogue>()
    private var byNumber = emptyMap<Int, Dialogue>()
    private var byName = emptyMap<String, Dialogue>()
    private var started = false
    private var stamp = emptyList<DialogueFiles.Stamp>()
    private var checked = 0L

    /** Why the files failed the last time they were read, while they still do. */
    var failure: String? = null
        private set

    /** What other plugins add besides the built-in actions and conditions. */
    var vocabulary = DialogueVocabulary.EMPTY

    val ids get() = dialogues.keys

    operator fun get(id: String) = dialogues[id]

    /** The dialogue [npc] speaks: the one npcs.yml assigns it, else the one whose `npcs:` names it ([fileDialogueOf]). */
    fun dialogueOf(npc: NPC) = file.dialogue(npc.id)?.let(dialogues::get) ?: fileDialogueOf(npc)

    /** The dialogue whose `npcs:` names [npc], by its number, else by its name. */
    fun fileDialogueOf(npc: NPC) = byNumber[npc.id] ?: byName[npc.name]

    @AutoInvoke(Phase.PLUGIN_RELOAD_OR_START)
    fun reload() {
        if (started) readOrFail()
    }

    /** Reads the dialogues again when a file of the folder changed since they were read, checking at most once a second. */
    fun refresh() {
        val now = System.currentTimeMillis()
        if (!started || progress == NoProgress || now - checked < REFRESH_MS) return
        checked = now
        if (DialogueFiles.stamp(folder) == stamp) return
        try {
            readOrFail()
            logger.info("Read the dialogues again, as their files changed")
        } catch (e: ConfigurationValueException) {
            logger.severe(e.message)
        }
    }

    /** Reads the dialogues again once the server has started, as a plugin registers what they may name; a mistake is logged. */
    fun readAgain() {
        if (!started) return
        try {
            readOrFail()
        } catch (e: ConfigurationValueException) {
            logger.severe(e.message)
        }
    }

    @EventHandler
    fun onServerLoad(event: ServerLoadEvent) {
        started = true
        readAgain()
    }

    private fun readOrFail() = try {
        read()
        failure = null
    } catch (e: ConfigurationValueException) {
        failure = e.message
        throw e
    }

    private fun read() {
        if (progress == NoProgress) {
            if (DialogueFiles.any(folder)) logger.warning("Dialogues need VersatiaModule-Database, which keeps where each player is in them; without it NPCs say nothing")
            return
        }
        // A file that fails is read again once it changes, not at every conversation
        stamp = DialogueFiles.stamp(folder)
        val read = DialogueFiles.read(folder, DialogueReader(vocabulary, ::checkText))
        val (numbers, names) = DialogueFiles.speakers(read.values)
        dialogues = read
        byNumber = numbers
        byName = names
        for (dialogue in dialogues.values) {
            if (dialogue.unreachable.isEmpty()) continue
            logger.warning("${DialogueFiles.path(dialogue)}: nothing leads to the nodes ${dialogue.unreachable.joinToString()}")
        }
        for (npc in CitizensAPI.getNPCRegistry()) {
            val id = file.dialogue(npc.id) ?: continue
            val named = fileDialogueOf(npc)
            when {
                id !in dialogues -> logger.warning(
                    "The NPC ${npc.id} speaks the dialogue \"$id\", which ${DialogueFiles.FOLDER}/ does not hold, so it " +
                        (named?.let { "speaks \"${DialogueFiles.path(it)}\", whose npcs: names it" } ?: "says nothing"),
                )
                named != null && named.id != id -> logger.warning(
                    "The NPC ${npc.id} speaks \"$id\", as npcs.yml says, not \"${DialogueFiles.path(named)}\", whose npcs: names it; " +
                        "remove one of them: /npcs dialogue clear, or the NPC from npcs:",
                )
            }
        }
    }

    private fun checkText(input: String) {
        val unknown = text.argumentNames(input) - ARGUMENTS
        require(unknown.isEmpty()) { "{${unknown.first()}} is no argument of a dialogue; the arguments are: ${ARGUMENTS.joinToString()}" }
        text.check(input)
    }

    companion object {
        val ARGUMENTS = listOf("player", "npc")
        const val REFRESH_MS = 1000L
    }
}
