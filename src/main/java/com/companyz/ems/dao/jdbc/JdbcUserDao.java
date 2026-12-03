package com.companyz.ems.dao.jdbc;

import com.companyz.ems.config.DatabaseConfig.Account;
import com.companyz.ems.dao.DataAccessException;
import com.companyz.ems.dao.UserDao;
import com.companyz.ems.model.Role;
import com.companyz.ems.model.UserAccount;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.Objects;
import java.util.Optional;

/** JDBC implementation of {@link UserDao} using the {@code ems_auth} database account. */
public final class JdbcUserDao implements UserDao {

    private static final String SELECT_BY_USERNAME =
            "SELECT user_id, username, password_hash, role, empID, failed_attempts, locked_until "
                    + "FROM app_users WHERE username = ?";

    private static final String UPDATE_FAILED_ATTEMPT =
            "UPDATE app_users SET failed_attempts = failed_attempts + 1, locked_until = ? "
                    + "WHERE user_id = ?";

    private static final String RESET_FAILED_ATTEMPTS =
            "UPDATE app_users SET failed_attempts = 0, locked_until = NULL WHERE user_id = ?";

    private final ConnectionProvider connections;

    public JdbcUserDao(ConnectionProvider connections) {
        this.connections = Objects.requireNonNull(connections, "connections");
    }

    @Override
    public Optional<UserAccount> findByUsername(String username) {
        Objects.requireNonNull(username, "username");
        try (Connection conn = connections.open(Account.AUTH);
                PreparedStatement ps = conn.prepareStatement(SELECT_BY_USERNAME)) {
            ps.setString(1, username);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return Optional.empty();
                }
                return Optional.of(mapRow(rs));
            }
        } catch (SQLException e) {
            throw new DataAccessException("Could not look up user account", e);
        }
    }

    @Override
    public void recordFailedAttempt(int userId, LocalDateTime lockUntilOrNull) {
        try (Connection conn = connections.open(Account.AUTH);
                PreparedStatement ps = conn.prepareStatement(UPDATE_FAILED_ATTEMPT)) {
            if (lockUntilOrNull != null) {
                ps.setTimestamp(1, Timestamp.valueOf(lockUntilOrNull));
            } else {
                ps.setNull(1, java.sql.Types.TIMESTAMP);
            }
            ps.setInt(2, userId);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new DataAccessException("Could not update failed login attempts", e);
        }
    }

    @Override
    public void resetFailedAttempts(int userId) {
        try (Connection conn = connections.open(Account.AUTH);
                PreparedStatement ps = conn.prepareStatement(RESET_FAILED_ATTEMPTS)) {
            ps.setInt(1, userId);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new DataAccessException("Could not reset failed login attempts", e);
        }
    }

    private static UserAccount mapRow(ResultSet rs) throws SQLException {
        int userId = rs.getInt("user_id");
        String username = rs.getString("username");
        String passwordHash = rs.getString("password_hash");
        Role role = Role.valueOf(rs.getString("role"));
        int rawEmpId = rs.getInt("empID");
        Integer empId = rs.wasNull() ? null : rawEmpId;
        int failedAttempts = rs.getInt("failed_attempts");
        Timestamp lockedTs = rs.getTimestamp("locked_until");
        LocalDateTime lockedUntil = (lockedTs != null) ? lockedTs.toLocalDateTime() : null;

        return new UserAccount(userId, username, passwordHash, role, empId, failedAttempts, lockedUntil);
    }
}