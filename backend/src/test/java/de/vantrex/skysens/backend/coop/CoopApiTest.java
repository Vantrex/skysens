package de.vantrex.skysens.backend.coop;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import de.vantrex.skysens.backend.BiApiTestSupport;
import de.vantrex.skysens.backend.coop.application.port.out.NameLookup;
import de.vantrex.skysens.backend.coop.domain.CoopMember;
import de.vantrex.skysens.shared.bi.api.ApiErrorCodes;
import de.vantrex.skysens.shared.bi.api.ApiPaths;
import de.vantrex.skysens.shared.bi.api.BreakdownResponse;
import de.vantrex.skysens.shared.bi.api.CoopMemberDto;
import de.vantrex.skysens.shared.bi.api.CoopStateDto;
import de.vantrex.skysens.shared.bi.api.ProfileDto;
import de.vantrex.skysens.shared.bi.api.ShareRequest;
import de.vantrex.skysens.shared.bi.api.ShareResult;
import de.vantrex.skysens.shared.bi.api.StatRow;
import de.vantrex.skysens.shared.bi.api.TotalsResponse;
import java.time.Instant;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.core.type.TypeReference;

/** Co-op share grants and the {@code member} parameter of the read endpoints (option A, see bi.md#co-op-sharing). */
class CoopApiTest extends BiApiTestSupport {

    private static final long T0 = Instant.parse("2026-11-30T10:00:00Z").toEpochMilli();

    @MockitoBean
    NameLookup names;

    /** The owner; {@link #player} of the base class. */
    private final UUID owner = player;
    private final UUID member = UUID.randomUUID();
    private final UUID outsider = UUID.randomUUID();
    private final UUID profile = UUID.randomUUID();
    private final UUID otherProfile = UUID.randomUUID();

    @BeforeEach
    void namesResolveToTheTestPlayers() {
        Map<String, CoopMember> known = Map.of(
                nameOf(owner).toLowerCase(), new CoopMember(owner, nameOf(owner)),
                nameOf(member).toLowerCase(), new CoopMember(member, nameOf(member)),
                nameOf(outsider).toLowerCase(), new CoopMember(outsider, nameOf(outsider)));
        when(names.resolve(any())).thenAnswer(call -> {
            Map<String, CoopMember> result = new LinkedHashMap<>();
            for (String name : call.<Collection<String>>getArgument(0)) {
                CoopMember found = known.get(name.toLowerCase());
                if (found != null) {
                    result.put(name, found);
                }
            }
            return result;
        });
    }

    /** The name {@link BiApiTestSupport#bearer(UUID)} puts into the token. */
    private static String nameOf(UUID uuid) {
        return "P" + uuid.toString().substring(0, 8);
    }

    private ResultActions share(UUID as, UUID onProfile, List<String> members) throws Exception {
        return mvc.perform(put(ApiPaths.coopShare(onProfile.toString())).header(HttpHeaders.AUTHORIZATION, bearer(as))
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(new ShareRequest(members))));
    }

    private <T> T getJson(UUID as, String pathAndQuery, Class<T> type) throws Exception {
        String body = mvc.perform(get(pathAndQuery).header(HttpHeaders.AUTHORIZATION, bearer(as)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return json.readValue(body, type);
    }

    private double coins(UUID as, String query) throws Exception {
        TotalsResponse totals = getJson(as, ApiPaths.STATS_TOTALS + "?types=profit.gain" + query, TotalsResponse.class);
        return totals.rows().stream().mapToDouble(StatRow::coins).sum();
    }

    private void seed() throws Exception {
        ingest(owner, ev("profit.gain", "DELTA", T0).key("Dungeons").coins(100).profile(profile).dto(),
                ev("profit.gain", "DELTA", T0 + 1).key("Dungeons").coins(1000).profile(otherProfile).dto());
        ingest(member, ev("profit.gain", "DELTA", T0 + 2).key("Slayer").coins(10).profile(profile).dto());
    }

    @Test
    void withoutAGrantOnlyOwnDataIsVisible() throws Exception {
        seed();
        assertThat(coins(member, "&profile=" + profile + "&member=ALL")).isEqualTo(10.0);
        mvc.perform(get(ApiPaths.STATS_TOTALS + "?profile=" + profile + "&member=" + owner)
                        .header(HttpHeaders.AUTHORIZATION, bearer(member)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(ApiErrorCodes.FORBIDDEN));
    }

    @Test
    void forbiddenMemberIsCheckedBeforeTypesLimitAndCursor() throws Exception {
        // The access decision answers 403 before the other parameters' 400, as the API always did.
        String forbidden = "?profile=" + profile + "&member=" + owner;
        // On their own, these values are a 400.
        mvc.perform(get(ApiPaths.STATS_TOTALS + "?types=%21").header(HttpHeaders.AUTHORIZATION, bearer(member)))
                .andExpect(status().isBadRequest());
        mvc.perform(get(ApiPaths.EVENTS + "?limit=0").header(HttpHeaders.AUTHORIZATION, bearer(member)))
                .andExpect(status().isBadRequest());
        mvc.perform(get(ApiPaths.STATS_TOTALS + forbidden + "&types=%21")
                        .header(HttpHeaders.AUTHORIZATION, bearer(member)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(ApiErrorCodes.FORBIDDEN));
        mvc.perform(get(ApiPaths.EVENTS + forbidden + "&types=%21&limit=0&cursor=nonsense")
                        .header(HttpHeaders.AUTHORIZATION, bearer(member)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(ApiErrorCodes.FORBIDDEN));
        // Malformed scope values before member are still a 400.
        mvc.perform(get(ApiPaths.EVENTS + forbidden + "&from=yesterday")
                        .header(HttpHeaders.AUTHORIZATION, bearer(member)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void aGrantShowsTheOwnersDataOfThatProfileOnly() throws Exception {
        seed();
        ShareResult result = json.readValue(share(owner, profile, List.of(nameOf(member).toUpperCase(), nameOf(owner)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(), ShareResult.class);
        // the caller's own name is ignored; the stored name is the canonical one from the lookup
        assertThat(result.granted()).containsExactly(new CoopMemberDto(member.toString(), nameOf(member)));
        assertThat(result.unresolved()).isEmpty();

        // co-op total and the owner alone, on the shared profile
        assertThat(coins(member, "&profile=" + profile + "&member=ALL")).isEqualTo(110.0);
        assertThat(coins(member, "&profile=" + profile + "&member=" + owner)).isEqualTo(100.0);
        assertThat(coins(member, "&profile=" + profile + "&member=" + member)).isEqualTo(10.0);
        assertThat(coins(member, "&profile=" + profile)).isEqualTo(10.0);
        // another profile of the owner, or no profile at all: nothing of the owner
        assertThat(coins(member, "&profile=" + otherProfile + "&member=ALL")).isZero();
        assertThat(coins(member, "&member=ALL")).isEqualTo(10.0);
        mvc.perform(get(ApiPaths.STATS_TOTALS + "?profile=" + otherProfile + "&member=" + owner)
                .header(HttpHeaders.AUTHORIZATION, bearer(member))).andExpect(status().isForbidden());
        mvc.perform(get(ApiPaths.STATS_TOTALS + "?member=" + owner)
                .header(HttpHeaders.AUTHORIZATION, bearer(member))).andExpect(status().isForbidden());
        // not reciprocal: the member doesn't share, so the owner sees only themselves
        assertThat(coins(owner, "&profile=" + profile + "&member=ALL")).isEqualTo(100.0);
        // someone else gets nothing
        mvc.perform(get(ApiPaths.STATS_TOTALS + "?profile=" + profile + "&member=" + owner)
                .header(HttpHeaders.AUTHORIZATION, bearer(outsider))).andExpect(status().isForbidden());

        // per member rows of the co-op total
        BreakdownResponse byMember = getJson(member, ApiPaths.STATS_BREAKDOWN + "?type=profit.gain&groupBy=member"
                + "&profile=" + profile + "&member=ALL", BreakdownResponse.class);
        assertThat(byMember.rows()).extracting(StatRow::group).containsExactly(owner.toString(), member.toString());

        CoopStateDto ownerState = getJson(owner, ApiPaths.coop(profile.toString()), CoopStateDto.class);
        assertThat(ownerState.sharing()).isTrue();
        assertThat(ownerState.grantedTo()).containsExactly(new CoopMemberDto(member.toString(), nameOf(member)));
        assertThat(ownerState.sharedWithMe()).isEmpty();
        CoopStateDto memberState = getJson(member, ApiPaths.coop(profile.toString()), CoopStateDto.class);
        assertThat(memberState.sharing()).isFalse();
        assertThat(memberState.sharedWithMe()).containsExactly(new CoopMemberDto(owner.toString(), nameOf(owner)));

        List<ProfileDto> memberProfiles = json.readValue(mvc.perform(get(ApiPaths.PROFILES)
                        .header(HttpHeaders.AUTHORIZATION, bearer(member))).andReturn().getResponse().getContentAsString(),
                new TypeReference<List<ProfileDto>>() {
                });
        assertThat(memberProfiles).extracting(ProfileDto::coop).containsExactly(true);
    }

    @Test
    void withdrawingRemovesAccessButKeepsTheData() throws Exception {
        seed();
        share(owner, profile, List.of(nameOf(member))).andExpect(status().isOk());
        share(owner, profile, List.of()).andExpect(status().isOk())
                .andExpect(jsonPath("$.granted").isEmpty());

        assertThat(coins(member, "&profile=" + profile + "&member=ALL")).isEqualTo(10.0);
        mvc.perform(get(ApiPaths.STATS_TOTALS + "?profile=" + profile + "&member=" + owner)
                .header(HttpHeaders.AUTHORIZATION, bearer(member))).andExpect(status().isForbidden());
        assertThat(coins(owner, "&profile=" + profile)).isEqualTo(100.0);
        assertThat(getJson(owner, ApiPaths.coop(profile.toString()), CoopStateDto.class).sharing()).isFalse();
    }

    @Test
    void replacingTheGrantDropsRemovedMembers() throws Exception {
        seed();
        share(owner, profile, List.of(nameOf(member), nameOf(outsider))).andExpect(status().isOk());
        share(owner, profile, List.of(nameOf(outsider))).andExpect(status().isOk());
        mvc.perform(get(ApiPaths.STATS_TOTALS + "?profile=" + profile + "&member=" + owner)
                .header(HttpHeaders.AUTHORIZATION, bearer(member))).andExpect(status().isForbidden());
        assertThat(coins(outsider, "&profile=" + profile + "&member=" + owner)).isEqualTo(100.0);
    }

    @Test
    void unknownNamesAreReportedAndTheRestIsGranted() throws Exception {
        share(owner, profile, List.of("Nobody_42", nameOf(member))).andExpect(status().isOk())
                .andExpect(jsonPath("$.granted[0].uuid").value(member.toString()))
                .andExpect(jsonPath("$.unresolved[0]").value("Nobody_42"));
    }

    @Test
    void anUnavailableLookupKeepsTheOldGrant() throws Exception {
        seed();
        share(owner, profile, List.of(nameOf(member))).andExpect(status().isOk());
        doThrow(new NameLookup.LookupUnavailableException("down", null)).when(names).resolve(any());
        share(owner, profile, List.of(nameOf(outsider))).andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value(ApiErrorCodes.UNAVAILABLE));
        assertThat(coins(member, "&profile=" + profile + "&member=" + owner)).isEqualTo(100.0);
        // stopping to share needs no lookup, so it works while the lookup is down
        share(owner, profile, List.of()).andExpect(status().isOk());
        mvc.perform(get(ApiPaths.STATS_TOTALS + "?profile=" + profile + "&member=" + owner)
                .header(HttpHeaders.AUTHORIZATION, bearer(member))).andExpect(status().isForbidden());
    }

    @Test
    void anEmptyListNeverCallsTheLookup() throws Exception {
        share(owner, profile, List.of()).andExpect(status().isOk());
        share(owner, profile, List.of(nameOf(owner))).andExpect(status().isOk());
        verify(names, never()).resolve(any());
    }

    @Test
    void invalidRequestsAreRefused() throws Exception {
        share(owner, profile, List.of("not a name")).andExpect(status().isBadRequest());
        share(owner, profile, List.of("a", "b", "c", "d", "e", "f", "g", "h", "i", "j", "k"))
                .andExpect(status().isBadRequest());
        mvc.perform(put(ApiPaths.coopShare("not-a-uuid")).header(HttpHeaders.AUTHORIZATION, bearer(owner))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"members\":[]}"))
                .andExpect(status().isBadRequest());
        mvc.perform(put(ApiPaths.coopShare(profile.toString())).header(HttpHeaders.AUTHORIZATION, bearer(owner))
                .contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isBadRequest());
        mvc.perform(put(ApiPaths.coopShare(profile.toString())).contentType(MediaType.APPLICATION_JSON)
                .content("{\"members\":[]}")).andExpect(status().isUnauthorized());
    }

    @Test
    void deletingMyDataRemovesTheGrantsIGave() throws Exception {
        seed();
        share(owner, profile, List.of(nameOf(member))).andExpect(status().isOk());
        share(member, profile, List.of(nameOf(owner))).andExpect(status().isOk());
        mvc.perform(delete(ApiPaths.ME_DATA).header(HttpHeaders.AUTHORIZATION, bearer(owner)))
                .andExpect(status().isOk());

        mvc.perform(get(ApiPaths.STATS_TOTALS + "?profile=" + profile + "&member=" + owner)
                .header(HttpHeaders.AUTHORIZATION, bearer(member))).andExpect(status().isForbidden());
        // the grant the member gave the owner is the member's and stays
        assertThat(coins(owner, "&profile=" + profile + "&member=" + member)).isEqualTo(10.0);
    }
}
