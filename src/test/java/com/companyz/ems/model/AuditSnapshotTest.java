package com.companyz.ems.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

/** The one audit text format (PT-7): complete, and the SSN is always masked. */
class AuditSnapshotTest {

    private static Employee employee6() {
        Employee e = new Employee();
        e.setEmpId(6);
        e.setFirstName("PigPin");
        e.setLastName("Dusty");
        e.setEmail("PigPin@example.com");
        e.setHireDate(LocalDate.of(2022, 10, 1));
        e.setSalary(new BigDecimal("33000.00"));
        e.setSsn("111-66-1111");
        e.setJobTitle("marketing associate");
        e.setDivision("Marketing");
        return e;
    }

    @Test
    void snapshotHasEveryField() {
        assertEquals("empID=6; name=PigPin Dusty; email=PigPin@example.com; hireDate=2022-10-01; "
                + "salary=33000.00; jobTitle=marketing associate; division=Marketing; ssn=***-**-1111",
                AuditSnapshot.of(employee6()));
    }

    @Test
    void fullSsnIsNeverIncluded() {
        String text = AuditSnapshot.of(employee6());
        assertFalse(text.contains("111-66-1111"));
        assertTrue(text.contains("***-**-1111"));
    }

    @Test
    void missingValuesDoNotBreakIt() {
        Employee bare = new Employee();
        bare.setEmpId(9);
        assertTrue(AuditSnapshot.of(bare).contains("empID=9"));
    }
}
