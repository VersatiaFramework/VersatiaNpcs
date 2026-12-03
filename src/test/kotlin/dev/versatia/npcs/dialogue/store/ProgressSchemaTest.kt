package dev.versatia.npcs.dialogue.store

import dev.versatia.database.SqlScope
import dev.versatia.database.Statement
import java.lang.reflect.Proxy
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The progress of an account in memory, and what a save writes, against a scope that records the statements instead of running them. */
class ProgressSchemaTest {
    private val account = UUID.randomUUID()
    private val character = UUID.randomUUID()
    private val captain = Spot(account, "old-captain", 3)
    private val guard = Spot(character, "talmeria/guard", 5)
    private val statements = mutableListOf<String>()
    private val upserted = mutableListOf<Pair<String, Map<*, *>>>()

    private val scope = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(SqlScope::class.java)) { _, method, args ->
        when (method.name) {
            "upsert" -> 1.also { upserted += args[0] as String to args[1] as Map<*, *> }
            "sql" -> statement(args[0] as String)
            else -> error("unexpected ${method.name}")
        }
    } as SqlScope

    private fun statement(sql: String) = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(Statement::class.java)) { _, method, _ ->
        if (method.name == "update") 1.also { statements += sql } else error("unexpected ${method.name}")
    } as Statement

    @Test
    fun `places and flags are kept per owner, dialogue and NPC`() {
        val progress = Progress(account).at(captain, "stand-by").flagged(captain, "insulted").at(guard, "greeting")
        assertEquals("stand-by", progress.place(captain))
        assertTrue(progress.has(captain, "insulted"))
        assertFalse(progress.has(guard, "insulted"))
        val otherGuard = guard.copy(npc = 7)
        assertEquals(null, progress.place(otherGuard))
        assertFalse(progress.flagged(guard, "bribed").has(otherGuard, "bribed"))
        assertEquals(progress, progress.flagged(captain, "insulted"))
    }

    @Test
    fun `a reset forgets a dialogue for every owner, and a deleted character goes whole`() {
        val progress = Progress(account).at(captain, "stand-by").flagged(captain, "insulted").at(guard, "greeting")
            .at(Spot(character, "old-captain", 3), "greeting").at(Spot(account, "old-captain", 4), "greeting")
        assertEquals(mapOf(guard to "greeting"), progress.reset("old-captain").places)
        assertEquals(emptyMap(), progress.reset("old-captain").flags)
        assertEquals(setOf(captain, captain.copy(npc = 4)), progress.without(character).places.keys)
    }

    @Test
    fun `a first save writes every place and flag`() {
        ProgressSchema.save(scope, account, Progress(account).at(captain, "stand-by").flagged(captain, "insulted"), null)
        assertEquals(listOf("dialogue_places", "dialogue_flags"), upserted.map { it.first })
        assertEquals("stand-by", upserted[0].second["node"])
        assertEquals("insulted", upserted[1].second["flag"])
        assertEquals(3, upserted[0].second["npc"])
        assertEquals(emptyList(), statements)
    }

    @Test
    fun `only what changed is written, and what is gone deleted`() {
        val previous = Progress(account).at(captain, "stand-by").flagged(captain, "insulted").at(guard, "greeting")
        ProgressSchema.save(scope, account, previous.reset("old-captain").at(guard, "farewell"), previous)
        assertEquals(listOf<Any?>("farewell"), upserted.map { it.second["node"] })
        assertEquals(2, statements.size)
        assertTrue(statements[0].startsWith("DELETE FROM {prefix}dialogue_places"))
        assertTrue(statements[1].startsWith("DELETE FROM {prefix}dialogue_flags"))
    }
}
