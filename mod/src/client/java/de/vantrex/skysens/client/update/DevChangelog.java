package de.vantrex.skysens.client.update;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The changes between the installed dev build and the offered one, grouped for the update prompt
 * ({@link DevUpdateScreen}). Built from {@link DevBuildInfo#changes()}; commit ids are only used to find the installed
 * build in that list and are not kept.
 *
 * @param features titles of new features, newest first
 * @param fixes    titles of fixes, newest first
 * @param other    titles of everything else, newest first
 * @param complete false if the installed build wasn't found in the list (older than the list, or a build without
 *                 commit id), so older changes may be missing
 */
public record DevChangelog(List<String> features, List<String> fixes, List<String> other, boolean complete) {

    private static final DevChangelog NONE = new DevChangelog(List.of(), List.of(), List.of(), true);

    /**
     * The entries of {@code changes} (newest first) that are newer than {@code installedCommit}. If the installed
     * commit isn't in the list, all entries, marked incomplete. Empty if there is nothing to show, including
     * version.json files without a change list.
     */
    public static DevChangelog since(List<DevBuildInfo.Change> changes, String installedCommit) {
        if (changes == null || changes.isEmpty()) {
            return NONE;
        }
        List<String> features = new ArrayList<>();
        List<String> fixes = new ArrayList<>();
        List<String> other = new ArrayList<>();
        boolean found = false;
        for (DevBuildInfo.Change change : changes) {
            if (change == null) {
                continue;
            }
            if (!installedCommit.isBlank() && installedCommit.equalsIgnoreCase(change.commit())) {
                found = true;
                break;
            }
            String title = change.title() == null ? "" : change.title().strip();
            if (title.isEmpty()) {
                continue;
            }
            String kind = change.kind() == null ? "" : change.kind().toLowerCase(Locale.ROOT);
            switch (kind) {
                case "feature" -> features.add(title);
                case "fix" -> fixes.add(title);
                default -> other.add(title);
            }
        }
        if (features.isEmpty() && fixes.isEmpty() && other.isEmpty()) {
            return NONE;
        }
        return new DevChangelog(List.copyOf(features), List.copyOf(fixes), List.copyOf(other), found);
    }

    public boolean isEmpty() {
        return features.isEmpty() && fixes.isEmpty() && other.isEmpty();
    }
}
