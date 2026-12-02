package de.vantrex.skysens.client.skyblock.diana;

import com.google.gson.annotations.Expose;
import lombok.NoArgsConstructor;

/** The all-time Diana counters, saved to config/skysens/repositories/DianaStatsRepository.json. */
@NoArgsConstructor
public class DianaStatsRepository {

    @Expose
    public DianaCounters total = new DianaCounters();

}
