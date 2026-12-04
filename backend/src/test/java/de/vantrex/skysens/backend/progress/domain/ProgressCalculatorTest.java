package de.vantrex.skysens.backend.progress.domain;

import static org.assertj.core.api.Assertions.assertThat;

import de.vantrex.skysens.shared.bi.api.SkyblockProgressDto.CollectionProgressDto;
import de.vantrex.skysens.shared.bi.api.SkyblockProgressDto.MemberAmountDto;
import de.vantrex.skysens.shared.bi.api.SkyblockProgressDto.MinionTypeDto;
import de.vantrex.skysens.shared.bi.api.SkyblockProgressDto.ProfileProgressDto;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Totals, tiers, minion slots and the privacy rule for other members. */
class ProgressCalculatorTest {

    static final UUID ME = UUID.fromString("1f2e3d4c-5b6a-4798-8a7b-6c5d4e3f2a1b");
    static final UUID SHARER = UUID.fromString("2a2a2a2a-2a2a-4a2a-8a2a-2a2a2a2a2a2a");
    static final UUID SILENT = UUID.fromString("3c3c3c3c-3c3c-4c3c-8c3c-3c3c3c3c3c3c");
    static final UUID PROFILE = UUID.fromString("5e5e5e5e-5e5e-4e5e-8e5e-5e5e5e5e5e5e");

    static final Catalogs CATALOGS = new Catalogs(
            List.of(new Catalogs.Category("FARMING", List.of(
                            new Catalogs.CollectionInfo("WHEAT", "Wheat",
                                    List.of(50L, 100L, 250L, 500L, 1000L, 2500L)),
                            new Catalogs.CollectionInfo("INK_SACK:3", "Cocoa Beans", List.of(75L, 200L)))),
                    new Catalogs.Category("MINING", List.of(
                            new Catalogs.CollectionInfo("COBBLESTONE", "Cobblestone", List.of(50L, 100L))))),
            List.of(new Catalogs.MinionType("WHEAT", "Wheat Minion", 12),
                    new Catalogs.MinionType("COBBLESTONE", "Cobblestone Minion", 12)));

    static SkyblockProfile lemon() {
        return new SkyblockProfile(PROFILE, "Lemon", true, null, 2, List.of(
                new SkyblockProfile.Member(ME, Map.of("WHEAT", 1200L, "INK_SACK:3", 80L, "COBBLESTONE", 30000L),
                        List.of("WHEAT_1", "WHEAT_2", "COBBLESTONE_1")),
                new SkyblockProfile.Member(SHARER, Map.of("WHEAT", 300L, "COBBLESTONE", 15000L, "NEW_THING", 7L),
                        List.of("WHEAT_1", "WHEAT_3", "COBBLESTONE_2", "GARBAGE", "NEW_MINION_1")),
                new SkyblockProfile.Member(SILENT, null, List.of("COBBLESTONE_1", "COBBLESTONE_3"))));
    }

    @Test
    void totalsTiersAndOwnAmounts() {
        ProfileProgressDto progress = ProgressCalculator.progress(lemon(), ME, Map.of(), CATALOGS);

        assertThat(progress.profileName()).isEqualTo("Lemon");
        assertThat(progress.members()).isEqualTo(3);
        assertThat(progress.collectionsApiEnabled()).isTrue();
        assertThat(progress.membersWithoutCollectionsApi()).isEqualTo(1);
        assertThat(progress.collections()).extracting(CollectionProgressDto::id)
                .containsExactly("WHEAT", "INK_SACK:3", "COBBLESTONE", "NEW_THING");

        CollectionProgressDto wheat = progress.collections().getFirst();
        assertThat(wheat.category()).isEqualTo("FARMING");
        assertThat(wheat.total()).isEqualTo(1500);
        assertThat(wheat.own()).isEqualTo(1200);
        assertThat(wheat.tier()).isEqualTo(5);
        assertThat(wheat.maxTier()).isEqualTo(6);
        assertThat(wheat.nextTierAt()).isEqualTo(2500);

        CollectionProgressDto cobblestone = progress.collections().get(2);
        assertThat(cobblestone.tier()).isEqualTo(2);
        assertThat(cobblestone.nextTierAt()).as("maxed").isNull();

        CollectionProgressDto unknown = progress.collections().get(3);
        assertThat(unknown.category()).isNull();
        assertThat(unknown.name()).isEqualTo("NEW_THING");
        assertThat(unknown.tier()).isNull();
        assertThat(unknown.own()).isZero();
    }

    @Test
    void otherMembersAppearOnlyWhenTheyShare() {
        ProfileProgressDto notShared = ProgressCalculator.progress(lemon(), ME, Map.of(), CATALOGS);
        assertThat(notShared.collections()).allSatisfy(c -> assertThat(c.members()).isEmpty());

        ProfileProgressDto shared = ProgressCalculator.progress(lemon(), ME, Map.of(SHARER, "Sharer"), CATALOGS);
        assertThat(shared.collections().getFirst().members())
                .containsExactly(new MemberAmountDto(SHARER.toString(), "Sharer", 300L));
        // SILENT is in no member list, only in the totals and the minion count
        assertThat(shared.collections()).allSatisfy(c -> assertThat(c.members())
                .extracting(MemberAmountDto::uuid).doesNotContain(SILENT.toString()));
    }

    @Test
    void callerWithCollectionsApiOffHasNoOwnAmounts() {
        ProfileProgressDto progress = ProgressCalculator.progress(lemon(), SILENT, Map.of(), CATALOGS);
        assertThat(progress.collectionsApiEnabled()).isFalse();
        assertThat(progress.membersWithoutCollectionsApi()).isZero();
        assertThat(progress.collections()).allSatisfy(c -> assertThat(c.own()).isNull());
    }

    @Test
    void minionsAreTheCoopUnionWithSlots() {
        var minions = ProgressCalculator.progress(lemon(), ME, Map.of(), CATALOGS).minions();

        // WHEAT 1-3, COBBLESTONE 1-3, NEW_MINION 1; "GARBAGE" is no "<TYPE>_<tier>"
        assertThat(minions.uniqueCrafted()).isEqualTo(7);
        assertThat(minions.slotUpgrades()).isEqualTo(2);
        assertThat(minions.slots()).isEqualTo(6 + 2);
        assertThat(minions.nextSlotAt()).isEqualTo(15);
        assertThat(minions.types()).containsExactly(
                new MinionTypeDto("COBBLESTONE", "Cobblestone Minion", 12, List.of(1, 2, 3)),
                new MinionTypeDto("WHEAT", "Wheat Minion", 12, List.of(1, 2, 3)),
                new MinionTypeDto("NEW_MINION", "NEW_MINION", null, List.of(1)));
    }

    @Test
    void withoutCatalogsAmountsStillShow() {
        ProfileProgressDto progress = ProgressCalculator.progress(lemon(), ME, Map.of(), Catalogs.EMPTY);
        assertThat(progress.collections()).extracting(CollectionProgressDto::id)
                .containsExactly("COBBLESTONE", "INK_SACK:3", "NEW_THING", "WHEAT");
        assertThat(progress.collections()).allSatisfy(c -> assertThat(c.tier()).isNull());
        assertThat(progress.minions().types()).extracting(MinionTypeDto::maxTier).containsOnlyNulls();
    }

    @Test
    void minionSlotTable() {
        assertThat(MinionSlots.slots(0)).isEqualTo(5);
        assertThat(MinionSlots.slots(4)).isEqualTo(5);
        assertThat(MinionSlots.slots(5)).isEqualTo(6);
        assertThat(MinionSlots.slots(649)).isEqualTo(25);
        assertThat(MinionSlots.slots(650)).isEqualTo(26);
        assertThat(MinionSlots.nextSlotAt(0)).isEqualTo(5);
        assertThat(MinionSlots.nextSlotAt(650)).isNull();
    }
}
