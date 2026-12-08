package de.vantrex.skysens.backend.push.application.port.out;

/** The connections to mods (WebSocket). */
public interface PushChannel {

    /** Sends {@code message} as JSON to every open connection. */
    void sendToAll(Object message);

    int connections();
}
