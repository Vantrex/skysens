package de.vantrex.skysens.client.skyblock.reward;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Collects a {@link RewardBlock} from the chat lines Hypixel sends one by one (T028). Formats from the user's logs
 * (26.1.2 profile, up to 2026-11-30), colour codes stripped:
 * <pre>
 * ▬▬▬▬▬▬▬▬ (64 x)
 *   LAPIS CORPSE LOOT!
 *
 *   REWARDS
 *     Yellow Goblin Egg
 *     ☘ Fine Peridot Gemstone x4
 *     Glacite Powder x4,034
 * ▬▬▬▬▬▬▬▬
 * </pre>
 * The same for "  CHEST LOCKPICKED " and "  CRYSTAL NUCLEUS LOOT BUNDLE "; a visitor's "OFFER ACCEPTED with Carpenter
 * (RARE)" has no closing bar and ends with the next line that isn't indented. Reward lines are indented by four
 * spaces. A block also ends after {@link #TIMEOUT_MS} without a line. Pure; the caller passes the time.
 */
public final class RewardBlockParser {

    /** A block whose lines stopped coming is finished after this long. */
    public static final long TIMEOUT_MS = 2_000L;

    private static final Pattern CORPSE = Pattern.compile("^(\\w+) CORPSE LOOT!$");
    private static final Pattern VISITOR = Pattern.compile("^OFFER ACCEPTED with (.+) \\((\\w+)\\)$");
    private static final String CHEST_LOCKPICKED = "CHEST LOCKPICKED";
    private static final String NUCLEUS = "CRYSTAL NUCLEUS LOOT BUNDLE";
    private static final String EXCAVATION = "EXCAVATION COMPLETE";
    private static final String REWARDS = "REWARDS";
    private static final String REWARD_INDENT = "    ";

    private RewardBlock.Kind kind;
    private String detail;
    private String rarity;
    private final List<String> lines = new ArrayList<>();
    private long lastLineMs;

    /**
     * Reads one chat line (colour codes stripped, not trimmed). Returns the block this line finished, else null. A line
     * that ends a block may start the next one.
     */
    public @Nullable RewardBlock accept(@NotNull String line, long now) {
        final String trimmed = line.trim();
        if (this.kind != null) {
            if (trimmed.isEmpty() || trimmed.equals(REWARDS)) {
                this.lastLineMs = now;
                return null;
            }
            if (line.startsWith(REWARD_INDENT) && !trimmed.startsWith("▬")) {
                this.lines.add(trimmed);
                this.lastLineMs = now;
                return null;
            }
            // the closing bar, or anything else: the block is over
            final RewardBlock finished = this.finish();
            this.start(trimmed, now);
            return finished;
        }
        this.start(trimmed, now);
        return null;
    }

    /** The open block if no line came for {@link #TIMEOUT_MS}, else null. */
    public @Nullable RewardBlock poll(long now) {
        if (this.kind != null && now - this.lastLineMs > TIMEOUT_MS) {
            return this.finish();
        }
        return null;
    }

    private void start(String trimmed, long now) {
        final Matcher corpse = CORPSE.matcher(trimmed);
        final Matcher visitor = VISITOR.matcher(trimmed);
        if (trimmed.equals(CHEST_LOCKPICKED)) {
            this.open(RewardBlock.Kind.CHEST_LOCKPICKED, null, null, now);
        } else if (trimmed.equals(NUCLEUS)) {
            this.open(RewardBlock.Kind.CRYSTAL_NUCLEUS, null, null, now);
        } else if (trimmed.equals(EXCAVATION)) {
            this.open(RewardBlock.Kind.EXCAVATION, null, null, now);
        } else if (corpse.matches()) {
            this.open(RewardBlock.Kind.CORPSE, corpse.group(1).toUpperCase(Locale.ROOT), null, now);
        } else if (visitor.matches()) {
            this.open(RewardBlock.Kind.VISITOR, visitor.group(1), visitor.group(2).toUpperCase(Locale.ROOT), now);
        }
    }

    private void open(RewardBlock.Kind kind, @Nullable String detail, @Nullable String rarity, long now) {
        this.kind = kind;
        this.detail = detail;
        this.rarity = rarity;
        this.lines.clear();
        this.lastLineMs = now;
    }

    private RewardBlock finish() {
        final RewardBlock block = new RewardBlock(this.kind, this.detail, this.rarity, List.copyOf(this.lines));
        this.kind = null;
        this.lines.clear();
        return block;
    }

}
