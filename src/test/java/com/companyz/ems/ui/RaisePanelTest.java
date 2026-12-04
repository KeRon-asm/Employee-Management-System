package com.companyz.ems.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.companyz.ems.dao.DataAccessException;
import com.companyz.ems.model.Employee;
import com.companyz.ems.model.Role;
import com.companyz.ems.model.SalaryRaise;
import com.companyz.ems.model.Session;
import com.companyz.ems.service.EmployeeService;
import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** PT-6 / PT-10 screen: the confirmation and every message are shown inside the panel. */
class RaisePanelTest {

    private static final Session HR = new Session(1, "hradmin", Role.HR_ADMIN, null);

    private final List<String> calls = new ArrayList<>();
    private RuntimeException applyFailure;

    /** Shared test data: below $48,000 matches employees 1, 5 and 6. */
    private final EmployeeService service = (EmployeeService) Proxy.newProxyInstance(
            EmployeeService.class.getClassLoader(), new Class<?>[] {EmployeeService.class},
            (proxy, method, args) -> {
                calls.add(method.getName());
                switch (method.getName()) {
                    case "previewRaise":
                        SalaryRaise raise = (SalaryRaise) args[1];
                        return List.of(employee(1, "Snoopy", "Beagle", "45000.00"),
                                employee(5, "Linus", "Blanket", "43000.00"),
                                employee(6, "PigPin", "Dusty", "33000.00"))
                                .stream().filter(e -> raise.appliesTo(e.getSalary())).toList();
                    case "applyRaise":
                        if (applyFailure != null) {
                            throw applyFailure;
                        }
                        return 3;
                    default:
                        throw new UnsupportedOperationException(method.getName());
                }
            });

    private final RaisePanel panel = new RaisePanel(service, HR);

    private void previewBelow48000By3Percent() {
        panel.chooseRange(false);
        panel.typeMax("48000");
        panel.typePercent("3");
        panel.clickPreview();
    }

    @Test
    void applyAsksInsideThePanelAndSavesOnlyAfterYes() {
        previewBelow48000By3Percent();
        assertEquals(3, panel.previewRows());

        panel.clickApply();
        assertTrue(panel.promptShown());
        assertEquals("Apply a 3% raise to 3 employee(s)?", panel.promptText());
        assertFalse(calls.contains("applyRaise"));

        panel.clickYes();
        assertEquals(List.of("previewRaise", "applyRaise"), calls);
        assertFalse(panel.promptShown());
        assertEquals("3 employee salary(s) successfully updated.", panel.statusText());
        assertEquals(0, panel.previewRows());
    }

    @Test
    void noCancelsAndNothingIsSaved() {
        previewBelow48000By3Percent();
        panel.clickApply();
        panel.clickNo();

        assertFalse(calls.contains("applyRaise"));
        assertFalse(panel.promptShown());
        assertEquals("Raise cancelled. Nothing was changed.", panel.statusText());
        assertTrue(panel.applyEnabled());     // the preview is still there, so Apply can be tried again
        assertEquals(3, panel.previewRows());
    }

    @Test
    void changingAnInputAfterApplyHidesTheQuestion() {
        previewBelow48000By3Percent();
        panel.clickApply();
        panel.typePercent("4");

        assertFalse(panel.promptShown());
        assertFalse(panel.applyEnabled());
        assertEquals(0, panel.previewRows());
    }

    @Test
    void aBadNumberIsShownInTheStatusLineWithoutCallingTheService() {
        panel.typeMax("lots");
        panel.typePercent("3");
        panel.clickPreview();

        assertTrue(calls.isEmpty());
        assertEquals("Please enter valid numeric values.", panel.statusText());
    }

    @Test
    void accessDeniedAndDatabaseFailuresAreShownInTheStatusLine() {
        previewBelow48000By3Percent();
        applyFailure = new SecurityException("no");
        panel.clickApply();
        panel.clickYes();
        assertEquals("Access denied: only an HR admin can give raises.", panel.statusText());

        previewBelow48000By3Percent();
        applyFailure = new DataAccessException("boom", null);
        panel.clickApply();
        panel.clickYes();
        assertEquals("The raise failed and was rolled back. Nothing was changed.", panel.statusText());
    }

    private static Employee employee(int id, String first, String last, String salary) {
        Employee e = new Employee();
        e.setEmpId(id);
        e.setFirstName(first);
        e.setLastName(last);
        e.setSalary(new BigDecimal(salary));
        return e;
    }
}
