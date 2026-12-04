package de.vantrex.skysens.backend.auth.application.port.out;

/** Mojang's session server could not be reached or gave an unexpected answer. */
public class SessionServerException extends RuntimeException {

    public SessionServerException(String message, Throwable cause) {
        super(message, cause);
    }
}
