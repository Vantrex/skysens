# Price feed fixtures

Used by `PriceFeedHttpClientsTest`; served by a mocked HTTP server, never fetched live.

| File | Source |
|---|---|
| `items.json` | Real answer of `GET https://api.hypixel.net/v2/resources/skyblock/items` (public, no key), 2026-12-06, **trimmed** to Helmet of Divan (gemstone slots with unlock costs), Terror Helmet (essence and item star costs, prestige), Arachne's Boots (co-op soulbound, NPC price), Spruce Wood Stairs (fractional NPC price), Mandraa, Starred Adaptive Boots (a slot without unlock cost), without skins; plus one constructed entry without an `id` (must be skipped) |
