package com.companyz.ems.dao.jdbc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.companyz.ems.config.DatabaseConfig.Account;
import com.companyz.ems.dao.DataAccessException;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** JdbcEmployeeDao.delete uses one PreparedStatement with a bound empID and wraps SQL errors. */
class JdbcEmployeeDaoDeleteTest {

    private final List<String> sqls = new ArrayList<>();
    private final List<Object> bound = new ArrayList<>();
    private int rowsAffected = 1;
    private boolean failExecute;

    private ConnectionProvider provider() {
        return new ConnectionProvider(account -> (Connection) Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[] {Connection.class}, (p, m, a) -> {
                    if (m.getName().equals("prepareStatement")) {
                        sqls.add((String) a[0]);
                        return Proxy.newProxyInstance(getClass().getClassLoader(),
                                new Class<?>[] {PreparedStatement.class}, (p2, m2, a2) -> {
                                    switch (m2.getName()) {
                                        case "setInt":
                                            bound.add(a2[1]);
                                            return null;
                                        case "executeUpdate":
                                            if (failExecute) {
                                                throw new SQLException("forced failure");
                                            }
                                            return rowsAffected;
                                        default:
                                            return null; // close()
                                    }
                                });
                    }
                    return null; // close()
                }));
    }

    @Test
    void deletesByEmpIdWithAPreparedStatement() {
        JdbcEmployeeDao dao = new JdbcEmployeeDao(provider(), Account.HR);
        assertTrue(dao.delete(6));
        assertEquals(List.of("DELETE FROM employees WHERE empID = ?"), sqls);
        assertEquals(List.of(6), bound);
    }

    @Test
    void returnsFalseWhenNoRowMatched() {
        rowsAffected = 0;
        assertFalse(new JdbcEmployeeDao(provider(), Account.HR).delete(9999));
    }

    @Test
    void sqlErrorBecomesDataAccessException() {
        failExecute = true;
        DataAccessException e = assertThrows(DataAccessException.class,
                () -> new JdbcEmployeeDao(provider(), Account.HR).delete(6));
        assertTrue(e.getMessage().contains("6"));
    }
}
