package de.vantrex.skysens.backend.networth.application.port.out;

/**
 * Savepoints of the current database transaction. On PostgreSQL one failing statement aborts the whole transaction;
 * work run under a savepoint can fail without taking the caller's transaction (the ingest) with it.
 */
public interface Savepoints {

    /**
     * Runs {@code work} under a new savepoint. If it throws, the transaction is rolled back to the savepoint (it stays
     * usable) and the exception is rethrown. Without a transaction the work just runs.
     */
    void run(Runnable work);
}
