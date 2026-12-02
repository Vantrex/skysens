package de.vantrex.skysens.client.update;

import java.util.List;

/**
 * Contents of {@code version.json} in the rolling {@code dev-latest} GitHub prerelease, written by
 * {@code .github/workflows/alpha.yml}.
 *
 * @param version   mod version of the dev build, e.g. {@code 1.2.1-alpha.42}
 * @param file      file name of the jar asset next to version.json
 * @param sha256    hex SHA-256 of that jar
 * @param minecraft Minecraft version the build is for
 * @param commit    git commit the build was made from
 * @param changes   recent first-parent history of development up to this build, newest first (written by
 *                  {@code .github/scripts/dev-changes.sh}); null in version.json files written before it existed
 */
public record DevBuildInfo(String version, String file, String sha256, String minecraft, String commit,
                           List<Change> changes) {

    boolean isComplete() {
        return notBlank(version) && notBlank(file) && notBlank(sha256) && notBlank(minecraft);
    }

    private static boolean notBlank(String s) {
        return s != null && !s.isBlank();
    }

    /**
     * One commit of development's first-parent history.
     *
     * @param commit full commit id, only used to find the installed build in the list, never shown
     * @param kind   {@code feature}, {@code fix} or {@code other}
     * @param title  what is shown to the player; null for commits that are only listed so a build made from them
     *               can find itself (promotion merges, "Merge branch" commits)
     */
    public record Change(String commit, String kind, String title) {
    }
}
