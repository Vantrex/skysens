# Hypixel API fixtures

Used by `HypixelHttpClientTest` and `SkyblockProgressApiTest`; served by a mocked HTTP server, never fetched live.

| File | Source |
|---|---|
| `resources-collections.json` | Real answer of `GET https://api.hypixel.net/v2/resources/skyblock/collections` (public, no key), 2026-12-04, **trimmed** to Wheat, Cocoa Beans and Cobblestone and to the first unlock line per tier |
| `resources-items.json` | Real answer of `GET https://api.hypixel.net/v2/resources/skyblock/items` (public, no key), 2026-12-04, **trimmed** to Enchanted Diamond and the Wheat and Cobblestone minions, without skins |
| `profiles.json` | **Constructed, not captured**: no API key was available. Built from Hypixel's OpenAPI description of `/v2/skyblock/profiles` (`profile_id`, `cute_name`, `selected`, `game_mode`, `community_upgrades`, `members.<uuid>.profile.deletion_notice`) plus the member paths SkySens reads (`collection`, `player_data.crafted_generators`, `community_upgrades.upgrade_states`). All UUIDs are made up. Replace it with a redacted real answer (own and co-op UUIDs replaced, inventories dropped) once one can be captured with the key |

`profiles.json` holds three profiles of player `1f2e3d4c-5b6a-4798-8a7b-6c5d4e3f2a1b`:

- **Lemon** (selected, co-op): the player, B `2a2a…` (shares in the API test), C `3c3c…` (Collections API off), D
  `4d4d…` (left the co-op: has a deletion notice, ignored). Community upgrade `minion_slots` tier 2.
- **Apple** (ironman, solo).
- **Kiwi**: a co-op the player left (their own entry has a deletion notice), so it is not the player's profile.

Expected from it: Wheat 1,500 (tier 5 of 11, next 2,500), Cocoa Beans 80 (tier 1, next 200), Cobblestone 45,000
(tier 9 of 10, next 70,000); 6 unique minions (Wheat I-III, Cobblestone I-III) = 6 slots + 2 upgrades = 8, next slot at 15.
