package com.companyz.ems.ui;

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

public class RaisePanel extends JPanel {

    private final EmployeeService service;
    private final Session session;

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

    private final JLabel statusLabel = new JLabel("Enter salary raise details.");

    private final DefaultTableModel tableModel = new DefaultTableModel(
            new String[]{"Employee ID", "Employee Name",
                "Current Salary ($)", "New Salary ($)"}, 0) {

        @Override
        public boolean isCellEditable(int row, int column) {
            return false;
        }
    };

    private SalaryRaise previewedRaise;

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
        add(statusLabel, BorderLayout.SOUTH);

        modeBox.addActionListener(e -> updateMode());
        previewButton.addActionListener(e -> previewRaise());
        applyButton.addActionListener(e -> applyRaise());
        clearButton.addActionListener(e -> clearForm());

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

    private void applyRaise() {
        if (previewedRaise == null) {
            return;
        }

        int confirmation = JOptionPane.showConfirmDialog(
                this,
                "Apply the salary increase to eligible employees?",
                "Confirm Salary Increase",
                JOptionPane.YES_NO_OPTION);

        if (confirmation != JOptionPane.YES_OPTION) {
            return;
        }

        try {
            int updated = service.applyRaise(session, previewedRaise);

            invalidatePreview();

            statusLabel.setText(updated
                    + " employee salary(s) successfully updated.");

            JOptionPane.showMessageDialog(
                    this,
                    updated + " employee(s) updated successfully.",
                    "Salary Increase Complete",
                    JOptionPane.INFORMATION_MESSAGE);

        } catch (RuntimeException ex) {
            invalidatePreview();
            showError(ex);
        }
    }

    private void invalidatePreview() {
        previewedRaise = null;
        tableModel.setRowCount(0);
        applyButton.setEnabled(false);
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
        String message = ex instanceof NumberFormatException
                ? "Please enter valid numeric values."
                : ex.getMessage();

        statusLabel.setText("Unable to complete salary increase.");

        JOptionPane.showMessageDialog(
                this,
                message,
                "Error",
                JOptionPane.ERROR_MESSAGE);
    }
}