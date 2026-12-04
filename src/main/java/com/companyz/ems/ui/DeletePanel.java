package com.companyz.ems.ui;

import com.companyz.ems.dao.DataAccessException;
import com.companyz.ems.model.Employee;
import com.companyz.ems.model.Session;
import com.companyz.ems.service.EmployeeService;
import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.GridLayout;
import java.util.Objects;
import java.util.Optional;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;

/**
 * Delete Employee screen (PT-5, task b): search by empID, then a Yes / No confirmation.
 * Nothing is deleted until the admin clicks Yes. Contains no SQL or business rules; it only
 * calls {@link EmployeeService#findForDeletion} and {@link EmployeeService#deleteEmployee}.
 *
 * <p>MainFrame creates one of these for an HR admin session:
 * {@code new DeletePanel(employeeService, session)}.
 */
public class DeletePanel extends JPanel {

    private static final long serialVersionUID = 1L;

    private final transient EmployeeService service;
    private final transient Session session;

    private final JTextField empIdField = new JTextField(10);
    private final JButton searchButton = new JButton("Search");
    private final JLabel promptLabel = new JLabel(" ");
    private final JButton yesButton = new JButton("Yes");
    private final JButton noButton = new JButton("No");
    private final JLabel messageLabel = new JLabel(" ");

    /** The empID found by the last Search; only deleted if the admin clicks Yes. */
    private int pendingEmpId;

    public DeletePanel(EmployeeService service, Session session) {
        this.service = Objects.requireNonNull(service, "service");
        this.session = Objects.requireNonNull(session, "session");

        setLayout(new BorderLayout(8, 8));
        setBorder(BorderFactory.createEmptyBorder(16, 16, 16, 16));

        JPanel top = new JPanel(new FlowLayout(FlowLayout.LEFT));
        top.add(new JLabel("Employee ID:"));
        top.add(empIdField);
        top.add(searchButton);

        JPanel confirm = new JPanel(new FlowLayout(FlowLayout.LEFT));
        confirm.add(promptLabel);
        confirm.add(yesButton);
        confirm.add(noButton);

        JPanel center = new JPanel(new GridLayout(0, 1, 4, 4));
        center.add(confirm);
        center.add(messageLabel);

        add(top, BorderLayout.NORTH);
        add(center, BorderLayout.CENTER);

        showPrompt(false);
        searchButton.addActionListener(e -> onSearch());
        yesButton.addActionListener(e -> onYes());
        noButton.addActionListener(e -> onNo());
    }

    private void onSearch() {
        showPrompt(false);
        int empId;
        try {
            empId = Integer.parseInt(empIdField.getText().trim());
        } catch (NumberFormatException notANumber) {
            messageLabel.setText("Please enter a valid employee ID.");
            return;
        }
        try {
            Optional<Employee> found = service.findForDeletion(session, empId);
            if (found.isEmpty()) {
                messageLabel.setText("No match for employee " + empId);
                return;
            }
            pendingEmpId = empId;
            promptLabel.setText("Delete employee " + empId + " " + found.get().getFullName() + "?");
            messageLabel.setText(" ");
            showPrompt(true);
        } catch (SecurityException denied) {
            messageLabel.setText("Access denied: only an HR admin can delete employees.");
        } catch (DataAccessException dbError) {
            messageLabel.setText("The database could not be read. Nothing was changed.");
        }
    }

    private void onYes() {
        showPrompt(false);
        try {
            boolean deleted = service.deleteEmployee(session, pendingEmpId);
            messageLabel.setText(deleted
                    ? "Employee " + pendingEmpId + " deleted"
                    : "No match for employee " + pendingEmpId);
        } catch (SecurityException denied) {
            messageLabel.setText("Access denied: only an HR admin can delete employees.");
        } catch (DataAccessException dbError) {
            messageLabel.setText("The delete failed and was rolled back. Nothing was changed.");
        }
    }

    private void onNo() {
        showPrompt(false);
        messageLabel.setText("Delete cancelled");
    }

    private void showPrompt(boolean visible) {
        promptLabel.setVisible(visible);
        yesButton.setVisible(visible);
        noButton.setVisible(visible);
    }

    // Package-private hooks so tests can drive the panel without a window.
    void typeEmpId(String text) { empIdField.setText(text); }
    void clickSearch() { searchButton.doClick(); }
    void clickYes() { yesButton.doClick(); }
    void clickNo() { noButton.doClick(); }
    String promptText() { return promptLabel.isVisible() ? promptLabel.getText() : ""; }
    boolean promptShown() { return yesButton.isVisible() && noButton.isVisible(); }
    String messageText() { return messageLabel.getText().trim(); }
}
