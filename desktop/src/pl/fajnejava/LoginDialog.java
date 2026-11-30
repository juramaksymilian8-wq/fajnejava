package pl.fajnejava;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.StringSelection;
import java.net.URI;

/** Okno logowania Microsoft. Launcher sam wykrywa skopiowany adres strony po zalogowaniu. */
public final class LoginDialog extends JDialog {
    private Account result;
    private final JTextField url = new JTextField();
    private final JLabel status = Theme.label(" ", Font.PLAIN, 12.5f, Theme.MUTED);
    private final Theme.Btn loginBtn;
    private final Timer clipboardWatch;
    private boolean busy;

    public LoginDialog(Frame owner) {
        super(owner, "Logowanie Microsoft", true);
        JPanel root = new JPanel();
        root.setBackground(Theme.BG);
        root.setBorder(new EmptyBorder(22, 26, 22, 26));
        root.setLayout(new BoxLayout(root, BoxLayout.Y_AXIS));

        root.add(left(Theme.label("Zaloguj się kontem Microsoft", Font.BOLD, 19f, Theme.TEXT)));
        root.add(Box.createVerticalStrut(4));
        root.add(left(Theme.label("Konto musi mieć kupionego Minecraft: Java Edition.", Font.PLAIN, 12.5f, Theme.MUTED)));
        root.add(Box.createVerticalStrut(18));

        root.add(left(step("1", "Otwórz stronę logowania i zaloguj się")));
        root.add(Box.createVerticalStrut(8));
        Theme.Btn open = new Theme.Btn("Otwórz stronę logowania", Theme.ACCENT, Theme.ACCENT_HOVER, Color.WHITE, 12, 13.5f, this::openBrowser);
        root.add(left(open));
        root.add(Box.createVerticalStrut(16));

        root.add(left(step("2", "Po zalogowaniu zobaczysz pustą stronę - skopiuj jej adres")));
        root.add(Box.createVerticalStrut(4));
        root.add(left(Theme.label("<html>Kliknij w pasek adresu przeglądarki i naciśnij <b>Ctrl+C</b>. Launcher sam to wykryje.</html>",
                Font.PLAIN, 12.5f, Theme.MUTED)));
        root.add(Box.createVerticalStrut(8));
        url.putClientProperty("JTextField.placeholderText", "https://login.live.com/oauth20_desktop.srf?code=…");
        url.setMaximumSize(new Dimension(Integer.MAX_VALUE, 34));
        url.setAlignmentX(LEFT_ALIGNMENT);
        root.add(url);
        root.add(Box.createVerticalStrut(14));

        loginBtn = new Theme.Btn("Zaloguj", Theme.GREEN.darker(), Theme.GREEN, Color.WHITE, 12, 14f, this::submit);
        root.add(left(Theme.row(10, loginBtn, status)));

        setContentPane(root);
        setSize(560, 400);
        setResizable(false);
        setLocationRelativeTo(owner);

        clipboardWatch = new Timer(700, e -> {
            if (busy) return;
            try {
                Object d = Toolkit.getDefaultToolkit().getSystemClipboard().getData(DataFlavor.stringFlavor);
                if (d instanceof String s && Auth.extractCode(s) != null && !s.equals(url.getText())) {
                    url.setText(s.trim());
                    submit();
                }
            } catch (Exception ignored) {}
        });
        clipboardWatch.start();
        addWindowListener(new java.awt.event.WindowAdapter() {
            @Override public void windowClosed(java.awt.event.WindowEvent e) { clipboardWatch.stop(); }
        });
    }

    private static JComponent left(JComponent c) { c.setAlignmentX(LEFT_ALIGNMENT); return c; }

    private static JComponent step(String n, String t) {
        JPanel p = Theme.row(10);
        JLabel num = new JLabel(n, SwingConstants.CENTER) {
            @Override protected void paintComponent(Graphics g0) {
                Graphics2D g = (Graphics2D) g0.create(); Theme.aa(g);
                g.setColor(Theme.ACCENT); g.fillOval(0, 0, getWidth() - 1, getHeight() - 1); g.dispose();
                super.paintComponent(g0);
            }
        };
        num.setPreferredSize(new Dimension(22, 22));
        num.setForeground(Color.WHITE);
        num.setFont(Theme.font(Font.BOLD, 12f));
        p.add(num);
        p.add(Theme.label(t, Font.BOLD, 14f, Theme.TEXT));
        return p;
    }

    private void openBrowser() {
        try {
            Desktop.getDesktop().browse(URI.create(Auth.LOGIN_URL));
            status.setForeground(Theme.MUTED);
            status.setText("Czekam na skopiowanie adresu…");
        } catch (Exception e) {
            Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(Auth.LOGIN_URL), null);
            status.setForeground(Theme.MUTED);
            status.setText("Link skopiowany - wklej go w przeglądarce.");
        }
    }

    private void submit() {
        String code = Auth.extractCode(url.getText());
        if (code == null) {
            status.setForeground(Theme.RED);
            status.setText("To nie jest adres strony po zalogowaniu.");
            return;
        }
        busy = true;
        loginBtn.setEnabled(false);
        status.setForeground(Theme.MUTED);
        status.setText("Loguję…");
        new Thread(() -> {
            try {
                Account a = Auth.loginWithCode(code);
                a.save();
                SwingUtilities.invokeLater(() -> { result = a; dispose(); });
            } catch (Exception e) {
                SwingUtilities.invokeLater(() -> {
                    busy = false;
                    loginBtn.setEnabled(true);
                    status.setForeground(Theme.RED);
                    status.setText("<html>" + e.getMessage() + "</html>");
                });
            }
        }, "login").start();
    }

    public Account showAndWait() {
        setVisible(true);
        return result;
    }
}
