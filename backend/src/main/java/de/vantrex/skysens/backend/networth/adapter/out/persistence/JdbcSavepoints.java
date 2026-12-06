package de.vantrex.skysens.backend.networth.adapter.out.persistence;

import de.vantrex.skysens.backend.networth.application.port.out.Savepoints;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Savepoint;
import javax.sql.DataSource;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.jdbc.datasource.DataSourceUtils;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * JDBC savepoints on the transaction's connection. Spring's {@code PROPAGATION_NESTED} doesn't work here: the
 * {@code JpaTransactionManager} only nests through the JPA dialect, and Hibernate's offers no savepoints. The
 * transaction manager exposes its JDBC connection, so a savepoint set on it covers the native statements of the work.
 * The work must not change JPA entities: a rollback to the savepoint doesn't reset the persistence context.
 */
@Component
class JdbcSavepoints implements Savepoints {

    private final DataSource dataSource;

    JdbcSavepoints(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    @Override
    public void run(Runnable work) {
        if (!TransactionSynchronizationManager.isActualTransactionActive()) {
            work.run();
            return;
        }
        Connection connection = DataSourceUtils.getConnection(dataSource);
        try {
            runUnderSavepoint(connection, work);
        } finally {
            DataSourceUtils.releaseConnection(connection, dataSource);
        }
    }

    private static void runUnderSavepoint(Connection connection, Runnable work) {
        Savepoint savepoint;
        try {
            savepoint = connection.setSavepoint();
        } catch (SQLException e) {
            throw new DataAccessResourceFailureException("Could not set a savepoint", e);
        }
        try {
            work.run();
        } catch (RuntimeException e) {
            try {
                connection.rollback(savepoint);
            } catch (SQLException rollback) {
                e.addSuppressed(rollback);
            }
            throw e;
        }
        try {
            connection.releaseSavepoint(savepoint);
        } catch (SQLException e) {
            throw new DataAccessResourceFailureException("Could not release a savepoint", e);
        }
    }
}
