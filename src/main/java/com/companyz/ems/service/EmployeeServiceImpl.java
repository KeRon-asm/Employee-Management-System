package com.companyz.ems.service;

import com.companyz.ems.dao.AuditDao;
import com.companyz.ems.dao.EmployeeDao;
import com.companyz.ems.dao.TransactionManager;
import com.companyz.ems.model.Address;
import com.companyz.ems.model.AuditSnapshot;
import com.companyz.ems.model.Demographics;
import com.companyz.ems.model.Employee;
import com.companyz.ems.model.Role;
import com.companyz.ems.model.SalaryRaise;
import com.companyz.ems.model.SearchCriteria;
import com.companyz.ems.model.Session;
import com.companyz.ems.security.SsnMasker;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Implementation of {@link EmployeeService}. Every method checks the caller's role first,
 * then calls the DAO.
 *
 * <p>Build one per signed-in user, passing a DAO created for that user's database account
 * (see {@code JdbcEmployeeDao}). Members 4, 5 and 6 each fill in their own methods below.
 * Every change and its {@code auditDao} row go inside one {@code transactions.inTransaction}
 * block, audit row first (see {@code docs/design/transactions.md}).
 */
public class EmployeeServiceImpl implements EmployeeService {

    private final EmployeeDao employeeDao;
    private final AuditDao auditDao;                 // used by the update/add/delete/raise methods (Members 4-6)
    private final TransactionManager transactions;   // same: change + audit row saved together

    public EmployeeServiceImpl(EmployeeDao employeeDao, AuditDao auditDao, TransactionManager transactions) {
        this.employeeDao = Objects.requireNonNull(employeeDao, "employeeDao");
        this.auditDao = Objects.requireNonNull(auditDao, "auditDao");
        this.transactions = Objects.requireNonNull(transactions, "transactions");
    }

    // ------------------------------------------------------------------
    // Member 2: features 2 and 3 (search)
    // ------------------------------------------------------------------

    /** Feature 2: an HR admin searches everyone. At least one field is required. */
    @Override
    public List<Employee> searchForEditing(Session session, SearchCriteria criteria) {
        requireRole(session, Role.HR_ADMIN);
        if (criteria == null || criteria.isEmpty()) {
            throw new IllegalArgumentException(
                    "Enter at least one search value: name, date of birth, SSN or employee ID");
        }
        return employeeDao.search(criteria);
    }

    /**
     * Feature 3: an employee views their OWN record only. Whatever was typed, the search is
     * forced to the signed-in employee's own empID, so it can never reveal anyone else
     * (not even whether a co-worker's SSN exists). Empty criteria simply show their own record.
     * The returned copy has the SSN masked.
     */
    @Override
    public Optional<Employee> searchForViewing(Session session, SearchCriteria criteria) {
        requireRole(session, Role.EMPLOYEE);
        if (session.empId() == null) {
            throw new IllegalStateException(session.username() + " has no employee record");
        }
        int ownId = session.empId();
        SearchCriteria typed = criteria == null ? new SearchCriteria(null, null, null, null) : criteria;

        if (typed.empId() != null && typed.empId() != ownId) {
            return Optional.empty(); // asked for someone else: no database call at all
        }
        SearchCriteria ownOnly = new SearchCriteria(ownId, typed.name(), typed.dateOfBirth(), typed.ssn());
        return employeeDao.search(ownOnly).stream().findFirst().map(EmployeeServiceImpl::withMaskedSsn);
    }

    private static void requireRole(Session session, Role role) {
        Objects.requireNonNull(session, "session");
        session.requireRole(role);
    }

    private static Employee withMaskedSsn(Employee original) {
        Employee copy = new Employee();
        copy.setEmpId(original.getEmpId());
        copy.setFirstName(original.getFirstName());
        copy.setLastName(original.getLastName());
        copy.setEmail(original.getEmail());
        copy.setHireDate(original.getHireDate());
        copy.setSalary(original.getSalary());
        copy.setSsn(SsnMasker.mask(original.getSsn()));
        copy.setJobTitle(original.getJobTitle());
        copy.setDivision(original.getDivision());
        copy.setAddress(original.getAddress());           // immutable records: safe to share
        copy.setDemographics(original.getDemographics());
        return copy;
    }

    // ------------------------------------------------------------------
    // Member 5: task (b) search for deletion, then delete (PT-5, PT-7)
    // ------------------------------------------------------------------

    /** Step 1 of task (b): HR admin looks up an empID before the screen asks "Delete this employee?". */
    @Override
    public Optional<Employee> findForDeletion(Session session, int empId) {
        requireRole(session, Role.HR_ADMIN);
        return employeeDao.findById(empId);
    }

    /**
     * Step 2 of task (b): called only after the admin clicks Yes. The audit row is written FIRST,
     * then the delete, in one transaction: a failed audit insert stops the delete, and a failed
     * delete rolls the audit row back. (Audit first also matters because deleting an HR admin's
     * own employee record cascades to their login; see docs/design/transactions.md.)
     *
     * @return false if the employee is already gone (nothing is written)
     */
    @Override
    public boolean deleteEmployee(Session session, int empId) {
        requireRole(session, Role.HR_ADMIN);
        return transactions.inTransaction(() -> {
            Optional<Employee> found = employeeDao.findById(empId);
            if (found.isEmpty()) {
                return false;
            }
            auditDao.record(session.userId(), AuditDao.Action.DELETE, "employees",
                    String.valueOf(empId), AuditSnapshot.of(found.get()), null);
            return employeeDao.delete(empId);
        });
    }

    // ------------------------------------------------------------------
    // Member 4: PT-9 add a new employee, PT-4 update an employee
    // ------------------------------------------------------------------

    /**
     * Feature 1a / deliverable 3b: adds a new employee. No search is done; the database
     * generates the empID. The insert and its INSERT audit row are saved in one transaction.
     * The audit row needs the new empID, so here it is written right AFTER the insert.
     *
     * <p>{@code employee.getJobTitle()} and {@code getDivision()} should hold the names that go
     * with the ids (the form sets both), so the audit snapshot reads well.
     *
     * @return the auto-generated empID
     * @throws SecurityException if the caller is not HR_ADMIN (nothing is touched)
     * @throws IllegalArgumentException for a missing or invalid field, or a duplicate email / SSN
     */
    @Override
    public int addEmployee(Session session, Employee employee) {
        requireRole(session, Role.HR_ADMIN);
        validateForSave(employee, false);
        return transactions.inTransaction(() -> {
            int newEmpId = employeeDao.insert(employee);
            employee.setEmpId(newEmpId);
            auditDao.record(session.userId(), AuditDao.Action.INSERT, "employees",
                    String.valueOf(newEmpId), null, AuditSnapshot.of(employee));
            return newEmpId;
        });
    }

    /**
     * Feature 4 / task (a): saves changes to an employee chosen from the search results.
     * The old state is loaded, the audit row (old and new snapshots, SSN masked) is written
     * first, then the update, all in one transaction: if the update fails (for example a
     * duplicate email) the audit row is rolled back too.
     *
     * @throws SecurityException if the caller is not HR_ADMIN (nothing is touched)
     * @throws IllegalArgumentException for a missing or invalid field, an unknown empID, or a
     *         duplicate email / SSN
     */
    @Override
    public void updateEmployee(Session session, Employee employee) {
        requireRole(session, Role.HR_ADMIN);
        validateForSave(employee, true);
        int empId = employee.getEmpId();
        transactions.runInTransaction(() -> {
            Employee existing = employeeDao.findById(empId)
                    .orElseThrow(() -> new IllegalArgumentException("No match for employee " + empId));
            auditDao.record(session.userId(), AuditDao.Action.UPDATE, "employees",
                    String.valueOf(empId), AuditSnapshot.of(existing), AuditSnapshot.of(employee));
            employeeDao.update(employee);
        });
    }

    private static final BigDecimal MAX_SALARY = new BigDecimal("99999999.99"); // DECIMAL(10,2)
    private static final Pattern EMAIL = Pattern.compile("^[^@\\s]+@[^@\\s]+$");

    /**
     * Checks every field the add and edit forms collect, before any database call, so the user
     * gets a clear message instead of a SQL error. Limits match the column sizes in sql/01, 02.
     */
    private static void validateForSave(Employee e, boolean existing) {
        if (e == null) {
            throw new IllegalArgumentException("Employee is required");
        }
        if (existing && e.getEmpId() == null) {
            throw new IllegalArgumentException("Employee ID is required to update an employee");
        }
        requireText(e.getFirstName(), "First name", 65);
        requireText(e.getLastName(), "Last name", 65);
        requireText(e.getEmail(), "Email", 65);
        if (!EMAIL.matcher(e.getEmail().trim()).matches()) {
            throw new IllegalArgumentException("Email must look like name@example.com");
        }
        if (e.getHireDate() == null) {
            throw new IllegalArgumentException("Hire date is required");
        }
        if (e.getSalary() == null || e.getSalary().signum() <= 0) {
            throw new IllegalArgumentException("Salary must be greater than 0");
        }
        if (e.getSalary().compareTo(MAX_SALARY) > 0) {
            throw new IllegalArgumentException("Salary is too large");
        }
        requireText(e.getSsn(), "SSN", 12);
        if (e.getSsn().replaceAll("\\D", "").length() != 9) {
            throw new IllegalArgumentException("SSN must have 9 digits, for example 123-45-6789");
        }
        if (e.getJobTitleId() == null) {
            throw new IllegalArgumentException("Job title is required");
        }
        if (e.getDivisionId() == null) {
            throw new IllegalArgumentException("Division is required");
        }

        Address a = e.getAddress();
        if (a == null) {
            throw new IllegalArgumentException("Address is required");
        }
        requireText(a.street(), "Street", 120);
        requireText(a.city(), "City", 80);
        requireText(a.stateAbbreviation(), "State", 50);
        if (a.stateAbbreviation().trim().length() != 2) {
            throw new IllegalArgumentException("State must be a 2-letter abbreviation");
        }
        requireText(a.zip(), "Zip", 10);

        Demographics d = e.getDemographics();
        if (d == null) {
            throw new IllegalArgumentException("Demographics are required");
        }
        if (d.dateOfBirth() == null || !d.dateOfBirth().isBefore(LocalDate.now())) {
            throw new IllegalArgumentException("Date of birth is required and must be in the past");
        }
        requireText(d.mobilePhone(), "Mobile phone", 20);
        requireText(d.emergencyContactName(), "Emergency contact name", 130);
        requireText(d.emergencyContactPhone(), "Emergency contact phone", 20);
    }

    private static void requireText(String value, String label, int maxLength) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(label + " is required");
        }
        if (value.trim().length() > maxLength) {
            throw new IllegalArgumentException(label + " must be at most " + maxLength + " characters");
        }
    }

    // ------------------------------------------------------------------
    // Member 6: salary raises (PT-6, PT-10)
    // ------------------------------------------------------------------

    /** Previews employees eligible for a salary increase. */
    @Override
    public List<Employee> previewRaise(Session session, SalaryRaise raise) {
        requireRole(session, Role.HR_ADMIN);
        Objects.requireNonNull(raise, "raise");

        return employeeDao.findAffectedBy(raise);
    }


    /** Applies salary increases and records each change in the audit log. */
    @Override
    public int applyRaise(Session session, SalaryRaise raise) {
        requireRole(session, Role.HR_ADMIN);
        Objects.requireNonNull(raise, "raise");

        return transactions.inTransaction(() -> {
            List<Employee> affected = employeeDao.findAffectedBy(raise);

            if (affected.isEmpty()) {
                return 0;
            }

            for (Employee employee : affected) {
                String oldValue = AuditSnapshot.of(employee);

                Employee updatedEmployee = new Employee();
                updatedEmployee.setEmpId(employee.getEmpId());
                updatedEmployee.setFirstName(employee.getFirstName());
                updatedEmployee.setLastName(employee.getLastName());
                updatedEmployee.setEmail(employee.getEmail());
                updatedEmployee.setHireDate(employee.getHireDate());
                updatedEmployee.setJobTitle(employee.getJobTitle());
                updatedEmployee.setDivision(employee.getDivision());
                updatedEmployee.setSsn(employee.getSsn());
                updatedEmployee.setAddress(employee.getAddress());
                updatedEmployee.setDemographics(employee.getDemographics());

                updatedEmployee.setSalary(
                        raise.newSalary(employee.getSalary()));

                String newValue = AuditSnapshot.of(updatedEmployee);

                auditDao.record(
                        session.userId(),
                        AuditDao.Action.UPDATE,
                        "employees",
                        String.valueOf(employee.getEmpId()),
                        oldValue,
                        newValue
                );
            }

            int updated = employeeDao.applyRaise(raise);

            if (updated != affected.size()) {
                throw new IllegalStateException(
                        "Number of updated employees does not match the affected employees");
            }

            return updated;
        });
    }
}