package com.companyz.ems.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.companyz.ems.dao.PayrollDao;
import com.companyz.ems.dao.ReportDao;
import com.companyz.ems.model.Role;
import com.companyz.ems.model.Session;
import java.lang.reflect.Proxy;
import org.junit.jupiter.api.Test;

/** The menu items open the reports screen on the report they name. No query is run. */
class ReportsPanelTest {

    private static final Session HR = new Session(1, "hradmin", Role.HR_ADMIN, null);

    private final ReportsPanel panel = new ReportsPanel(HR, unused(PayrollDao.class), unused(ReportDao.class));

    @Test
    void eachMenuItemOpensItsReport() {
        for (String id : new String[] {"6a", "6b", "6c", "6d", "6e"}) {
            panel.showReport(id);
            assertEquals(id, panel.selectedReportId());
        }
    }

    @Test
    void anUnknownReportIdIsRefused() {
        assertThrows(IllegalArgumentException.class, () -> panel.showReport("6z"));
    }

    /** A DAO that fails if it is called: choosing a report must not run a query. */
    private static <T> T unused(Class<T> type) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type},
                (proxy, method, args) -> {
                    throw new AssertionError(method.getName() + " should not be called");
                }));
    }
}
