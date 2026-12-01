package de.vantrex.skysens.client.update;

/**
 * Contents of {@code version.json} in the rolling {@code dev-latest} GitHub prerelease, written by
 * {@code .github/workflows/alpha.yml}.
 *
 * @param version   mod version of the dev build, e.g. {@code 1.2.1-alpha.42}
 * @param file      file name of the jar asset next to version.json
 * @param sha256    hex SHA-256 of that jar
 * @param minecraft Minecraft version the build is for
 * @param commit    git commit the build was made from
 */
public record DevBuildInfo(String version, String file, String sha256, String minecraft, String commit) {

    boolean isComplete() {
        return notBlank(version) && notBlank(file) && notBlank(sha256) && notBlank(minecraft);
    }

    private static boolean notBlank(String s) {
        return s != null && !s.isBlank();
    }
}
