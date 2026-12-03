package dev.versatia.npcs.dialogue

import net.kyori.adventure.text.Component

/**
 * What a dialogue does under a name of its own, `give: friend_sword` in the `actions` of a node or a choice. [read]
 * turns the value written after the name into [T] when the dialogues are read, so a mistake fails the start or the
 * reload naming its place; [check] and [run] get what it returned. Every action of a choice is checked before the
 * first one runs: a reason from [check] blocks the choice, which the player then sees with the reason under it.
 */
interface DialogueAction<T : Any> {
    fun read(value: DialogueValue): T

    /** Why the action cannot run for [talk] now, as a sentence the player reads; null when it can. */
    fun check(talk: Talk, value: T): Component? = null

    fun run(talk: Talk, value: T)
}

/**
 * What a dialogue asks under a name of its own, `quest: {id: landfall}` in the `if` or `unless` of a choice or a branch.
 * [read] turns the value into [T] when the dialogues are read; [test] answers for [talk].
 */
interface DialogueCondition<T : Any> {
    fun read(value: DialogueValue): T

    fun test(talk: Talk, value: T): Boolean
}
