# Patch radar fixtures (T087)

Cut from hypixel.net on 2026-12-08, public SkyBlock patch notes only. No player data:

- `alpha.rss`: the SkyBlock Alpha Network feed with only its first two Hypixel Team items; players' threads removed.
  The last item ("Constructed player thread", author `ExamplePlayer`, thread id 1000001) is constructed, to test that
  players' threads are ignored.
- `live.rss`: the SkyBlock Patch Notes feed with its first two items (all by the Hypixel Team).
- `thread.html`: a constructed page around the real body (`div.bbWrapper`) of the first post of
  "[December 7] Mining Remastered Alpha Testing #3". The real page's replies, reactions, user links and sidebar are
  left out; the second post (`ExamplePlayer`) is constructed.

Before adding a fixture: keep only Hypixel Team posts, and check for player names, e.g.
`grep -E 'data-author|dc:creator|members/|data-user-id' *`.
