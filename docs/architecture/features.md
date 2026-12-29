# Features

A feature is a class in `features/<name>/` that implements one or more **hook interfaces** from `core/feature/`.
Each hook interface stands for one injection point in Minecraft. A mixin or Fabric hook in `platform/` loops over
the registered features of that type and calls them.

## Hook interfaces

All extend `Feature` (`isActive()`, `priority()`; lower priority runs first).

| Interface | Called from | When |
|---|---|---|
| `HandledScreenFeature` | `HandledScreenMixin` | Drawing a slot / clicking in a container whose title matches `inventoryName()` |
| `LivingEntityFeature` | `LivingEntityMixin` | Swing duration and attack animation; the first feature to cancel `cir` wins |
| `EntityRenderFeature` | `EntityRenderDispatcherMixin`, `EntityScaleHelper` | Model scale, per-axis model shape (`multiplyModelShape`), name tag scale, hiding entities |
| `HeldItemRenderFeature` | `ItemInHandRendererMixin` | Transforming the first-person held item |
| `CameraFeature` | `MinecraftMixin`, `HudMixin` | Camera perspective cycling, forcing the crosshair |
| `MouseFeature` | `MouseMixin` | Mouse sensitivity multiplier |
| `ItemRightClickFeature` | `platform/hook/UseHandlers` | Right-clicking with an item |
| `BlockBreakFeature` | `MultiPlayerGameModeMixin` → `platform/hook/BlockHandlers` | The player broke a block on this client (`destroyBlock` HEAD, state from before the break), **only while on SkyBlock**. Server-side breaks (cane falling, abilities) are not reported. Used by `CropFeverFeature` |
| `AfterTickFeature` | `platform/hook/TickHandlers` | End of every client tick, **only while on SkyBlock** |
| `GameMessageListeningFeature` | `platform/hook/ChatHandler` | Every incoming game (chat) message |
| `RawGameMessageListeningFeature` | `SystemChatPacketMixin` → `ChatHandler.onRawGameMessage` | Every game message as the server sent it, before Fabric's events and other mods cancel or rewrite it |
| `RawInputFeature` | `KeyboardHandlerMixin` (`keyPress`), `MouseMixin` (`onButton`) | Raw key and mouse button events (press, release, repeat) at the head of the handler, before screens and key mappings. Cancelling `ci` swallows the event. Used by `MacroFeature` |
| `TooltipFeature` | `platform/hook/TooltipHandlers` (Fabric `ItemTooltipCallback`) | Every item tooltip, every frame, **only while on SkyBlock**: the feature appends lines to the list. Check the open screen/item yourself and keep it to cheap lookups. Used by `GemstoneSellHintFeature` |
| `HudRenderFeature` | `platform/hook/HudHandlers` | Every frame on top of the HUD, **only while on SkyBlock** and not hidden with F1 |
| `ServerParticleFeature` | `ServerParticlesMixin` | Every particle packet of the server, before its particles spawn; cancelling `ci` drops them. Also off SkyBlock. Client-side particles (torches, ...) never come through. Up to hundreds per tick, so check the particle type first. Used by `FireVeilFeature` |
| `WorldRenderFeature` | `platform/hook/WorldRenderHandlers` (Fabric `LevelRenderEvents.COLLECT_SUBMITS`) | Every frame, also off SkyBlock: submit in-world geometry, relative to the camera. Used by `FireVeilFeature` |
| `FogFeature` | `AtmosphericFogEnvironmentMixin`, `FogRendererMixin`, `LevelRendererSkyMixin`, `EntityRenderDispatcherMixin`, `BlockEntityRenderDispatcherMixin`, `SectionOcclusionGraphMixin` | Every frame: changes the computed atmospheric `FogData` (never called for water, lava, powder snow, blindness or darkness fog; gets the `ClientLevel`, the `Camera` and the rain level), `fogComputed` after every `setupFog` (also for inactive features), can skip the sky pass and report a `cullDistance()` beyond which terrain, entities and block entities are not drawn (via `FogCulling`). Render-side only, used by `CustomFogFeature`, which also implements `AfterTickFeature` to spawn its Moist Air particles |

The dispatchers check `isActive()` first, with one exception: `GameMessageListeningFeature` is called
unconditionally, so it must check `isActive()` and `SkysensClient.getInstance().isOnSkyBlock()` itself
(see `ChatCommandFeature`). Messages SkySens sends itself are skipped (`ClientUtil.isSendingOwnMessage()`). Messages
hidden by the chat filter are still delivered to the other features.

`RawGameMessageListeningFeature` is also called unconditionally. Use it for parsers that need Hypixel's original
message: other mods (Skyblocker, SkyHanni) cancel some messages ("Profile ID: ...") and rewrite others (Skyblocker
adds prices to the `[Sacks]` hover) before `GameMessageListeningFeature` sees them. `SackTracker` and `ProfileService`
use it. Features that react to what is actually shown in chat keep using `GameMessageListeningFeature`.

`RawInputFeature` sees **every** key/button event of the game window, also off SkyBlock, in any screen and while typing
into text fields, so the dispatcher only checks `isActive()` and the feature has to gate itself (SkyBlock, open screen,
focused text field; see `MacroGate`). Cancel only when you really handled the event: the contract is "consume the key
only when an action ran", otherwise other bindings and mods must still receive it. `action` is the GLFW action
(1 press, 0 release, 2 repeat). See [platform.md](platform.md#raw-input-hooks).

## Movable HUDs

Every HUD element should be movable in the HUD editor (`/skysens hud`, or "Edit HUD Positions" in General). Implement
`core/hud/MovableHud` for it: size, position and scale getters/setters, a preview that also works without data, and a
reset. A `HudRenderFeature` returns its elements from `movableHuds()`; HUDs that don't belong to a feature register in
`HudRegistry` (see `SecondaryActionBarHud`, registered in `HudHandlers`). While the editor is open
`HudRegistry.isEditing()` is true and the live HUD isn't drawn, the editor draws the previews. Store positions in
percent of the screen; for an element with a fixed default place use `HudPosition`, which keeps the default until the
element is moved. `snapshot()` must capture the stored values (including a "moved" flag), so undo doesn't turn a default
position into a fixed one.

Editor controls (`ui/HudEditorScreen`):

| Input | Effect |
|---|---|
| Left drag | Move; snaps to screen edges, screen centre and other elements, with guide lines |
| Shift while dragging | No snapping |
| Arrow keys | Move the hovered or last selected element by 1 GUI pixel, with Shift by 10 |
| Ctrl + mouse wheel | Scale |
| Right click | Reset position and scale |
| Ctrl + Z | Undo moves, scaling and resets, newest first |

The hint and the element labels use the SkySens font and theme (`UiText`); the previews are drawn as the live HUD
is, in the game's font. The snap rules and the placement of the help box (it moves out of the way of elements and is hidden while dragging) are
in `ui/HudEditorLayout`, which has no Minecraft dependencies and is unit tested.

## Secondary action bar

`ClientUtil.sendSecondaryActionBar` shows one line above the vanilla action bar. Without override a message waits
while another one is shown, and is thrown away if it has waited more than 5 s (`notification/MessageQueue`), so
nothing shows up long after it happened. With override it replaces the shown message at once. Don't use it for
things that come in bursts, give those their own HUD.

## Cheap drop feed

With *Chat Filter → Collect Cheap Drops* on, `features/chatfilter/CheapDropFilter` hides cheap non-boss drop lines
(known price under the limit) and hands them to `CheapDropFeedFeature`: the drop feed HUD (`DropFeed`, one line per
item id and rarity (the message's "RARE DROP!", "PET DROP!", "GOOD CATCH!" ...; pest loot has none), at most 5, gone
some seconds after the line's last drop; below them one line per Pristine proc or Compact find, newest first,
also at most 5, never added up) and a client-side chat summary every few minutes (`DropSummary`, per item without rarity, including
the procs, timed from the first drop since the last one). Both have their own toggle; with both off the drops
stay in chat. Collected drops are kept over server switches and cleared on disconnect. Only the chat line is hidden:
trackers, loot share and BI read the raw packet and see every drop.

## Fire Veil

*Visuals → Fire Veil* hides the flames of Fire Veil Wands, separately for the own and for other players' wands, and can
show a replacement around those casters (`features/visuals/fireveil/`).

- The server only sends flame particles, not who cast them. `VeilTracker` (pure, unit tested) works that out: candidates
  are players who hold the wand or held it in the last seconds, for the own player only after using it. A flame with the
  veil's speed goes to the candidate whose ring it fits best, judged against their positions of the last half second,
  because client and server positions differ while moving. Candidates that already have a veil win close calls.
- A veil is *active* (its replacement is drawn) once flames were seen on several sides of the caster, and ends shortly
  after its last flame. So a failed cast draws nothing, and neither does someone who only holds the wand next to a caster.
  Two players casting on the same spot can't be told apart; only one replacement is drawn then.
- Flames that fit nobody stay visible.
- `VeilRules` holds everything assumed about the server's packets (speed, radius, durations). Check it against a capture
  when flames stay visible, see [../testing.md](../testing.md#fire-veil).
- `/skysens fireveil test` (`FireVeilSimulator`) is only for singleplayer worlds that aren't open to LAN: the command
  `requires` it, `start` checks it and a running test stops without it. `capture` works everywhere.
- The test's dummy exists only on the client, so it must not be clickable,
  push anyone or block placing: otherwise the client sends packets with an id the server doesn't know, or moves
  differently.
- `render/`: `VeilRenderer` follows the caster and fades, `VeilShapes` has one method per drawn style, `VeilMesh` writes
  soft-edged shapes. To add a style: a constant in `FireVeilStyle` and a method in `VeilShapes`.

## Adding a feature

1. Create `features/<name>/<Name>Feature.java`, annotate it with `@SkySensFeature` (a marker only) and implement the
   hook interfaces it needs. `isActive()` usually just returns the feature's config toggle.
2. Add its options in `features/<name>/config/` and hang them into a category, either a new `@Category` field in
   `SkysensConfig` or an `@Accordion` in an existing category. See [config-and-persistence.md](config-and-persistence.md).
3. Register an instance in `FeatureService.register()`. Without this the feature never runs.
4. If no hook interface fits, add one. See [platform.md](platform.md).

A feature that other code needs to reach is kept as a field on `FeatureService` (e.g. `getRewardChestFeature()`) or
is a singleton (`DungeonRunDetector.getInstance()`, `CombatTracker`, `AfkTracker`, `SlayerTracker`).

### Larger features: macros

Most features are one class plus config. The conditional macros (`features/macro/`) are the biggest one and show how
a feature can have its own sub-architecture: `MacroFeature` is a thin `RawInputFeature` that hands every key event to
`MacroEngine`; the model, node/condition registries, engine, actions, analysis and editor screen are plain packages
below it, with their own explicit registries (`NodeTypes`, `ConditionTypes`, `PlaceholderRegistry`). The macro engine
reads game state only through the shared trackers in `skyblock/` (party, slayer, dungeon class, pet, sidebar events, mayor,
calendar, transfer cooldown). Developer guide: [macros.md](macros.md); user guide: [../features/macros.md](../features/macros.md).

## Events

For things that happen outside Minecraft's call graph there's a tiny synchronous bus in `core/event/`:

```java
EventListenerRegistry.REGISTRY.registerListener(this::onZoneChange, ZoneChangeEvent.class);
EventListenerRegistry.REGISTRY.fireEvent(new ZoneChangeEvent(...));
```

Listeners are matched by exact event class (no inheritance) and run on the firing thread. Existing events:

| Event | Fired by |
|---|---|
| `SkyblockJoinEvent`, `SkyblockQuitEvent` | `SkysensClient` (Hypixel Mod API location packet, disconnect) |
| `LocationChangeEvent`, `ZoneChangeEvent` | `LocationService` |
| `DungeonRunCompleteEvent` | `DungeonRunDetector` |
| `ProfileChangeEvent` | `ProfileService` (profile name from chat, or once from the tab list after joining) |
| `PartyJoinEvent`, `PartyLeaveEvent`, `PartyKickEvent`, `PartyMemberJoinEvent`, `PartyMemberLeaveEvent`, `PartyRoleChangeEvent`, `PartyMembersUpdateEvent` | `PartyTracker` (party chat messages, `/party list`, Mod API party info) |
| `CoopMemberJoinEvent`, `CoopMemberQuitEvent` | `CoopMemberTracker` ("<name> joined/left SkyBlock." in chat) |
| `CoopMembersUpdateEvent` | `CoopMemberTracker` (co-op widget in the tab list on the private island changed) |
| `SackItemsAddedEvent`, `SackItemsRemovedEvent` | `SackTracker` in `skyblock/sack/` (the "[Sacks] +N items, -N items." chat message, one event per direction) |
| `SackSummaryEvent` | `SackTracker`, the same message with both directions in one event (fired after the two above) |
| `ItemDropEvent` | `DropService` in `skyblock/drop/`: every physical drop exactly once (chat drop lines, sack summaries without compaction output and chat-reported items), see [bi.md#drops-t027](bi.md#drops-t027). Drop trackers listen here, not to chat or sack messages |
| `NetworthSnapshotChangedEvent` | `NetworthSnapshotStore` in `skyblock/networth/` (a container's content or the purse changed; only while BI tracks), see [networth.md](networth.md#container-readers-and-snapshot-store-t080) |
| `PetChangeEvent`, `PetLevelUpEvent`, `PetsMenuUpdateEvent` | `PetTracker` (chat, autopet, /pets menu, tab list; real changes only) |
| `DungeonClassChangeEvent`, `DungeonClassLevelUpEvent`, `DungeonPartyClassesUpdateEvent` | `DungeonClassTracker` (own class and the run party's classes; real changes only) |
| `DianaRitualChangeEvent`, `DianaDoingChangeEvent`, `GriffinBurrowDugEvent`, `MythologicalMobSpawnEvent`, `DianaTreasureEvent` | `DianaTracker` |
| `SidebarEventChangeEvent`, `MiningEventChangeEvent`, `JacobsContestChangeEvent`, `KuudraTierChangeEvent`, `GardenVisitorsChangeEvent` | `SidebarEventTracker` (never on the first read after joining) |
| `SkyblockCalendarEventChangeEvent` | `SkyblockEventCalendar` (event window starts/ends, checked once a second on SkyBlock) |
| `SlayerQuestStartEvent`, `SlayerBossSpawnEvent`, `SlayerBossCocoonEvent`, `SlayerQuestEndEvent` | `SlayerTracker` |
| `TransferCooldownStartEvent`, `TransferCooldownEndEvent`, `TransferCooldownDeniedEvent` | `TransferCooldownTracker` (server switch, cooldown over, "You may only use this command after Ns" message) |

Domain events go in `skyblock/event/`. An event that only matters inside one feature stays in that feature's
package (like `DungeonRunCompleteEvent`).

## Notifications

To tell the player something, use `NotificationService.getInstance().sendNotification(...)` (title, chat
or action bar, depending on the user's General settings; held back while AFK if configured), or `ClientUtil.sendPrefixed(...)` for
plain chat output.

Every notification has a `NotificationLevelEnum` (`.level(...)` on the builder, default `NORMAL`). `NORMAL` ones wait
while notifications are held (AFK, combat, dungeons/Kuudra, slayer quests); `IMPORTANT` ones ignore those holds and are
shown before queued normal ones. The user picks the level of each notification next to the feature's own option
(e.g. `OrderAlerts.outbidLevel`, `SlayerRngMeterAccordion.notifyWhenFullLevel`), so a new notification gets a
`NotificationLevelEnum` field in its feature's config (description suffixed with `NotificationLevelEnum.LEVELS_DESC`)
and passes it to `.level(...)`. `ClientUtil.sendDebug(...)` only prints when Dev → Debug Mode is on.
