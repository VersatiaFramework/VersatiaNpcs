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
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.minimessage.tag.Tag
import org.bukkit.event.EventHandler
import org.bukkit.event.Listener
import org.bukkit.event.server.ServerLoadEvent

/**
 * The dialogues of the dialogues folder, read once the server has started, when every plugin has registered its actions,
 * conditions and tags, and again at every reload, which a mistake fails, keeping the dialogues read before; a mistake
 * at the server's start leaves no dialogue and is logged. Their texts may use the arguments `player` and `npc` and the
 * tag `<npc:4>`, the name of an NPC by its number. Without VersatiaModule-Database, which keeps the players' progress,
 * no dialogue is read. Server thread only.
 */
@LocalBean
internal class DialogueBook(
    private val plugin: NpcsPlugin,
    private val text: Text,
    private val file: NpcFile,
    private val logger: Logger,
    val progress: DialogueProgress = NoProgress,
) : Listener {
    private var dialogues = emptyMap<String, Dialogue>()
    private var started = false

    /** What other plugins add besides the built-in actions and conditions. */
    var vocabulary = DialogueVocabulary.EMPTY

    val ids get() = dialogues.keys

    operator fun get(id: String) = dialogues[id]

    @AutoInvoke(Phase.PLUGIN_START_ONLY)
    fun registerTag() = text.tag(NPC_TAG) { arguments, _, _ ->
        val number = arguments.popOr("<$NPC_TAG> names an NPC by its number: <$NPC_TAG:4>").value()
        val npc = number.toIntOrNull()?.let(CitizensAPI.getNPCRegistry()::getById)
            ?: throw IllegalArgumentException("<$NPC_TAG:$number> names no NPC; Citizens lists them with /npc list")
        Tag.selfClosingInserting(Component.text(npc.name))
    }

    @AutoInvoke(Phase.PLUGIN_RELOAD_OR_START)
    fun reload() {
        if (started) read()
    }

    /** Reads the dialogues again once the server has started, as a plugin registers what they may name; a mistake is logged. */
    fun readAgain() {
        if (!started) return
        try {
            read()
        } catch (e: ConfigurationValueException) {
            logger.severe(e.message)
        }
    }

    @EventHandler
    fun onServerLoad(event: ServerLoadEvent) {
        started = true
        readAgain()
    }

    private fun read() {
        val folder = plugin.dataFolder.resolve(DialogueFiles.FOLDER)
        if (progress == NoProgress) {
            if (DialogueFiles.any(folder)) logger.warning("Dialogues need VersatiaModule-Database, which keeps where each player is in them; without it NPCs say nothing")
            return
        }
        dialogues = DialogueFiles.read(folder, DialogueReader(vocabulary, ::checkText))
        for (dialogue in dialogues.values) {
            if (dialogue.unreachable.isEmpty()) continue
            logger.warning("${DialogueFiles.FOLDER}/${dialogue.id}.yml: nothing leads to the nodes ${dialogue.unreachable.joinToString()}")
        }
        for (npc in CitizensAPI.getNPCRegistry()) {
            val id = file.dialogue(npc.id) ?: continue
            if (id !in dialogues) logger.warning("The NPC ${npc.id} speaks the dialogue \"$id\", which ${DialogueFiles.FOLDER}/ does not hold, so it says nothing")
        }
    }

    private fun checkText(input: String) {
        val unknown = text.argumentNames(input) - ARGUMENTS
        require(unknown.isEmpty()) { "{${unknown.first()}} is no argument of a dialogue; the arguments are: ${ARGUMENTS.joinToString()}" }
        text.check(input)
    }

    companion object {
        val ARGUMENTS = listOf("player", "npc")
        const val NPC_TAG = "npc"
    }
}
