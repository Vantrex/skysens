-- T078: the price feed for networth (docs/architecture/networth.md#price-feed-backend). One row per feed, the last good
-- download: 'market' (SkyHelper's market prices, a flat id -> price JSON object) and 'catalog' (Hypixel's public items
-- resource reduced to what the valuation engine needs). Overwritten by each good download, so a restart serves the
-- copy at once; a failed download never touches it. No player data.
CREATE TABLE price_feed (
    name          VARCHAR(32) PRIMARY KEY,       -- 'market', 'catalog'
    fetched_at    TIMESTAMP WITH TIME ZONE NOT NULL, -- last good download (the content may be older if unchanged)
    etag          VARCHAR(64) NOT NULL,          -- strong ETag of the content, quoted
    data          BYTEA NOT NULL                 -- the JSON body as served, gzipped
);
