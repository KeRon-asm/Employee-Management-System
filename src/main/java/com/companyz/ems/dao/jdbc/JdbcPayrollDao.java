package com.companyz.ems.dao.jdbc;

import com.companyz.ems.config.DatabaseConfig.Account;
import com.companyz.ems.dao.DataAccessException;
import com.companyz.ems.dao.PayrollDao;
import com.companyz.ems.model.PayStatement;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

/**
 * Report 6a data: one employee's pay statements, newest pay date first.
 * A blank (NULL) pay amount is read as 0.00.
 *
 * Follows the team rules (docs/design/transactions.md): ConnectionProvider + Account in the
 * constructor, connections.open(account) in try-with-resources, no commit or rollback here.
 */
public class JdbcPayrollDao implements PayrollDao {

    private static final String FIND_BY_EMPLOYEE = """
            SELECT payID, empid, pay_date,
                   COALESCE(earnings, 0)    AS earnings,
                   COALESCE(fed_tax, 0)     AS fed_tax,
                   COALESCE(fed_med, 0)     AS fed_med,
                   COALESCE(fed_SS, 0)      AS fed_ss,
                   COALESCE(state_tax, 0)   AS state_tax,
                   COALESCE(retire_401k, 0) AS retire_401k,
                   COALESCE(health_care, 0) AS health_care
            FROM payroll
            WHERE empid = ?
            ORDER BY pay_date DESC, payID DESC
            """;

    private final ConnectionProvider connections;
    private final Account account;

    /** Build one per signed-in role: {@code new JdbcPayrollDao(connections, DatabaseConfig.accountFor(session.role()))}. */
    public JdbcPayrollDao(ConnectionProvider connections, Account account) {
        this.connections = connections;
        this.account = account;
    }

    @Override
    public List<PayStatement> findByEmployeeNewestFirst(int empId) {
        try (Connection con = connections.open(account);
             PreparedStatement ps = con.prepareStatement(FIND_BY_EMPLOYEE)) {
            ps.setInt(1, empId);
            try (ResultSet rs = ps.executeQuery()) {
                List<PayStatement> statements = new ArrayList<>();
                while (rs.next()) {
                    statements.add(map(rs));
                }
                return statements;
            }
        } catch (SQLException e) {
            throw new DataAccessException("Could not load pay history for employee " + empId, e);
        }
    }

    /** The one place that builds a PayStatement; fix the argument order here if it differs. */
    private static PayStatement map(ResultSet rs) throws SQLException {
        return new PayStatement(
                rs.getInt("payID"),
                rs.getInt("empid"),
                rs.getDate("pay_date").toLocalDate(),
                money(rs, "earnings"),
                money(rs, "fed_tax"),
                money(rs, "fed_med"),
                money(rs, "fed_ss"),
                money(rs, "state_tax"),
                money(rs, "retire_401k"),
                money(rs, "health_care"));
    }

    private static BigDecimal money(ResultSet rs, String column) throws SQLException {
        BigDecimal value = rs.getBigDecimal(column);
        return value == null ? BigDecimal.ZERO : value;
    }
}
