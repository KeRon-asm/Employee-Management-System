package com.companyz.ems;

import com.companyz.ems.ui.LoginFrame;
import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;

/** Entry point for the Company Z Employee Management System. */
public final class App {

    private App() {
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            try {
                AppContext context = AppContext.createDefault();
                LoginFrame loginFrame = new LoginFrame(context);
                loginFrame.setVisible(true);
            } catch (Exception e) {
                JOptionPane.showMessageDialog(
                        null,
                        "Startup failed: " + e.getMessage(),
                        "Company Z EMS",
                        JOptionPane.ERROR_MESSAGE);
                System.exit(1);
            }
        });
    }
}