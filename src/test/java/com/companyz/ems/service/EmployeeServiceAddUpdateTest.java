package com.companyz.ems.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.companyz.ems.dao.AuditDao;
import com.companyz.ems.dao.EmployeeDao;
import com.companyz.ems.dao.TransactionManager;
import com.companyz.ems.model.Address;
import com.companyz.ems.model.Demographics;
import com.companyz.ems.model.Employee;
import com.companyz.ems.model.Role;
import com.companyz.ems.model.SalaryRaise;
import com.companyz.ems.model.SearchCriteria;
import com.companyz.ems.model.Session;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;
import org.junit.jupiter.api.Test;

/**
 * PT-9 (add) and PT-4 (update): the role check, the field checks, the audit row and the order
 * of the calls. The fake DAO has no database; the SQL itself is covered by the integration run
 * against MySQL (TC-4.x and TC-9.x).
 */
class EmployeeServiceAddUpdateTest {

    private static final Session HR = new Session(1, "hradmin", Role.HR_ADMIN, null);
    private static final Session SBEAGLE = new Session(2, "sbeagle", Role.EMPLOYEE, 1);

    private final List<String> events = new ArrayList<>();   // order of audit / dao calls
    private final List<String[]> auditRows = new ArrayList<>(); // action, table, recordId, old, new
    private final FakeDao dao = new FakeDao();
    private final EmployeeServiceImpl service = new EmployeeServiceImpl(dao,
            (userId, action, table, recordId, oldValue, newValue) -> {
                events.add("audit " + action);
                auditRows.add(new String[] {action.name(), table, recordId, oldValue, newValue});
            },
            new TransactionManager() {
                @Override
                public <T> T inTransaction(Supplier<T> work) {
                    return work.get();
                }
            });

    // ---- PT-9 add ----

    @Test
    void addReturnsGeneratedEmpIdAndWritesOneMaskedInsertAudit() {
        int id = service.addEmployee(HR, woodstock());

        assertEquals(7, id);
        assertEquals(List.of("dao insert", "audit INSERT"), events);
        String[] row = auditRows.get(0);
        assertEquals("employees", row[1]);
        assertEquals("7", row[2]);
        assertNull(row[3]);
        assertTrue(row[4].contains("empID=7"));
        assertTrue(row[4].contains("ssn=***-**-1111"));
        assertFalse(row[4].contains("111-77-1111"));
    }

    @Test
    void employeeIsRefusedWhenAdding() {
        assertThrows(SecurityException.class, () -> service.addEmployee(SBEAGLE, woodstock()));
        assertTrue(events.isEmpty());
    }

    @Test
    void duplicateEmailFromTheDatabaseReachesTheCallerAndNoAuditRowIsWritten() {
        dao.insertFailure = new IllegalArgumentException("Email already in use");
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> service.addEmployee(HR, woodstock()));
        assertEquals("Email already in use", ex.getMessage());
        assertTrue(auditRows.isEmpty());
    }

    @Test
    void invalidFieldsAreRejectedBeforeAnyDatabaseCall() {
        assertRejected("First name is required", e -> { e.setFirstName(" "); return e; });
        assertRejected("Last name is required", e -> { e.setLastName(null); return e; });
        assertRejected("Email must look like name@example.com", e -> { e.setEmail("not-an-email"); return e; });
        assertRejected("Hire date is required", e -> { e.setHireDate(null); return e; });
        assertRejected("Salary must be greater than 0", e -> { e.setSalary(new BigDecimal("-5")); return e; });
        assertRejected("Salary must be greater than 0", e -> { e.setSalary(null); return e; });
        assertRejected("SSN must have 9 digits, for example 123-45-6789", e -> { e.setSsn("111-77-111"); return e; });
        assertRejected("Job title is required", e -> { e.setJobTitleId(null); return e; });
        assertRejected("Division is required", e -> { e.setDivisionId(null); return e; });
        assertRejected("Address is required", e -> { e.setAddress(null); return e; });
        assertRejected("State must be a 2-letter abbreviation",
                e -> { e.setAddress(new Address("1 St", "Atlanta", "Georgia", "30303")); return e; });
        assertRejected("Date of birth is required and must be in the past",
                e -> { e.setDemographics(new Demographics(LocalDate.now().plusDays(1), "1", "n", "2")); return e; });
        assertTrue(events.isEmpty());
    }

    private void assertRejected(String message, UnaryOperator<Employee> breakIt) {
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> service.addEmployee(HR, breakIt.apply(woodstock())));
        assertEquals(message, ex.getMessage());
    }

    // ---- PT-4 update ----

    @Test
    void updateWritesTheAuditRowFirstWithOldAndNewValuesThenUpdates() {
        Employee changed = patti();
        changed.setDemographics(new Demographics(LocalDate.of(1990, 7, 30), "470-555-9999", "Marcie Patti", "470-555-0204"));
        changed.setSalary(new BigDecimal("99000.00"));

        service.updateEmployee(HR, changed);

        assertEquals(List.of("dao findById", "audit UPDATE", "dao update"), events);
        String[] row = auditRows.get(0);
        assertEquals("4", row[2]);
        assertTrue(row[3].contains("salary=98000.00"));
        assertTrue(row[4].contains("salary=99000.00"));
        assertTrue(row[3].contains("ssn=***-**-1111") && row[4].contains("ssn=***-**-1111"));
        assertFalse(row[3].contains("111-44-1111") || row[4].contains("111-44-1111"));
    }

    @Test
    void employeeIsRefusedWhenUpdatingEvenTheirOwnRecord() {
        Employee own = patti();
        own.setEmpId(1);
        assertThrows(SecurityException.class, () -> service.updateEmployee(SBEAGLE, own));
        assertTrue(events.isEmpty());
    }

    @Test
    void updateOfAnUnknownEmpIdIsRejectedAndNothingIsWritten() {
        Employee ghost = patti();
        ghost.setEmpId(9999);
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> service.updateEmployee(HR, ghost));
        assertEquals("No match for employee 9999", ex.getMessage());
        assertTrue(auditRows.isEmpty());
        assertFalse(events.contains("dao update"));
    }

    @Test
    void updateRequiresAnEmpId() {
        Employee noId = patti();
        noId.setEmpId(null);
        assertThrows(IllegalArgumentException.class, () -> service.updateEmployee(HR, noId));
        assertTrue(events.isEmpty());
    }

    // ---- test data (shared test data, sql/05 to 07, and the TC-9.1 input) ----

    static Employee woodstock() {
        Employee e = new Employee();
        e.setFirstName("Woodstock");
        e.setLastName("Bird");
        e.setEmail("Woodstock@example.com");
        e.setHireDate(LocalDate.of(2026, 12, 1));
        e.setSalary(new BigDecimal("52000.00"));
        e.setSsn("111-77-1111");
        e.setJobTitleId(102);
        e.setJobTitle("software engineer");
        e.setDivisionId(1);
        e.setDivision("Systems");
        e.setAddress(new Address("15 Nest Ln", "Atlanta", "GA", "30303"));
        e.setDemographics(new Demographics(LocalDate.of(1995, 4, 12), "404-555-0177", "Snoopy Beagle", "404-555-0101"));
        return e;
    }

    static Employee patti() {
        Employee e = new Employee();
        e.setEmpId(4);
        e.setFirstName("Pepermint");
        e.setLastName("Patti");
        e.setEmail("Peppermint@example.com");
        e.setHireDate(LocalDate.of(2022, 8, 2));
        e.setSalary(new BigDecimal("98000.00"));
        e.setSsn("111-44-1111");
        e.setJobTitleId(200);
        e.setJobTitle("marketing manager");
        e.setDivisionId(2);
        e.setDivision("Marketing");
        e.setAddress(new Address("77 Pine Rd", "Atlanta", "GA", "30318"));
        e.setDemographics(new Demographics(LocalDate.of(1990, 7, 30), "470-555-0104", "Marcie Patti", "470-555-0204"));
        return e;
    }

    private final class FakeDao implements EmployeeDao {
        RuntimeException insertFailure;

        @Override
        public Optional<Employee> findById(int empId) {
            events.add("dao findById");
            return empId == 4 ? Optional.of(patti()) : Optional.empty();
        }

        @Override
        public int insert(Employee employee) {
            events.add("dao insert");
            if (insertFailure != null) {
                throw insertFailure;
            }
            return 7;
        }

        @Override
        public void update(Employee employee) {
            events.add("dao update");
        }

        @Override public List<Employee> search(SearchCriteria criteria) { throw new UnsupportedOperationException(); }
        @Override public boolean delete(int empId) { throw new UnsupportedOperationException(); }
        @Override public List<Employee> findAffectedBy(SalaryRaise raise) { throw new UnsupportedOperationException(); }
        @Override public int applyRaise(SalaryRaise raise) { throw new UnsupportedOperationException(); }
    }
}
