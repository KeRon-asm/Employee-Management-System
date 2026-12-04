package com.companyz.ems.dao.jdbc;

import com.companyz.ems.config.DatabaseConfig.Account;
import com.companyz.ems.dao.DataAccessException;
import com.companyz.ems.dao.LookupDao;
import com.companyz.ems.model.LookupItem;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * MySQL implementation of {@link LookupDao}: read-only lists for the add and edit form's dropdowns.
 * Every query is a fixed PreparedStatement. Finding or adding a city and finding a state while
 * saving are done by {@code JdbcEmployeeDao}, on the same connection as the save.
 */
public class JdbcLookupDao implements LookupDao {

    static final String JOB_TITLES_SQL = "SELECT job_titleID, job_title FROM job_titles ORDER BY job_title, job_titleID";
    static final String DIVISIONS_SQL = "SELECT divID, Name FROM division ORDER BY Name, divID";
    static final String STATES_SQL = "SELECT stateID, abbreviation FROM states ORDER BY abbreviation";
    static final String CITIES_SQL = "SELECT cityID, city_name FROM cities ORDER BY city_name, cityID";

    private final ConnectionProvider connections;
    private final Account account;

    public JdbcLookupDao(ConnectionProvider connections, Account account) {
        this.connections = Objects.requireNonNull(connections, "connections");
        this.account = Objects.requireNonNull(account, "account");
    }

    @Override
    public List<LookupItem> jobTitles() {
        return list(JOB_TITLES_SQL, "job titles");
    }

    @Override
    public List<LookupItem> divisions() {
        return list(DIVISIONS_SQL, "divisions");
    }

    @Override
    public List<LookupItem> states() {
        return list(STATES_SQL, "states");
    }

    @Override
    public List<LookupItem> cities() {
        return list(CITIES_SQL, "cities");
    }

    private List<LookupItem> list(String sql, String what) {
        try (Connection conn = connections.open(account);
             PreparedStatement stmt = conn.prepareStatement(sql);
             ResultSet rs = stmt.executeQuery()) {
            List<LookupItem> items = new ArrayList<>();
            while (rs.next()) {
                String name = rs.getString(2);
                items.add(new LookupItem(rs.getInt(1), name == null ? "" : name));
            }
            return items;
        } catch (SQLException e) {
            throw new DataAccessException("Could not read " + what, e);
        }
    }
}
