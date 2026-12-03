package dev.versatia.npcs.dialogue

import dev.versatia.di.ExposePrototype
import dev.versatia.di.LocalBean
import dev.versatia.text.ArgumentTag
import dev.versatia.text.Text
import java.util.UUID
import net.citizensnpcs.api.npc.NPC
import org.bukkit.entity.Player
import org.bukkit.plugin.Plugin

/**
 * The actions, conditions and tags plugins add to dialogues, each with the plugin that added it, and the plugin deciding
 * whose progress a player uses. A change after the server started reads the dialogues again; what a stopped plugin added
 * goes, and a dialogue still naming it fails where it is used, until it is read again. Server thread only.
 */
@LocalBean
internal class DialogueRegistry(private val book: DialogueBook, private val text: Text) {
    private class Entry<T>(val plugin: Plugin, val value: T)

    private val actions = LinkedHashMap<String, Entry<DialogueAction<*>>>()
    private val conditions = LinkedHashMap<String, Entry<DialogueCondition<*>>>()
    private val tags = HashMap<String, Entry<ArgumentTag>>()
    private var owner: Entry<(Player) -> UUID?>? = null

    fun action(plugin: Plugin, name: String, action: DialogueAction<*>) {
        claim(actions, plugin, name, "action", DialogueReader.ACTIONS_BUILT_IN)
        actions[name] = Entry(plugin, action)
        changed()
    }

    fun condition(plugin: Plugin, name: String, condition: DialogueCondition<*>) {
        claim(conditions, plugin, name, "condition", DialogueReader.CONDITIONS_BUILT_IN)
        conditions[name] = Entry(plugin, condition)
        changed()
    }

    // Text cannot drop a tag, so each name gets one tag there, which asks the plugin holding the name now
    fun tag(plugin: Plugin, name: String, tag: ArgumentTag) {
        claim(tags, plugin, name, "tag", listOf(DialogueBook.NPC_TAG))
        if (name !in tags) text.tag(name) { arguments, context, values ->
            val entry = tags[name] ?: throw IllegalStateException("<$name> belongs to a plugin that has stopped")
            entry.value.resolve(arguments, context, values)
        }
        tags[name] = Entry(plugin, tag)
        changed()
    }

    fun owner(plugin: Plugin, owner: (Player) -> UUID?) {
        val holder = this.owner?.plugin
        require(holder == null || holder == plugin) { "Whose progress a player uses in dialogues is decided by \"${holder?.name}\"; only one plugin decides it" }
        this.owner = Entry(plugin, owner)
    }

    /** Whose progress [player] uses: theirs, or what the plugin deciding it says; null keeps them from talking. */
    fun ownerOf(player: Player): UUID? {
        val entry = owner ?: return player.uniqueId
        return entry.value(player)
    }

    fun dropAllOf(plugin: Plugin) {
        actions.values.removeIf { it.plugin == plugin }
        conditions.values.removeIf { it.plugin == plugin }
        tags.values.removeIf { it.plugin == plugin }
        if (owner?.plugin == plugin) owner = null
        // Not read again: the server may be stopping, and the next reload names what is missing
        book.vocabulary = vocabulary()
    }

    private fun changed() {
        book.vocabulary = vocabulary()
        book.readAgain()
    }

    private fun vocabulary() = DialogueVocabulary(actions.mapValues { owned(it.value) }, conditions.mapValues { owned(it.value) })

    private fun <T> owned(entry: Entry<T>) = Owned(entry.value, entry.plugin.name) { entry.plugin.isEnabled }

    private fun <T> claim(names: Map<String, Entry<T>>, plugin: Plugin, name: String, what: String, builtIn: List<String>) {
        require(DialogueReader.NAME.matches(name)) { "\"$name\" cannot name a dialogue $what: ${DialogueReader.NAMING}" }
        require(name !in builtIn) { "\"$name\" is a dialogue $what of VersatiaNpcs itself; register yours under another name" }
        val holder = names[name]?.plugin
        require(holder == null || holder == plugin) { "The dialogue $what \"$name\" is registered by \"${holder?.name}\"; register yours under another name" }
    }
}

/** The [Dialogues] of one consuming [plugin]: what it registers is its own, and goes when it stops. */
@ExposePrototype
internal class DialoguesImpl(private val plugin: Plugin, private val registry: DialogueRegistry, private val conversations: Conversations) :
    Dialogues, AutoCloseable {
    override fun <T : Any> action(name: String, action: DialogueAction<T>) = registry.action(plugin, name, action)

    override fun <T : Any> condition(name: String, condition: DialogueCondition<T>) = registry.condition(plugin, name, condition)

    override fun tag(name: String, tag: ArgumentTag) = registry.tag(plugin, name, tag)

    override fun owner(owner: (Player) -> UUID?) = registry.owner(plugin, owner)

    override fun forget(account: UUID, owner: UUID) = conversations.forget(account, owner)

    override fun open(player: Player, npc: NPC) = conversations.open(player, npc)

    override fun close() = registry.dropAllOf(plugin)
}
