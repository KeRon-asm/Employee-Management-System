package com.companyz.ems.model;

import com.companyz.ems.security.SsnMasker;

/**
 * The ONE text format for the old/new value of an employee in an {@code audit_log} row.
 * Members 4, 5 and 6 all call {@link #of(Employee)} so every row reads the same way.
 *
 * <p>The SSN is always masked to its last four digits; the full SSN is never stored.
 * Salary is included so a raise can be audited with the same format.
 */
public final class AuditSnapshot {

    private AuditSnapshot() {
    }

    public static String of(Employee e) {
        return "empID=" + e.getEmpId()
                + "; name=" + e.getFullName()
                + "; email=" + e.getEmail()
                + "; hireDate=" + e.getHireDate()
                + "; salary=" + e.getSalary()
                + "; jobTitle=" + e.getJobTitle()
                + "; division=" + e.getDivision()
                + "; ssn=" + SsnMasker.mask(e.getSsn());
    }
}
