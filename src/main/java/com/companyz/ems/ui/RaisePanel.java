package com.companyz.ems.ui;

import com.companyz.ems.dao.DataAccessException;
import com.companyz.ems.model.Employee;
import com.companyz.ems.model.SalaryRaise;
import com.companyz.ems.model.Session;
import com.companyz.ems.service.EmployeeService;

import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.GridLayout;
import java.math.BigDecimal;
import java.util.List;
import java.util.Objects;
import javax.swing.*;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.table.DefaultTableModel;

/**
 * Salary Raises screen (PT-6 below an amount, PT-10 for a salary range): enter the raise,
 * Preview the employees it affects, then Apply Raise and confirm with Yes or No.
 * Every message, including the confirmation, is shown inside the panel (no pop-up dialogs).
 */
public class RaisePanel extends JPanel {

    private static final long serialVersionUID = 1L;

    private final transient EmployeeService service;
    private final transient Session session;

    private final JComboBox<String> modeBox = new JComboBox<>(
            new String[]{"Below Amount", "Salary Range"});

    private final JLabel minLabel = new JLabel("Minimum Salary ($):");
    private final JLabel maxLabel = new JLabel("Salary Threshold ($):");

    private final JTextField minField = new JTextField(12);
    private final JTextField maxField = new JTextField(12);
    private final JTextField percentField = new JTextField(12);

    private final JButton previewButton = new JButton("Preview");
    private final JButton applyButton = new JButton("Apply Raise");
    private final JButton clearButton = new JButton("Clear");

    private final JLabel promptLabel = new JLabel(" ");
    private final JButton yesButton = new JButton("Yes");
    private final JButton noButton = new JButton("No");

    private final JLabel statusLabel = new JLabel("Enter salary raise details.");

    private final DefaultTableModel tableModel = new DefaultTableModel(
            new String[]{"Employee ID", "Employee Name",
                "Current Salary ($)", "New Salary ($)"}, 0) {

        @Override
        public boolean isCellEditable(int row, int column) {
            return false;
        }
    };

    private transient SalaryRaise previewedRaise;

    public RaisePanel(EmployeeService service, Session session) {
        this.service = Objects.requireNonNull(service);
        this.session = Objects.requireNonNull(session);

        setLayout(new BorderLayout(10, 10));
        setBorder(BorderFactory.createEmptyBorder(15, 15, 15, 15));

        JPanel form = new JPanel(new GridLayout(4, 2, 8, 8));

        form.add(new JLabel("Raise Mode:"));
        form.add(modeBox);

        form.add(minLabel);
        form.add(minField);

        form.add(maxLabel);
        form.add(maxField);

        form.add(new JLabel("Percentage Increase (%):"));
        form.add(percentField);

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEFT));

        buttons.add(previewButton);
        buttons.add(applyButton);
        buttons.add(clearButton);

        JPanel topPanel = new JPanel(new BorderLayout(5, 5));

        topPanel.add(new JLabel("Salary Increase"), BorderLayout.NORTH);
        topPanel.add(form, BorderLayout.CENTER);
        topPanel.add(buttons, BorderLayout.SOUTH);

        JTable table = new JTable(tableModel);
        table.setFillsViewportHeight(true);

        add(topPanel, BorderLayout.NORTH);
        add(new JScrollPane(table), BorderLayout.CENTER);
        JPanel confirm = new JPanel(new FlowLayout(FlowLayout.LEFT));
        confirm.add(promptLabel);
        confirm.add(yesButton);
        confirm.add(noButton);

        JPanel bottom = new JPanel(new GridLayout(0, 1, 4, 4));
        bottom.add(confirm);
        bottom.add(statusLabel);
        add(bottom, BorderLayout.SOUTH);

        modeBox.addActionListener(e -> updateMode());
        previewButton.addActionListener(e -> previewRaise());
        applyButton.addActionListener(e -> applyRaise());
        clearButton.addActionListener(e -> clearForm());
        yesButton.addActionListener(e -> onYes());
        noButton.addActionListener(e -> onNo());

        DocumentListener listener = new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                invalidatePreview();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                invalidatePreview();
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                invalidatePreview();
            }
        };

        minField.getDocument().addDocumentListener(listener);
        maxField.getDocument().addDocumentListener(listener);
        percentField.getDocument().addDocumentListener(listener);

        showPrompt(false);
        updateMode();
    }

    private void updateMode() {
        boolean rangeMode = modeBox.getSelectedIndex() == 1;

        minLabel.setEnabled(rangeMode);
        minField.setEnabled(rangeMode);

        maxLabel.setText(rangeMode
                ? "Maximum Salary ($):"
                : "Salary Threshold ($):");

        invalidatePreview();
    }

    private SalaryRaise readRaise() {
        BigDecimal percent = new BigDecimal(
                percentField.getText().trim());

        BigDecimal maximum = new BigDecimal(
                maxField.getText().trim());

        if (modeBox.getSelectedIndex() == 0) {
            return SalaryRaise.below(percent, maximum);
        }

        BigDecimal minimum = new BigDecimal(
                minField.getText().trim());

        return SalaryRaise.inRange(percent, minimum, maximum);
    }

    private void previewRaise() {
        invalidatePreview();

        try {
            SalaryRaise raise = readRaise();

            List<Employee> affected =
                    service.previewRaise(session, raise);

            for (Employee employee : affected) {
                tableModel.addRow(new Object[]{
                    employee.getEmpId(),
                    employee.getFullName(),
                    employee.getSalary(),
                    raise.newSalary(employee.getSalary())
                });
            }

            previewedRaise = raise;
            applyButton.setEnabled(!affected.isEmpty());

            statusLabel.setText(affected.size()
                    + " employee(s) eligible for salary increase.");

        } catch (RuntimeException ex) {
            invalidatePreview();
            showError(ex);
        }
    }

    /** Apply Raise only asks; nothing is saved until the admin clicks Yes. */
    private void applyRaise() {
        if (previewedRaise == null) {
            return;
        }
        promptLabel.setText("Apply a " + previewedRaise.percent().stripTrailingZeros().toPlainString()
                + "% raise to " + tableModel.getRowCount() + " employee(s)?");
        showPrompt(true);
        applyButton.setEnabled(false);
        statusLabel.setText(" ");
    }

    private void onYes() {
        showPrompt(false);
        SalaryRaise raise = previewedRaise;
        if (raise == null) {
            return;
        }
        try {
            int updated = service.applyRaise(session, raise);
            invalidatePreview();
            statusLabel.setText(updated + " employee salary(s) successfully updated.");
        } catch (SecurityException denied) {
            invalidatePreview();
            statusLabel.setText("Access denied: only an HR admin can give raises.");
        } catch (DataAccessException dbError) {
            invalidatePreview();
            statusLabel.setText("The raise failed and was rolled back. Nothing was changed.");
        } catch (RuntimeException ex) {
            invalidatePreview();
            showError(ex);
        }
    }

    private void onNo() {
        showPrompt(false);
        applyButton.setEnabled(previewedRaise != null);
        statusLabel.setText("Raise cancelled. Nothing was changed.");
    }

    private void showPrompt(boolean visible) {
        promptLabel.setVisible(visible);
        yesButton.setVisible(visible);
        noButton.setVisible(visible);
    }

    private void invalidatePreview() {
        previewedRaise = null;
        tableModel.setRowCount(0);
        applyButton.setEnabled(false);
        showPrompt(false);
        statusLabel.setText("Preview employees before applying a raise.");
    }

    private void clearForm() {
        minField.setText("");
        maxField.setText("");
        percentField.setText("");

        invalidatePreview();

        statusLabel.setText("Enter salary raise details.");
    }

    private void showError(RuntimeException ex) {
        String message;
        if (ex instanceof NumberFormatException) {
            message = "Please enter valid numeric values.";
        } else if (ex instanceof SecurityException) {
            message = "Access denied: only an HR admin can give raises.";
        } else if (ex instanceof DataAccessException) {
            message = "The database could not be read. Nothing was changed.";
        } else {
            message = ex.getMessage();
        }
        statusLabel.setText(message);
    }

    // Package-private hooks so tests can drive the panel without a window.
    void chooseRange(boolean range) { modeBox.setSelectedIndex(range ? 1 : 0); }
    void typeMin(String text) { minField.setText(text); }
    void typeMax(String text) { maxField.setText(text); }
    void typePercent(String text) { percentField.setText(text); }
    void clickPreview() { previewButton.doClick(); }
    void clickApply() { applyButton.doClick(); }
    void clickYes() { yesButton.doClick(); }
    void clickNo() { noButton.doClick(); }
    int previewRows() { return tableModel.getRowCount(); }
    boolean applyEnabled() { return applyButton.isEnabled(); }
    String promptText() { return promptLabel.isVisible() ? promptLabel.getText() : ""; }
    boolean promptShown() { return yesButton.isVisible() && noButton.isVisible(); }
    String statusText() { return statusLabel.getText().trim(); }
}