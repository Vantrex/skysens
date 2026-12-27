package de.vantrex.skysens.backend.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.vantrex.skysens.backend.BiApiTestSupport;
import de.vantrex.skysens.shared.bi.api.ApiErrorCodes;
import de.vantrex.skysens.shared.bi.api.ApiPaths;
import de.vantrex.skysens.shared.bi.api.EventBatch;
import de.vantrex.skysens.shared.bi.api.EventDto;
import de.vantrex.skysens.shared.bi.api.EventPage;
import de.vantrex.skysens.shared.bi.api.IngestResult;
import de.vantrex.skysens.shared.bi.api.RejectedEvent;
import de.vantrex.skysens.shared.bi.event.EventLimits;
import de.vantrex.skysens.shared.bi.event.RejectReasons;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;

class IngestApiTest extends BiApiTestSupport {

    private EventPage events(String query) throws Exception {
        String body = mvc.perform(get(ApiPaths.EVENTS + query).header(HttpHeaders.AUTHORIZATION, bearer()))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return json.readValue(body, EventPage.class);
    }

    private long now() {
        return clock.millis();
    }

    @Test
    void resendingABatchStoresNothingTwice() throws Exception {
        EventDto a = ev("drop.item", "DELTA", now() - 1000).key("WHEAT").amount(3).coins(30)
                .attributes(Map.of("rarity", "COMMON")).dto();
        EventDto b = ev("time.active", "SPAN", now()).duration(60_000).dto();

        assertThat(ingest(a, b)).isEqualTo(new IngestResult(2, 0, List.of()));
        assertThat(ingest(a, b)).isEqualTo(new IngestResult(0, 2, List.of()));

        EventPage page = events("");
        assertThat(page.events()).hasSize(2);
        assertThat(page.events().get(1).event()).isEqualTo(a);
        assertThat(page.events().get(1).member()).isEqualTo(player.toString());
        assertThat(page.events().get(1).clockAdjusted()).isFalse();
    }

    @Test
    void duplicateInsideOneBatchCountsOnce() throws Exception {
        EventDto a = ev("drop.item", "DELTA", now()).dto();
        assertThat(ingest(a, a)).isEqualTo(new IngestResult(1, 1, List.of()));
    }

    @Test
    void invalidEventsAreRejectedOneByOneAndTheRestIsStored() throws Exception {
        EventDto good = ev("drop.item", "DELTA", now()).dto();
        EventDto badKind = ev("drop.item", "NOPE", now()).id("22222222-2222-2222-2222-222222222222").dto();
        EventDto badId = ev("drop.item", "DELTA", now()).id("not-a-uuid").dto();
        EventDto spanWithoutDuration = ev("time.active", "SPAN", now()).id("33333333-3333-3333-3333-333333333333").dto();

        IngestResult result = ingest(good, badKind, badId, spanWithoutDuration);

        assertThat(result.accepted()).isEqualTo(1);
        assertThat(result.duplicates()).isZero();
        assertThat(result.rejected()).containsExactly(
                new RejectedEvent("22222222-2222-2222-2222-222222222222", 1, RejectReasons.INVALID_KIND),
                new RejectedEvent("not-a-uuid", 2, RejectReasons.INVALID_EVENT_ID),
                new RejectedEvent("33333333-3333-3333-3333-333333333333", 3, RejectReasons.INVALID_DURATION));
    }

    @Test
    void nullEventAndUnknownFieldsAreHandled() throws Exception {
        String body = "{\"schemaVersion\":1,\"futureField\":true,\"events\":[null,{\"eventId\":\""
                + UUID.randomUUID() + "\",\"type\":\"future.thing\",\"kind\":\"MARK\",\"occurredAt\":" + now()
                + ",\"sessionId\":\"" + UUID.randomUUID() + "\",\"source\":\"skysens\",\"newField\":1}]}";
        mvc.perform(post(ApiPaths.EVENTS).header(HttpHeaders.AUTHORIZATION, bearer())
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accepted").value(1))
                .andExpect(jsonPath("$.rejected[0].index").value(0))
                .andExpect(jsonPath("$.rejected[0].reason").value(RejectReasons.MISSING_EVENT));
    }

    @Test
    void futureTimestampsAreClampedAndFlagged() throws Exception {
        long received = now();
        EventDto skewed = ev("drop.item", "DELTA", received + Duration.ofMinutes(11).toMillis()).dto();
        EventDto slightlyAhead = ev("drop.item", "DELTA", received + Duration.ofMinutes(9).toMillis()).dto();
        EventDto old = ev("drop.item", "DELTA", received - Duration.ofDays(5).toMillis()).dto();
        ingest(skewed, slightlyAhead, old);

        EventPage page = events("");
        assertThat(page.events()).hasSize(3);
        var clamped = page.events().stream().filter(e -> e.event().eventId().equals(skewed.eventId())).findFirst()
                .orElseThrow();
        assertThat(clamped.clockAdjusted()).isTrue();
        assertThat(clamped.event().occurredAt()).isEqualTo(clamped.receivedAt()).isEqualTo(received);
        var ahead = page.events().stream().filter(e -> e.event().eventId().equals(slightlyAhead.eventId())).findFirst()
                .orElseThrow();
        assertThat(ahead.clockAdjusted()).isFalse();
        assertThat(ahead.event().occurredAt()).isEqualTo(slightlyAhead.occurredAt());
        var kept = page.events().stream().filter(e -> e.event().eventId().equals(old.eventId())).findFirst().orElseThrow();
        assertThat(kept.event().occurredAt()).isEqualTo(old.occurredAt());
    }

    @Test
    void futureTimestampsOfABatchKeepTheirDistance() throws Exception {
        long received = now();
        long ahead = Duration.ofHours(1).toMillis();
        EventDto start = ev("session.start", "MARK", received + ahead - Duration.ofMinutes(30).toMillis()).dto();
        EventDto end = ev("session.end", "MARK", received + ahead).dto();
        ingest(start, end);

        EventPage page = events("");
        var storedStart = page.events().stream().filter(e -> e.event().eventId().equals(start.eventId())).findFirst()
                .orElseThrow();
        var storedEnd = page.events().stream().filter(e -> e.event().eventId().equals(end.eventId())).findFirst()
                .orElseThrow();
        assertThat(storedStart.clockAdjusted()).isTrue();
        assertThat(storedEnd.clockAdjusted()).isTrue();
        assertThat(storedEnd.event().occurredAt()).isEqualTo(received);
        assertThat(storedStart.event().occurredAt()).isEqualTo(received - Duration.ofMinutes(30).toMillis());
    }

    @Test
    void tooManyEventsIs413() throws Exception {
        List<EventDto> list = new ArrayList<>();
        for (int i = 0; i <= EventLimits.MAX_BATCH_EVENTS; i++) {
            list.add(ev("drop.item", "DELTA", now()).dto());
        }
        mvc.perform(postBatch(player, new EventBatch(1, list)))
                .andExpect(status().isContentTooLarge())
                .andExpect(jsonPath("$.code").value(ApiErrorCodes.PAYLOAD_TOO_LARGE));
        // Exactly the limit is fine.
        mvc.perform(postBatch(player, new EventBatch(1, list.subList(0, EventLimits.MAX_BATCH_EVENTS))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accepted").value(EventLimits.MAX_BATCH_EVENTS));
    }

    @Test
    void bodyOverOneMebibyteIs413() throws Exception {
        String padding = " ".repeat(EventLimits.MAX_BATCH_BYTES);
        mvc.perform(post(ApiPaths.EVENTS).header(HttpHeaders.AUTHORIZATION, bearer())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"schemaVersion\":1,\"events\":[]}" + padding))
                .andExpect(status().isContentTooLarge())
                .andExpect(jsonPath("$.code").value(ApiErrorCodes.PAYLOAD_TOO_LARGE));
    }

    @Test
    void malformedBodiesAre400() throws Exception {
        for (String body : new String[] {"", "{not json", "{\"events\":[]}", "{\"schemaVersion\":1}",
                "{\"schemaVersion\":1,\"events\":{}}"}) {
            mvc.perform(post(ApiPaths.EVENTS).header(HttpHeaders.AUTHORIZATION, bearer())
                            .contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value(ApiErrorCodes.INVALID_REQUEST));
        }
    }

    @Test
    void ingestNeedsAToken() throws Exception {
        mvc.perform(post(ApiPaths.EVENTS).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"schemaVersion\":1,\"events\":[]}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void eventsArePrivateToTheirPlayer() throws Exception {
        UUID other = UUID.randomUUID();
        EventDto a = ev("drop.item", "DELTA", now()).dto();
        ingest(other, a);
        // The same event id from another player is a different event.
        assertThat(ingest(a)).isEqualTo(new IngestResult(1, 0, List.of()));
        assertThat(events("").events()).hasSize(1);
    }

    @Test
    void profilesAreMaintainedFromEvents() throws Exception {
        UUID profile = UUID.randomUUID();
        long t = now() - 10_000;
        ingest(ev("drop.item", "DELTA", t).profile(profile).dto(),
                ev("drop.item", "DELTA", t + 5000).profile(profile).dto(),
                ev("session.start", "MARK", t - 100).dto());
        mvc.perform(get(ApiPaths.PROFILES).header(HttpHeaders.AUTHORIZATION, bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].profileId").value(profile.toString()))
                .andExpect(jsonPath("$[0].firstSeen").value(t))
                .andExpect(jsonPath("$[0].lastSeen").value(t + 5000))
                .andExpect(jsonPath("$[0].coop").value(false));
    }

    @Test
    void profileNameComesFromTheNewestSessionStart() throws Exception {
        UUID profile = UUID.randomUUID();
        long t = now() - 100_000;
        ingest(ev("session.start", "MARK", t).profile(profile).attributes(Map.of("profileName", "Lemon")).dto(),
                // Ignored: not a session.start, and too long.
                ev("drop.item", "DELTA", t + 1).profile(profile).attributes(Map.of("profileName", "Apple")).dto(),
                ev("session.start", "MARK", t + 2).profile(profile)
                        .attributes(Map.of("profileName", "x".repeat(33))).dto());
        assertProfileName(profile, "Lemon");

        ingest(ev("session.start", "MARK", t + 50_000).profile(profile).attributes(Map.of("profileName", "Kiwi")).dto());
        assertProfileName(profile, "Kiwi");

        // Surrounding whitespace doesn't count towards the length limit.
        ingest(ev("session.start", "MARK", t + 60_000).profile(profile)
                .attributes(Map.of("profileName", " " + "y".repeat(32) + "  ")).dto());
        assertProfileName(profile, "y".repeat(32));
        ingest(ev("session.start", "MARK", t + 70_000).profile(profile).attributes(Map.of("profileName", "Kiwi")).dto());

        // An older segment uploaded late doesn't overwrite the newer name.
        ingest(ev("session.start", "MARK", t + 10_000).profile(profile).attributes(Map.of("profileName", "Grape")).dto());
        assertProfileName(profile, "Kiwi");
    }

    private void assertProfileName(UUID profile, String name) throws Exception {
        mvc.perform(get(ApiPaths.PROFILES).header(HttpHeaders.AUTHORIZATION, bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].profileId").value(profile.toString()))
                .andExpect(jsonPath("$[0].name").value(name));
    }

    @Test
    void pagingWalksAllEventsNewestFirst() throws Exception {
        long t = now() - 100_000;
        List<EventDto> list = new ArrayList<>();
        for (int i = 0; i < 7; i++) {
            // Two events per timestamp, so the tie-break on player/event id is exercised.
            list.add(ev("drop.item", "DELTA", t + (i / 2) * 1000L).dto());
        }
        ingest(list.toArray(EventDto[]::new));

        List<String> seen = new ArrayList<>();
        String cursor = null;
        long previous = Long.MAX_VALUE;
        do {
            EventPage page = events("?limit=3" + (cursor == null ? "" : "&cursor=" + cursor));
            for (var e : page.events()) {
                assertThat(e.event().occurredAt()).isLessThanOrEqualTo(previous);
                previous = e.event().occurredAt();
                seen.add(e.event().eventId());
            }
            cursor = page.nextCursor();
        } while (cursor != null);
        assertThat(seen).hasSize(7).doesNotHaveDuplicates()
                .containsExactlyInAnyOrderElementsOf(list.stream().map(EventDto::eventId).toList());

        mvc.perform(get(ApiPaths.EVENTS + "?cursor=garbage").header(HttpHeaders.AUTHORIZATION, bearer()))
                .andExpect(status().isBadRequest());
        // A forged cursor with a time no database can hold.
        String forged = Base64.getUrlEncoder().withoutPadding().encodeToString(
                (Long.MAX_VALUE + "|" + player + "|" + player).getBytes(StandardCharsets.UTF_8));
        mvc.perform(get(ApiPaths.EVENTS + "?cursor=" + forged).header(HttpHeaders.AUTHORIZATION, bearer()))
                .andExpect(status().isBadRequest());
        mvc.perform(get(ApiPaths.EVENTS + "?from=" + Long.MAX_VALUE).header(HttpHeaders.AUTHORIZATION, bearer()))
                .andExpect(status().isBadRequest());
        mvc.perform(get(ApiPaths.EVENTS + "?limit=0").header(HttpHeaders.AUTHORIZATION, bearer()))
                .andExpect(status().isBadRequest());
    }
}
