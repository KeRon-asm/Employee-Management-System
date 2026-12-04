package com.companyz.ems.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.companyz.ems.dao.DataAccessException;
import com.companyz.ems.dao.EmployeeDao;
import com.companyz.ems.dao.TransactionManager;
import com.companyz.ems.model.Address;
import com.companyz.ems.model.Demographics;
import com.companyz.ems.model.Employee;
import com.companyz.ems.model.Role;
import com.companyz.ems.model.SearchCriteria;
import com.companyz.ems.model.Session;
import com.companyz.ems.service.EmployeeServiceImpl;
import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;

/**
 * PT-2 (HR edit mode) and PT-8 (employee view mode) driven through the panel's buttons, with the real
 * EmployeeServiceImpl (role rules, SSN masking) over a stand-in DAO holding employees 1 to 3.
 */
class SearchPanelTest {

    private static final Session HR = new Session(1, "hradmin", Role.HR_ADMIN, null);
    private static final Session SBEAGLE = new Session(2, "sbeagle", Role.EMPLOYEE, 1);

    private final List<Employee> people = List.of(
            employee(1, "Snoopy", "Beagle", "Chief Info. Officer", "C-Suite", "2022-08-01", "45000.00",
                    "111-11-1111", "1985-05-21"),
            employee(2, "Charlie", "Brown", "Chief Exec. Officer", "Systems", "2022-07-01", "48000.00",
                    "111-22-1111", "1984-09-02"),
            employee(3, "Lucy", "Doctor", "Chief Finn. Officer", "C-Suite", "2022-07-03", "55000.00",
                    "111-33-1111", "1983-12-15"));

    private int searchCalls;
    private boolean databaseDown;
    private final List<Employee> edited = new ArrayList<>();

    private final EmployeeDao dao = (EmployeeDao) Proxy.newProxyInstance(
            EmployeeDao.class.getClassLoader(), new Class<?>[] {EmployeeDao.class},
            (proxy, method, args) -> {
                if (!method.getName().equals("search")) {
                    throw new UnsupportedOperationException(method.getName());
                }
                searchCalls++;
                if (databaseDown) {
                    throw new DataAccessException("Could not search employees", null);
                }
                return matching((SearchCriteria) args[0]);
            });

    private final EmployeeServiceImpl service = new EmployeeServiceImpl(dao,
            (userId, action, table, recordId, oldValue, newValue) -> { },
            new TransactionManager() {
                @Override
                public <T> T inTransaction(Supplier<T> work) {
                    return work.get();
                }
            });

    private SearchPanel hrPanel() {
        return new SearchPanel(service, HR, edited::add);
    }

    private SearchPanel employeePanel() {
        return new SearchPanel(service, SBEAGLE, null);
    }

    // ---- PT-2: HR admin, edit mode ----

    @Test
    void hrSessionGetsEditModeAndEmployeeSessionGetsViewMode() {
        assertTrue(hrPanel().isEditMode());
        assertFalse(employeePanel().isEditMode());
    }

    @Test
    void tc21NameSearchFindsCharlieBrown() {
        SearchPanel panel = hrPanel();
        panel.typeName("brown");
        panel.clickSearch();

        assertEquals(1, panel.rowCount());
        assertEquals(2, panel.cell(0, 0));
        assertEquals("Charlie Brown", panel.cell(0, 1));
        assertEquals("Chief Exec. Officer", panel.cell(0, 2));
        assertEquals("Systems", panel.cell(0, 3));
        assertEquals("2022-07-01", panel.cell(0, 4));
        assertEquals("1 matching employee. Pick a row and click Edit Selected.", panel.messageText());
    }

    @Test
    void tc22SsnSearchWorksWithAndWithoutDashes() {
        SearchPanel panel = hrPanel();
        panel.typeSsn("111-33-1111");
        panel.clickSearch();
        assertEquals(1, panel.rowCount());
        assertEquals("Lucy Doctor", panel.cell(0, 1));

        panel.typeSsn("111331111");
        panel.clickSearch();
        assertEquals(1, panel.rowCount());
        assertEquals("Lucy Doctor", panel.cell(0, 1));
    }

    @Test
    void tc23UnknownEmpIdShowsNoMatch() {
        SearchPanel panel = hrPanel();
        panel.typeEmpId("9999");
        panel.clickSearch();

        assertEquals(0, panel.rowCount());
        assertEquals("No matching employee", panel.messageText());
    }

    @Test
    void anEmptySearchIsRefusedBeforeTheDatabase() {
        SearchPanel panel = hrPanel();
        panel.clickSearch();

        assertEquals("Enter at least one search value: name, date of birth, SSN or employee ID",
                panel.messageText());
        assertEquals(0, searchCalls);
    }

    @Test
    void badEmpIdAndBadDateAreRefusedBeforeTheDatabase() {
        SearchPanel panel = hrPanel();
        panel.typeEmpId("abc");
        panel.clickSearch();
        assertEquals("Employee ID must be a whole number.", panel.messageText());

        panel.typeEmpId("");
        panel.typeDob("05/21/1985");
        panel.clickSearch();
        assertEquals("Date of birth must be a date in the form YYYY-MM-DD.", panel.messageText());
        assertEquals(0, searchCalls);
    }

    @Test
    void searchFieldsAreCombined() {
        SearchPanel panel = hrPanel();
        panel.typeName("o");            // Snoopy, Charlie Brown and Lucy Doctor all contain "o"
        panel.typeDob("1983-12-15");    // only Lucy
        panel.clickSearch();

        assertEquals(1, panel.rowCount());
        assertEquals("Lucy Doctor", panel.cell(0, 1));
    }

    @Test
    void editSelectedHandsTheChosenEmployeeToTheEditForm() {
        SearchPanel panel = hrPanel();
        panel.typeName("o");
        panel.clickSearch();
        assertEquals(3, panel.rowCount());
        assertFalse(panel.editEnabled());

        panel.selectRow(1);
        assertTrue(panel.editEnabled());
        panel.clickEdit();

        assertEquals(1, edited.size());
        assertEquals(panel.cell(1, 0), edited.get(0).getEmpId());
    }

    @Test
    void aDatabaseErrorShowsAClearMessage() {
        databaseDown = true;
        SearchPanel panel = hrPanel();
        panel.typeName("brown");
        panel.clickSearch();

        assertEquals("The database could not be read. Please try again.", panel.messageText());
        assertEquals(0, panel.rowCount());
    }

    @Test
    void clearEmptiesTheFormAndTheResults() {
        SearchPanel panel = hrPanel();
        panel.typeName("brown");
        panel.clickSearch();
        panel.clickClear();

        assertEquals(0, panel.rowCount());
        assertEquals("", panel.messageText());
        panel.clickSearch(); // the boxes really are empty again
        assertEquals("Enter at least one search value: name, date of birth, SSN or employee ID",
                panel.messageText());
    }

    // ---- PT-8: employee, view mode ----

    @Test
    void tc81EmployeeSeesOwnRecordWithTheSsnMasked() {
        SearchPanel panel = employeePanel();
        panel.clickSearch(); // every field empty

        assertTrue(panel.detailsShown());
        assertEquals("1", panel.detail("Employee ID"));
        assertEquals("Snoopy Beagle", panel.detail("Name"));
        assertEquals("Chief Info. Officer", panel.detail("Job title"));
        assertEquals("C-Suite", panel.detail("Division"));
        assertEquals("2022-08-01", panel.detail("Hire date"));
        assertEquals("$45,000.00", panel.detail("Salary"));
        assertEquals("1985-05-21", panel.detail("Date of birth"));
        assertEquals("***-**-1111", panel.detail("SSN"));
        assertEquals("404-555-0101", panel.detail("Mobile phone"));
        assertEquals("12 Elm St, Atlanta, GA 30303", panel.detail("Address"));
    }

    @Test
    void tc82CoworkerNameShowsNoMatch() {
        SearchPanel panel = employeePanel();
        panel.typeName("brown");
        panel.clickSearch();

        assertFalse(panel.detailsShown());
        assertEquals("No matching employee", panel.messageText());
    }

    @Test
    void tc83CoworkerSsnShowsTheSameNoMatch() {
        SearchPanel panel = employeePanel();
        panel.typeSsn("111-33-1111");
        panel.clickSearch();
        assertEquals("No matching employee", panel.messageText());
        assertFalse(panel.detailsShown());
    }

    @Test
    void coworkerEmpIdNeverReachesTheDatabase() {
        SearchPanel panel = employeePanel();
        panel.typeEmpId("2");
        panel.clickSearch();

        assertEquals("No matching employee", panel.messageText());
        assertEquals(0, searchCalls);
    }

    @Test
    void anOldResultIsClearedByANoMatch() {
        SearchPanel panel = employeePanel();
        panel.clickSearch();
        assertTrue(panel.detailsShown());

        panel.typeName("brown");
        panel.clickSearch();
        assertFalse(panel.detailsShown());
        assertEquals("", panel.detail("SSN"));
    }

    // ---- stand-in data ----

    private List<Employee> matching(SearchCriteria c) {
        List<Employee> out = new ArrayList<>();
        for (Employee e : people) {
            if (c.empId() != null && !c.empId().equals(e.getEmpId())) {
                continue;
            }
            if (c.name() != null && !e.getFullName().toLowerCase(Locale.ROOT)
                    .contains(c.name().trim().toLowerCase(Locale.ROOT))) {
                continue;
            }
            if (c.dateOfBirth() != null && !c.dateOfBirth().equals(e.getDemographics().dateOfBirth())) {
                continue;
            }
            if (c.ssn() != null && !c.ssn().replaceAll("\\D", "").equals(e.getSsn().replaceAll("\\D", ""))) {
                continue;
            }
            out.add(e);
        }
        return out;
    }

    private static Employee employee(int id, String first, String last, String title, String division,
                                     String hired, String salary, String ssn, String dob) {
        Employee e = new Employee();
        e.setEmpId(id);
        e.setFirstName(first);
        e.setLastName(last);
        e.setEmail(first + "@example.com");
        e.setJobTitle(title);
        e.setDivision(division);
        e.setHireDate(LocalDate.parse(hired));
        e.setSalary(new BigDecimal(salary));
        e.setSsn(ssn);
        e.setDemographics(new Demographics(LocalDate.parse(dob), "404-555-010" + id, "Contact " + id, "404-555-020" + id));
        e.setAddress(new Address(id == 1 ? "12 Elm St" : id + " Main St", "Atlanta", "GA", "30303"));
        return e;
    }
}
