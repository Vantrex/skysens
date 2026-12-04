package de.vantrex.skysens.client.features.bi.dashboard;

import com.google.gson.annotations.Expose;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

/**
 * The custom time ranges of the BI dashboard that were applied last, newest first, saved to
 * config/skysens/repositories/RecentRangesRepository.json. Don't rename the class or its fields, they are the file name
 * and the JSON keys. See {@link RecentRanges}.
 */
@NoArgsConstructor
public class RecentRangesRepository {

    @Expose
    public List<Entry> ranges = new ArrayList<>();

    /** One custom range: "last N days" ({@code days > 0}) or "from - to" ({@code from} and {@code to}, ISO local date-times). */
    @NoArgsConstructor
    public static class Entry {
        @Expose
        public int days;
        @Expose
        public String from;
        @Expose
        public String to;
    }
}
