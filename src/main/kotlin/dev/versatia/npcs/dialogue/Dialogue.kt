package dev.versatia.npcs.dialogue

import net.kyori.adventure.text.Component

/** A dialogue file as read: where a conversation starts and its nodes by id. */
internal class Dialogue(val id: String, val start: Route, val nodes: Map<String, DialogueNode>) {
    /** Nodes that neither `start`, a `next` nor a `checkpoint` of a node reachable from the start leads to. */
    val unreachable: List<String> = run {
        val reached = LinkedHashSet<String>()
        val waiting = ArrayDeque(start.targets)
        while (waiting.isNotEmpty()) {
            val node = nodes[waiting.removeFirst()] ?: continue
            if (!reached.add(node.id)) continue
            waiting += node.leadsTo
        }
        nodes.keys.filter { it !in reached }
    }
}

internal class DialogueNode(val id: String, val text: String, val actions: List<Effect>, val choices: List<Choice>) {
    val leadsTo get() = checkpoints(actions) + choices.flatMap { it.next?.targets.orEmpty() + checkpoints(it.actions) }

    private fun checkpoints(effects: List<Effect>) = effects.mapNotNull { (it as? Effect.Checkpoint)?.node }
}

/** A choice of a node; without [next] it closes the window. [gate] decides whether the player sees it. */
internal class Choice(val id: String, val text: String, val next: Route?, val gate: Gate, val actions: List<Effect>)

/** Where `start` or a `next` leads: the first branch whose gate opens; the last one always does. */
internal class Route(val branches: List<Branch>) {
    val targets get() = branches.map(Branch::node)
}

internal class Branch(val gate: Gate, val node: String)

/** An `if` whose checks all hold and an `unless` of which none does. */
internal class Gate(val all: List<Check>, val none: List<Check>) {
    val isOpen get() = all.isEmpty() && none.isEmpty()

    companion object {
        val OPEN = Gate(emptyList(), emptyList())
    }
}

internal sealed interface Check {
    /** The player talks to one of these NPCs. */
    data class Npc(val ids: Set<Int>) : Check

    /** The player has every one of these flags in the dialogue. */
    data class Flag(val names: List<String>) : Check

    class Registered(val name: String, val test: (Talk) -> Boolean) : Check
}

internal sealed interface Effect {
    /** The next conversation starts at [node]; null in a choice means the node the choice leads to. */
    data class Checkpoint(val node: String?) : Effect

    data class Flag(val name: String) : Effect

    class Registered(val name: String, val check: (Talk) -> Component?, val run: (Talk) -> Unit) : Effect
}

/** What a plugin registered under a name: [value], the [plugin]'s name, and whether that plugin still [runs]. */
internal class Owned<T>(val value: T, val plugin: String, val runs: () -> Boolean = { true }) {
    /** Fails, naming [name] and the plugin, once the plugin has stopped. */
    fun require(name: String) = check(runs()) { "\"$name\" belongs to \"$plugin\", which has stopped" }
}

/** The actions and conditions other plugins add, by name, besides the built-in ones. */
internal class DialogueVocabulary(val actions: Map<String, Owned<DialogueAction<*>>>, val conditions: Map<String, Owned<DialogueCondition<*>>>) {
    companion object {
        val EMPTY = DialogueVocabulary(emptyMap(), emptyMap())
    }
}
