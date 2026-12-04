package com.companyz.ems.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.companyz.ems.dao.DataAccessException;
import com.companyz.ems.dao.LookupDao;
import com.companyz.ems.model.Address;
import com.companyz.ems.model.Demographics;
import com.companyz.ems.model.Employee;
import com.companyz.ems.model.LookupItem;
import com.companyz.ems.model.Role;
import com.companyz.ems.model.Session;
import com.companyz.ems.service.EmployeeService;
import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Add and Edit modes of the employee form (PT-9, PT-4), driven through the buttons without a window. */
class EmployeeFormPanelTest {

    private static final Session HR = new Session(1, "hradmin", Role.HR_ADMIN, null);

    private final List<Employee> added = new ArrayList<>();
    private final List<Employee> updated = new ArrayList<>();
    private RuntimeException failWith;

    private final EmployeeService service = (EmployeeService) Proxy.newProxyInstance(
            EmployeeService.class.getClassLoader(), new Class<?>[] {EmployeeService.class},
            (proxy, method, args) -> {
                if (failWith != null) {
                    throw failWith;
                }
                switch (method.getName()) {
                    case "addEmployee":
                        added.add((Employee) args[1]);
                        return 7;
                    case "updateEmployee":
                        updated.add((Employee) args[1]);
                        return null;
                    default:
                        throw new UnsupportedOperationException(method.getName());
                }
            });

    private final LookupDao lookups = new LookupDao() {
        @Override public List<LookupItem> jobTitles() { return List.of(new LookupItem(102, "software engineer"), new LookupItem(200, "marketing manager")); }
        @Override public List<LookupItem> divisions() { return List.of(new LookupItem(1, "Systems"), new LookupItem(2, "Marketing")); }
        @Override public List<LookupItem> states() { return List.of(new LookupItem(1, "GA"), new LookupItem(2, "AL")); }
        @Override public List<LookupItem> cities() { return List.of(new LookupItem(1, "Atlanta")); }
    };

    private final EmployeeFormPanel panel = new EmployeeFormPanel(service, lookups, HR);

    @Test
    void startsInAddModeWithABlankForm() {
        assertEquals(EmployeeFormPanel.Mode.ADD, panel.mode());
        assertEquals("Add New Employee", panel.titleText());
    }

    @Test
    void addModeSavesANewEmployeeWithNoEmpIdAndShowsTheGeneratedOne() {
        panel.fillForTest(woodstock());
        panel.clickSave();

        assertEquals(1, added.size());
        assertNull(added.get(0).getEmpId());                       // the database generates it
        assertEquals("Woodstock", added.get(0).getFirstName());
        assertEquals(102, added.get(0).getJobTitleId());
        assertEquals("software engineer", added.get(0).getJobTitle());
        assertEquals("GA", added.get(0).getAddress().stateAbbreviation());
        assertEquals(new BigDecimal("52000.00"), added.get(0).getSalary());
        assertEquals("Employee 7 added", panel.messageText());
        assertEquals(EmployeeFormPanel.Mode.ADD, panel.mode());     // ready for the next one
    }

    @Test
    void aBadDateStopsBeforeTheServiceIsCalled() {
        Employee e = woodstock();
        panel.fillForTest(e);
        panel.clickSave();
        added.clear();

        panel.clearForAdd();   // blank form: hire date empty
        panel.clickSave();
        assertTrue(added.isEmpty());
        assertEquals("Hire date is required (YYYY-MM-DD)", panel.messageText());
    }

    @Test
    void editModeShowsTheEmployeeAndSavesAnUpdateWithTheSameEmpId() {
        panel.loadForEdit(patti());
        assertEquals(EmployeeFormPanel.Mode.EDIT, panel.mode());
        assertTrue(panel.titleText().contains("Edit Employee 4"));

        panel.clickSave();

        assertEquals(1, updated.size());
        assertEquals(4, updated.get(0).getEmpId());
        assertEquals(200, updated.get(0).getJobTitleId());          // preselected from the employee
        assertEquals(2, updated.get(0).getDivisionId());
        assertEquals("470-555-0104", updated.get(0).getDemographics().mobilePhone());
        assertEquals("Employee 4 updated", panel.messageText());
    }

    @Test
    void editModeFindsTheDropdownItemByNameWhenTheEmployeeHasNoIds() {
        Employee e = patti();
        e.setJobTitleId(null);
        e.setDivisionId(null);
        panel.loadForEdit(e);
        panel.clickSave();
        assertEquals(200, updated.get(0).getJobTitleId());          // matched by "marketing manager"
        assertEquals(2, updated.get(0).getDivisionId());            // matched by "Marketing"
    }

    @Test
    void duplicateEmailMessageIsShown() {
        failWith = new IllegalArgumentException("Email already in use");
        panel.loadForEdit(patti());
        panel.clickSave();
        assertEquals("Email already in use", panel.messageText());
    }

    @Test
    void employeeRoleSeesAccessDenied() {
        failWith = new SecurityException("no");
        panel.loadForEdit(patti());
        panel.clickSave();
        assertEquals("Access denied: only an HR admin can add or edit employees.", panel.messageText());
    }

    @Test
    void databaseFailureSaysNothingWasChanged() {
        failWith = new DataAccessException("boom", null);
        panel.fillForTest(woodstock());
        panel.clickSave();
        assertEquals("The save failed and was rolled back. Nothing was changed.", panel.messageText());
    }

    @Test
    void resetInEditModeGoesBackToTheLoadedValues() {
        panel.loadForEdit(patti());
        panel.fillForTest(woodstock());   // overwrite the boxes
        panel.clickReset();
        panel.clickSave();
        assertEquals("Pepermint", updated.get(0).getFirstName());
    }

    private static Employee woodstock() {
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

    private static Employee patti() {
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
}
