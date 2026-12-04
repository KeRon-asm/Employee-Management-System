package com.companyz.ems.dao.jdbc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.companyz.ems.config.DatabaseConfig.Account;
import com.companyz.ems.dao.DataAccessException;
import com.companyz.ems.model.LookupItem;
import java.util.List;
import org.junit.jupiter.api.Test;

/** JdbcLookupDao with fake JDBC objects, using the professor's job titles and divisions. */
class JdbcLookupDaoTest {

    private final FakeJdbc db = new FakeJdbc();
    private final JdbcLookupDao lookups = new JdbcLookupDao(new ConnectionProvider(db::open), Account.HR);

    @Test
    void jobTitlesAndDivisionsComeBackAsIdAndName() {
        db.answer(JdbcLookupDao.JOB_TITLES_SQL, new Object[] {900, "Chief Exec. Officer"}, new Object[] {200, "marketing manager"});
        db.answer(JdbcLookupDao.DIVISIONS_SQL, new Object[] {999, "C-Suite"}, new Object[] {1, "Systems"});

        assertEquals(List.of(new LookupItem(900, "Chief Exec. Officer"), new LookupItem(200, "marketing manager")),
                lookups.jobTitles());
        assertEquals(List.of(new LookupItem(999, "C-Suite"), new LookupItem(1, "Systems")), lookups.divisions());
    }

    @Test
    void queriesUseTheProfessorsColumnNamesAndAreSortedByName() {
        assertTrue(JdbcLookupDao.JOB_TITLES_SQL.contains("job_titleID, job_title FROM job_titles ORDER BY job_title"));
        assertTrue(JdbcLookupDao.DIVISIONS_SQL.contains("divID, Name FROM division ORDER BY Name"));
        assertTrue(JdbcLookupDao.STATES_SQL.contains("stateID, abbreviation FROM states"));
        assertTrue(JdbcLookupDao.CITIES_SQL.contains("cityID, city_name FROM cities"));
    }

    @Test
    void aDropdownShowsTheName() {
        assertEquals("Systems", new LookupItem(1, "Systems").toString());
    }

    @Test
    void anExistingCityIsFoundIgnoringCaseAndSpaces() {
        db.answer(JdbcLookupDao.FIND_CITY_SQL, new Object[] {1});

        assertEquals(1, lookups.findOrAddCity("  ATLANTA "));
        assertTrue(db.calls.contains("setString(1, atlanta)"));
        assertFalse(db.sql.contains(JdbcLookupDao.ADD_CITY_SQL));
    }

    @Test
    void aNewCityIsAddedAndItsNewIdReturned() {
        db.nextKey = 6;

        assertEquals(6, lookups.findOrAddCity("Savannah"));
        assertEquals(List.of(JdbcLookupDao.FIND_CITY_SQL, JdbcLookupDao.ADD_CITY_SQL), db.sql);
        assertTrue(db.calls.contains("setString(1, Savannah)"));
        assertEquals(1, db.opened.size()); // find and add share one connection and one transaction
        assertTrue(db.calls.contains("c1.commit"));
    }

    @Test
    void aBlankOrTooLongCityIsRefusedBeforeTheDatabase() {
        assertThrows(IllegalArgumentException.class, () -> lookups.findOrAddCity("   "));
        assertThrows(IllegalArgumentException.class, () -> lookups.findOrAddCity(null));
        assertThrows(IllegalArgumentException.class, () -> lookups.findOrAddCity("x".repeat(81)));
        assertTrue(db.opened.isEmpty());
    }

    @Test
    void stateIdLooksUpTheAbbreviationInCapitals() {
        db.answer(JdbcLookupDao.FIND_STATE_SQL, new Object[] {1});

        assertEquals(1, lookups.stateId("ga"));
        assertTrue(db.calls.contains("setString(1, GA)"));
    }

    @Test
    void anUnknownStateIsAClearError() {
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> lookups.stateId("ZZ"));
        assertEquals("Unknown state: ZZ", e.getMessage());
    }

    @Test
    void aDatabaseErrorBecomesDataAccessException() {
        db.failExecute = true;
        DataAccessException e = assertThrows(DataAccessException.class, lookups::divisions);
        assertEquals("Could not read divisions", e.getMessage());
    }
}
