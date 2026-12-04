package com.companyz.ems.ui;

import com.companyz.ems.AppContext;
import com.companyz.ems.model.Session;
import com.companyz.ems.service.AuthenticationException;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.util.Objects;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JTextField;
import javax.swing.SwingConstants;

/** Sign-in window for Company Z Employee Management System (Feature 1). */
public final class LoginFrame extends JFrame {

    private final AppContext context;
    private final JTextField usernameField = new JTextField(18);
    private final JPasswordField passwordField = new JPasswordField(18);
    private final JLabel statusLabel = new JLabel(" ", SwingConstants.CENTER);
    private final JButton loginButton = new JButton("Sign In");

    public LoginFrame(AppContext context) {
        super("Company Z EMS — Sign In");
        this.context = Objects.requireNonNull(context, "context");
        initComponents();
    }

    private void initComponents() {
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setResizable(false);

        JPanel root = new JPanel(new BorderLayout(12, 12));
        root.setBorder(BorderFactory.createEmptyBorder(20, 24, 20, 24));

        JLabel title = new JLabel("Company Z Employee Management System", SwingConstants.CENTER);
        title.setFont(title.getFont().deriveFont(Font.BOLD, 15f));
        root.add(title, BorderLayout.NORTH);

        JPanel form = new JPanel(new GridBagLayout());
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(6, 6, 6, 6);
        gbc.anchor = GridBagConstraints.WEST;

        gbc.gridx = 0;
        gbc.gridy = 0;
        form.add(new JLabel("Username:"), gbc);

        gbc.gridx = 1;
        form.add(usernameField, gbc);

        gbc.gridx = 0;
        gbc.gridy = 1;
        form.add(new JLabel("Password:"), gbc);

        gbc.gridx = 1;
        form.add(passwordField, gbc);

        gbc.gridx = 0;
        gbc.gridy = 2;
        gbc.gridwidth = 2;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        statusLabel.setForeground(new Color(180, 30, 30));
        form.add(statusLabel, gbc);

        root.add(form, BorderLayout.CENTER);

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        loginButton.addActionListener(e -> handleLogin());
        getRootPane().setDefaultButton(loginButton);
        buttons.add(loginButton);
        root.add(buttons, BorderLayout.SOUTH);

        setContentPane(root);
        pack();
        setLocationRelativeTo(null);
    }

    private void handleLogin() {
        String username = usernameField.getText();
        char[] password = passwordField.getPassword();
        try {
            Session session = context.authService().login(username, password);
            passwordField.setText("");
            MainFrame mainFrame = new MainFrame(context, session);
            mainFrame.setVisible(true);
            dispose();
        } catch (AuthenticationException ex) {
            passwordField.setText("");
            statusLabel.setText(ex.getMessage());
        } catch (RuntimeException ex) {
            passwordField.setText("");
            statusLabel.setText("System error: unable to sign in.");
        }
    }
}