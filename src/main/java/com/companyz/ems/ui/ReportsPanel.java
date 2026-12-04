package com.companyz.ems.ui;

import com.companyz.ems.dao.DataAccessException;
import com.companyz.ems.dao.PayrollDao;
import com.companyz.ems.dao.ReportDao;
import com.companyz.ems.model.DateRange;
import com.companyz.ems.model.Session;
import com.companyz.ems.report.EmployeesByJobTitleReport;
import com.companyz.ems.report.MonthlyPayByDivisionReport;
import com.companyz.ems.report.MonthlyPayByJobTitleReport;
import com.companyz.ems.report.NewHiresReport;
import com.companyz.ems.report.PayHistoryReport;
import com.companyz.ems.report.Report;
import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.math.BigDecimal;
import java.text.DecimalFormat;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.function.Supplier;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.table.DefaultTableModel;

/**
 * Feature 6 screen: pick a report, enter a month or a date range, run it.
 * All reports are listed; the role check is done by Report.run (a user whose role is not
 * allowed sees "Access denied" and no data). Column headings and rows come from the Report.
 */
public class ReportsPanel extends JPanel {

    private enum Input { NONE, MONTH, RANGE }

    /** One line in the report list: the report, what input it needs, and how to run it. */
    private record Entry(Report<?> report, Input input, Supplier<List<List<Object>>> run) {
        @Override
        public String toString() {
            return report.getId() + "  " + report.getTitle();
        }
    }

    /** Bad user input: shown in the status line and no query is run. */
    private static class InputException extends RuntimeException {
        InputException(String message) {
            super(message);
        }
    }

    private static final DecimalFormat MONEY = new DecimalFormat("$#,##0.00");

    private final Session session;
    private final JComboBox<Entry> reportChoice;
    private final JTextField monthField = new JTextField(8);
    private final JTextField startField = new JTextField(10);
    private final JTextField endField = new JTextField(10);
    private final JButton runButton = new JButton("Run report");
    private final JLabel status = new JLabel(" ");
    private final DefaultTableModel tableModel = new DefaultTableModel() {
        @Override
        public boolean isCellEditable(int row, int column) {
            return false;
        }
    };

    public ReportsPanel(Session session, PayrollDao payrollDao, ReportDao reportDao) {
        this.session = session;

        PayHistoryReport payHistory = new PayHistoryReport(payrollDao);
        MonthlyPayByJobTitleReport byJobTitle = new MonthlyPayByJobTitleReport(reportDao);
        MonthlyPayByDivisionReport byDivision = new MonthlyPayByDivisionReport(reportDao);
        NewHiresReport newHires = new NewHiresReport(reportDao);
        EmployeesByJobTitleReport byTitleList = new EmployeesByJobTitleReport(reportDao);

        List<Entry> entries = List.of(
                new Entry(payHistory, Input.NONE, () -> payHistory.run(session, null)),
                new Entry(byJobTitle, Input.MONTH, () -> byJobTitle.run(session, parseMonth())),
                new Entry(byDivision, Input.MONTH, () -> byDivision.run(session, parseMonth())),
                new Entry(newHires, Input.RANGE, () -> newHires.run(session, parseRange())),
                new Entry(byTitleList, Input.NONE, () -> byTitleList.run(session, null)));
        reportChoice = new JComboBox<>(entries.toArray(new Entry[0]));

        buildLayout();
        updateInputs();
    }

    private void buildLayout() {
        setLayout(new BorderLayout(8, 8));
        setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));

        JPanel controls = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 4));
        controls.add(new JLabel("Report:"));
        controls.add(reportChoice);
        controls.add(new JLabel("Month (YYYY-MM):"));
        controls.add(monthField);
        controls.add(new JLabel("From (YYYY-MM-DD):"));
        controls.add(startField);
        controls.add(new JLabel("To (YYYY-MM-DD):"));
        controls.add(endField);
        controls.add(runButton);

        add(controls, BorderLayout.NORTH);
        add(new JScrollPane(new JTable(tableModel)), BorderLayout.CENTER);
        add(status, BorderLayout.SOUTH);

        reportChoice.addActionListener(e -> updateInputs());
        runButton.addActionListener(e -> runSelectedReport());
    }

    /**
     * Opens the screen on one report, for the menu items that name a report ("6a" to "6e").
     * The previous results are cleared; the user still enters the month or dates and clicks Run.
     *
     * @throws IllegalArgumentException if no report has that id
     */
    public void showReport(String reportId) {
        for (int i = 0; i < reportChoice.getItemCount(); i++) {
            if (reportChoice.getItemAt(i).report().getId().equals(reportId)) {
                reportChoice.setSelectedIndex(i);
                tableModel.setRowCount(0);
                tableModel.setColumnCount(0);
                status.setText(" ");
                return;
            }
        }
        throw new IllegalArgumentException("No report " + reportId);
    }

    /** Test hook: the id of the report currently chosen. */
    String selectedReportId() {
        return ((Entry) reportChoice.getSelectedItem()).report().getId();
    }

    /** Only the inputs the chosen report needs are enabled. */
    private void updateInputs() {
        Input input = ((Entry) reportChoice.getSelectedItem()).input();
        monthField.setEnabled(input == Input.MONTH);
        startField.setEnabled(input == Input.RANGE);
        endField.setEnabled(input == Input.RANGE);
    }

    private void runSelectedReport() {
        Entry entry = (Entry) reportChoice.getSelectedItem();
        tableModel.setRowCount(0);
        tableModel.setColumnCount(0);
        status.setText(" ");

        // Check the role first so a refused user sees "Access denied", not an input error
        if (!entry.report().isAllowedFor(session.role())) {
            status.setText("Access denied");
            return;
        }

        try {
            List<List<Object>> rows = entry.run().get();
            tableModel.setColumnIdentifiers(entry.report().columns().toArray());
            for (List<Object> row : rows) {
                tableModel.addRow(row.stream().map(ReportsPanel::format).toArray());
            }
            status.setText(rows.isEmpty() ? "No matching records." : rows.size() + " row(s).");
        } catch (InputException e) {
            status.setText(e.getMessage());
        } catch (SecurityException e) {
            status.setText("Access denied");
        } catch (DataAccessException e) {
            status.setText("The report could not be loaded. Please try again or contact support.");
        } catch (IllegalStateException e) {
            status.setText(e.getMessage());
        }
    }

    private static Object format(Object value) {
        if (value == null) {
            return "";
        }
        return value instanceof BigDecimal money ? MONEY.format(money) : value;
    }

    private YearMonth parseMonth() {
        try {
            return YearMonth.parse(monthField.getText().trim());
        } catch (DateTimeParseException e) {
            throw new InputException("Enter the month as YYYY-MM, for example 2025-01.");
        }
    }

    private DateRange parseRange() {
        LocalDate start;
        LocalDate end;
        try {
            start = LocalDate.parse(startField.getText().trim());
            end = LocalDate.parse(endField.getText().trim());
        } catch (DateTimeParseException e) {
            throw new InputException("Enter both dates as YYYY-MM-DD, for example 2022-07-01.");
        }
        if (end.isBefore(start)) {
            throw new InputException("The end date must not be before the start date.");
        }
        return new DateRange(start, end);
    }
}
