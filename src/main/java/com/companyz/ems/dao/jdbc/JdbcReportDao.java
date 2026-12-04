package com.companyz.ems.dao.jdbc;

import com.companyz.ems.config.DatabaseConfig.Account;
import com.companyz.ems.dao.DataAccessException;
import com.companyz.ems.dao.ReportDao;
import com.companyz.ems.model.DateRange;
import com.companyz.ems.model.Employee;
import com.companyz.ems.model.PayTotal;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;

/**
 * Data for reports 6b to 6e. Read-only, PreparedStatement only.
 *  6b, 6c: PayTotal rows (group, employees paid, total pay) for pay dates inside one month.
 *  6d:     employees hired in a date range (both ends included), directory fields only.
 *  6e:     all employees with job title and division (the report shows salary to HR admin).
 *
 * Follows the team rules (docs/design/transactions.md): ConnectionProvider + Account in the
 * constructor, connections.open(account) in try-with-resources, no commit or rollback here.
 * "Total pay" is the sum of payroll.earnings (gross), as ReportDao documents.
 */
public class JdbcReportDao implements ReportDao {

    private static final String TOTAL_BY_JOB_TITLE = """
            SELECT jt.job_title AS grp,
                   COUNT(DISTINCT p.empid) AS employees_paid,
                   SUM(COALESCE(p.earnings, 0)) AS total_pay
            FROM payroll p
            JOIN employee_job_titles ejt ON ejt.empid = p.empid
            JOIN job_titles jt ON jt.job_titleID = ejt.job_titleID
            WHERE p.pay_date >= ? AND p.pay_date < ?
            GROUP BY jt.job_title
            ORDER BY jt.job_title
            """;

    private static final String TOTAL_BY_DIVISION = """
            SELECT d.Name AS grp,
                   COUNT(DISTINCT p.empid) AS employees_paid,
                   SUM(COALESCE(p.earnings, 0)) AS total_pay
            FROM payroll p
            JOIN employee_division ed ON ed.empid = p.empid
            JOIN division d ON d.divID = ed.divID
            WHERE p.pay_date >= ? AND p.pay_date < ?
            GROUP BY d.Name
            ORDER BY d.Name
            """;

    private static final String FROM_JOINS = """
            FROM employees e
            LEFT JOIN employee_job_titles ejt ON ejt.empid = e.empid
            LEFT JOIN job_titles jt ON jt.job_titleID = ejt.job_titleID
            LEFT JOIN employee_division ed ON ed.empid = e.empid
            LEFT JOIN division d ON d.divID = ed.divID
            """;

    // 6d never selects Salary, SSN, DOB or phone
    private static final String HIRED_BETWEEN =
            "SELECT e.empid, e.Fname, e.Lname, e.HireDate, jt.job_title, d.Name AS division "
            + FROM_JOINS
            + "WHERE e.HireDate BETWEEN ? AND ? ORDER BY e.HireDate, e.empid";

    // 6e shows Salary (HR admin only), so it is selected here and nowhere else
    private static final String ALL_WITH_JOB_AND_DIVISION =
            "SELECT e.empid, e.Fname, e.Lname, e.HireDate, e.Salary, jt.job_title, d.Name AS division "
            + FROM_JOINS
            + "ORDER BY jt.job_title, e.Lname, e.Fname";

    private final ConnectionProvider connections;
    private final Account account;

    /**
     * Build one per signed-in role: {@code new JdbcReportDao(connections, DatabaseConfig.accountFor(session.role()))}.
     * HR reports (6b, 6c, 6e) only ever run for an HR session, so they get the ems_hr account;
     * 6d runs for either role with that role's account (ems_employee can read every table used here).
     */
    public JdbcReportDao(ConnectionProvider connections, Account account) {
        this.connections = connections;
        this.account = account;
    }

    @Override
    public List<PayTotal> totalPayByJobTitle(YearMonth month) {
        return totals(TOTAL_BY_JOB_TITLE, month, "job title");
    }

    @Override
    public List<PayTotal> totalPayByDivision(YearMonth month) {
        return totals(TOTAL_BY_DIVISION, month, "division");
    }

    @Override
    public List<Employee> findHiredBetween(DateRange range) {
        try (Connection con = connections.open(account);
             PreparedStatement ps = con.prepareStatement(HIRED_BETWEEN)) {
            ps.setDate(1, Date.valueOf(range.start()));
            ps.setDate(2, Date.valueOf(range.end()));
            return readEmployees(ps, false);
        } catch (SQLException e) {
            throw new DataAccessException("Could not load new hires for " + range, e);
        }
    }

    @Override
    public List<Employee> findAllWithJobAndDivision() {
        try (Connection con = connections.open(account);
             PreparedStatement ps = con.prepareStatement(ALL_WITH_JOB_AND_DIVISION)) {
            return readEmployees(ps, true);
        } catch (SQLException e) {
            throw new DataAccessException("Could not load employees with job title and division", e);
        }
    }

    private List<PayTotal> totals(String sql, YearMonth month, String groupedBy) {
        try (Connection con = connections.open(account);
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setDate(1, Date.valueOf(month.atDay(1)));
            ps.setDate(2, Date.valueOf(month.plusMonths(1).atDay(1)));
            try (ResultSet rs = ps.executeQuery()) {
                List<PayTotal> rows = new ArrayList<>();
                while (rs.next()) {
                    BigDecimal total = rs.getBigDecimal("total_pay");
                    rows.add(new PayTotal(rs.getString("grp"), rs.getInt("employees_paid"),
                            total == null ? BigDecimal.ZERO : total));
                }
                return rows;
            }
        } catch (SQLException e) {
            throw new DataAccessException("Could not load total pay by " + groupedBy + " for " + month, e);
        }
    }

    private List<Employee> readEmployees(PreparedStatement ps, boolean withSalary) throws SQLException {
        try (ResultSet rs = ps.executeQuery()) {
            List<Employee> employees = new ArrayList<>();
            while (rs.next()) {
                employees.add(toEmployee(rs, withSalary));
            }
            return employees;
        }
    }

    /** The one place that builds an Employee for the reports; adjust to your Employee class here. */
    private static Employee toEmployee(ResultSet rs, boolean withSalary) throws SQLException {
        Employee e = new Employee();
        e.setEmpId(rs.getInt("empid"));
        e.setFirstName(rs.getString("Fname"));
        e.setLastName(rs.getString("Lname"));
        Date hired = rs.getDate("HireDate");
        e.setHireDate(hired == null ? null : hired.toLocalDate());
        if (withSalary) {
            e.setSalary(rs.getBigDecimal("Salary"));
        }
        e.setJobTitle(rs.getString("job_title"));   // null when the employee has no title
        e.setDivision(rs.getString("division"));    // null when the employee has no division
        return e;
    }
}
