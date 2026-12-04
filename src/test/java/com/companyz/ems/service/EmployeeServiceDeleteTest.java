package com.companyz.ems.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.companyz.ems.dao.AuditDao;
import com.companyz.ems.dao.DataAccessException;
import com.companyz.ems.dao.EmployeeDao;
import com.companyz.ems.dao.TransactionManager;
import com.companyz.ems.model.Employee;
import com.companyz.ems.model.Role;
import com.companyz.ems.model.SalaryRaise;
import com.companyz.ems.model.SearchCriteria;
import com.companyz.ems.model.Session;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;

/**
 * Task (b), PT-5 and PT-7: TC-5.1 to TC-5.4 and the audit rules, against fake DAOs.
 * The fake transaction manager really rolls back, so "a failed delete leaves no audit row"
 * is tested, not assumed.
 */
class EmployeeServiceDeleteTest {

    private static final Session HR = new Session(1, "hradmin", Role.HR_ADMIN, null);
    private static final Session SBEAGLE = new Session(2, "sbeagle", Role.EMPLOYEE, 1);

    private final FakeDb db = new FakeDb();
    private final EmployeeServiceImpl service =
            new EmployeeServiceImpl(db.employees, db.audit, db.transactions);

    // ---- TC-5.1: delete after Yes ----

    @Test
    void deleteRemovesEmployeeAndWritesOneMaskedAuditRow() {
        assertTrue(service.deleteEmployee(HR, 6));

        assertFalse(db.rows.containsKey(6));
        assertEquals(5, db.rows.size()); // employees 1 to 5 untouched
        assertEquals(1, db.auditRows.size());
        AuditRow row = db.auditRows.get(0);
        assertEquals(1, row.userId());
        assertEquals(AuditDao.Action.DELETE, row.action());
        assertEquals("employees", row.table());
        assertEquals("6", row.recordId());
        assertTrue(row.oldValue().contains("empID=6"));
        assertTrue(row.oldValue().contains("PigPin Dusty"));
        assertTrue(row.oldValue().contains("***-**-1111"));
        assertFalse(row.oldValue().contains("111-66-1111"), "full SSN must never be stored");
        assertNull(row.newValue());
    }

    @Test
    void auditRowIsWrittenBeforeTheDelete() {
        service.deleteEmployee(HR, 6);
        assertEquals(List.of("find", "audit", "delete"), db.calls);
    }

    // ---- TC-5.2: cancel (the screen never calls deleteEmployee, so searching alone changes nothing) ----

    @Test
    void searchingAloneDeletesNothingAndWritesNoAudit() {
        Optional<Employee> found = service.findForDeletion(HR, 6);
        assertEquals("PigPin Dusty", found.orElseThrow().getFullName());
        assertEquals(6, db.rows.size());
        assertTrue(db.auditRows.isEmpty());
    }

    // ---- TC-5.3: not found ----

    @Test
    void unknownEmpIdFindsNothing() {
        assertTrue(service.findForDeletion(HR, 9999).isEmpty());
        assertTrue(db.auditRows.isEmpty());
    }

    @Test
    void deletingAnAlreadyDeletedEmployeeReturnsFalseAndWritesNothing() {
        assertFalse(service.deleteEmployee(HR, 9999));
        assertEquals(6, db.rows.size());
        assertTrue(db.auditRows.isEmpty());
        assertFalse(db.calls.contains("delete"));
    }

    // ---- TC-5.4: employee refused before any database call ----

    @Test
    void employeeIsRefusedByBothMethods() {
        assertThrows(SecurityException.class, () -> service.findForDeletion(SBEAGLE, 6));
        assertThrows(SecurityException.class, () -> service.deleteEmployee(SBEAGLE, 6));
        assertTrue(db.calls.isEmpty(), "database must not be touched");
        assertEquals(6, db.rows.size());
        assertTrue(db.auditRows.isEmpty());
    }

    // ---- PT-7: all or nothing ----

    @Test
    void failedDeleteRollsBackTheAuditRow() {
        db.failDelete = true;
        assertThrows(DataAccessException.class, () -> service.deleteEmployee(HR, 6));
        assertEquals(6, db.rows.size());
        assertTrue(db.auditRows.isEmpty(), "audit row must roll back with the failed delete");
    }

    @Test
    void failedAuditInsertStopsTheDelete() {
        db.failAudit = true;
        assertThrows(DataAccessException.class, () -> service.deleteEmployee(HR, 6));
        assertEquals(6, db.rows.size());
        assertFalse(db.calls.contains("delete"));
    }

    // ---- Fakes ----

    private record AuditRow(Integer userId, AuditDao.Action action, String table, String recordId,
                            String oldValue, String newValue) { }

    /** Six employees like the shared test data; a rollback restores both lists. */
    private static final class FakeDb {
        final Map<Integer, Employee> rows = new LinkedHashMap<>();
        final List<AuditRow> auditRows = new ArrayList<>();
        final List<String> calls = new ArrayList<>();
        boolean failDelete;
        boolean failAudit;

        FakeDb() {
            String[][] seed = {
                {"1", "Snoopy", "Beagle", "111-11-1111"}, {"2", "Charlie", "Brown", "111-22-1111"},
                {"3", "Lucy", "Doctor", "111-33-1111"}, {"4", "Pig", "Pen", "111-44-1111"},
                {"5", "Woodstock", "Bird", "111-55-1111"}, {"6", "PigPin", "Dusty", "111-66-1111"}};
            for (String[] s : seed) {
                Employee e = new Employee();
                e.setEmpId(Integer.parseInt(s[0]));
                e.setFirstName(s[1]);
                e.setLastName(s[2]);
                e.setSsn(s[3]);
                rows.put(e.getEmpId(), e);
            }
        }

        final EmployeeDao employees = new EmployeeDao() {
            @Override public Optional<Employee> findById(int empId) {
                calls.add("find");
                return Optional.ofNullable(rows.get(empId));
            }
            @Override public boolean delete(int empId) {
                calls.add("delete");
                if (failDelete) {
                    throw new DataAccessException("forced failure", null);
                }
                return rows.remove(empId) != null;
            }
            @Override public List<Employee> search(SearchCriteria c) { throw new UnsupportedOperationException(); }
            @Override public int insert(Employee e) { throw new UnsupportedOperationException(); }
            @Override public void update(Employee e) { throw new UnsupportedOperationException(); }
            @Override public List<Employee> findAffectedBy(SalaryRaise r) { throw new UnsupportedOperationException(); }
            @Override public int applyRaise(SalaryRaise r) { throw new UnsupportedOperationException(); }
        };

        final AuditDao audit = (userId, action, table, recordId, oldValue, newValue) -> {
            calls.add("audit");
            if (failAudit) {
                throw new DataAccessException("forced failure", null);
            }
            auditRows.add(new AuditRow(userId, action, table, recordId, oldValue, newValue));
        };

        final TransactionManager transactions = new TransactionManager() {
            @Override public <T> T inTransaction(Supplier<T> work) {
                Map<Integer, Employee> rowsBefore = new LinkedHashMap<>(rows);
                List<AuditRow> auditBefore = new ArrayList<>(auditRows);
                try {
                    return work.get();
                } catch (RuntimeException e) {
                    rows.clear();
                    rows.putAll(rowsBefore);
                    auditRows.clear();
                    auditRows.addAll(auditBefore);
                    throw e;
                }
            }
        };
    }
}
