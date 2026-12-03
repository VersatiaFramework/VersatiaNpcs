# VersatiaNpcs

Patrols, skins and an in-game editor for [Citizens](https://citizensnpcs.co/) NPCs on Paper 26.3, built on
[Versatia](https://versatia.dev/). An NPC walks the points of its route round and round; builders draw the route with a
tool, seeing every point, the path Citizens will really take and the legs too long for it; and an NPC may wear a skin
another plugin offers, such as the look of a class.

## Plugins it needs

| Plugin | Dependency |
|---|---|
| VersatiaCore | required |
| Citizens | required |
| CommandAPI | optional: `/npcs`, without which NPCs cannot be edited |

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
| `/npcs place` | right clicks with the tool move the selected NPC |
| `/npcs route edit` | right clicks with the tool edit the selected NPC's route |
| `/npcs route add [here] [position]` | adds a point at the block you look at (or where you stand), last or at a position |
| `/npcs route list` | lists the points |
| `/npcs route remove <position>` | removes a point |
| `/npcs route clear` | removes the route |

All need `versatia.npcs.command.npcs` (operators). Routes and chosen skins are kept in
`plugins/VersatiaNpcs/npcs.yml` by NPC number; Citizens keeps the NPCs themselves.

## Other plugins

The skins of NPCs live in `plugins/VersatiaNpcs/skins.yml`, groups to any depth, offered as the source `npcs`
(`/npcs skin set npcs village guards captain`). A plugin offers skins of its own by injecting `NpcSkins` and
registering an `NpcSkinSource` under a name, at every start and reload of what its skins are read from: the source
lists the paths of its skins (`warrior/noble`) and gives the texture of each. VersatiaRpg-Characters registers the
looks of its `skins` folder as `characters`. VersatiaNpcs fires no events of its own; Citizens' events cover its NPCs.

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
