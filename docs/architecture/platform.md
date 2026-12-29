# Platform layer: mixins and Fabric hooks

`platform/` is the only place that hooks into Minecraft. Keep logic out of it: a mixin finds the features for its
injection point and delegates to them.

- `platform/mixin/`: all mixins, package `de.vantrex.skysens.client.platform.mixin`.
- `platform/hook/`: Fabric API callbacks, registered from `SkysensClient.onInitializeClient()`:
  `UseHandlers` (use item), `TickHandlers` (end of client tick), `ChatHandler` (incoming game messages, and
  intercepting a bare `!warpto`), `KeyHandlers` (key mappings, category `key.category.skysens.main`),
  `HudHandlers` (HUD elements: the secondary action bar, see `ClientUtil.sendSecondaryActionBar`; wraps the vanilla
  action bar and the secondary one so `ActionBarLayout` can lift them above Inventory HUD+; and one element that
  draws every `HudRenderFeature`), `PreviewRendererHooks` (picture-in-picture renderers of the config screen
  previews, see [config-and-persistence.md](config-and-persistence.md#live-previews-configpreview)),
  `WorldRenderHandlers` (in-world drawing of every `WorldRenderFeature`, see [World rendering](#world-rendering)).

## Current mixins

| Mixin | Target | Purpose |
|---|---|---|
| `HandledScreenMixin` | `AbstractContainerScreen` | `HandledScreenFeature`: slot drawing, clicks |
| `LivingEntityMixin` | `LivingEntity` | `LivingEntityFeature`: swing duration, attack animation |
| `EntityRenderDispatcherMixin` | `EntityRenderDispatcher` | `EntityRenderFeature`: hiding entities, scale context |
| `EntityRendererMixin` | `EntityRenderer` | Writes scale values into the render state, scales name tags |
| `LivingEntityRendererMixin` | `LivingEntityRenderer` | `OwnNameTagFeature`: `shouldShowName` returns no camera entity for the local player, so the own name tag shows in third person. `submit`: applies the per-axis model shape (width/depth from `SkysensRenderStateExt`) in the model's frame before `scale(state, pose)` |
| `InventoryScreenMixin` | `InventoryScreen` | T066: wraps `GuiGraphicsExtractor.entity` in `extractEntityInInventoryFollowsMouse` (also used by the creative inventory). For the local player and "Scale in Inventory Preview" on, draws the own per-axis scale via the pixels-per-block argument (uniform = own Y) and the render state shape (X/Y, Z/Y), shrunk by `InventoryPreviewScale` (one common factor, never above 1) so the model stays inside the preview box. Vanilla resets `state.scale` to 1 there, so the world path (`EntityScaleHelper`) does not apply |
| `EntityRenderStateMixin` | `EntityRenderState` | Duck interface `SkysensRenderStateExt` (extra fields on the render state) |
| `ItemEntityRendererMixin` | `ItemEntityRenderer` | Dropped item scale |
| `ItemInHandRendererMixin` | `ItemInHandRenderer` | `HeldItemRenderFeature`: held item transform |
| `GameRendererMixin` | `GameRenderer` | T067: before `renderItemInHand` in `renderLevel`, calls `WorldViewSnapshot.capture` (a GPU copy of the world view without the hand, only while the config screen's held item preview is shown) |
| `MultiPlayerGameModeMixin` | `MultiPlayerGameMode` | `BlockBreakFeature`: `destroyBlock` HEAD, the client breaks a block (read-only, no cancel) |
| `MinecraftMixin` | `Minecraft` | `CameraFeature`: perspective cycling; `stop()` asks `DevUpdateService` before quitting |
| `WindowMixin` | `Window` | Skips the close-button callback (shutdown watchdog) while the dev update question will show |
| `HudMixin` | `Hud` | `CameraFeature`: forced crosshair |
| `AtmosphericFogEnvironmentMixin` | `AtmosphericFogEnvironment` | `FogFeature`: `setupFog` TAIL, changes the frame's `FogData` (distances, colour, sky/cloud end). See [Fog hooks](#fog-hooks) |
| `FogRendererMixin` | `FogRenderer` | `FogFeature`: `setupFog` RETURN, `fogComputed(FogData)` for every fog feature, active or not. See [Fog hooks](#fog-hooks) |
| `BlockEntityRenderDispatcherMixin` | `BlockEntityRenderDispatcher` | `FogFeature`: `tryExtractRenderState` HEAD, returns no render state for block entities beyond the cull distance |
| `SectionOcclusionGraphMixin` | `SectionOcclusionGraph` | `FogFeature`: `@ModifyExpressionValue` on `ViewArea.getViewDistance()` in `isInViewDistance`, shrinks the terrain view distance to the cull distance |
| `LevelRendererSkyMixin` | `LevelRenderer` | `FogFeature`: `addSkyPass` HEAD (priority 500, before other mods), skips the sky pass like vanilla does with blindness |
| `MouseMixin` | `MouseHandler` | `MouseFeature`: sensitivity (`turnPlayer` redirect); `RawInputFeature`: `onButton` HEAD inject, see [Raw input hooks](#raw-input-hooks) |
| `KeyboardHandlerMixin` | `KeyboardHandler` | `RawInputFeature`: `keyPress` HEAD inject, see [Raw input hooks](#raw-input-hooks) |
| `ClientPlayNetworkMixin` | `ClientPacketListener` | Strips "Don't <action>!" from titles |
| `ServerCommandTreeMixin` | `ClientPacketListener` | Reads the server's command tree (priority 500, before Fabric merges client commands) for `CommandAliases` |
| `ServerStatsMixin` | `ClientPacketListener` | Feeds time and pong packets to `InternalStatsProvider`; the game time of time packets to `ServerTickCounter` from `handleSetTime` HEAD on the network thread (arrival time, the client-thread second call is skipped) |
| `ServerTickMixin` | `ClientCommonPacketListenerImpl` | `handlePing` (after `ensureRunningOnSameThread`, client thread): every `ClientboundPingPacket` → `ServerTickCounter`, only counted for the lag debug line (Hypixel doesn't send one per tick, T094) |
| `ServerParticlesMixin` | `ClientPacketListener` | `ServerParticleFeature`: `handleParticleEvent` after `ensureRunningOnSameThread` (client thread, once per packet), cancellable. Only the server's particles, never client-side ones |
| `SystemChatPacketMixin` | `ClientPacketListener` | `RawGameMessageListeningFeature`: system chat before Fabric's message events and other mods. Also `ServerTickCounter`: network-thread arrival time of each non-overlay chat packet (HEAD, off the client thread), and which packet the client thread is handling (until RETURN), so run start/end marks use the line's arrival time |
| `ChatComponentMixin` | `ChatComponent` | Messages other mods add straight to chat (no game message event) → `DungeonRunDetector` |
| `PlayerTabOverlayAccessor` | `PlayerTabOverlay` | `@Invoker` for the tab list entries |
| `InventoryHudKeyActionMixin` | Inventory HUD+ `KeyAction` (`@Pseudo`, `require = 0`) | Its key bindings ran → `ActionBarLayout.markDirty()` |

## Raw input hooks

`KeyboardHandlerMixin` (`KeyboardHandler.keyPress`) and the `onButton` inject in `MouseMixin` (`MouseHandler.onButton`) are
`@At("HEAD")` and `cancellable`. They run before screens, `EditBox` focus handling and `KeyMapping`s see the event, and
dispatch to every active `RawInputFeature` (`FeatureRegistry.getRawInputFeature()`, sorted by priority) until one cancels
`ci`. Events from other GLFW windows are ignored (`window != minecraft.getWindow().handle()`).

- Why not `KeyMapping.consumeClick()` from a tick hook (like `KeyHandlers`)? By then vanilla has already processed the
  press, so a key could not be *passed through when nothing ran*. Raw HEAD injects can.
- **Contract:** cancel only when the feature really handled the event (the macros: only when an action ran). Releases
  are never cancelled; a cancelled press must have its repeats cancelled too, otherwise vanilla sees a repeat without a press
  (`InputTracker.consume/isConsumed` does this for macros).
- The hook sits on the hottest path of the client. Look up cheaply first and do real work only for matching keys.
- The signatures were checked against 26.2 (`keyPress(long, int, KeyEvent)`, `onButton(long, MouseButtonInfo, int)`).
  After a Minecraft update `defaultRequire = 1` fails startup if they changed.

### Nothing may call GLFW during mod init

`onInitializeClient` runs before the window and GLFW are initialised. Anything that ends in GLFW at that point
(`InputConstants.Key.getDisplayName()`, `GLFW.glfwGetKeyName`, building key names for messages) crashes the game on
startup. `MacroService.init()` parses the saved macros on that path, so the macro validation (which builds messages with
key names) is **lazy** (`MacroService.validation()`), and the keybind conflict chat lines are skipped while there is no
player. Keep new init-time code free of key names, screens and window calls.

## Adding a mixin

1. Create the class in `platform/mixin/` and add its simple name to the `client` array of
   `mod/src/main/resources/skysens.client.mixins.json`. A mixin missing from that list is silently never applied.
2. `injectors.defaultRequire` is 1: an injection that matches nothing fails at startup. That is wanted, because it
   shows a broken target right after a Minecraft update instead of letting the feature quietly stop working.
3. Prefix injected handler names with `skysens$` (e.g. `skysens$drawSlot$Head`) so they can't clash with other
   mods' mixins. Not all existing handlers follow this yet.
4. To change behaviour, add a method to an existing hook interface in `core/feature/`, or create a new interface
   extending `Feature`. Give it a list in `FeatureRegistry` (field, `instanceof` branch in `register`, entry in
   `sort`) and loop over it in the mixin, checking `isActive()`. Name hook methods `<target>$Head` / `$Tail` after
   the injection point and pass the `CallbackInfo` so features can cancel.
5. To carry data between two injection points (e.g. render state extraction → submit), add a duck interface and
   implement it in a mixin on the target class, like `SkysensRenderStateExt`.

## Fog hooks

Since 1.21.6 `FogRenderer.setupFog` builds a new `FogData` per frame: it computes the colour, then calls the **first**
applicable `FogEnvironment` in the order lava, powder snow, blindness, darkness, water, atmospheric, then adds the
render distance fog. The result goes into the `Fog` uniform buffer (`fog.glsl`) that every world shader reads, and
its colour is the clear colour of the frame.

- `AtmosphericFogEnvironmentMixin` injects at the TAIL of `AtmosphericFogEnvironment.setupFog`, so it only runs when
  none of the special environments applies. Those keep vanilla fog without any check of ours.
  It passes the `ClientLevel`, the `Camera` and the rain level to `atmosphericFog$Tail`: the feature reads the time of
  day (`Level.getDefaultClockTime()`, sampled twice a second because it allocates) for the night colour and the sky
  light at the camera block (`getBrightness(LightLayer.SKY, camera.blockPosition())`) for the underground thickening.
- `LevelRendererSkyMixin` cancels `addSkyPass` at HEAD, like vanilla skips the sky in lava, powder snow and with
  blindness. The mixin has priority 500 so its handler runs before those of other mods: sky mods such as Skyboxify
  queue their draws at HEAD of `addSkyPass` and only draw and clear that queue inside the pass, so cancelling after
  them lets the queue grow every hidden frame and freezes the game when the sky returns. One exception: when a
  resource reload asked for a new `SkyRenderer` (a request that only lasts one frame) the method runs on to rebuild
  it and is cancelled right before `addPass` instead. `CustomFogFeature` only cancels for frames whose `FogData` it
  changed itself.
- `FogRendererMixin` injects at RETURN of `FogRenderer.setupFog` and calls `fogComputed(FogData)` on every fog
  feature, active or not. `CustomFogFeature` compares the object with the one it overrode to know the frame is its own
  (not water, lava, blindness...) and then publishes `cullDistance()`.
- Culling (`FogFeature.cullDistance()`, only with an opaque fog colour once fully faded in): `EntityRenderDispatcherMixin`
  (`shouldRender` HEAD, never the camera entity, its vehicle or glowing entities), `BlockEntityRenderDispatcherMixin`
  and `SectionOcclusionGraphMixin` ask `FogCulling` (core), which takes the largest cull distance of all fog features.
  The occlusion graph is cached, so the feature calls `LevelRenderer.sectionOcclusionGraph().invalidate()` when the
  chunk radius changes (never `allChanged()`, which rebuilds meshes).
- The fog uniform is shared by terrain, entities, beacon beams, lines and normal world text, so a short fog also covers
  far beacon beams and outline boxes. See-through text (`IS_SEE_THROUGH` in `text.fsh`) and GUI are not fogged.
- These hooks only change values the renderer computed for the current frame. They never touch `Options` (changing
  render distance sends `ServerboundClientInformationPacket`), the camera, the player or the network.

## World rendering

`WorldRenderHandlers` calls every active `WorldRenderFeature` from Fabric's `LevelRenderEvents.COLLECT_SUBMITS`. Features
don't draw there, they submit: `context.submitNodeCollector().submitCustomGeometry(poseStack, renderType, renderer)`. The
renderer runs later in the frame, so copy what it needs (positions, colours) first. The pose has no translation: subtract
`context.levelState().cameraRenderState.pos` from world positions, as doubles, before making floats of them.

`features/visuals/fireveil/render/VeilRenderType` is an example of an own pipeline for translucent light: premultiplied
alpha (so one draw can cover and add light), depth tested without writing depth (depth is reversed, so the test is
`GREATER_THAN_OR_EQUAL`), no culling, fades into fog.

## Access widener

`mod/src/main/resources/skysens.accesswidener` (named `official`) opens up members a mixin `@Shadow`/`@Accessor` can't
reach. All current entries serve the custom config screen's rendering (`GuiGraphicsExtractor` scissor stack, fill
and blit internals, `RenderPipelines.GUI_SNIPPET`).

## Verifying

After touching mixins, build, start `runClient` and check `run/logs/latest.log` for `Mixin apply failed`,
`InvalidMixinException` or `ClassNotFoundException`. Then trigger the hooked behaviour in game; see
[../testing.md](../testing.md).

## Command aliases

`/sens` (same as `/skysens`) and `/bi` (same as `/skysens bi`) are registered in `SkysensClient.registerCommands` with a
`requires(CommandAliases.isAvailable(..))` check. `core/command/CommandAliases` holds the names the connected server's
own command tree already uses; `ServerCommandTreeMixin` refreshes it on every commands packet (server switch, tree
update) and it is cleared on disconnect. While the server has the command, the alias node fails `requires`: Fabric
doesn't execute it (the line goes to the server) and doesn't merge it into the completion tree. The mixin must run
before Fabric's RETURN injection (hence `priority = 500`), or SkySens' own nodes would show up as the server's.
