-- T087: the patch radar (docs/architecture/patch-radar.md). One row per Hypixel Team thread of the SkyBlock alpha and
-- patch notes forums: public forum data, no player data, kept. Written only by the backend's poller; the lines are
-- matched again (same row) when Hypixel's items resource names new items.
CREATE TABLE patch_note (
    thread_id     BIGINT PRIMARY KEY,                -- the forum thread id
    source        VARCHAR(8) NOT NULL,               -- 'ALPHA', 'LIVE'
    title         VARCHAR(300) NOT NULL,
    url           VARCHAR(500) NOT NULL,             -- https://hypixel.net/threads/...
    published_at  TIMESTAMP WITH TIME ZONE NOT NULL, -- the thread's post time (feed pubDate)
    fetched_at    TIMESTAMP WITH TIME ZONE NOT NULL, -- when the lines were read
    complete      BOOLEAN NOT NULL,                  -- false: lines from the feed's cut-off copy, the page failed
    lines         JSONB NOT NULL                     -- { "v": 1, "lines": [ { "s", "d", "t", "i": [item ids] } ] }
);
CREATE INDEX patch_note_published ON patch_note (published_at DESC, thread_id DESC);
