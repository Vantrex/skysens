package de.vantrex.skysens.client.features.visuals.fireveil;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Tells which player a Fire Veil flame belongs to. Pure logic without Minecraft types; all times are milliseconds of
 * one clock passed in by the caller.
 * <p>
 * A player is a candidate while they hold the wand and for a while afterwards (people swap away right after casting),
 * the own player only after using it. A flame goes to the candidate whose veil it fits best: it should lie on the ring
 * around the caster, or right at the caster in case the flames start there. Candidates that already have a veil win
 * close calls. A veil counts as active once flames were seen on several sides of the caster, so the few flames where
 * two rings cross never start a second veil, and a cast that failed shows nothing.
 */
final class VeilTracker {

    /** Positions kept per player, one per tick: the server's idea of a position lags behind the client's. */
    private static final int HISTORY = 10;
    private static final int SECTORS = 8;
    private static final int SECTORS_TO_CONFIRM = 4;
    /** Flames closer to the caster than this count as started at the caster. */
    private static final double CENTRE_RADIUS = 1.0;
    private static final int CENTRE_FLAMES_TO_CONFIRM = 4;
    /** Added to the misfit (in blocks) of flames at the caster: the ring is the expected shape. */
    private static final double CENTRE_COST = 0.25;
    /** Added to the misfit of candidates without an active veil; less after an own cast, which is known to have happened. */
    private static final double UNCONFIRMED_COST = 0.5;
    private static final double UNCONFIRMED_OWN_COST = 0.25;
    private static final long NEVER = Long.MIN_VALUE / 2;

    private final Map<UUID, Candidate> candidates = new HashMap<>();

    /** Once per tick for every player: their position and whether they hold the wand (ignored for the own player). */
    void observe(UUID id, boolean own, double x, double y, double z, boolean holdsWand, long now) {
        Candidate candidate = this.candidates.get(id);
        if (candidate == null) {
            if (!own && !holdsWand) {
                return;
            }
            candidate = new Candidate(id, own);
            this.candidates.put(id, candidate);
        }
        if (holdsWand && !own) {
            candidate.lastCastSign = now;
        }
        candidate.addPosition(x, y, z);
    }

    /** The own player used the wand. Whether the cast worked only shows when flames arrive. */
    void ownUse(UUID id, double x, double y, double z, long now) {
        final Candidate candidate = this.candidates.computeIfAbsent(id, key -> new Candidate(key, true));
        if (candidate.size == 0) {
            candidate.addPosition(x, y, z);
        }
        candidate.lastCastSign = now;
    }

    /** Once per tick: ends veils without flames and forgets players who can't have one any more. */
    void expire(long now) {
        this.candidates.values().removeIf(candidate -> {
            candidate.endIfSilent(now);
            return !candidate.own && !candidate.eligible(now);
        });
    }

    void clear() {
        this.candidates.clear();
    }

    /** The caster a flame belongs to, which it then counts for. Empty when it fits nobody. */
    Optional<Caster> match(double x, double y, double z, float speed, long now) {
        if (Math.abs(speed - VeilRules.FLAME_SPEED) > VeilRules.FLAME_SPEED_EPSILON) {
            return Optional.empty();
        }
        Candidate best = null;
        double bestCost = Double.MAX_VALUE;
        for (final Candidate candidate : this.candidates.values()) {
            candidate.endIfSilent(now);
            if (!candidate.eligible(now)) {
                continue;
            }
            final double cost = candidate.fit(x, y, z) + candidate.priorCost();
            if (cost < bestCost) {
                bestCost = cost;
                best = candidate;
            }
        }
        if (best == null) {
            return Optional.empty();
        }
        best.addFlame(x, y, z, now);
        return Optional.of(new Caster(best.id, best.own));
    }

    /** Everyone who has a veil right now. */
    List<Caster> active(long now) {
        List<Caster> active = List.of();
        for (final Candidate candidate : this.candidates.values()) {
            if (this.isActive(candidate.id, now)) {
                if (active.isEmpty()) {
                    active = new ArrayList<>();
                }
                active.add(new Caster(candidate.id, candidate.own));
            }
        }
        return active;
    }

    /** Whether the player has a veil right now. */
    boolean isActive(UUID id, long now) {
        final Candidate candidate = this.candidates.get(id);
        return candidate != null && candidate.confirmed && now - candidate.lastFlame <= VeilRules.FLAME_GAP_MS;
    }

    record Caster(UUID id, boolean own) {
    }

    private static final class Candidate {

        private final UUID id;
        private final boolean own;
        private final double[] xs = new double[HISTORY];
        private final double[] ys = new double[HISTORY];
        private final double[] zs = new double[HISTORY];
        private int size;
        private int next;
        /** Last use (own) or last tick with the wand in hand (others). */
        private long lastCastSign = NEVER;
        private long lastFlame = NEVER;
        private int sectors;
        private int centreFlames;
        private boolean confirmed;

        private Candidate(UUID id, boolean own) {
            this.id = id;
            this.own = own;
        }

        private void addPosition(double x, double y, double z) {
            this.xs[this.next] = x;
            this.ys[this.next] = y;
            this.zs[this.next] = z;
            this.next = (this.next + 1) % HISTORY;
            this.size = Math.min(this.size + 1, HISTORY);
        }

        private boolean eligible(long now) {
            final long age = now - this.lastCastSign;
            return age <= VeilRules.LATCH_MS || this.confirmed && age <= VeilRules.MAX_LATCH_MS;
        }

        private void endIfSilent(long now) {
            if (now - this.lastFlame > VeilRules.FLAME_GAP_MS) {
                this.confirmed = false;
                this.sectors = 0;
                this.centreFlames = 0;
            }
        }

        private double priorCost() {
            if (this.confirmed) {
                return 0;
            }
            return this.own ? UNCONFIRMED_OWN_COST : UNCONFIRMED_COST;
        }

        /** Misfit in blocks against the best of the recent positions, {@link Double#MAX_VALUE} when out of reach. */
        private double fit(double x, double y, double z) {
            double best = Double.MAX_VALUE;
            for (int i = 0; i < this.size; i++) {
                best = Math.min(best, this.fitAt(i, x, y, z));
            }
            return best;
        }

        private double fitAt(int i, double x, double y, double z) {
            final double dy = y - this.ys[i];
            final double distance = Math.hypot(x - this.xs[i], z - this.zs[i]);
            if (dy < -VeilRules.MAX_BELOW || dy > VeilRules.MAX_ABOVE
                    || distance > VeilRules.RADIUS + VeilRules.RADIUS_TOLERANCE) {
                return Double.MAX_VALUE;
            }
            return Math.min(Math.abs(distance - VeilRules.RADIUS), distance + CENTRE_COST);
        }

        private void addFlame(double x, double y, double z, long now) {
            int bestIndex = 0;
            double best = Double.MAX_VALUE;
            for (int i = 0; i < this.size; i++) {
                final double cost = this.fitAt(i, x, y, z);
                if (cost < best) {
                    best = cost;
                    bestIndex = i;
                }
            }
            final double dx = x - this.xs[bestIndex];
            final double dz = z - this.zs[bestIndex];
            this.lastFlame = now;
            if (Math.hypot(dx, dz) < CENTRE_RADIUS) {
                this.centreFlames++;
            } else {
                final double turn = Math.atan2(dz, dx) / (2 * Math.PI) + 0.5;
                this.sectors |= 1 << Math.min((int) (turn * SECTORS), SECTORS - 1);
            }
            if (Integer.bitCount(this.sectors) >= SECTORS_TO_CONFIRM || this.centreFlames >= CENTRE_FLAMES_TO_CONFIRM) {
                this.confirmed = true;
            }
        }

    }

}
