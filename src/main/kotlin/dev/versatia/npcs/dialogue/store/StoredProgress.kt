package dev.versatia.npcs.dialogue.store

import dev.versatia.ConditionalOnPlugin
import dev.versatia.database.Database
import dev.versatia.database.store.PlayerStore
import dev.versatia.di.LocalBean
import dev.versatia.npcs.dialogue.DialogueProgress
import java.util.UUID
import java.util.logging.Level
import java.util.logging.Logger
import org.bukkit.entity.Player

/** The dialogue progress of every player, loaded before they join and saved when they quit, by autosave and when the plugin stops. */
@ConditionalOnPlugin("VersatiaModule-Database")
@LocalBean
internal class Progresses(database: Database) : PlayerStore<Progress> by database.playerStore(ProgressSchema)

/** [DialogueProgress] in the database. */
@ConditionalOnPlugin("VersatiaModule-Database")
@LocalBean
internal class StoredProgress(private val store: Progresses, private val logger: Logger) : DialogueProgress {
    override fun place(player: Player, owner: UUID, dialogue: String, npc: Int) = store[player].place(Spot(owner, dialogue, npc))

    override fun setPlace(player: Player, owner: UUID, dialogue: String, npc: Int, node: String) {
        store.update(player) { it.at(Spot(owner, dialogue, npc), node) }
    }

    override fun has(player: Player, owner: UUID, dialogue: String, npc: Int, flag: String) = store[player].has(Spot(owner, dialogue, npc), flag)

    override fun flag(player: Player, owner: UUID, dialogue: String, npc: Int, flag: String) {
        store.update(player) { it.flagged(Spot(owner, dialogue, npc), flag) }
    }

    override fun reset(player: Player, dialogue: String) {
        store.update(player) { it.reset(dialogue) }
    }

    override fun forget(account: UUID, owner: UUID) {
        store.transaction(account) { update(account) { it.without(owner) } }
            .onFailureSync { logger.log(Level.SEVERE, "Could not forget the dialogue progress of $owner, of the player $account", it) }
    }
}
