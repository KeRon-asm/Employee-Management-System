package com.companyz.ems.dao.jdbc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.companyz.ems.config.DatabaseConfig.Account;
import com.companyz.ems.dao.AuditDao.Action;
import com.companyz.ems.dao.DataAccessException;
import java.sql.SQLException;
import java.util.List;
import org.junit.jupiter.api.Test;

/** JdbcAuditDao checked with fake JDBC objects that record every call. No database needed. */
class JdbcAuditDaoTest {

    private final FakeJdbc db = new FakeJdbc();
    private final ConnectionProvider connections = new ConnectionProvider(db::open);
    private final JdbcAuditDao audit = new JdbcAuditDao(connections, Account.AUTH);

    @Test
    void writesOneRowWithEveryValueInColumnOrder() {
        audit.record(1, Action.DELETE, "employees", "6", "empID=6, PigPin Dusty, ssn=***-**-1111", null);

        assertEquals(List.of(JdbcAuditDao.INSERT_SQL), db.sql);
        assertEquals(List.of(
                "setInt(1, 1)",
                "setString(2, DELETE)",
                "setString(3, employees)",
                "setString(4, 6)",
                "setString(5, empID=6, PigPin Dusty, ssn=***-**-1111)",
                "setNull(6, VARCHAR)",
                "executeUpdate",
                "statement.close",
                "c1.close"), db.calls);
        assertEquals(List.of(Account.AUTH), db.opened);
    }

    @Test
    void unknownUserAndEmptyValuesAreStoredAsNull() {
        audit.record(null, Action.LOGIN_FAILED, null, null, null, null);

        assertEquals(List.of(
                "setNull(1, INTEGER)",
                "setString(2, LOGIN_FAILED)",
                "setNull(3, VARCHAR)",
                "setNull(4, VARCHAR)",
                "setNull(5, VARCHAR)",
                "setNull(6, VARCHAR)",
                "executeUpdate",
                "statement.close",
                "c1.close"), db.calls);
    }

    @Test
    void insertListsSixColumnsAndLeavesIdAndTimeToMysql() {
        String sql = JdbcAuditDao.INSERT_SQL;

        assertTrue(sql.startsWith("INSERT INTO audit_log (user_id, action, table_name, record_id, old_value, new_value)"));
        assertEquals(6L, sql.chars().filter(c -> c == '?').count());
        assertFalse(sql.contains("audit_id"));
        assertFalse(sql.contains("changed_at"));
    }

    @Test
    void typedTextIsBoundAsAValueAndNeverBecomesSql() {
        String attack = "x'); DROP TABLE employees; --";

        audit.record(1, Action.UPDATE, "employees", "4", attack, attack);

        assertEquals(List.of(JdbcAuditDao.INSERT_SQL), db.sql);
        assertTrue(db.calls.contains("setString(5, " + attack + ")"));
    }

    @Test
    void insideATransactionItJoinsTheTransactionsConnection() {
        connections.inTransaction(Account.HR, () -> {
            audit.record(1, Action.DELETE, "employees", "6", "snapshot", null);
            return null;
        });

        // Built with AUTH, but it used the HR transaction's connection and didn't close or commit it.
        assertEquals(List.of(Account.HR), db.opened);
        assertEquals("c1.setAutoCommit(false)", db.calls.get(0));
        assertEquals(List.of("statement.close", "c1.commit", "c1.close"),
                db.calls.subList(db.calls.size() - 3, db.calls.size()));
    }

    @Test
    void aFailedInsertRollsBackTheWholeTransaction() {
        db.failExecute = true;

        assertThrows(DataAccessException.class, () -> connections.inTransaction(Account.HR, () -> {
            audit.record(1, Action.DELETE, "employees", "6", "snapshot", null);
            return "the delete would run here, but never does";
        }));

        assertTrue(db.calls.contains("c1.rollback"));
        assertFalse(db.calls.contains("c1.commit"));
    }

    @Test
    void aDatabaseErrorBecomesDataAccessExceptionAndClosesEverything() {
        db.failExecute = true;

        DataAccessException e = assertThrows(DataAccessException.class,
                () -> audit.record(1, Action.DELETE, "employees", "6", null, null));

        assertEquals("Could not write the audit log (DELETE on employees)", e.getMessage());
        assertTrue(e.getCause() instanceof SQLException);
        assertTrue(db.calls.contains("statement.close"));
        assertTrue(db.calls.contains("c1.close"));
    }

    @Test
    void valuesTooLongForTheirColumnAreRefusedBeforeTheDatabase() {
        String sixtyFive = "x".repeat(65);
        String tooBig = "x".repeat(JdbcAuditDao.MAX_VALUE_BYTES + 1);

        assertThrows(IllegalArgumentException.class,
                () -> audit.record(1, Action.UPDATE, sixtyFive, "4", null, null));
        assertThrows(IllegalArgumentException.class,
                () -> audit.record(1, Action.UPDATE, "employees", "4", tooBig, null));
        assertThrows(NullPointerException.class,
                () -> audit.record(1, null, "employees", "6", null, null));
        assertTrue(db.opened.isEmpty());

        audit.record(1, Action.UPDATE, "x".repeat(64), "x".repeat(64), null, null); // exactly at the limit
        assertEquals(1, db.opened.size());
    }
}
