package com.companyz.ems.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.companyz.ems.dao.DataAccessException;
import com.companyz.ems.model.Employee;
import com.companyz.ems.model.Role;
import com.companyz.ems.model.Session;
import com.companyz.ems.service.EmployeeService;
import java.lang.reflect.Proxy;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** The Yes / No flow and every message of PT-5, driven through the buttons without a window. */
class DeletePanelTest {

    private static final Session HR = new Session(1, "hradmin", Role.HR_ADMIN, null);

    private int findCalls;
    private int deleteCalls;
    private boolean denyAll;
    private boolean failDelete;

    private final EmployeeService service = (EmployeeService) Proxy.newProxyInstance(
            EmployeeService.class.getClassLoader(), new Class<?>[] {EmployeeService.class},
            (proxy, method, args) -> {
                if (denyAll) {
                    throw new SecurityException("not allowed");
                }
                switch (method.getName()) {
                    case "findForDeletion":
                        findCalls++;
                        return (int) args[1] == 6 ? Optional.of(employee6()) : Optional.empty();
                    case "deleteEmployee":
                        deleteCalls++;
                        if (failDelete) {
                            throw new DataAccessException("forced failure", null);
                        }
                        return true;
                    default:
                        throw new UnsupportedOperationException(method.getName());
                }
            });

    private final DeletePanel panel = new DeletePanel(service, HR);

    private static Employee employee6() {
        Employee e = new Employee();
        e.setEmpId(6);
        e.setFirstName("PigPin");
        e.setLastName("Dusty");
        return e;
    }

    @Test
    void foundEmployeeShowsPromptAndDeletesOnlyAfterYes() {
        panel.typeEmpId("6");
        panel.clickSearch();
        assertEquals("Delete employee 6 PigPin Dusty?", panel.promptText());
        assertTrue(panel.promptShown());
        assertEquals(0, deleteCalls, "nothing is deleted before Yes");

        panel.clickYes();
        assertEquals("Employee 6 deleted", panel.messageText());
        assertEquals(1, deleteCalls);
        assertFalse(panel.promptShown());
    }

    @Test
    void noCancelsAndNeverCallsDelete() {
        panel.typeEmpId("6");
        panel.clickSearch();
        panel.clickNo();
        assertEquals("Delete cancelled", panel.messageText());
        assertEquals(0, deleteCalls);
        assertFalse(panel.promptShown());
    }

    @Test
    void unknownEmpIdShowsNoMatchWithoutPrompt() {
        panel.typeEmpId("9999");
        panel.clickSearch();
        assertEquals("No match for employee 9999", panel.messageText());
        assertFalse(panel.promptShown());
        assertEquals(0, deleteCalls);
    }

    @Test
    void notAWholeNumberCallsNothing() {
        panel.typeEmpId("abc");
        panel.clickSearch();
        assertEquals("Please enter a valid employee ID.", panel.messageText());
        assertEquals(0, findCalls);
        assertFalse(panel.promptShown());
    }

    @Test
    void nonAdminSeesAccessDenied() {
        denyAll = true;
        panel.typeEmpId("6");
        panel.clickSearch();
        assertTrue(panel.messageText().startsWith("Access denied"));
        assertFalse(panel.promptShown());
    }

    @Test
    void failedDeleteShowsRolledBackMessage() {
        panel.typeEmpId("6");
        panel.clickSearch();
        failDelete = true;
        panel.clickYes();
        assertEquals("The delete failed and was rolled back. Nothing was changed.", panel.messageText());
    }
}
