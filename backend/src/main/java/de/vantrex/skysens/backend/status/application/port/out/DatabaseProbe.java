package de.vantrex.skysens.backend.status.application.port.out;

/** Asks the database a trivial question. */
public interface DatabaseProbe {

    /** {@code true} if the database answered correctly; throws if it can't be reached. */
    boolean ping();
}
