package dev.versatia.npcs.dialogue.store

import dev.versatia.database.SqlScope
import dev.versatia.database.store.StoreSchema
import java.time.Instant
import java.util.UUID

/**
 * The progress of an account as one value: all its rows of `dialogue_places` and `dialogue_flags`, read at once, so a
 * player's progress is there before they join. A save writes the rows that changed and deletes the ones that are gone.
 * See database/migrations.
 */
internal object ProgressSchema : StoreSchema<UUID, Progress> {
    private const val PLACES = "dialogue_places"
    private const val FLAGS = "dialogue_flags"

    override val name = PLACES

    override fun load(sql: SqlScope, key: UUID): Progress? {
        val account = "account" to key
        val places = sql.sql("SELECT owner, dialogue, node FROM {prefix}$PLACES WHERE account = :account", account)
            .list { Spot(it.uuid("owner"), it.string("dialogue")) to it.string("node") }
        val flags = sql.sql("SELECT owner, dialogue, flag FROM {prefix}$FLAGS WHERE account = :account", account)
            .list { Spot(it.uuid("owner"), it.string("dialogue")) to it.string("flag") }
        if (places.isEmpty() && flags.isEmpty()) return null
        return Progress(key, places.toMap(), flags.groupBy({ it.first }, { it.second }).mapValues { it.value.toSet() })
    }

    override fun create(key: UUID) = Progress(key)

    override fun save(sql: SqlScope, key: UUID, value: Progress, previous: Progress?) {
        val places = previous?.places.orEmpty()
        value.places.filter { (spot, node) -> places[spot] != node }.forEach { (spot, node) ->
            sql.upsert(PLACES, mapOf("account" to key, "owner" to spot.owner, "dialogue" to spot.dialogue, "node" to node), "account", "owner", "dialogue")
        }
        (places.keys - value.places.keys).forEach { spot ->
            sql.sql(
                "DELETE FROM {prefix}$PLACES WHERE account = :account AND owner = :owner AND dialogue = :dialogue",
                "account" to key, "owner" to spot.owner, "dialogue" to spot.dialogue,
            ).update()
        }
        val before = flagsOf(previous)
        val after = flagsOf(value)
        val now = Instant.now()
        (after - before).forEach { (spot, flag) ->
            sql.upsert(
                FLAGS,
                mapOf("account" to key, "owner" to spot.owner, "dialogue" to spot.dialogue, "flag" to flag, "set_at" to now),
                "account", "owner", "dialogue", "flag",
            )
        }
        (before - after).forEach { (spot, flag) ->
            sql.sql(
                "DELETE FROM {prefix}$FLAGS WHERE account = :account AND owner = :owner AND dialogue = :dialogue AND flag = :flag",
                "account" to key, "owner" to spot.owner, "dialogue" to spot.dialogue, "flag" to flag,
            ).update()
        }
    }

    override fun delete(sql: SqlScope, key: UUID) {
        sql.sql("DELETE FROM {prefix}$PLACES WHERE account = :account", "account" to key).update()
        sql.sql("DELETE FROM {prefix}$FLAGS WHERE account = :account", "account" to key).update()
    }

    private fun flagsOf(progress: Progress?) = progress?.flags.orEmpty().flatMap { (spot, flags) -> flags.map { spot to it } }.toSet()
}
