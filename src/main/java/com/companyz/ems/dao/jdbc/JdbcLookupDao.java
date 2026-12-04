package com.companyz.ems.dao.jdbc;

import com.companyz.ems.config.DatabaseConfig.Account;
import com.companyz.ems.dao.DataAccessException;
import com.companyz.ems.dao.LookupDao;
import com.companyz.ems.model.LookupItem;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;

/**
 * MySQL implementation of {@link LookupDao}. Every query is a fixed PreparedStatement; the only
 * typed values (a city name, a state abbreviation) are bound as ? placeholders.
 */
public class JdbcLookupDao implements LookupDao {

    /** cities.city_name is VARCHAR(80) (sql/02). */
    static final int MAX_CITY_LENGTH = 80;

    static final String JOB_TITLES_SQL = "SELECT job_titleID, job_title FROM job_titles ORDER BY job_title, job_titleID";
    static final String DIVISIONS_SQL = "SELECT divID, Name FROM division ORDER BY Name, divID";
    static final String STATES_SQL = "SELECT stateID, abbreviation FROM states ORDER BY abbreviation";
    static final String CITIES_SQL = "SELECT cityID, city_name FROM cities ORDER BY city_name, cityID";
    static final String FIND_CITY_SQL =
            "SELECT cityID FROM cities WHERE LOWER(city_name) = ? ORDER BY cityID LIMIT 1";
    static final String ADD_CITY_SQL = "INSERT INTO cities (city_name) VALUES (?)";
    static final String FIND_STATE_SQL = "SELECT stateID FROM states WHERE abbreviation = ?";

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

    @Override
    public int findOrAddCity(String cityName) {
        String name = cityName == null ? "" : cityName.trim();
        if (name.isEmpty()) {
            throw new IllegalArgumentException("City is required");
        }
        if (name.length() > MAX_CITY_LENGTH) {
            throw new IllegalArgumentException("City must be at most " + MAX_CITY_LENGTH + " characters");
        }
        // Find and add on one connection, so inside a service transaction both join it.
        return connections.inTransaction(account, () -> {
            try (Connection conn = connections.open(account)) {
                Optional<Integer> existing = findCity(conn, name);
                if (existing.isPresent()) {
                    return existing.get();
                }
                try (PreparedStatement stmt = conn.prepareStatement(ADD_CITY_SQL, Statement.RETURN_GENERATED_KEYS)) {
                    stmt.setString(1, name);
                    stmt.executeUpdate();
                    try (ResultSet keys = stmt.getGeneratedKeys()) {
                        if (keys.next()) {
                            return keys.getInt(1);
                        }
                    }
                }
                throw new DataAccessException("Could not add city " + name, null);
            } catch (SQLException e) {
                throw new DataAccessException("Could not find or add city " + name, e);
            }
        });
    }

    @Override
    public int stateId(String abbreviation) {
        String code = abbreviation == null ? "" : abbreviation.trim().toUpperCase(Locale.ROOT);
        try (Connection conn = connections.open(account);
             PreparedStatement stmt = conn.prepareStatement(FIND_STATE_SQL)) {
            stmt.setString(1, code);
            try (ResultSet rs = stmt.executeQuery()) {
                if (rs.next()) {
                    return rs.getInt(1);
                }
            }
        } catch (SQLException e) {
            throw new DataAccessException("Could not look up state " + code, e);
        }
        throw new IllegalArgumentException("Unknown state: " + (code.isEmpty() ? "(blank)" : code));
    }

    private static Optional<Integer> findCity(Connection conn, String name) throws SQLException {
        try (PreparedStatement stmt = conn.prepareStatement(FIND_CITY_SQL)) {
            stmt.setString(1, name.toLowerCase(Locale.ROOT));
            try (ResultSet rs = stmt.executeQuery()) {
                return rs.next() ? Optional.of(rs.getInt(1)) : Optional.empty();
            }
        }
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
