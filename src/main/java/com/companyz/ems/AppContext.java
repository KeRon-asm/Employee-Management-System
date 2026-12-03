package com.companyz.ems;

import com.companyz.ems.config.ConnectionFactory;
import com.companyz.ems.config.DatabaseConfig;
import com.companyz.ems.config.DatabaseConfig.Account;
import com.companyz.ems.dao.AuditDao;
import com.companyz.ems.dao.DataAccessException;
import com.companyz.ems.dao.EmployeeDao;
import com.companyz.ems.dao.TransactionManager;
import com.companyz.ems.dao.UserDao;
import com.companyz.ems.dao.jdbc.ConnectionProvider;
import com.companyz.ems.dao.jdbc.JdbcEmployeeDao;
import com.companyz.ems.dao.jdbc.JdbcTransactionManager;
import com.companyz.ems.dao.jdbc.JdbcUserDao;
import com.companyz.ems.model.Session;
import com.companyz.ems.security.PasswordHasher;
import com.companyz.ems.service.AuthService;
import com.companyz.ems.service.AuthServiceImpl;
import com.companyz.ems.service.EmployeeService;
import com.companyz.ems.service.EmployeeServiceImpl;
import java.io.IOException;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Types;
import java.util.Objects;

/** Builds and holds shared application DAOs and services once at startup. */
public final class AppContext {

    private final ConnectionProvider connections;
    private final AuthService authService;

    private AppContext(ConnectionProvider connections, AuthService authService) {
        this.connections = connections;
        this.authService = authService;
    }

    public static AppContext createDefault() throws IOException {
        DatabaseConfig config = DatabaseConfig.load(Path.of("db.properties"));
        ConnectionProvider connections = new ConnectionProvider(new ConnectionFactory(config));

        UserDao userDao = new JdbcUserDao(connections);
        AuditDao authAuditDao = createAuditDao(connections, Account.AUTH);
        PasswordHasher passwordHasher = new PasswordHasher();
        AuthService authService = new AuthServiceImpl(userDao, authAuditDao, passwordHasher);

        return new AppContext(connections, authService);
    }

    public ConnectionProvider connections() {
        return connections;
    }

    public AuthService authService() {
        return authService;
    }

    /** Builds a role-scoped {@link EmployeeService} backed by the signed-in user's DB account. */
    public EmployeeService employeeServiceFor(Session session) {
        Objects.requireNonNull(session, "session");
        Account account = DatabaseConfig.accountFor(session.role());
        EmployeeDao employeeDao = new JdbcEmployeeDao(connections, account);
        AuditDao auditDao = createAuditDao(connections, account);
        TransactionManager txManager = new JdbcTransactionManager(connections, account);
        return new EmployeeServiceImpl(employeeDao, auditDao, txManager);
    }

    private static AuditDao createAuditDao(ConnectionProvider connections, Account account) {
        final String sql =
                "INSERT INTO audit_log (user_id, action, table_name, record_id, old_value, new_value) "
                        + "VALUES (?, ?, ?, ?, ?, ?)";
        return (userId, action, tableName, recordId, oldValue, newValue) -> {
            try (Connection conn = connections.open(account);
                    PreparedStatement ps = conn.prepareStatement(sql)) {
                if (userId != null) {
                    ps.setInt(1, userId);
                } else {
                    ps.setNull(1, Types.INTEGER);
                }
                ps.setString(2, action.name());
                ps.setString(3, tableName);
                ps.setString(4, recordId);
                ps.setString(5, oldValue);
                ps.setString(6, newValue);
                ps.executeUpdate();
            } catch (SQLException e) {
                throw new DataAccessException("Could not write audit log entry", e);
            }
        };
    }
}