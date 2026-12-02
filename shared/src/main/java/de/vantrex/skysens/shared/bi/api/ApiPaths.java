package de.vantrex.skysens.shared.bi.api;

/**
 * Full request paths of the BI REST API, relative to the backend origin. The paths are persisted names
 * (see {@code docs/architecture/bi.md#persisted-names}): never rename one, add a new path instead.
 */
public final class ApiPaths {

    /** Prefix of every v1 path. */
    public static final String V1 = "/api/" + ApiVersion.V1;

    /** Prefix of the auth endpoints, which are the only v1 paths that need no bearer token. */
    public static final String AUTH = V1 + "/auth";

    public static final String AUTH_CHALLENGE = AUTH + "/challenge";
    public static final String AUTH_VERIFY = AUTH + "/verify";
    /** Dev login, only on a backend with {@code skysens.auth.dev-login=true} and only from loopback. */
    public static final String AUTH_DEV = AUTH + "/dev";

    private ApiPaths() {
    }
}
