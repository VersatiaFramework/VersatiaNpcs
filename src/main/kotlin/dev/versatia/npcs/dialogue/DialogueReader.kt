package dev.versatia.npcs.dialogue

import dev.versatia.util.config.ConfigurationValueException

/**
 * Reads a dialogue file into a [Dialogue], failing at its first mistake with an error naming the place. The built-in
 * actions (`checkpoint`, `flag`) and conditions (`npc`, `flag`) come first, then those of [vocabulary]; [checkText]
 * throws for a text that cannot be shown.
 */
internal class DialogueReader(private val vocabulary: DialogueVocabulary, private val checkText: (String) -> Unit = {}) {
    fun read(id: String, root: DialogueValue): Dialogue {
        root.only(ROOT_KEYS, "a dialogue")
        val nodesValue = root[NODES]
        val ids = nodesValue.keys
        if (ids.isEmpty()) nodesValue.fail("holds no node")
        ids.forEach { key(nodesValue[it], it, "a node") }
        val nodes = ids.associateWith { node(it, nodesValue[it], ids) }
        val onOpen = effects(root[ON_OPEN], ids) { Effect.Checkpoint(null) }
        val speakers = root[NPCS].takeUnless { it.isAbsent }?.let { if (it.isList) it.list() else listOf(it) }.orEmpty()
        val names = speakers.filter { it.isText }.map { name -> name.string().also { if (it.isBlank()) name.fail("is empty; write an NPC's number or name") } }
        val numbers = speakers.filterNot { it.isText }.map { number -> number.int().also { if (it < 0) number.fail("is no NPC's number") } }
        return Dialogue(id, route(root[START], ids), nodes, onOpen, numbers.toSet(), names.toSet())
    }

    private fun node(id: String, value: DialogueValue, ids: Set<String>): DialogueNode {
        value.only(NODE_KEYS, "a node")
        val choicesValue = value[CHOICES]
        val choices = if (choicesValue.isAbsent) emptyList() else choicesValue.list().mapIndexed { index, choice -> choice(index + 1, choice, ids) }
        choices.groupBy(Choice::id).values.firstOrNull { it.size > 1 }?.let { choicesValue.fail("holds two choices with the id \"${it.first().id}\"") }
        return DialogueNode(id, text(value[TEXT]), effects(value[ACTIONS], ids) { Effect.Checkpoint(id) }, choices)
    }

    private fun choice(index: Int, value: DialogueValue, ids: Set<String>): Choice {
        value.only(CHOICE_KEYS, "a choice")
        val idValue = value[ID]
        val nextValue = value[NEXT]
        val next = if (nextValue.isAbsent) null else route(nextValue, ids)
        val actions = effects(value[ACTIONS], ids) {
            if (next == null) it.fail("names no node, and the choice has no next; write the node the conversation starts at next time")
            Effect.Checkpoint(null)
        }
        return Choice(if (idValue.isAbsent) "$index" else named(idValue, "the id of a choice"), text(value[TEXT]), next, gate(value), actions)
    }

    private fun route(value: DialogueValue, ids: Set<String>): Route {
        val items = if (value.isList) value.list() else listOf(value)
        if (items.isEmpty()) value.fail("holds no node")
        val branches = items.map { if (it.isMap) branch(it, ids) else Branch(Gate.OPEN, target(it, ids)) }
        branches.dropLast(1).forEachIndexed { index, branch ->
            if (branch.gate.isOpen) items[index].fail("has no if or unless, so the branches after it are never taken")
        }
        if (!branches.last().gate.isOpen) items.last().fail("has a condition; the last branch, taken when no other is, names a node alone")
        return Route(branches)
    }

    private fun branch(value: DialogueValue, ids: Set<String>): Branch {
        value.only(BRANCH_KEYS, "a branch")
        return Branch(gate(value), target(value[THEN], ids))
    }

    private fun target(value: DialogueValue, ids: Set<String>) = value.string().also {
        if (it !in ids) value.fail("is \"$it\", which names no node; the nodes are: ${ids.joinToString()}")
    }

    private fun gate(value: DialogueValue) = Gate(checks(value[IF]), checks(value[UNLESS]))

    private fun checks(value: DialogueValue) = if (value.isAbsent) emptyList() else value.keys.map { check(it, value[it]) }

    private fun check(name: String, value: DialogueValue): Check = when (name) {
        NPC -> Check.Npc((if (value.isList) value.list() else listOf(value)).map(DialogueValue::int).toSet())
        FLAG -> Check.Flag(flags(value))
        else -> (vocabulary.conditions[name] ?: value.fail("names no condition; the conditions are: ${available(CONDITIONS_BUILT_IN, vocabulary.conditions)}"))
            .let { registered(name, value, it.value, it) }
    }

    private fun <T : Any> registered(name: String, value: DialogueValue, condition: DialogueCondition<T>, owned: Owned<*>): Check {
        val read = reading(value, name) { condition.read(value) }
        return Check.Registered(name) {
            owned.require(name)
            condition.test(it, read)
        }
    }

    private fun effects(value: DialogueValue, ids: Set<String>, bareCheckpoint: (DialogueValue) -> Effect): List<Effect> {
        if (value.isAbsent) return emptyList()
        return (if (value.isList) value.list() else listOf(value)).map { item ->
            val name = if (item.isMap) item.keys.singleOrNull() ?: item.fail("holds ${item.keys.size} keys; an action is a name, then a colon and its value") else item.string()
            val argument = if (item.isMap) item[name] else DialogueValue(null, "${item.place}.$name")
            when (name) {
                CHECKPOINT -> if (argument.isAbsent) bareCheckpoint(argument) else Effect.Checkpoint(target(argument, ids))
                FLAG -> Effect.Flag(named(argument, "a flag"))
                EXPERIENCE -> experience(argument)
                else -> (vocabulary.actions[name] ?: argument.fail("names no action; the actions are: ${available(ACTIONS_BUILT_IN, vocabulary.actions)}"))
                    .let { registered(name, argument, it.value, it) }
            }
        }
    }

    private fun <T : Any> registered(name: String, value: DialogueValue, action: DialogueAction<T>, owned: Owned<*>): Effect {
        val read = reading(value, name) { action.read(value) }
        return Effect.Registered(
            name,
            {
                owned.require(name)
                action.check(it, read)
            },
            {
                owned.require(name)
                action.run(it, read)
            },
        )
    }

    // Experience points, as an orb gives them, mending left out
    private fun experience(value: DialogueValue) = value.int().also { if (it < 1) value.fail("is not a number of experience points above 0") }
        .let { points -> Effect.Registered(EXPERIENCE, { null }, { it.player.giveExp(points) }) }

    // What a plugin's read throws besides an error naming the place is still a mistake of the file, named here
    private fun <T> reading(value: DialogueValue, name: String, read: () -> T) = try {
        read()
    } catch (e: ConfigurationValueException) {
        throw e
    } catch (e: RuntimeException) {
        value.fail("cannot be read by \"$name\": ${e.message}")
    }

    private fun flags(value: DialogueValue) = (if (value.isList) value.list() else listOf(value)).map { named(it, "a flag") }

    private fun text(value: DialogueValue) = value.string().also {
        if (it.isBlank()) value.fail("is empty")
        try {
            checkText(it)
        } catch (e: RuntimeException) {
            value.fail("cannot be shown: ${e.message}")
        }
    }

    private fun key(value: DialogueValue, key: String, what: String) {
        if (!NAME.matches(key)) value.fail("is under a key that cannot name $what: $NAMING")
    }

    private fun named(value: DialogueValue, what: String) = value.string().also {
        if (!NAME.matches(it)) value.fail("is \"$it\", which cannot be $what: $NAMING")
    }

    private fun DialogueValue.only(allowed: List<String>, what: String) {
        if (!isMap) fail("is not $what: a map of ${allowed.joinToString()}")
        (keys - allowed.toSet()).firstOrNull()?.let { this[it].fail("is a key $what does not have; $what has: ${allowed.joinToString()}") }
    }

    private fun available(builtIn: List<String>, registered: Map<String, *>) = (builtIn + registered.keys.sorted().filter { it !in builtIn }).joinToString()

    companion object {
        val NAME = Regex("[a-z0-9_-]{1,64}")
        const val NAMING = "1 to 64 lower-case letters, digits, _ or -"

        private const val START = "start"
        private const val ON_OPEN = "on-open"
        private const val NPCS = "npcs"
        private const val NODES = "nodes"
        private const val TEXT = "text"
        private const val CHOICES = "choices"
        private const val ACTIONS = "actions"
        private const val NOTE = "note"
        private const val ID = "id"
        private const val NEXT = "next"
        private const val IF = "if"
        private const val UNLESS = "unless"
        private const val THEN = "then"
        private const val CHECKPOINT = "checkpoint"
        private const val FLAG = "flag"
        private const val EXPERIENCE = "experience"
        private const val NPC = "npc"

        private val ROOT_KEYS = listOf(NPCS, START, ON_OPEN, NODES)
        private val NODE_KEYS = listOf(TEXT, CHOICES, ACTIONS, NOTE)
        private val CHOICE_KEYS = listOf(TEXT, NEXT, IF, UNLESS, ACTIONS, ID, NOTE)
        private val BRANCH_KEYS = listOf(IF, UNLESS, THEN)

        /** The built-in names, which no plugin can register. */
        val ACTIONS_BUILT_IN = listOf(CHECKPOINT, FLAG, EXPERIENCE)
        val CONDITIONS_BUILT_IN = listOf(NPC, FLAG)
    }
}
