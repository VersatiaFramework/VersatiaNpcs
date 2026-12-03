package dev.versatia.npcs.command

import dev.jorel.commandapi.CommandAPI
import dev.jorel.commandapi.arguments.ArgumentSuggestions
import dev.jorel.commandapi.kotlindsl.anyExecutor
import dev.jorel.commandapi.kotlindsl.commandAPICommand
import dev.jorel.commandapi.kotlindsl.greedyStringArgument
import dev.jorel.commandapi.kotlindsl.integerArgument
import dev.jorel.commandapi.kotlindsl.multiLiteralArgument
import dev.jorel.commandapi.kotlindsl.playerExecutor
import dev.jorel.commandapi.kotlindsl.stringArgument
import dev.jorel.commandapi.kotlindsl.subcommand
import dev.versatia.ConditionalOnPlugin
import dev.versatia.Phase
import dev.versatia.VersatiaEngine
import dev.versatia.lifecycle.AutoInvoke
import dev.versatia.messages.Messages
import dev.versatia.npcs.NpcsPlugin
import dev.versatia.npcs.dialogue.DialogueBook
import dev.versatia.npcs.editor.NpcEditor
import dev.versatia.npcs.editor.NpcSelection
import dev.versatia.npcs.patrol.NpcPatrols
import dev.versatia.npcs.route.NpcFile
import dev.versatia.npcs.skin.SkinCheck
import dev.versatia.npcs.skin.SkinRegistry
import dev.versatia.npcs.skin.skinCompletions
import dev.versatia.onlinePlayers
import dev.versatia.playerOrNull
import dev.versatia.text.arg
import net.citizensnpcs.api.CitizensAPI
import net.citizensnpcs.api.npc.NPC
import net.citizensnpcs.trait.LookClose
import org.bukkit.Registry
import org.bukkit.command.CommandSender
import org.bukkit.entity.EntityType
import org.bukkit.entity.Player

/**
 * `/npcs` for builders: `edit [id]`, editing the NPC they look at (or the one numbered so) with the tool, `stop`,
 * `create <name>`, `delete <id> [confirm]`, `rename <id> <name>`, `type <id> <type>`, `look <id>`, `skin set <source>
 * <path…>` and `skin clear`, `dialogue set <id>`, `dialogue clear` and `dialogue reset <player> <id>`, `place`, and `route edit|add [here] [position]|list|
 * remove <position>|clear`, which act on the selected NPC. Registered only while the CommandAPI plugin is on the server.
 */
@ConditionalOnPlugin("CommandAPI")
internal object NpcsCommand {
    const val NAME = "npcs"

    @AutoInvoke(Phase.PLUGIN_START_ONLY)
    fun register(
        plugin: NpcsPlugin,
        editor: NpcEditor,
        selection: NpcSelection,
        file: NpcFile,
        patrols: NpcPatrols,
        skins: SkinRegistry,
        dialogues: DialogueBook,
        messages: Messages,
    ) = commandAPICommand(NAME, plugin) {
        withPermission(NpcSelection.PERMISSION)
        anyExecutor { sender, _ -> messages["command.help"].send(sender) }
        val npcs = ArgumentSuggestions.stringCollection<CommandSender> { CitizensAPI.getNPCRegistry().map { it.id.toString() } }

        /** The NPC numbered [id], or a reply naming the number. */
        fun npc(sender: CommandSender, id: Int): NPC? =
            CitizensAPI.getNPCRegistry().getById(id) ?: null.also { messages["command.no-npc"].send(sender, arg("id", id)) }

        /** The NPC [player] selected, or a reply telling them to select one. */
        fun selected(player: Player): NPC? = selection.of(player) ?: null.also { messages["command.none-selected"].send(player) }

        /** `/npcs skin set <source> <path…>`: gives the selected NPC the skin the [words] name. */
        fun setSkin(player: Player, words: List<String>) {
            if (words.isEmpty()) return messages["command.skin-usage"].send(player)
            val npc = selected(player) ?: return
            val paths = skins.paths()
            if (paths.isEmpty()) return messages["skin.no-sources"].send(player)
            when (val check = SkinCheck.of(paths, words)) {
                is SkinCheck.Incomplete -> messages["skin.incomplete"].send(player, arg("skin", check.typed), arg("next", check.next.joinToString()))
                is SkinCheck.Unknown -> messages["skin.unknown"].send(player, arg("skin", check.typed), arg("next", check.next.joinToString()))
                is SkinCheck.Valid ->
                    if (skins.choose(npc, check.skin)) messages["skin.chosen"].send(player, arg("id", npc.id), arg("skin", check.skin.toString()))
                    else messages["skin.unusable"].send(player, arg("skin", check.skin.toString()))
            }
        }

        subcommand("edit") {
            integerArgument("id", min = 0, optional = true) { replaceSuggestions(npcs) }
            playerExecutor { player, args ->
                val id = args["id"] as Int?
                editor.start(player, if (id == null) editor.npcInSight(player) else npc(player, id) ?: return@playerExecutor)
            }
        }
        subcommand("stop") { playerExecutor { player, _ -> editor.stop(player) } }
        subcommand("create") {
            greedyStringArgument("name")
            playerExecutor { player, args ->
                val name = args["name"] as String
                val npc = CitizensAPI.getNPCRegistry().createNPC(EntityType.PLAYER, name)
                npc.spawn(editor.takePlace(player))
                messages["command.created"].send(player, arg("id", npc.id), arg("name", name))
                editor.start(player, npc)
            }
        }
        subcommand("delete") {
            integerArgument("id", min = 0) { replaceSuggestions(npcs) }
            multiLiteralArgument("confirmation", "confirm", optional = true)
            anyExecutor { sender, args ->
                val npc = npc(sender, args["id"] as Int) ?: return@anyExecutor
                if (args["confirmation"] == null) {
                    return@anyExecutor messages["command.delete-confirm"].send(sender, arg("id", npc.id), arg("name", npc.name))
                }
                patrols.stop(npc)
                file.forget(npc.id)
                npc.destroy()
                messages["command.deleted"].send(sender, arg("id", npc.id), arg("name", npc.name))
            }
        }
        subcommand("rename") {
            integerArgument("id", min = 0) { replaceSuggestions(npcs) }
            greedyStringArgument("name")
            anyExecutor { sender, args ->
                val npc = npc(sender, args["id"] as Int) ?: return@anyExecutor
                val name = args["name"] as String
                npc.name = name
                if (npc.isSpawned) npc.scheduleUpdate(NPC.NPCUpdate.PACKET)
                messages["command.renamed"].send(sender, arg("id", npc.id), arg("name", name))
            }
        }
        subcommand("type") {
            integerArgument("id", min = 0) { replaceSuggestions(npcs) }
            stringArgument("type") { replaceSuggestions(ArgumentSuggestions.stringCollection { livingTypes().keys }) }
            anyExecutor { sender, args ->
                val npc = npc(sender, args["id"] as Int) ?: return@anyExecutor
                val name = (args["type"] as String).lowercase()
                val type = livingTypes()[name]
                    ?: return@anyExecutor messages["command.no-type"].send(sender, arg("type", name), arg("example", "villager"))
                npc.setBukkitEntityType(type)
                messages["command.retyped"].send(sender, arg("id", npc.id), arg("type", name))
            }
        }
        subcommand("look") {
            integerArgument("id", min = 0) { replaceSuggestions(npcs) }
            anyExecutor { sender, args ->
                val npc = npc(sender, args["id"] as Int) ?: return@anyExecutor
                val looks = npc.getOrAddTrait(LookClose::class.java).toggle()
                // Citizens writes traits into its store only on saveToStore; without it the change is lost at the restart
                CitizensAPI.getNPCRegistry().saveToStore()
                messages[if (looks) "command.look-on" else "command.look-off"].send(sender, arg("id", npc.id))
            }
        }
        subcommand("skin") {
            anyExecutor { sender, _ -> messages["command.skin-usage"].send(sender) }
            subcommand("set") {
                greedyStringArgument("skin") {
                    replaceSuggestions { _, builder ->
                        val last = builder.createOffset(builder.start + builder.remaining.lastIndexOf(' ') + 1)
                        skinCompletions(builder.remaining, skins.paths()).forEach(last::suggest)
                        last.buildFuture()
                    }
                }
                playerExecutor { player, args -> setSkin(player, (args["skin"] as String).split(' ').filter(String::isNotEmpty)) }
            }
            subcommand("clear") {
                playerExecutor { player, _ ->
                    val npc = selected(player) ?: return@playerExecutor
                    skins.clear(npc)
                    messages["command.skin-cleared"].send(player, arg("id", npc.id))
                }
            }
        }
        subcommand("dialogue") {
            anyExecutor { sender, _ -> messages["command.dialogue-usage"].send(sender) }
            // An id holds a / for each folder, which a single word cannot
            val ids = ArgumentSuggestions.stringCollection<CommandSender> { dialogues.ids.sorted() }

            /** True when [id] names a dialogue that was read, else a reply saying which are. */
            fun known(sender: CommandSender, id: String) = when {
                dialogues.ids.isEmpty() -> false.also { messages["dialogue.none-read"].send(sender) }
                dialogues[id] == null -> false.also { messages["dialogue.unknown"].send(sender, arg("dialogue", id), arg("dialogues", dialogues.ids.sorted().joinToString())) }
                else -> true
            }

            subcommand("set") {
                greedyStringArgument("dialogue") { replaceSuggestions(ids) }
                playerExecutor { player, args ->
                    val npc = selected(player) ?: return@playerExecutor
                    val id = (args["dialogue"] as String).trim()
                    if (!known(player, id)) return@playerExecutor
                    file.setDialogue(npc.id, id)
                    messages["dialogue.chosen"].send(player, arg("id", npc.id), arg("dialogue", id))
                }
            }
            subcommand("reset") {
                stringArgument("player") { replaceSuggestions(ArgumentSuggestions.stringCollection { VersatiaEngine.onlinePlayers.map { it.name } }) }
                greedyStringArgument("dialogue") { replaceSuggestions(ids) }
                anyExecutor { sender, args ->
                    val name = args["player"] as String
                    val player = VersatiaEngine.playerOrNull(name) ?: return@anyExecutor messages["dialogue.no-player"].send(sender, arg("player", name))
                    val id = (args["dialogue"] as String).trim()
                    if (!known(sender, id)) return@anyExecutor
                    dialogues.progress.reset(player, id)
                    messages["dialogue.reset"].send(sender, arg("player", player), arg("dialogue", id))
                }
            }
            subcommand("clear") {
                playerExecutor { player, _ ->
                    val npc = selected(player) ?: return@playerExecutor
                    file.setDialogue(npc.id, null)
                    messages["dialogue.cleared"].send(player, arg("id", npc.id))
                }
            }
        }
        subcommand("place") { playerExecutor { player, _ -> selected(player)?.let { editor.choose(player, it, NpcEditor.Mode.PLACE) } } }
        subcommand("route") {
            anyExecutor { sender, _ -> messages["command.help"].send(sender) }
            subcommand("edit") { playerExecutor { player, _ -> selected(player)?.let { editor.choose(player, it, NpcEditor.Mode.ROUTE) } } }
            subcommand("add") {
                multiLiteralArgument("where", "here", optional = true)
                integerArgument("position", min = 1, optional = true)
                playerExecutor { player, args ->
                    val npc = selected(player) ?: return@playerExecutor
                    val location = if (args["where"] != null) player.location else editor.target(player)?.location?.add(0.5, 1.0, 0.5)
                    if (location == null) return@playerExecutor messages["route.no-block"].send(player)
                    val position = args["position"] as Int? ?: (file.waypoints(npc.id).size + 1)
                    if (editor.report(player, npc, position, file.insert(npc.id, position, location))) {
                        messages["route.added"].send(player, arg("id", npc.id), arg("position", position))
                    }
                }
            }
            subcommand("list") {
                playerExecutor { player, _ ->
                    val npc = selected(player) ?: return@playerExecutor
                    val route = file.waypoints(npc.id)
                    if (route.isEmpty()) return@playerExecutor messages["route.empty"].send(player, arg("id", npc.id))
                    messages["route.heading"].send(player, arg("id", npc.id), arg("name", npc.name), arg("count", route.size))
                    route.forEachIndexed { index, point ->
                        messages["route.line"].send(
                            player,
                            arg("position", index + 1),
                            arg("world", point.world),
                            arg("x", point.x.toInt()),
                            arg("y", point.y.toInt()),
                            arg("z", point.z.toInt()),
                        )
                    }
                }
            }
            subcommand("remove") {
                integerArgument("position", min = 1)
                playerExecutor { player, args ->
                    val npc = selected(player) ?: return@playerExecutor
                    val position = args["position"] as Int
                    if (!file.remove(npc.id, position)) {
                        return@playerExecutor messages["route.no-point"].send(player, arg("id", npc.id), arg("position", position))
                    }
                    patrols.refresh(npc)
                    messages["route.removed"].send(player, arg("id", npc.id), arg("position", position))
                }
            }
            subcommand("clear") {
                playerExecutor { player, _ ->
                    val npc = selected(player) ?: return@playerExecutor
                    file.clear(npc.id)
                    patrols.refresh(npc)
                    messages["route.cleared"].send(player, arg("id", npc.id))
                }
            }
        }
    }

    @AutoInvoke(Phase.PLUGIN_STOP)
    fun unregister() = CommandAPI.unregister(NAME, true)

    /** The living entity types an NPC may take, by their names. */
    private fun livingTypes() = Registry.ENTITY_TYPE.filter { it.isAlive && it.isSpawnable }.associateBy { it.key.key }
}
