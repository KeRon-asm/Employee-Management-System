package com.companyz.ems.ui;

import com.companyz.ems.AppContext;
import com.companyz.ems.model.Employee;
import com.companyz.ems.model.Session;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Font;
import java.util.Objects;
import javax.swing.BorderFactory;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JMenu;
import javax.swing.JMenuBar;
import javax.swing.JMenuItem;
import javax.swing.JPanel;
import javax.swing.SwingConstants;

/** Main application shell displaying role-authorized menu items for each system feature. */
public final class MainFrame extends JFrame {

    private static final String CARD_HOME = "HOME";
    private static final String CARD_SEARCH = "SEARCH";
    private static final String CARD_EMPLOYEE_FORM = "EMPLOYEE_FORM";
    private static final String CARD_DELETE = "DELETE";
    private static final String CARD_RAISE = "RAISE";
    private static final String CARD_REPORTS = "REPORTS";

    private final AppContext context;
    private final Session session;
    private final CardLayout cardLayout = new CardLayout();
    private final JPanel contentPanel = new JPanel(cardLayout);
    private boolean searchRegistered;
    private EmployeeFormPanel employeeForm;   // created the first time an HR admin adds or edits
    private boolean deleteRegistered;
    private boolean raiseRegistered;
    private ReportsPanel reportsPanel;        // one screen for every report, created on first use

    public MainFrame(AppContext context, Session session) {
        super("Company Z EMS — " + session.username() + " (" + session.role() + ")");
        this.context = Objects.requireNonNull(context, "context");
        this.session = Objects.requireNonNull(session, "session");
        initComponents();
    }

    private void initComponents() {
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setSize(920, 620);
        setLocationRelativeTo(null);

        setJMenuBar(buildMenuBar());

        JPanel homePanel = new JPanel(new BorderLayout());
        homePanel.setBorder(BorderFactory.createEmptyBorder(30, 30, 30, 30));
        JLabel welcome = new JLabel(
                "Welcome, " + session.username() + " — Role: " + session.role(),
                SwingConstants.CENTER);
        welcome.setFont(welcome.getFont().deriveFont(Font.BOLD, 16f));
        homePanel.add(welcome, BorderLayout.CENTER);

        contentPanel.add(homePanel, CARD_HOME);
        setContentPane(contentPanel);
        cardLayout.show(contentPanel, CARD_HOME);
    }

    private JMenuBar buildMenuBar() {
        JMenuBar menuBar = new JMenuBar();

        JMenu sessionMenu = new JMenu("Session");
        JMenuItem homeItem = new JMenuItem("Home");
        homeItem.addActionListener(e -> cardLayout.show(contentPanel, CARD_HOME));
        JMenuItem logoutItem = new JMenuItem("Sign Out");
        logoutItem.addActionListener(e -> {
            new LoginFrame(context).setVisible(true);
            dispose();
        });
        sessionMenu.add(homeItem);
        sessionMenu.addSeparator();
        sessionMenu.add(logoutItem);
        menuBar.add(sessionMenu);

        JMenu employeeMenu = new JMenu("Employees");
        if (session.isHrAdmin()) {
            JMenuItem searchEditItem = new JMenuItem("Search / Edit Employee");
            searchEditItem.addActionListener(e -> showSearch());
            employeeMenu.add(searchEditItem);

            JMenuItem addEmployeeItem = new JMenuItem("Add New Employee");
            addEmployeeItem.addActionListener(e -> showAddEmployee());
            employeeMenu.add(addEmployeeItem);

            JMenuItem deleteEmployeeItem = new JMenuItem("Delete Employee");
            deleteEmployeeItem.addActionListener(e -> showDelete());
            employeeMenu.add(deleteEmployeeItem);

            JMenuItem raiseSalaryItem = new JMenuItem("Salary Raises");
            raiseSalaryItem.addActionListener(e -> showRaise());
            employeeMenu.add(raiseSalaryItem);
        } else {
            JMenuItem viewOwnItem = new JMenuItem("View My Record");
            viewOwnItem.addActionListener(e -> showSearch());
            employeeMenu.add(viewOwnItem);
        }
        menuBar.add(employeeMenu);

        JMenu reportsMenu = new JMenu("Reports");
        if (session.isHrAdmin()) {
            JMenuItem payByTitleItem = new JMenuItem("Monthly Pay by Job Title");
            payByTitleItem.addActionListener(e -> showReport("6b"));
            reportsMenu.add(payByTitleItem);

            JMenuItem payByDivItem = new JMenuItem("Monthly Pay by Division");
            payByDivItem.addActionListener(e -> showReport("6c"));
            reportsMenu.add(payByDivItem);

            JMenuItem empByTitleItem = new JMenuItem("Employees by Job Title");
            empByTitleItem.addActionListener(e -> showReport("6e"));
            reportsMenu.add(empByTitleItem);
        } else {
            JMenuItem payHistoryItem = new JMenuItem("My Pay Statement History");
            payHistoryItem.addActionListener(e -> showReport("6a"));
            reportsMenu.add(payHistoryItem);
        }
        JMenuItem newHiresItem = new JMenuItem("New Employee Hires");
        newHiresItem.addActionListener(e -> showReport("6d"));
        reportsMenu.add(newHiresItem);
        menuBar.add(reportsMenu);

        return menuBar;
    }

    /**
     * Search (PT-2 for an HR admin, PT-8 for an employee). The panel picks its mode from the session.
     * Edit Selected opens the employee form in Edit mode (PT-4).
     */
    private void showSearch() {
        if (!searchRegistered) {
            registerView(CARD_SEARCH, new SearchPanel(context.employeeServiceFor(session), session,
                    this::showEditEmployee));
            searchRegistered = true;
        }
        showView(CARD_SEARCH);
    }

    /** Add New Employee (PT-9): the employee form in Add mode, blank, no search first. */
    private void showAddEmployee() {
        employeeForm().clearForAdd();
        showView(CARD_EMPLOYEE_FORM);
    }

    /** Edit Selected on the search screen (PT-4): the same form in Edit mode, filled in. */
    private void showEditEmployee(Employee chosen) {
        employeeForm().loadForEdit(chosen);
        showView(CARD_EMPLOYEE_FORM);
    }

    /** One form serves Add and Edit; it is built once, with the HR admin's service and lookups. */
    private EmployeeFormPanel employeeForm() {
        if (employeeForm == null) {
            employeeForm = new EmployeeFormPanel(context.employeeServiceFor(session),
                    context.lookupDaoFor(session), session);
            registerView(CARD_EMPLOYEE_FORM, employeeForm);
        }
        return employeeForm;
    }

    /** Delete Employee (PT-5): look up an empID, confirm, delete. */
    private void showDelete() {
        if (!deleteRegistered) {
            registerView(CARD_DELETE, new DeletePanel(context.employeeServiceFor(session), session));
            deleteRegistered = true;
        }
        showView(CARD_DELETE);
    }

    /** Salary Raises (PT-6 below an amount, PT-10 for a salary range): preview, then apply. */
    private void showRaise() {
        if (!raiseRegistered) {
            registerView(CARD_RAISE, new RaisePanel(context.employeeServiceFor(session), session));
            raiseRegistered = true;
        }
        showView(CARD_RAISE);
    }

    /** Every report menu item (6a to 6e) opens the reports screen on that report. */
    private void showReport(String reportId) {
        if (reportsPanel == null) {
            reportsPanel = new ReportsPanel(session, context.payrollDaoFor(session), context.reportDaoFor(session));
            registerView(CARD_REPORTS, reportsPanel);
        }
        reportsPanel.showReport(reportId);
        showView(CARD_REPORTS);
    }

    /** Registers a teammate's Swing panel on a named card so menu items can switch to it. */
    public void registerView(String name, JPanel panel) {
        contentPanel.add(panel, name);
    }

    public void showView(String name) {
        cardLayout.show(contentPanel, name);
    }

}