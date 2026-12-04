package com.companyz.ems;

import com.companyz.ems.config.ConnectionFactory;
import com.companyz.ems.config.DatabaseConfig;
import com.companyz.ems.config.DatabaseConfig.Account;
import com.companyz.ems.dao.AuditDao;
import com.companyz.ems.dao.EmployeeDao;
import com.companyz.ems.dao.LookupDao;
import com.companyz.ems.dao.PayrollDao;
import com.companyz.ems.dao.ReportDao;
import com.companyz.ems.dao.TransactionManager;
import com.companyz.ems.dao.UserDao;
import com.companyz.ems.dao.jdbc.ConnectionProvider;
import com.companyz.ems.dao.jdbc.JdbcAuditDao;
import com.companyz.ems.dao.jdbc.JdbcEmployeeDao;
import com.companyz.ems.dao.jdbc.JdbcLookupDao;
import com.companyz.ems.dao.jdbc.JdbcPayrollDao;
import com.companyz.ems.dao.jdbc.JdbcReportDao;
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

    /**
     * Lookup lists (job titles, divisions, states, cities) for the add and edit forms, read with
     * the signed-in user's database account.
     */
    public LookupDao lookupDaoFor(Session session) {
        Objects.requireNonNull(session, "session");
        return new JdbcLookupDao(connections, DatabaseConfig.accountFor(session.role()));
    }

    /** Pay statements for report 6a, read with the signed-in user's database account. */
    public PayrollDao payrollDaoFor(Session session) {
        Objects.requireNonNull(session, "session");
        return new JdbcPayrollDao(connections, DatabaseConfig.accountFor(session.role()));
    }

    /** Report queries for 6b to 6e, read with the signed-in user's database account. */
    public ReportDao reportDaoFor(Session session) {
        Objects.requireNonNull(session, "session");
        return new JdbcReportDao(connections, DatabaseConfig.accountFor(session.role()));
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
        return new JdbcAuditDao(connections, account);
    }
}