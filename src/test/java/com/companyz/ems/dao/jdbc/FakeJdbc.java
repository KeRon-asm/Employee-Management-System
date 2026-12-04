package com.companyz.ems.dao.jdbc;

import com.companyz.ems.config.DatabaseConfig.Account;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Fake JDBC objects for DAO tests: connections c1, c2, ... whose statements record every call.
 * Queries answer from rows set per SQL text with {@link #answer}; updates return 1, and
 * getGeneratedKeys returns {@link #nextKey}. No database needed.
 */
final class FakeJdbc {

    final List<Account> opened = new ArrayList<>();
    final List<String> sql = new ArrayList<>();
    final List<String> calls = new ArrayList<>();
    final Map<String, List<Object[]>> answers = new HashMap<>();
    boolean failExecute;
    int nextKey = 1;

    void answer(String query, Object[]... rows) {
        answers.put(query, List.of(rows));
    }

    Connection open(Account account) {
        opened.add(account);
        String name = "c" + opened.size();
        return (Connection) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[] {Connection.class}, (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "prepareStatement":
                            sql.add((String) args[0]);
                            return statement((String) args[0]);
                        case "setAutoCommit":
                            calls.add(name + ".setAutoCommit(" + args[0] + ")");
                            return null;
                        case "commit", "rollback", "close":
                            calls.add(name + "." + method.getName());
                            return null;
                        default:
                            throw new UnsupportedOperationException(method.getName());
                    }
                });
    }

    private PreparedStatement statement(String query) {
        return (PreparedStatement) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[] {PreparedStatement.class}, (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "setInt", "setString", "setBigDecimal", "setDate":
                            calls.add(method.getName() + "(" + args[0] + ", " + args[1] + ")");
                            return null;
                        case "setNull":
                            calls.add("setNull(" + args[0] + ", " + typeName((Integer) args[1]) + ")");
                            return null;
                        case "executeUpdate":
                            calls.add("executeUpdate");
                            if (failExecute) {
                                throw new SQLException("INSERT command denied to user 'ems_employee'");
                            }
                            return 1;
                        case "executeQuery":
                            calls.add("executeQuery");
                            if (failExecute) {
                                throw new SQLException("Communications link failure");
                            }
                            return resultSet(answers.getOrDefault(query, List.of()));
                        case "getGeneratedKeys":
                            return resultSet(List.<Object[]>of(new Object[] {nextKey}));
                        case "close":
                            calls.add("statement.close");
                            return null;
                        default:
                            throw new UnsupportedOperationException(method.getName());
                    }
                });
    }

    private static ResultSet resultSet(List<Object[]> rows) {
        int[] at = {-1};
        return (ResultSet) Proxy.newProxyInstance(FakeJdbc.class.getClassLoader(),
                new Class<?>[] {ResultSet.class}, (proxy, method, args) -> {
                    switch (method.getName()) {
                        case "next":
                            at[0]++;
                            return at[0] < rows.size();
                        case "getInt":
                            return ((Number) rows.get(at[0])[(Integer) args[0] - 1]).intValue();
                        case "getString":
                            Object v = rows.get(at[0])[(Integer) args[0] - 1];
                            return v == null ? null : v.toString();
                        case "close":
                            return null;
                        default:
                            throw new UnsupportedOperationException(method.getName());
                    }
                });
    }

    private static String typeName(int type) {
        return type == Types.INTEGER ? "INTEGER" : type == Types.VARCHAR ? "VARCHAR" : String.valueOf(type);
    }
}
