package de.vantrex.skysens.backend.push.application.port.in;

/**
 * The push channel to connected mods ({@code ApiPaths.PUSH}): other features hand it a message (a shared DTO) and it
 * is sent as JSON to every open connection. Best effort: a mod that isn't connected catches up on its own (e.g. the
 * patch radar fetches the newest notes when it connects).
 */
public interface BroadcastUseCase {

    /** Sends {@code message} to every connected mod. Never blocks on a slow connection, never throws. */
    void broadcast(Object message);

    /** Open connections now. */
    int connections();
}
