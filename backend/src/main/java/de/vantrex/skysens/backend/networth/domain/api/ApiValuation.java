package de.vantrex.skysens.backend.networth.domain.api;

import de.vantrex.skysens.backend.networth.domain.api.ApiProfileMapper.MemberInput;
import de.vantrex.skysens.shared.bi.api.NetworthApi;
import de.vantrex.skysens.shared.bi.api.NetworthApiCategoryDto;
import de.vantrex.skysens.shared.bi.api.NetworthApiPetDto;
import de.vantrex.skysens.shared.bi.api.NetworthValues;
import de.vantrex.skysens.shared.bi.event.NetworthCategories;
import de.vantrex.skysens.shared.networth.calculator.ProfileNetworthCalculator;
import de.vantrex.skysens.shared.networth.model.CategoryValue;
import de.vantrex.skysens.shared.networth.model.ItemValue;
import de.vantrex.skysens.shared.networth.model.NetworthResult;
import de.vantrex.skysens.shared.networth.price.PriceBook;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Values one member's API input as a tracker reading does: four engine runs ({buy order, insta buy} x {all,
 * non-cosmetic}), giving the 8 numbers per category the Networth tab already knows ({@link NetworthValues}).
 */
public final class ApiValuation {

    private ApiValuation() {
    }

    /** One member's numbers. */
    public record MemberValues(UUID member, List<NetworthApiCategoryDto> categories, NetworthValues totals,
            List<NetworthApiPetDto> pets) {

        public MemberValues {
            categories = List.copyOf(categories);
            pets = List.copyOf(pets);
        }
    }

    public static MemberValues value(MemberInput input, ProfileNetworthCalculator calculator, PriceBook buyOrder,
            PriceBook instaBuy) {
        NetworthResult bo = calculator.calculate(input.input(), buyOrder, false);
        NetworthResult ib = calculator.calculate(input.input(), instaBuy, false);
        NetworthResult ncBo = calculator.calculate(input.input(), buyOrder, true);
        NetworthResult ncIb = calculator.calculate(input.input(), instaBuy, true);

        Set<String> order = new LinkedHashSet<>();
        for (String category : NetworthCategories.ALL) {
            if (input.states().containsKey(category) || bo.categories().containsKey(category)) {
                order.add(category);
            }
        }
        order.addAll(input.states().keySet());
        order.addAll(bo.categories().keySet());

        List<NetworthApiCategoryDto> categories = new ArrayList<>();
        double[] sum = new double[8];
        for (String category : order) {
            String state = input.states().getOrDefault(category, NetworthApi.STATE_OK);
            if (!NetworthApi.STATE_OK.equals(state)) {
                categories.add(new NetworthApiCategoryDto(category, state, null, null, null));
                continue;
            }
            NetworthValues values = new NetworthValues(total(bo, category), total(ib, category),
                    total(ncBo, category), total(ncIb, category), soulbound(bo, category), soulbound(ib, category),
                    soulbound(ncBo, category), soulbound(ncIb, category));
            CategoryValue all = bo.categories().get(category);
            int items = all == null ? 0 : all.items().size();
            int unpriced = all == null ? 0 : all.unpricedCount();
            categories.add(new NetworthApiCategoryDto(category, state, values, items, unpriced));
            sum[0] += values.valueBo();
            sum[1] += values.valueIb();
            sum[2] += values.ncBo();
            sum[3] += values.ncIb();
            sum[4] += values.sbBo();
            sum[5] += values.sbIb();
            sum[6] += values.ncSbBo();
            sum[7] += values.ncSbIb();
        }
        return new MemberValues(input.member(), categories,
                new NetworthValues(sum[0], sum[1], sum[2], sum[3], sum[4], sum[5], sum[6], sum[7]),
                pets(bo, ib, ncBo, ncIb));
    }

    /** Every pet with its value in the four runs (matched by identity), most valuable first. */
    private static List<NetworthApiPetDto> pets(NetworthResult bo, NetworthResult ib, NetworthResult ncBo,
            NetworthResult ncIb) {
        CategoryValue all = bo.categories().get(NetworthCategories.PETS);
        if (all == null) {
            return List.of();
        }
        Map<String, Double> ibValues = byIdentity(ib);
        Map<String, Double> ncBoValues = byIdentity(ncBo);
        Map<String, Double> ncIbValues = byIdentity(ncIb);
        List<NetworthApiPetDto> pets = new ArrayList<>();
        for (ItemValue pet : all.items()) {
            Map<String, Object> info = pet.item() != null && pet.item().extra().get("petInfo") instanceof Map<?, ?> m
                    ? cast(m) : Map.of();
            String id = pet.identity();
            pets.add(new NetworthApiPetDto(text(info.get("type")), pet.name(), text(info.get("tier")),
                    pet.petLevel(), text(info.get("heldItem")), text(info.get("skin")),
                    Boolean.TRUE.equals(info.get("active")), pet.soulbound(), pet.unpriced(), finite(pet.price()),
                    ibValues.getOrDefault(id, 0.0), ncBoValues.getOrDefault(id, 0.0),
                    ncIbValues.getOrDefault(id, 0.0)));
        }
        pets.sort(Comparator.comparingDouble(NetworthApiPetDto::valueBo).reversed());
        return pets;
    }

    private static Map<String, Double> byIdentity(NetworthResult result) {
        Map<String, Double> out = new HashMap<>();
        CategoryValue pets = result.categories().get(NetworthCategories.PETS);
        if (pets != null) {
            for (ItemValue pet : pets.items()) {
                if (pet.identity() != null) {
                    out.put(pet.identity(), finite(pet.price()));
                }
            }
        }
        return out;
    }

    private static String text(Object value) {
        return value instanceof String s && !s.isEmpty() ? s : null;
    }

    private static double finite(double value) {
        return Double.isFinite(value) ? value : 0;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> cast(Map<?, ?> map) {
        return (Map<String, Object>) map;
    }

    private static double total(NetworthResult result, String category) {
        CategoryValue value = result.categories().get(category);
        return value == null ? 0 : value.total();
    }

    private static double soulbound(NetworthResult result, String category) {
        CategoryValue value = result.categories().get(category);
        return value == null ? 0 : value.soulboundTotal();
    }
}
