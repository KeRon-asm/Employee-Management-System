package com.companyz.ems.dao.jdbc;

import com.companyz.ems.config.DatabaseConfig.Account;
import com.companyz.ems.dao.AuditDao;
import com.companyz.ems.dao.DataAccessException;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Types;
import java.util.Objects;

/**
 * MySQL implementation of {@link AuditDao}: one row in {@code audit_log} per call.
 * {@code audit_id} and {@code changed_at} are filled in by MySQL.
 *
 * <p>Built with {@code Account.AUTH}, it can audit sign-ins before anyone is signed in
 * ({@code ems_auth} may insert into {@code audit_log}). Built with {@code Account.HR}, it audits
 * HR changes. Inside a transaction it uses the transaction's connection, so a change and its
 * audit row are saved together (see {@code docs/design/transactions.md}).
 */
public class JdbcAuditDao implements AuditDao {

    /** Column sizes from sql/03_security.sql. */
    static final int MAX_NAME_LENGTH = 64;          // table_name and record_id, VARCHAR(64)
    static final int MAX_VALUE_BYTES = 65_535;      // old_value and new_value, TEXT

    static final String INSERT_SQL =
            "INSERT INTO audit_log (user_id, action, table_name, record_id, old_value, new_value) "
            + "VALUES (?, ?, ?, ?, ?, ?)";

    private final ConnectionProvider connections;
    private final Account account;

    public JdbcAuditDao(ConnectionProvider connections, Account account) {
        this.connections = Objects.requireNonNull(connections, "connections");
        this.account = Objects.requireNonNull(account, "account");
    }

    /**
     * Writes one audit row.
     *
     * @throws IllegalArgumentException if a value is too long for its column (nothing is written)
     * @throws DataAccessException      if the database refuses the insert
     */
    @Override
    public void record(Integer userId, Action action, String tableName, String recordId,
                       String oldValue, String newValue) {
        Objects.requireNonNull(action, "action");
        checkLength("tableName", tableName);
        checkLength("recordId", recordId);
        checkSize("oldValue", oldValue);
        checkSize("newValue", newValue);

        try (Connection conn = connections.open(account);
             PreparedStatement stmt = conn.prepareStatement(INSERT_SQL)) {
            if (userId == null) {
                stmt.setNull(1, Types.INTEGER);
            } else {
                stmt.setInt(1, userId);
            }
            stmt.setString(2, action.name());
            setText(stmt, 3, tableName);
            setText(stmt, 4, recordId);
            setText(stmt, 5, oldValue);
            setText(stmt, 6, newValue);
            stmt.executeUpdate();
        } catch (SQLException e) {
            throw new DataAccessException("Could not write the audit log (" + action + " on "
                    + (tableName == null ? "no table" : tableName) + ")", e);
        }
    }

    private static void setText(PreparedStatement stmt, int index, String value) throws SQLException {
        if (value == null) {
            stmt.setNull(index, Types.VARCHAR);
        } else {
            stmt.setString(index, value);
        }
    }

    private static void checkLength(String name, String value) {
        if (value != null && value.length() > MAX_NAME_LENGTH) {
            throw new IllegalArgumentException(name + " is longer than " + MAX_NAME_LENGTH + " characters");
        }
    }

    private static void checkSize(String name, String value) {
        if (value != null && value.getBytes(StandardCharsets.UTF_8).length > MAX_VALUE_BYTES) {
            throw new IllegalArgumentException(name + " is larger than the audit_log column allows ("
                    + MAX_VALUE_BYTES + " bytes)");
        }
    }
}
