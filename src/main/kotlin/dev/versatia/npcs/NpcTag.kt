package dev.versatia.npcs

import dev.versatia.text.ArgumentTag
import dev.versatia.text.Arguments
import dev.versatia.text.ServerTag
import net.citizensnpcs.api.CitizensAPI
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.minimessage.Context
import net.kyori.adventure.text.minimessage.tag.Tag
import net.kyori.adventure.text.minimessage.tag.resolver.ArgumentQueue

/** The tag `<npc:4>` of every plugin's texts: the name of an NPC by its number, as Citizens lists them. */
@ServerTag("npc")
internal class NpcTag : ArgumentTag {
    override fun resolve(arguments: ArgumentQueue, context: Context, values: Arguments): Tag {
        val number = arguments.popOr("<$NAME> names an NPC by its number: <$NAME:4>").value()
        val npc = number.toIntOrNull()?.let(CitizensAPI.getNPCRegistry()::getById)
            ?: throw IllegalArgumentException("<$NAME:$number> names no NPC; Citizens lists them with /npc list")
        return Tag.selfClosingInserting(Component.text(npc.name))
    }

    private companion object {
        const val NAME = "npc"
    }
}
