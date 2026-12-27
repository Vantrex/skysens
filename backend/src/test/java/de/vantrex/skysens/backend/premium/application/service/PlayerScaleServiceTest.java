package de.vantrex.skysens.backend.premium.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import de.vantrex.skysens.backend.MutableClock;
import de.vantrex.skysens.backend.auth.domain.AuthenticatedPlayer;
import de.vantrex.skysens.backend.common.error.ApiException;
import de.vantrex.skysens.backend.premium.application.port.in.PlayerScaleUseCase;
import de.vantrex.skysens.backend.premium.application.port.out.PlayerScaleRepository;
import de.vantrex.skysens.backend.premium.application.port.out.PremiumRepository;
import de.vantrex.skysens.backend.premium.domain.SharedScale;
import de.vantrex.skysens.shared.bi.api.ApiErrorCodes;
import de.vantrex.skysens.shared.bi.api.PlayerScaleRequest;
import de.vantrex.skysens.shared.bi.api.LegacyUniformScale;
import de.vantrex.skysens.shared.bi.api.PlayerShape;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import org.assertj.core.data.Offset;
import org.junit.jupiter.api.Test;

/**
 * Per-axis shapes (T058) without a database: validation, the list format with the uniform fallback for older mod
 * builds, and the ETag. The database round trip is covered by {@code PlayerScaleApiTest}.
 */
class PlayerScaleServiceTest {

    private final MutableClock clock = new MutableClock(Instant.parse("2026-12-04T12:00:00Z"));
    private final Set<UUID> premium = new HashSet<>();
    private final Map<UUID, PlayerShape> rows = new TreeMap<>();
    private final PlayerScaleService service = new PlayerScaleService(clock, new FakePremium(), new FakeScales(),
            (player, name, at) -> { });
    private final AuthenticatedPlayer caller = new AuthenticatedPlayer(UUID.randomUUID(), "Shaper");

    @Test
    void perAxisShapeIsListedWithTheGeometricMeanAsUniformScale() {
        premium.add(caller.uuid());
        service.share(caller, new PlayerScaleRequest(1.5f, 2f, 1.5f, 0.5f));

        PlayerScaleUseCase.Snapshot snapshot = service.shared();
        String key = caller.uuid().toString();
        assertThat(snapshot.body().shapes()).containsEntry(key, new PlayerShape(2f, 1.5f, 0.5f));
        // cube root of 2 * 1.5 * 0.5
        assertThat(snapshot.body().scales().get(key)).isCloseTo((float) Math.cbrt(1.5), Offset.offset(1e-6f));
    }

    @Test
    void legacyAndPerAxisSharesAreCountedPerDayWithoutKeepingPlayers() {
        premium.add(caller.uuid());
        service.share(caller, LegacyUniformScale.request(1f));
        service.share(caller, LegacyUniformScale.request(1.2f));
        service.share(caller, new PlayerScaleRequest(1f, 1f, 2f, 1f));

        assertThat(service.legacyUsage().legacyPuts()).isEqualTo(2);
        assertThat(service.legacyUsage().legacyPlayers()).isEqualTo(1);
        assertThat(service.legacyUsage().axisPuts()).isEqualTo(1);

        clock.advance(Duration.ofDays(1));
        service.purgeExpired();
        assertThat(service.legacyUsage().legacyPuts()).isZero();
        assertThat(service.legacyUsage().legacyPlayers()).isZero();
        assertThat(service.legacyUsage().axisPuts()).isZero();
    }

    @Test
    void readsAreCountedPerVersionWithBoundedKeys() {
        service.recordRead(null);
        service.recordRead("1.0.5-alpha.3");
        service.recordRead("1.0.5-alpha.3");
        service.recordRead("bad value\nline");
        service.recordRead("x".repeat(33));
        for (int i = 0; i < 40; i++) {
            service.recordRead("9.9." + i);
        }

        Map<String, Long> reads = service.legacyUsage().reads();
        assertThat(reads).containsEntry("none", 1L).containsEntry("1.0.5-alpha.3", 2L);
        assertThat(reads.get("other")).isGreaterThanOrEqualTo(2L);
        assertThat(reads).hasSizeLessThanOrEqualTo(LegacyScaleUsage.MAX_VERSIONS + 1);

        clock.advance(Duration.ofDays(1));
        service.purgeExpired();
        assertThat(service.legacyUsage().reads()).isEmpty();
    }

    @Test
    void rejectedSharesAreNotCounted() {
        assertThatThrownBy(() -> service.share(caller, LegacyUniformScale.request(1f))).isInstanceOf(ApiException.class);
        assertThat(service.legacyUsage().legacyPuts()).isZero();
    }

    @Test
    void uniformShareOfAnOlderBuildReplacesTheWholeShape() {
        premium.add(caller.uuid());
        service.share(caller, new PlayerScaleRequest(1f, 2f, 1f, 3f));
        service.share(caller, LegacyUniformScale.request(0.5f));

        assertThat(rows).containsEntry(caller.uuid(), LegacyUniformScale.shape(0.5f));
        assertThat(service.shared().body().shapes()).containsEntry(caller.uuid().toString(), LegacyUniformScale.shape(0.5f));
        assertThat(service.shared().body().scales()).containsEntry(caller.uuid().toString(), 0.5f);
    }

    @Test
    void invalidShapesAreRefused() {
        premium.add(caller.uuid());
        List<PlayerScaleRequest> invalid = List.of(
                new PlayerScaleRequest(1f, 3.5f, 1f, 1f),
                new PlayerScaleRequest(1f, 1f, 0.01f, 1f),
                new PlayerScaleRequest(1f, 1f, 1f, Float.NaN),
                new PlayerScaleRequest(1f, 2f, null, null),
                LegacyUniformScale.request(4f),
                LegacyUniformScale.request(null));
        for (PlayerScaleRequest request : invalid) {
            assertThatThrownBy(() -> service.share(caller, request)).as(request.toString())
                    .isInstanceOfSatisfying(ApiException.class,
                            e -> assertThat(e.code()).isEqualTo(ApiErrorCodes.INVALID_REQUEST));
        }
        assertThatThrownBy(() -> service.share(caller, null)).isInstanceOf(ApiException.class);
        assertThat(rows).isEmpty();
    }

    @Test
    void premiumIsCheckedBeforeTheShape() {
        assertThatThrownBy(() -> service.share(caller, new PlayerScaleRequest(1f, 2f, 1f, 1f)))
                .isInstanceOfSatisfying(ApiException.class,
                        e -> assertThat(e.code()).isEqualTo(ApiErrorCodes.NOT_PREMIUM));
        assertThat(rows).isEmpty();
    }

    @Test
    void etagChangesWhenOnlyTheWidthOrDepthChanges() {
        premium.add(caller.uuid());
        service.share(caller, new PlayerScaleRequest(1f, 1f, 1f, 1f));
        String before = service.shared().etag();

        service.share(caller, new PlayerScaleRequest(1f, 2f, 1f, 1f));
        String widthChanged = service.shared().etag();
        assertThat(widthChanged).isNotEqualTo(before);

        service.share(caller, new PlayerScaleRequest(1f, 2f, 1f, 0.5f));
        assertThat(service.shared().etag()).isNotEqualTo(widthChanged);
    }

    private final class FakePremium implements PremiumRepository {
        @Override
        public boolean isPremium(UUID player) {
            return premium.contains(player);
        }

        @Override
        public List<UUID> all() {
            return new ArrayList<>(premium);
        }
    }

    private final class FakeScales implements PlayerScaleRepository {
        @Override
        public void put(UUID player, PlayerShape shape, Instant at) {
            rows.put(player, shape);
        }

        @Override
        public boolean delete(UUID player) {
            return rows.remove(player) != null;
        }

        @Override
        public List<SharedScale> premiumScales() {
            return rows.entrySet().stream().filter(e -> premium.contains(e.getKey()))
                    .map(e -> new SharedScale(e.getKey(), e.getValue())).toList();
        }
    }
}
