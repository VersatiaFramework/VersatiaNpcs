package dev.versatia.npcs.editor

import dev.versatia.di.LocalBean
import dev.versatia.messages.Messages
import dev.versatia.npcs.NpcsPlugin
import org.bukkit.NamespacedKey
import org.bukkit.entity.Player
import org.bukkit.inventory.ItemStack
import org.bukkit.persistence.PersistentDataType

/** The item builders edit NPCs with, told apart from any other item of its material by a key of its own. */
@LocalBean
internal class EditorTool(plugin: NpcsPlugin, private val settings: EditorSettings, private val messages: Messages) {
    private val key = NamespacedKey(plugin, "tool")

    fun create(): ItemStack = ItemStack.of(settings.tool).apply {
        editMeta {
            it.itemName(messages["editor.tool"].get())
            it.lore(listOf(messages["editor.tool-lore"].get()))
            it.persistentDataContainer.set(key, PersistentDataType.BOOLEAN, true)
        }
    }

    fun isTool(item: ItemStack?) = item != null && !item.isEmpty && item.persistentDataContainer.has(key)

    /** Takes every tool out of [player]'s inventory, the cursor included. */
    fun takeFrom(player: Player) {
        val inventory = player.inventory
        for (slot in 0..<inventory.size) if (isTool(inventory.getItem(slot))) inventory.setItem(slot, null)
        if (isTool(player.itemOnCursor)) player.setItemOnCursor(null)
    }
}
