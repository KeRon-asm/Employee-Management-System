package com.companyz.ems.ui;

import com.companyz.ems.dao.DataAccessException;
import com.companyz.ems.model.Address;
import com.companyz.ems.model.Demographics;
import com.companyz.ems.model.Employee;
import com.companyz.ems.model.SearchCriteria;
import com.companyz.ems.model.Session;
import com.companyz.ems.service.EmployeeService;
import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.math.BigDecimal;
import java.text.NumberFormat;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Consumer;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.table.DefaultTableModel;

/**
 * Search by employee ID, name, date of birth or SSN, in one of two modes chosen by the signed-in role.
 *
 * <ul>
 *   <li><b>HR admin, edit mode (PT-2, feature 2):</b> every matching employee is listed; picking a row and
 *       clicking Edit Selected (or double-clicking it) hands that employee to the edit form (PT-4).</li>
 *   <li><b>Employee, view mode (PT-8, feature 3):</b> shows the signed-in employee's own record, read-only,
 *       with the SSN masked. A co-worker's ID, name or SSN gets the same "No matching employee" message.</li>
 * </ul>
 *
 * The panel only reads and checks what was typed; the role rules and the SSN masking live in
 * {@link EmployeeService}, so they hold even if this screen is bypassed.
 */
public class SearchPanel extends JPanel {

    private static final long serialVersionUID = 1L;

    static final String NO_MATCH = "No matching employee";
    static final String[] RESULT_COLUMNS = {"Emp ID", "Name", "Job Title", "Division", "Hire Date"};
    static final List<String> DETAIL_FIELDS = List.of(
            "Employee ID", "Name", "Email", "Job title", "Division", "Hire date", "Salary", "SSN",
            "Date of birth", "Mobile phone", "Emergency contact", "Address");

    private final transient EmployeeService service;
    private final transient Session session;
    private final transient Consumer<Employee> onEdit;
    private final boolean editMode;

    private final JTextField empIdField = new JTextField(8);
    private final JTextField nameField = new JTextField(16);
    private final JTextField dobField = new JTextField(10);
    private final JTextField ssnField = new JTextField(11);
    private final JButton searchButton = new JButton("Search");
    private final JButton clearButton = new JButton("Clear");
    private final JLabel messageLabel = new JLabel(" ");

    // Edit mode
    private final DefaultTableModel resultsModel = new DefaultTableModel(RESULT_COLUMNS, 0) {
        private static final long serialVersionUID = 1L;

        @Override
        public boolean isCellEditable(int row, int column) {
            return false; // results are read-only; changes happen on the edit form
        }
    };
    private final JTable resultsTable = new JTable(resultsModel);
    private final JButton editButton = new JButton("Edit Selected");
    private transient List<Employee> results = List.of();

    // View mode
    private final Map<String, JLabel> detailValues = new LinkedHashMap<>();
    private final JPanel detailsPanel = new JPanel(new GridBagLayout());

    /**
     * @param onEdit called with the chosen employee when an HR admin clicks Edit Selected; may be null
     *               for an employee session, which never edits
     */
    public SearchPanel(EmployeeService service, Session session, Consumer<Employee> onEdit) {
        this.service = Objects.requireNonNull(service, "service");
        this.session = Objects.requireNonNull(session, "session");
        this.editMode = session.isHrAdmin();
        this.onEdit = onEdit;
        buildLayout();
    }

    private void buildLayout() {
        setLayout(new BorderLayout(8, 8));
        setBorder(BorderFactory.createEmptyBorder(16, 16, 16, 16));

        JLabel title = new JLabel(editMode
                ? "Search for an employee to edit"
                : "View my record (leave every field empty to see your record)");
        JPanel north = new JPanel(new BorderLayout(4, 8));
        north.add(title, BorderLayout.NORTH);
        JPanel formRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        formRow.add(buildForm());
        north.add(formRow, BorderLayout.CENTER);
        add(north, BorderLayout.NORTH);

        if (editMode) {
            resultsTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
            resultsTable.setAutoCreateRowSorter(false);
            resultsTable.getSelectionModel().addListSelectionListener(
                    e -> editButton.setEnabled(resultsTable.getSelectedRow() >= 0));
            resultsTable.addMouseListener(new MouseAdapter() {
                @Override
                public void mouseClicked(MouseEvent e) {
                    if (e.getClickCount() == 2 && resultsTable.getSelectedRow() >= 0) {
                        onEditSelected();
                    }
                }
            });
            editButton.setEnabled(false);
            editButton.addActionListener(e -> onEditSelected());
            add(new JScrollPane(resultsTable), BorderLayout.CENTER);

            JPanel south = new JPanel(new BorderLayout());
            JPanel editRow = new JPanel(new FlowLayout(FlowLayout.LEFT));
            editRow.add(editButton);
            south.add(editRow, BorderLayout.NORTH);
            south.add(messageLabel, BorderLayout.SOUTH);
            add(south, BorderLayout.SOUTH);
        } else {
            GridBagConstraints c = new GridBagConstraints();
            c.anchor = GridBagConstraints.WEST;
            c.insets = new Insets(3, 4, 3, 16);
            for (String field : DETAIL_FIELDS) {
                JLabel value = new JLabel("");
                detailValues.put(field, value);
                c.gridy = detailValues.size();
                c.gridx = 0;
                c.weightx = 0;
                detailsPanel.add(new JLabel(field + ":"), c);
                c.gridx = 1;
                c.weightx = 1;
                detailsPanel.add(value, c);
            }
            detailsPanel.setVisible(false);
            JPanel holder = new JPanel(new BorderLayout());
            holder.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
            holder.add(detailsPanel, BorderLayout.NORTH);
            add(new JScrollPane(holder), BorderLayout.CENTER);
            add(messageLabel, BorderLayout.SOUTH);
        }

        searchButton.addActionListener(e -> onSearch());
        clearButton.addActionListener(e -> onClear());
    }

    private JPanel buildForm() {
        JPanel form = new JPanel(new GridBagLayout());
        GridBagConstraints c = new GridBagConstraints();
        c.insets = new Insets(2, 4, 2, 4);
        c.anchor = GridBagConstraints.WEST;
        addField(form, c, 0, 0, "Employee ID:", empIdField);
        addField(form, c, 2, 0, "Name:", nameField);
        addField(form, c, 0, 1, "Date of birth (YYYY-MM-DD):", dobField);
        addField(form, c, 2, 1, "SSN:", ssnField);

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 0));
        buttons.add(searchButton);
        buttons.add(clearButton);
        c.gridx = 0;
        c.gridy = 2;
        c.gridwidth = 4;
        form.add(buttons, c);
        return form;
    }

    private static void addField(JPanel form, GridBagConstraints c, int x, int y, String label, JTextField field) {
        c.gridwidth = 1;
        c.gridx = x;
        c.gridy = y;
        form.add(new JLabel(label), c);
        c.gridx = x + 1;
        form.add(field, c);
    }

    // ------------------------------------------------------------------ actions

    private void onSearch() {
        SearchCriteria criteria;
        try {
            criteria = readCriteria();
        } catch (IllegalArgumentException badInput) {
            clearResults();
            messageLabel.setText(badInput.getMessage());
            return;
        }
        try {
            if (editMode) {
                showResults(service.searchForEditing(session, criteria));
            } else {
                showDetails(service.searchForViewing(session, criteria));
            }
        } catch (SecurityException denied) {
            clearResults();
            messageLabel.setText("Access denied: this search is not available to your role.");
        } catch (IllegalArgumentException | IllegalStateException refused) {
            clearResults();
            messageLabel.setText(refused.getMessage()); // e.g. "Enter at least one search value: ..."
        } catch (DataAccessException dbError) {
            clearResults();
            messageLabel.setText("The database could not be read. Please try again.");
        }
    }

    /** Turns the four boxes into search criteria; blank boxes are left out. */
    SearchCriteria readCriteria() {
        Integer empId = null;
        String idText = empIdField.getText().trim();
        if (!idText.isEmpty()) {
            try {
                empId = Integer.valueOf(idText);
            } catch (NumberFormatException notANumber) {
                throw new IllegalArgumentException("Employee ID must be a whole number.");
            }
        }
        LocalDate dob = null;
        String dobText = dobField.getText().trim();
        if (!dobText.isEmpty()) {
            try {
                dob = LocalDate.parse(dobText);
            } catch (DateTimeParseException notADate) {
                throw new IllegalArgumentException("Date of birth must be a date in the form YYYY-MM-DD.");
            }
        }
        return new SearchCriteria(empId, blankToNull(nameField.getText()), dob, blankToNull(ssnField.getText()));
    }

    private void showResults(List<Employee> found) {
        results = new ArrayList<>(found);
        resultsModel.setRowCount(0);
        for (Employee e : results) {
            resultsModel.addRow(new Object[] {
                e.getEmpId(), e.getFullName(), text(e.getJobTitle()), text(e.getDivision()),
                e.getHireDate() == null ? "" : e.getHireDate().toString()});
        }
        editButton.setEnabled(false);
        messageLabel.setText(results.isEmpty() ? NO_MATCH
                : results.size() + (results.size() == 1 ? " matching employee" : " matching employees")
                        + ". Pick a row and click Edit Selected.");
    }

    private void showDetails(Optional<Employee> found) {
        if (found.isEmpty()) {
            clearResults();
            messageLabel.setText(NO_MATCH);
            return;
        }
        Employee e = found.get();
        Demographics d = e.getDemographics();
        Address a = e.getAddress();
        set("Employee ID", String.valueOf(e.getEmpId()));
        set("Name", e.getFullName());
        set("Email", text(e.getEmail()));
        set("Job title", text(e.getJobTitle()));
        set("Division", text(e.getDivision()));
        set("Hire date", e.getHireDate() == null ? "" : e.getHireDate().toString());
        set("Salary", money(e.getSalary()));
        set("SSN", text(e.getSsn())); // already masked by EmployeeService.searchForViewing
        set("Date of birth", d == null || d.dateOfBirth() == null ? "" : d.dateOfBirth().toString());
        set("Mobile phone", d == null ? "" : text(d.mobilePhone()));
        set("Emergency contact", d == null ? "" : join(d.emergencyContactName(), d.emergencyContactPhone()));
        set("Address", a == null ? "" : a.street() + ", " + text(a.city()) + ", "
                + text(a.stateAbbreviation()) + " " + text(a.zip()));
        detailsPanel.setVisible(true);
        messageLabel.setText(" ");
    }

    private void onEditSelected() {
        int row = resultsTable.getSelectedRow();
        if (row < 0 || row >= results.size()) {
            return;
        }
        Employee chosen = results.get(row);
        if (onEdit == null) {
            messageLabel.setText("The edit form is not available yet.");
        } else {
            onEdit.accept(chosen);
        }
    }

    private void onClear() {
        empIdField.setText("");
        nameField.setText("");
        dobField.setText("");
        ssnField.setText("");
        clearResults();
        messageLabel.setText(" ");
    }

    private void clearResults() {
        results = List.of();
        resultsModel.setRowCount(0);
        editButton.setEnabled(false);
        detailValues.values().forEach(label -> label.setText(""));
        detailsPanel.setVisible(false);
    }

    private void set(String field, String value) {
        detailValues.get(field).setText(value);
    }

    private static String money(BigDecimal amount) {
        return amount == null ? "" : NumberFormat.getCurrencyInstance(Locale.US).format(amount);
    }

    private static String join(String name, String phone) {
        String n = text(name);
        String p = text(phone);
        return n.isEmpty() ? p : p.isEmpty() ? n : n + " (" + p + ")";
    }

    private static String text(String s) {
        return s == null ? "" : s;
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    // ------------------------------------------------------------------ test hooks (no window needed)

    boolean isEditMode() { return editMode; }
    void typeEmpId(String text) { empIdField.setText(text); }
    void typeName(String text) { nameField.setText(text); }
    void typeDob(String text) { dobField.setText(text); }
    void typeSsn(String text) { ssnField.setText(text); }
    void clickSearch() { searchButton.doClick(); }
    void clickClear() { clearButton.doClick(); }
    int rowCount() { return resultsModel.getRowCount(); }
    Object cell(int row, int column) { return resultsModel.getValueAt(row, column); }
    void selectRow(int row) { resultsTable.setRowSelectionInterval(row, row); }
    boolean editEnabled() { return editButton.isEnabled(); }
    void clickEdit() { editButton.doClick(); }
    boolean detailsShown() { return detailsPanel.isVisible(); }
    String detail(String field) { return detailValues.get(field).getText(); }
    String messageText() { return messageLabel.getText().trim(); }
}
