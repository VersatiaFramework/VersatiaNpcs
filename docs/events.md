# Events

Every event VersatiaNpcs fires, all in the package `dev.versatia.npcs.event` and on the server
thread. An event fired before something happens is named in the present and may be denied; one
fired after it is named in the past and only informs. The NPCs themselves are Citizens', whose
events cover them (`NPCRightClickEvent`, `NPCSpawnEvent`, ...).

| Event | When | A listener can |
|---|---|---|
| [`DialogueStartEvent`](#dialoguestartevent) | before a conversation with an NPC opens | deny it, with a reason the player reads |
| [`DialogueChooseEvent`](#dialoguechooseevent) | a player clicks a choice, before its actions run | deny it, with a reason the player reads |
| [`DialogueChoiceMadeEvent`](#dialoguechoicemadeevent) | after the actions of a choice ran | read the choice and where it leads |
| [`DialogueEndedEvent`](#dialogueendedevent) | after a conversation ended | read why (`cause`) |

A conversation that opened ends with exactly one `DialogueEndedEvent`.

## Listening

A plugin listening to these events compiles against VersatiaNpcs
(`compileOnly("dev.versatia:VersatiaNpcs:<version>")`) and names it in `plugin.yml`: under
`depend` when it needs it, under `softdepend` when it runs without it too. A Versatia plugin of the
second kind marks the listener `@ConditionalOnPlugin("VersatiaNpcs")`, so that the listener, which
names VersatiaNpcs' classes, exists only on a server running it.

A deniable event takes a whole sentence from the denying plugin's messages; one cancelled without
a reason (`isCancelled = true`) shows VersatiaNpcs' own sentence, `dialogue.denied` of its
messages.

```kotlin
@ConditionalOnPlugin("VersatiaNpcs")
class DialogueRules(private val combat: CombatTags, private val messages: Messages) : Listener {
    @EventHandler
    fun onStart(event: DialogueStartEvent) {
        if (combat.isTagged(event.player)) event.deny(messages["combat.no-talk"].get(arg("npc", event.npc.name)))
    }
}
```

## DialogueStartEvent

Before a conversation opens: a player right-clicked an NPC that speaks a dialogue (holding no
editor tool while editing), or a plugin called `Dialogues.open`. Denied, no window opens and the
player reads the reason.

| Property | |
|---|---|
| `player` | the player talking |
| `npc` | the Citizens NPC |
| `dialogue` | the dialogue's id, its path under `dialogues/` without `.yml` (`town/guard`) |
| `node` | the node the conversation opens at: where the last checkpoint with this NPC or the dialogue's `start` leads |

## DialogueChooseEvent

When a player clicks a choice of the window, once its conditions still hold and none of its
actions refuses, before those actions run. Denied, nothing of the choice happens, the window shows
the node again and the player reads the reason.

| Property | |
|---|---|
| `player`, `npc`, `dialogue` | as in `DialogueStartEvent` |
| `node` | the node whose window the choice is in |
| `choice` | the choice's id, its `id:` or its position in the node from 1 |

## DialogueChoiceMadeEvent

After the actions of a choice ran, before the next node opens or the conversation ends.

| Property | |
|---|---|
| `player`, `npc`, `dialogue`, `node`, `choice` | as in `DialogueChooseEvent` |
| `next` | the node the choice leads to; null when the conversation ends with it |

## DialogueEndedEvent

After a conversation ended, for `cause`:

| `cause` | When |
|---|---|
| `CHOICE` | the player picked a choice leading to no node |
| `CLOSED` | the player closed the window with its button, or with Escape, which the server learns of only when the player next talks to an NPC; also when a plugin forgets the progress of the character talking, or the player clicks after they came to play another character |
| `LEFT` | the player left the server |
| `INTERRUPTED` | VersatiaNpcs reloaded or stopped, which closes every window |
| `FAILED` | an action, a condition or a text failed; the server's log says why |

| Property | |
|---|---|
| `player`, `npc`, `dialogue` | as in `DialogueStartEvent` |
| `node` | the last node shown |
| `cause` | why it ended |
