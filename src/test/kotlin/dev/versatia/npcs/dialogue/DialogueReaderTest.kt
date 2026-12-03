package dev.versatia.npcs.dialogue

import dev.versatia.util.config.ConfigurationValueException
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** A dialogue file read into nodes, choices, routes, actions and conditions, every mistake named with its place. */
class DialogueReaderTest {
    private val given = mutableListOf<String>()

    private val give = object : DialogueAction<String> {
        override fun read(value: DialogueValue) = value.string().also { if (it == "nothing") value.fail("names no item type") }

        override fun run(talk: Talk, value: String) {
            given += value
        }
    }

    private val quest = object : DialogueCondition<String> {
        override fun read(value: DialogueValue) = value["id"].string()

        override fun test(talk: Talk, value: String) = value == "landfall"
    }

    private var running = true

    private val reader = DialogueReader(DialogueVocabulary(mapOf("give" to Owned(give, "Test") { running }), mapOf("quest" to Owned(quest, "Test")))) {
        require("<nope>" !in it) { "<nope> is no tag" }
    }

    private fun read(yaml: String) = DialogueFiles.parse("old-captain", yaml.trimIndent(), reader)

    private fun failure(yaml: String) = assertFailsWith<ConfigurationValueException> { read(yaml) }.message.orEmpty()

    private val captain = """
        start:
          - if: {flag: insulted}
            then: no-more-talking
          - greeting
        nodes:
          greeting:
            text: |-
              Och, kolejny szaleniec.
              Jak się nazywasz?
            choices:
              - text: Nazywam się {player}
                next: stand-by
                actions: [checkpoint]
              - id: rude
                text: A co cię to obchodzi?
                actions: [flag: insulted, checkpoint: no-more-talking]
          stand-by:
            text: Cześć, potrzebujesz czegoś?
            choices:
              - text: Chcę zwrócić miecz
                if: {quest: {id: landfall}, npc: [3, 4]}
                unless: {flag: returned}
                next:
                  - if: {npc: 5}
                    then: no-more-talking
                  - stand-by
                actions:
                  - give: friend_sword
              - text: Nic
          no-more-talking:
            text: Nie mam Ci nic więcej do powiedzenia
            actions: checkpoint
    """

    @Test
    fun `a dialogue is read with its routes, gates and actions`() {
        val dialogue = read(captain)
        assertEquals(listOf("greeting", "stand-by", "no-more-talking"), dialogue.nodes.keys.toList())
        assertEquals(listOf("no-more-talking", "greeting"), dialogue.start.targets)
        assertEquals(listOf(Check.Flag(listOf("insulted"))), dialogue.start.branches.first().gate.all)

        val greeting = dialogue.nodes.getValue("greeting")
        assertEquals("Och, kolejny szaleniec.\nJak się nazywasz?", greeting.text)
        assertEquals(listOf("1", "rude"), greeting.choices.map(Choice::id))
        assertEquals(listOf(Effect.Checkpoint(null)), greeting.choices[0].actions)
        assertEquals(listOf(Effect.Flag("insulted"), Effect.Checkpoint("no-more-talking")), greeting.choices[1].actions)
        assertNull(greeting.choices[1].next)

        val returning = dialogue.nodes.getValue("stand-by").choices[0]
        assertEquals(Check.Npc(setOf(3, 4)), returning.gate.all[1])
        assertEquals(listOf(Check.Flag(listOf("returned"))), returning.gate.none)
        assertTrue(returning.gate.all[0].let { it is Check.Registered && it.name == "quest" })
        assertEquals(listOf("no-more-talking", "stand-by"), returning.next?.targets)

        assertEquals(listOf(Effect.Checkpoint("no-more-talking")), dialogue.nodes.getValue("no-more-talking").actions)
        assertEquals(emptyList(), dialogue.unreachable)
    }

    @Test
    fun `a registered action runs with what it read`() {
        val action = read(captain).nodes.getValue("stand-by").choices[0].actions.single()
        assertIs<Effect.Registered>(action).run(TALK)
        assertEquals(listOf("friend_sword"), given)
    }

    @Test
    fun `an action of a plugin that has stopped fails naming the plugin`() {
        val action = assertIs<Effect.Registered>(read(captain).nodes.getValue("stand-by").choices[0].actions.single())
        running = false
        assertContains(assertFailsWith<IllegalStateException> { action.run(TALK) }.message.orEmpty(), "\"give\" belongs to \"Test\", which has stopped")
        assertEquals(emptyList(), given)
    }

    @Test
    fun `on-open holds the actions of every opening, a bare checkpoint naming the node opened`() =
        assertEquals(listOf(Effect.Flag("seen"), Effect.Checkpoint(null)), read("on-open: [flag: seen, checkpoint]\nstart: a\nnodes:\n  a: {text: A}").onOpen)

    @Test
    fun `a checkpoint of on-open makes its node reachable`() =
        assertEquals(emptyList(), read("on-open: [checkpoint: b]\nstart: a\nnodes:\n  a: {text: A}\n  b: {text: B}").unreachable)

    @Test
    fun `npcs takes numbers and names, or one of them alone`() {
        val both = read("npcs: [3, Strażnik Talmerii]\nstart: a\nnodes:\n  a: {text: A}")
        assertEquals(setOf(3), both.numbers)
        assertEquals(setOf("Strażnik Talmerii"), both.names)
        assertEquals(setOf(6), read("npcs: 6\nstart: a\nnodes:\n  a: {text: A}").numbers)
    }

    @Test
    fun `an empty name or a negative number in npcs fails naming its place`() {
        assertContains(failure("npcs: ['']\nstart: a\nnodes:\n  a: {text: A}"), "npcs")
        assertContains(failure("npcs: [-1]\nstart: a\nnodes:\n  a: {text: A}"), "is no NPC's number")
    }

    @Test
    fun `a node nothing leads to is unreachable`() =
        assertEquals(listOf("lost"), read("start: a\nnodes:\n  a: {text: A}\n  lost: {text: B}").unreachable)

    @Test
    fun `a checkpoint makes its node reachable`() =
        assertEquals(emptyList(), read("start: a\nnodes:\n  a:\n    text: A\n    actions: [checkpoint: b]\n  b: {text: B}").unreachable)

    @Test
    fun `a next naming no node fails naming the node and listing the nodes`() {
        val message = failure("start: a\nnodes:\n  a:\n    text: A\n    choices:\n      - {text: X, next: b}")
        assertContains(message, "nodes.a.choices[1].next")
        assertContains(message, "\"b\"")
        assertContains(message, "the nodes are: a")
    }

    @Test
    fun `a missing start fails naming it`() = assertContains(failure("nodes:\n  a: {text: A}"), "Value at \"start\" is missing")

    @Test
    fun `a node without text fails naming its place`() = assertContains(failure("start: a\nnodes:\n  a: {choices: []}"), "nodes.a.text")

    @Test
    fun `an unknown key fails listing the keys`() {
        val message = failure("start: a\nnodes:\n  a: {text: A, txet: B}")
        assertContains(message, "nodes.a.txet")
        assertContains(message, "text, choices, actions, note")
    }

    @Test
    fun `a node name with upper-case letters fails naming it`() = assertContains(failure("start: A\nnodes:\n  A: {text: A}"), "nodes.A")

    @Test
    fun `a branch with a condition last fails, since the conversation would have nowhere to go`() =
        assertContains(failure("start:\n  - if: {npc: 5}\n    then: a\nnodes:\n  a: {text: A}"), "start[1]")

    @Test
    fun `a branch without a condition before the last fails, since the ones after it are never taken`() =
        assertContains(failure("start: [a, a]\nnodes:\n  a: {text: A}"), "start[1]")

    @Test
    fun `an unknown action fails listing the actions`() {
        val message = failure("start: a\nnodes:\n  a:\n    text: A\n    actions: [take: sword]")
        assertContains(message, "nodes.a.actions[1].take")
        assertContains(message, "checkpoint, flag, experience, give")
    }

    @Test
    fun `an unknown condition fails listing the conditions`() {
        val message = failure("start: a\nnodes:\n  a:\n    text: A\n    choices:\n      - {text: X, if: {money: 5}}")
        assertContains(message, "nodes.a.choices[1].if.money")
        assertContains(message, "npc, flag, quest")
    }

    @Test
    fun `experience gives a number of points above 0`() {
        val dialogue = read("start: a\nnodes:\n  a:\n    text: A\n    actions: [experience: 15]")
        assertEquals("experience", assertIs<Effect.Registered>(dialogue.nodes.getValue("a").actions.single()).name)
        assertContains(failure("start: a\nnodes:\n  a:\n    text: A\n    actions: [experience: 0]"), "is not a number of experience points above 0")
    }

    @Test
    fun `a value an action refuses fails naming its place`() =
        assertContains(failure("start: a\nnodes:\n  a:\n    text: A\n    actions: [give: nothing]"), "Value at \"nodes.a.actions[1].give\" names no item type")

    @Test
    fun `what a plugin's read throws is named with the place`() =
        assertContains(failure("start: a\nnodes:\n  a:\n    text: A\n    choices:\n      - {text: X, if: {quest: 5}}"), "nodes.a.choices[1].if.quest")

    @Test
    fun `a bare checkpoint in a choice that closes the window fails`() =
        assertContains(failure("start: a\nnodes:\n  a:\n    text: A\n    choices:\n      - {text: X, actions: [checkpoint]}"), "nodes.a.choices[1].actions[1].checkpoint")

    @Test
    fun `two choices with one id fail naming it`() =
        assertContains(failure("start: a\nnodes:\n  a:\n    text: A\n    choices:\n      - {id: x, text: X}\n      - {id: x, text: Y}"), "\"x\"")

    @Test
    fun `an action of two keys fails naming its place`() =
        assertContains(failure("start: a\nnodes:\n  a:\n    text: A\n    actions:\n      - {flag: x, give: y}"), "nodes.a.actions[1]")

    @Test
    fun `a text that cannot be shown fails naming its place`() =
        assertContains(failure("start: a\nnodes:\n  a: {text: '<nope>'}"), "Value at \"nodes.a.text\" cannot be shown: <nope> is no tag")

    @Test
    fun `a key given twice fails`() = assertContains(failure("start: a\nstart: b\nnodes:\n  a: {text: A}"), "Not YAML")

    @Test
    fun `an empty file fails`() = assertContains(failure(""), "The file is not a dialogue")

    private companion object {
        val TALK = object : Talk {
            override val player get() = error("no player in tests")
            override val npc get() = error("no NPC in tests")
            override val dialogue = "old-captain"
            override val node = "stand-by"
            override val choice = "1"

            override fun <T : Any> plan(key: Any, start: () -> T) = start()
        }
    }
}
