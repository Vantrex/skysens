# Config, config screen and saved data

Everything is stored under `<minecraft>/config/skysens/`:

| File | Owner | Content |
|---|---|---|
| `config.json` | `SkysensConfig` (MoulConfig `ManagedConfig`) | All options |
| `sensitivity.json` | `SensitivityService` | Per-location/zone mouse sensitivity |
| `repositories/<ClassName>.json` | `RepositoryRegistry` | `SimpleKeyValueRepository`, `ProfitRepository`, `CoopRepository`, `BazaarOrderRepository`, `DungeonRunRepository`, `SlayerRngRepository`, `TrophyFrogRepository`, `WitchIngredientRepository`, `ActivePetRepository`, `DungeonClassRepository`, `TransferCooldownRepository`, `CompactorRepository`, `MacroRepository`, `RecentRangesRepository` |
| `repositories/ActivityTracker.json` | `ActivityTracker` | Activity timeline (saved by the tracker itself) |
| `bi/queue/<playerUuid>/<startMillis>.jsonl` | `BiQueue` | BI upload queue, one event per line, only while BI is on. Append-only, not a repository; see [bi.md](bi.md#upload-queue) |
| `networth/<playerUuid>/<profileId>.json.gz` | `NetworthSnapshotStore` | Networth snapshot store: the latest reading per container, only while BI tracks; never uploaded, deleted by "Delete my data". Directory, file and JSON field names and `ContainerKind` names are persisted; see [networth.md](networth.md#container-readers-and-snapshot-store-t080) |
| `networth/<playerUuid>/<profileId>.sent.json.gz` | `NetworthRecorder` (`SentStateFile`) | What the networth recorder last sent per account and profile (item set, seq, last full list, category and container records): the baseline of the next item diff. Deleted with the store directory by "Delete my data"; a missing or damaged file means the next item list is sent in full. Field names persisted; see [networth.md](networth.md#recorder-t082) |
| `networth/prices.json.gz`, `networth/catalog.json.gz` | `NetworthPriceFeed` | Last copy of the backend's networth price feeds (SkyHelper market prices, item catalog), so readings work while the backend is unreachable |
| `networth/queue-gap.txt` | `NetworthRecorder` | Epoch millis of the last time the BI upload queue dropped segments at its size cap; every profile's next networth item list is then sent in full |
| `networth/dumps/` | `NetworthDumpFeature` | `/skysens networth dump` files (menu and tab list captures) |

## Options (MoulConfig)

MoulConfig is the **data layer only**: annotations describe the option tree, and Gson persists every `@Expose`
field. The tree is:

```
SkysensConfig                       @Category fields, one per sidebar entry, in declaration order
└── <X>Category                     plain class; fields are options or @Accordion groups
    └── <Y>Accordion                plain class; nested accordions are allowed
        └── option fields           @Expose + @ConfigOption(name, desc) + one @ConfigEditor* annotation
```

Conventions:

- A feature's config classes live in `features/<name>/config/`. Categories that span several features stay in
  `config/categories/` (General, QOL, Misc, Dev); chat commands keep theirs in `chatcommand/config/`.
- Every persisted field needs `@Expose`. Initialise it with its default (`public boolean foo = true;`).
- Supported editors (what the custom screen can draw, see `ui/model/ConfigTree.kindOf`): `@ConfigEditorBoolean`,
  `@ConfigEditorSlider`, `@ConfigEditorDropdown`, `@ConfigEditorColour`, `@ConfigEditorText`, `@Accordion`, and the
  SkySens-specific `@ConfigEditorDynamicZoneDropdown` and `@ConfigEditorMultiSelect` (a `List<SomeEnum>` of checked
  constants, drawn by `MultiSelectWidget`, kept in the tree by `MultiSelectEditorStub`; an enum can implement `MultiSelectEntry` to leave constants out of the list). Any other editor shows as "unsupported" in the screen.
- `@ConfigEditorDynamicZoneDropdown` is registered as a custom processor in `SkysensConfig.getConfig()` and backed by
  `ZoneDropdownEditorStub`, which only exists so MoulConfig keeps the option in the tree.
- `guiTheme` and `guiFont` on `SkysensConfig` are `@Expose` without `@Category`, so they're saved but not shown as
  options. The theme picker in the screen header edits them.
- `@ConfirmEnable(title, message)` on a boolean option makes the toggle open a confirmation screen before it
  turns on (used by General → Updates → Auto-Update to Dev Builds). Turning it off needs no confirmation.
- `@ConfigDangerButton` on a button option that leads to deleting data draws it outlined in the theme's danger
  colour instead of as a neutral button (BI → Delete My Data).
- `@ConfigShownWhen(SomeCondition.class)` (a `BooleanSupplier` with a no-argument constructor) shows an option in
  the config screen and its search only while the condition is true; `ConfigTree.build` checks it when the screen
  opens (a hidden accordion hides its children). The value is kept and used while hidden. Used by "Share My Scale"
  (premium only, see [shared-player-scale.md](shared-player-scale.md)).
- `@ConfigPreview(SomePreview.class)` on a top-level `@Accordion` field shows a live preview panel next to that section
  while it is open (see [Live previews](#live-previews-configpreview)). Not persisted.
- Read options live: `SkysensConfig.getInstance().<category>.<accordion>.<field>`.

### Loading safety and migrations

- If `config.json` can't be parsed, MoulConfig would fall back to defaults and overwrite the file on the next save.
  `SkysensConfig` first copies the unreadable file to `config.json.broken-<timestamp>`.
- Moving an option to another category changes its JSON path, so existing values would be lost. Add a migration:
  one class per migration in `config/migration/` implementing `ConfigMigration`, e.g. `LegacySwingConfigMigration`
  (swing settings moved from QOL to Visuals) or `LegacyNotificationLevelsConfigMigration`.
  - `shouldMigrate(root)` checks the raw `config.json` (read before MoulConfig loads it) for the old path. It must
    turn false once the config has been saved, which happens naturally because the save drops keys that no longer
    exist on the config classes.
  - `migrate(root, config)` copies the old values into the loaded `SkysensConfig`. Don't save there.
  - Register it in the `MIGRATIONS` list in `ConfigMigrations`. `SkysensConfig.getConfig()` runs them in order and
    saves once if any applied; a failing migration is logged and skipped.
  - Never put migration logic into `SkysensConfig` itself.

## The config screen (`ui/`)

`/skysens` opens `SkysensConfigScreen`, a fully custom screen. MoulConfig's own GUI is not used.

- `ui/model/ConfigTree` builds `CategoryNode`/`OptionNode`s from MoulConfig's processor every time the screen
  opens, and assigns each option an `OptionKind`. A category's id is the name of its field in `SkysensConfig`
  (`biCategory`), which is what `SkysensConfigScreen.openOnCategory` takes. MoulConfig's own identifier (the field's
  `toString()`) is only used inside `ConfigTree` to find parent categories.
- The Dev category is only shown in a development environment, with debug mode on, or when the screen is opened with
  `showDev` (`ui/model/CategoryIds.visible`).
- `ui/WidgetFactory` maps `OptionKind` → widget in `ui/widget/`. A new editor type needs an `OptionKind`, a
  `kindOf` branch and a widget.
- `ui/render/`: themes (`ThemePreset`), fonts (`FontFamily`, TTFs in `assets/skysens/font/`), animation and drawing
  helpers.
- **Search** covers all leaf options (`ConfigTree.allLeaves`). Every word of the query has to occur, in any order,
  in the name, description, section or category names (`ui/model/SearchRank`); name hits come first and options
  that only match by section or category come last. Results show a breadcrumb; without any, a "Clear search"
  button is offered.
- **Sidebar sections:** none is marked while the page is at the top; scrolling one into the upper third (or clicking
  it) marks it.
- **Typing values:** every slider's value chip takes typed input (Enter or a click elsewhere applies it). It is
  clamped to the slider's `minValue`/`maxValue`, or to the wider limits of `@ConfigSliderManualInput`. Esc drops the
  edit, in text boxes too (they write live, so Esc restores the old text), without closing the screen.
- Widgets write straight into the config object, so features see changes at once. The file is written when the
  screen closes (`SkysensConfigScreen.removed()` → `saveToFile()`) and in the shutdown hook.

### Buttons, accent colour and names

- The accent colour marks the **active state** (selected tab or range, switched on) and a screen's **main action**
  (e.g. Apply). Every other button is neutral: `RenderUtil.neutralButton` / `ConfirmButtons.drawNeutral`, colours in
  `ui/render/ButtonColors` (mixed from the popover and text colours, contrast tested for all themes).
- Display names of options, sections and categories (`name = "..."`) use Title Case; short words (a, and, in, of, on,
  per, to, the, ...) stay lower case inside a name, and so do units in parentheses: "Out of Combat After (seconds)".
  Field names are JSON keys and never change for this.
- The warp menu (`ui/WarpToMenuScreen`) is a SkySens window at the menu scale with real button widgets, so it works
  with the keyboard; the HUD editor's hint and labels use the SkySens font and theme, its previews the game's font.

### Live previews (`@ConfigPreview`)

Like a crosshair preview: while a section with `@ConfigPreview` is open, `ui/preview/PreviewPanel` gives up a column on
the right of the content (up to 190 wide) and draws the section's `SectionPreview` there, level with the section and
kept in the viewport while the section scrolls. The column only appears or goes away when such a section opens or
closes (never on scroll). There is no panel in search mode, when the options would get narrower than 240, or when the
preview doesn't fit the viewport's height. If two preview sections are open, the more visible one gets the panel.

- A `SectionPreview` (no-argument constructor, one instance per screen opening) only reads the config; view state
  such as a rotation or the chosen hand lives in the instance, never in the config.
- 3D content is drawn with a picture-in-picture renderer: the preview submits a `PictureInPictureRenderState` with
  `g.guiRenderState.addPicturesInPictureState(...)`, and the renderer (registered in
  `platform/hook/PreviewRendererHooks` through Fabric's `PictureInPictureRendererRegistry`) draws it into its own
  texture. Render states take GUI coordinates and ignore the pose, so convert the box with `PreviewBox.of(g, ...)`
  (applies `UiScale.factor()` and takes the current scissor).
- Current previews (`features/visuals/preview/`):
  - **Held Item** (`HeldItemPreview`, `HeldItemPreviewRenderer`): the first-person held item with the transform of
    every active `HeldItemRenderFeature` (the same call as `ItemInHandRendererMixin`), right or left hand. The renderer
    replaces the box's orthographic projection with the game's hand projection (70°, near 0.05) and the box has the
    window's aspect, so it is a small copy of the screen; vanilla's at-rest item position (±0.56, -0.52, -0.72), then
    the item model in the first-person context. The item is the main hand item, else a diamond sword. Without a world
    no item stack can exist (item components are bound when a world is joined), so the box then says so. With
    "Enabled" off it shows the vanilla position. Behind the item is the current world view without the hand
    (`WorldViewSnapshot`): while the preview is shown, `GameRendererMixin` copies the main render target on the GPU
    after the world pass and before the hand pass (the GUI is drawn later), and the preview blits that copy (V flipped,
    render targets are bottom-up). Without a world it shows the sky backdrop instead.
  - **Player Scale** (`ScalePreview`, `ScalePreviewRenderer`, `StudioScenery`; studio look T068): the own model with
    its final per-axis scale (only while player scaling is on, as in the game) in a dark "studio": a rounded card with
    a vignette, a light drifting slowly across it and faint dust rising through it, on a glowing floor disc in the
    theme's accent colour with a soft shadow under the feet. The model is drawn true to a block ruler (T071): the view
    is sized for a default player (the scale-1 fit into the space between a top margin and the floor, minus a gutter
    for the ruler on each side), so smaller scales show a smaller model; only when the model would leave the box
    (T066's `InventoryPreviewScale.fit`) does the view zoom out. The zoom is computed from the animated scale, so it
    follows the model smoothly. Ruler, model and the disc's grid of one-block cells share the same pixels per block.
    The model is drawn at the player renderer's 15/16 size with the game's idle arm sway; scale changes ease in
    (exponential smoothing), the disc pulses when a value changes, and after a few seconds without input the model
    turns slowly. The ruler on the left has ticks every half block and numbers at whole blocks; when zoomed out they
    thin out to every 1/2/4/8 blocks, fading instead of popping. An accent marker on the ruler shows the model's
    height (hitbox, so the head reaches slightly above it, as in the game) with its value, e.g. "0.9 blocks", and a
    dashed guide to the model, so even a tiny model is easy to find. A line under the disc shows the X/Z width; it
    fades out while a zoomed-in model reaches into it. Drag to rotate, scroll to zoom (about the model's middle, up to
    4x; may crop), double-click or the Reset pill to restore the adaptive view. All of it is view state of the preview instance.
    Motion is computed from the clock while the preview is drawn (frame-rate independent; a long gap between frames
    snaps instead of animating), so nothing runs while it is hidden. The backdrop is drawn from two small generated
    textures (a radial glow and the disc) plus the card baked at the box's pixel size, rebuilt only on resize or theme
    change. The player model is drawn without an entity (like the vanilla skin widget), so it works without a world;
    the skin is the player's, else the account's.
  - The held item preview without a world draws a sky backdrop (`PreviewScenery`, plain GUI drawing): a gradient,
    the sun by day and a strip of clouds. In a world (before the first game view copy) the gradient and cloud tint
    are the level's environment attributes at the player's eyes (`SKY_COLOR` at the top, `FOG_COLOR` at the horizon,
    `CLOUD_COLOR`); without a world fixed day colours. The sun (`environment/celestial/sun.png`, additive blend like
    the game's sky) and clouds (`environment/clouds.png`) come from the active resource packs through the texture
    manager and follow a pack reload. Custom-sky mods are not reflected.
  - Each preview is clipped to its box (`PreviewBox` scissor), so extreme held item values or a zoomed model never
    draw over the hand switch or other options. `SectionPreview` also gets the mouse wheel over the panel
    (`PreviewPanel.mouseScrolled`, before the content scrolls).

## Repositories (`persistence/`)

`RepositoryRegistry` keeps one static instance per repository class. It loads them at startup, saves them in a
shutdown hook, and maps each class to `repositories/<SimpleClassName>.json` with Gson.

To add one:

1. Create a plain class with a no-arg constructor (the class lives with its feature, e.g.
   `features/bazaar/BazaarOrderRepository`).
2. Add a static field plus a line in both `loadRepositories()` and `saveRepositories()`.

For small values that don't deserve their own class (buff expiry times, …), use
`RepositoryRegistry.KEY_VALUE_REPOSITORY.put/get`.

**Saving:** repositories are written in the shutdown hook, or earlier with `RepositoryRegistry.saveRepository(obj)` where
losing a crash's worth of changes would hurt (the macro editor does this on every commit).

### Tolerant loading

`loadRepository` must not take the client down for a hand-edited or damaged file. If the JSON can't be parsed
(`JsonParseException`/`IllegalStateException`), the file is copied to `repositories/<ClassName>.json.broken-<epoch millis>`,
a warning is logged and the repository starts empty (a missing file also gives an empty instance). A file that parses but has
the wrong shape for a nested value is the repository's own business: `MacroRepository` keeps raw `JsonObject`s and parses them
defensively. A real `IOException` (unreadable file) still fails loudly. Tell users to send the `.broken-*` file when a bug
report says "my data is gone".

### Repositories added for trackers and macros

| Repository | Content | Written by |
|---|---|---|
| `ActivePetRepository` | `activePets`: profile name -> last seen active pet (`type`, `name`, `rarity`, `level`, `heldItem`, `skin`, `uuid`, `candyUsed`) | `PetTracker`, restored silently on `ProfileChangeEvent` |
| `DungeonClassRepository` | `selectedClasses`: profile -> `DungeonClass` name; `classLevels`: `"<profile>:<CLASS>"` -> last seen level | `DungeonClassTracker` |
| `CompactorRepository` | `profiles`: profile id -> `compactors` -> compactor key ("Combat") -> `threshold`, `seenAt`, `items` -> output name -> `input`, `amount`, `enabled`, `seenAt` | `CompactorTracker` (read-only from the open compactor menu), see [skyblock-and-integrations.md](skyblock-and-integrations.md#compactor-settings) |
| `TransferCooldownRepository` | `learnedCommands`: command roots learned from the "You may only use this command after Ns on the server!" message | `TransferCooldownTracker` |
| `MacroRepository` | `version` (int) and `workflows` (list of raw workflow JSON objects) | `MacroService.commit` (macro editor) |

`MacroRepository` is versioned JSON: nodes, ports and params are persisted *by id/name* (`trigger.hotkey`, `logic.switch`,
condition ids like `dungeon.floor`, enum constants such as `SINGLE`/`DOUBLE_TAP`), and keys or whole nodes that this version
does not know are kept (`extra`, `UnknownNode`) and written back, so a downgrade or a newer shared macro loses nothing. The
class name, `version`, `workflows` and every id/enum name inside the workflows are part of the persisted format: **never
rename**. Format details, the clipboard envelope and how to evolve the version: [macros.md](macros.md#data-model-and-json).
Pet, class and learned-command repositories are best-effort caches: tracker state is rebuilt from the game after a rejoin
(see [skyblock-and-integrations.md](skyblock-and-integrations.md#known-vs-unknown)), the saved value is only what was
seen last.

## Macro, transfer cooldown and dev options

All persisted names below are JSON keys in `config.json`; don't rename them.

| Option | Path | Default | Notes |
|---|---|---|---|
| Enable Macros | `macroCategory.enabled` | on | Master toggle. Off: `MacroFeature.isActive()` is false, no key is touched |
| Open Editor | `macroCategory.openEditor` | n/a | Button, no `@Expose`, not saved. Same as `/skysens macros` |
| Several Matches Warning | `macroCategory.multipleMatchWarning` | `CHAT` | `MatchWarningDisplay`: `CHAT`, `TOAST`, `OFF` |
| Several Matches Warning Level | `macroCategory.multipleMatchWarningLevel` | `IMPORTANT` | Level of that toast |
| Show Blocked Hint | `macroCategory.showBlockedHint` | on | Red hint for cooldown, rate limit, unknown state, transfer wait |
| Execution Log Size | `macroCategory.executionLogSize` | 50 | Slider 10-200, in memory only |
| (hidden) | `macroCategory.macroTutorialSeen` | off | Set when the editor tour was shown; `@Expose` without `@ConfigOption` |
| Wait for Transfer Cooldown | `generalCategory.waitForTransferCooldown` | off | Hold transfer-limited macro commands until the cooldown is over |
| Transfer Cooldown Queue | `generalCategory.transferCooldownQueueMode` | `KEEP_NEWEST` | `TransferCooldownQueueMode`: `KEEP_NEWEST` or `QUEUE_ALL` |
| Macros Outside SkyBlock | `devCategory.macroIgnoreSkyBlock` | off | Dev client only (`isDevelopmentEnvironment()`); lets macros fire off SkyBlock for offline testing |

The Macros category is a feature-owned category (`features/macro/config/MacroCategory`, "Macros" in the sidebar). The wait
options live in General because the transfer cooldown is generic SkyBlock knowledge, not a macro detail. Macro timings (double
tap 250 ms, long hold 450 ms, rate limit 500 ms, warning throttle 10 s) are constants in `MacroConstants`, deliberately not options.

## Compatibility rule

Users' files have to keep loading across updates, so these names are a persisted format:

- repository class simple names (they are the file names),
- `@Expose` field names in config and repository classes (they are the JSON keys),
- enum constant names stored in them.

Renaming any of these resets that data for every user unless you add a migration. Changing a package is safe.
