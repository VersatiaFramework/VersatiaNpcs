package dev.versatia.npcs.dialogue.store

import java.util.UUID

/** A dialogue spoken by one NPC, for one owner: the player, or a character of theirs. */
internal data class Spot(val owner: UUID, val dialogue: String, val npc: Int)

/** What the conversations of one account left: per [Spot], the node it goes on at next time and the flags set in it. */
internal data class Progress(val account: UUID, val places: Map<Spot, String> = emptyMap(), val flags: Map<Spot, Set<String>> = emptyMap()) {
    fun place(spot: Spot) = places[spot]

    fun at(spot: Spot, node: String) = copy(places = places + (spot to node))

    fun has(spot: Spot, flag: String) = flag in flags[spot].orEmpty()

    fun flagged(spot: Spot, flag: String) = if (has(spot, flag)) this else copy(flags = flags + (spot to flags[spot].orEmpty() + flag))

    /** Forgets [dialogue] with every NPC for every owner of the account, so each starts it anew. */
    fun reset(dialogue: String) = copy(places = places.filterKeys { it.dialogue != dialogue }, flags = flags.filterKeys { it.dialogue != dialogue })

    /** Forgets everything of [owner], a character that is no more. */
    fun without(owner: UUID) = copy(places = places.filterKeys { it.owner != owner }, flags = flags.filterKeys { it.owner != owner })
}
