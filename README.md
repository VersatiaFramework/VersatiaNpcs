# VersatiaNpcs

Patrols, skins, dialogues and an in-game editor for [Citizens](https://citizensnpcs.co/) NPCs on Paper 26.3, built on
[Versatia](https://versatia.dev/). An NPC walks the points of its route round and round; builders draw the route with a
tool, seeing every point, the path Citizens will really take and the legs too long for it; an NPC may wear a skin
another plugin offers, such as the look of a class; and it may speak a dialogue, a file of nodes and choices shown in a
window, remembering where each player left it.

## Plugins it needs

| Plugin | Dependency |
|---|---|
| VersatiaCore | required |
| Citizens | required |
| CommandAPI | optional: `/npcs`, without which NPCs cannot be edited |
| VersatiaModule-Database | optional: dialogues, which keep each player's progress in the database and are not read without it |

## Editing NPCs

As builders edit regions: `/npcs edit` starts editing the NPC you look at (`/npcs edit <id>` one out of sight), with
the tool (`editor.tool` of `config.yml`, a blaze rod) in your main hand, and shows its menu: rename, type, turning to
players, skin, route, delete; `/npcs stop` ends it and takes the tool away. Looking at no NPC, `/npcs edit` gives the
tool alone: a right click on an NPC selects it, a left click on a block offers to create one there (`/npcs create
<name>`, which also works without the tool, where you stand). A right click puts and a left click picks: with an NPC
selected, `/npcs route edit` makes right clicks add points to its route, a left click on a point picks it and the next
right click moves it, and a left click while sneaking removes a point; `/npcs place` makes right clicks move the NPC
instead. The route is on the action bar as you edit it. Every player holding `versatia.npcs.command.npcs` sees the
routes the others select: a hologram over each point, an outline of its block (`editor.point-block`, or
`editor.too-far-block` where a leg is longer than the pathfinder reaches), sparks along the path Citizens measured and
flames along a leg it will not walk.

| Command | What it does |
|---|---|
| `/npcs edit [id]` | edits the NPC you look at (or the one numbered so) with the tool, or gives the tool alone |
| `/npcs stop` | ends editing and takes the tool away |
| `/npcs create <name>` | creates a player-shaped NPC where the tool offered it, else where you stand, and edits it |
| `/npcs delete <id> [confirm]` | deletes an NPC and its route |
| `/npcs rename <id> <name>` | renames an NPC |
| `/npcs type <id> <type>` | changes its entity type |
| `/npcs look <id>` | switches whether it turns to players near it |
| `/npcs skin set <source> <path…>` | gives the selected NPC a skin of a source (`/npcs skin set characters warrior default`) |
| `/npcs skin clear` | takes that skin off |
| `/npcs dialogue set <id>` | makes the selected NPC speak a dialogue of `dialogues/` (`/npcs dialogue set town/guard`) |
| `/npcs dialogue clear` | makes it speak none |
| `/npcs dialogue reset <player> <id>` | an online player starts that dialogue anew, with every character of theirs and every NPC |
| `/npcs place` | right clicks with the tool move the selected NPC |
| `/npcs route edit` | right clicks with the tool edit the selected NPC's route |
| `/npcs route add [here] [position]` | adds a point at the block you look at (or where you stand), last or at a position |
| `/npcs route list` | lists the points |
| `/npcs route remove <position>` | removes a point |
| `/npcs route clear` | removes the route |

All need `versatia.npcs.command.npcs` (operators). Routes, chosen skins and dialogues are kept in
`plugins/VersatiaNpcs/npcs.yml` by NPC number; Citizens keeps the NPCs themselves.

## Dialogues

A dialogue is a file of `plugins/VersatiaNpcs/dialogues/`, its id the path without `.yml` (`town/guard`), read once
the server has started, at every reload and when a file changed, at the next conversation, all files or none. Its
`npcs` names the NPCs that speak it, by number or by name (`/npcs dialogue set` wins over it), `on-open` holds actions
run at every opening, and `start` leads to a node, through branches with `if`/`unless` conditions; a node has a `text`,
`actions` run as it opens and `choices`, each with a `text`, conditions deciding whether it shows, `actions` and a
`next` node (none ends the conversation). Built in: the actions `checkpoint` (where the dialogue goes on next time)
and `flag`, kept per player (or character) and NPC, and `experience` (points given), the conditions `npc` and `flag`. A right click on the NPC
opens the window at the last checkpoint; texts are MiniMessage with the arguments `{player}` and `{npc}`.

## Other plugins

The skins of NPCs live in `plugins/VersatiaNpcs/skins.yml`, groups to any depth, offered as the source `npcs`
(`/npcs skin set npcs village guards captain`). A plugin offers skins of its own by injecting `NpcSkins` and
registering an `NpcSkinSource` under a name, at every start and reload of what its skins are read from: the source
lists the paths of its skins (`warrior/noble`) and gives the texture of each. VersatiaRpg-Characters registers the
looks of its `skins` folder as `characters`.

A plugin adds to dialogues by injecting `Dialogues` in a `PLUGIN_START_ONLY` function: actions (`DialogueAction`,
which reads its value from the file and may refuse with a reason the player reads under the choice), conditions
(`DialogueCondition`) and, for one plugin of the server, whose progress a player uses (the character they play rather
than the player). What a plugin added goes when it stops. The texts of dialogues use the server's tags, which a plugin
adds with `@ServerTag`; VersatiaNpcs adds `<npc:4>`, the name of an NPC by its number, to every plugin's texts.

Every event VersatiaNpcs fires, when it fires and what a listener can do: [docs/events.md](docs/events.md).

The documentation is on the site: [VersatiaNpcs](https://versatia.dev/experimental/plugins/npcs) for developers and
[VersatiaNpcs](https://versatia.dev/admin/experimental/npcs) for server admins.

## Building

```
./gradlew build
```

Java 25 is required. Copy `local.properties.example` as `local.properties` and set `pluginsDir` to have the build copy
the JAR to your server; without it the copy is skipped.

## License

Apache License 2.0, see [LICENSE](LICENSE).
