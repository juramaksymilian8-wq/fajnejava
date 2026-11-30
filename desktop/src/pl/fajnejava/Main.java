package pl.fajnejava;

import javax.imageio.ImageIO;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.io.File;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** FajneJava - launcher Minecraft dla fajnemc.pl. */
public final class Main extends JFrame {
    public static final String VERSION = "1.1.1";

    private final Settings settings = Settings.load();
    private Account account = Account.load();
    private final CardLayout cards = new CardLayout();
    private final JPanel content = new JPanel(cards);
    private final List<NavItem> nav = new ArrayList<>();
    private final BufferedImage logo = loadImage("/icon.png");
    private final BufferedImage crystals = loadImage("/crystals.png");
    private Image avatar;

    // ekran Graj
    private final JLabel hello = Theme.label("", Font.BOLD, 26f, Color.WHITE);
    private final JLabel status = Theme.label("Gotowy do gry", Font.PLAIN, 13f, Theme.MUTED);
    private final Bar progress = new Bar();
    private Theme.Btn playBtn;
    private final JPanel modsList = new JPanel();
    private JPanel accountPage;
    private final AccountChip chip = new AccountChip();
    private volatile boolean running;

    public static void main(String[] args) throws Exception {
        if (args.length > 0 && args[0].equals("--selftest")) { selftest(); return; }
        System.setProperty("flatlaf.menuBarEmbedded", "true");
        try {
            UIManager.setLookAndFeel("com.formdev.flatlaf.FlatDarkLaf");
            UIManager.put("TitlePane.unifiedBackground", true);
            UIManager.put("RootPane.background", Theme.SIDEBAR);
            UIManager.put("TitlePane.background", Theme.SIDEBAR);
            UIManager.put("Component.focusColor", Theme.ACCENT);
            UIManager.put("Component.accentColor", Theme.ACCENT);
            UIManager.put("Component.arc", 10);
            UIManager.put("TextComponent.arc", 10);
            UIManager.put("ProgressBar.arc", 10);
            UIManager.put("ProgressBar.foreground", Theme.ACCENT);
            UIManager.put("ProgressBar.background", Theme.CARD);
            UIManager.put("CheckBox.icon.selectedBackground", Theme.ACCENT);
            UIManager.put("CheckBox.icon.checkmarkColor", Color.WHITE);
            UIManager.put("Slider.thumbColor", Theme.ACCENT);
            UIManager.put("Slider.trackValueColor", Theme.ACCENT);
            UIManager.put("ScrollBar.thumbArc", 999);
            UIManager.put("ScrollBar.width", 8);
            UIManager.put("TextField.background", Theme.CARD);
            UIManager.put("Panel.background", Theme.BG);
        } catch (Exception ignored) {}
        SwingUtilities.invokeLater(() -> new Main().setVisible(true));
    }

    private Main() {
        super("FajneJava");
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        if (logo != null) setIconImage(logo);
        setSize(1000, 640);
        setMinimumSize(new Dimension(880, 580));
        setLocationRelativeTo(null);

        JPanel root = new JPanel(new BorderLayout());
        root.setBackground(Theme.BG);
        root.add(sidebar(), BorderLayout.WEST);
        content.setOpaque(false);
        content.add(playPage(), "play");
        content.add(modsPage(), "mods");
        content.add(settingsPage(), "settings");
        accountPage = new JPanel(new BorderLayout());
        accountPage.setOpaque(false);
        content.add(accountPage, "account");
        root.add(content, BorderLayout.CENTER);
        setContentPane(root);
        refreshAccount();
        int start = 0;
        try { start = Integer.parseInt(System.getProperty("fajnejava.page", "0")); } catch (Exception ignored) {}
        select(start);
        if (Boolean.getBoolean("fajnejava.browse")) showModsTab(true);
        String shot = System.getProperty("fajnejava.shot");
        if (shot != null) {
            Timer t = new Timer(12000, e -> {
                try {
                    BufferedImage img = new BufferedImage(getContentPane().getWidth(), getContentPane().getHeight(), BufferedImage.TYPE_INT_RGB);
                    Graphics2D g = img.createGraphics();
                    getContentPane().paint(g);
                    g.dispose();
                    ImageIO.write(img, "png", new File(shot));
                } catch (Exception ex) { ex.printStackTrace(); }
                System.exit(0);
            });
            t.setRepeats(false);
            t.start();
        }
    }

    // ================================================================= menu boczne

    private JComponent sidebar() {
        JPanel sb = new JPanel();
        sb.setBackground(Theme.SIDEBAR);
        sb.setPreferredSize(new Dimension(220, 0));
        sb.setLayout(new BoxLayout(sb, BoxLayout.Y_AXIS));
        sb.setBorder(new EmptyBorder(18, 14, 16, 14));

        JPanel brand = new JPanel(new BorderLayout(10, 0)) {
            @Override public Dimension getMaximumSize() { return new Dimension(Integer.MAX_VALUE, 48); }
        };
        brand.setOpaque(false);
        JLabel icon = new JLabel(logo == null ? null : new ImageIcon(logo.getScaledInstance(42, 42, Image.SCALE_SMOOTH)));
        brand.add(icon, BorderLayout.WEST);
        JPanel names = new JPanel(new GridLayout(2, 1));
        names.setOpaque(false);
        names.add(Theme.label("FajneJava", Font.BOLD, 17f, Theme.TEXT));
        names.add(Theme.label("fajnemc.pl", Font.PLAIN, 12f, Theme.DIM));
        brand.add(names, BorderLayout.CENTER);
        brand.setAlignmentX(LEFT_ALIGNMENT);
        sb.add(brand);
        sb.add(Box.createVerticalStrut(26));

        String[][] items = {{"▶", "Graj", "play"}, {"▤", "Mody", "mods"}, {"⚙", "Ustawienia", "settings"}, {"☺", "Konto", "account"}};
        for (int i = 0; i < items.length; i++) {
            int idx = i;
            NavItem n = new NavItem(items[i][0], items[i][1], items[i][2], () -> select(idx));
            nav.add(n);
            sb.add(n);
            sb.add(Box.createVerticalStrut(4));
        }
        sb.add(Box.createVerticalGlue());
        chip.setAlignmentX(LEFT_ALIGNMENT);
        sb.add(chip);
        sb.add(Box.createVerticalStrut(8));
        JLabel ver = Theme.label("wersja " + VERSION, Font.PLAIN, 11f, Theme.DIM);
        ver.setAlignmentX(LEFT_ALIGNMENT);
        sb.add(ver);
        return sb;
    }

    private void select(int idx) {
        for (int i = 0; i < nav.size(); i++) nav.get(i).setSelected(i == idx);
        String card = nav.get(idx).card;
        if (card.equals("mods")) reloadMods();
        if (card.equals("account")) rebuildAccountPage();
        cards.show(content, card);
    }

    private final class NavItem extends JComponent {
        final String card;
        private final String icon, text;
        private boolean selected, over;
        NavItem(String icon, String text, String card, Runnable onClick) {
            this.icon = icon; this.text = text; this.card = card;
            setAlignmentX(LEFT_ALIGNMENT);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            addMouseListener(new MouseAdapter() {
                @Override public void mouseEntered(MouseEvent e) { over = true; repaint(); }
                @Override public void mouseExited(MouseEvent e) { over = false; repaint(); }
                @Override public void mouseClicked(MouseEvent e) { onClick.run(); }
            });
        }
        void setSelected(boolean s) { selected = s; repaint(); }
        @Override public Dimension getPreferredSize() { return new Dimension(190, 40); }
        @Override public Dimension getMaximumSize() { return new Dimension(Integer.MAX_VALUE, 40); }
        @Override protected void paintComponent(Graphics g0) {
            Graphics2D g = (Graphics2D) g0.create(); Theme.aa(g);
            if (selected) {
                g.setColor(new Color(139, 92, 246, 50));
                g.fillRoundRect(0, 0, getWidth(), getHeight(), 12, 12);
                g.setColor(Theme.ACCENT);
                g.fillRoundRect(0, 10, 4, getHeight() - 20, 4, 4);
            } else if (over) {
                g.setColor(Theme.CARD);
                g.fillRoundRect(0, 0, getWidth(), getHeight(), 12, 12);
            }
            g.setFont(Theme.font(Font.PLAIN, 15f));
            g.setColor(selected ? Theme.ACCENT_HOVER : Theme.MUTED);
            g.drawString(icon, 16, 26);
            g.setFont(Theme.font(selected ? Font.BOLD : Font.PLAIN, 14f));
            g.setColor(selected ? Theme.TEXT : (over ? Theme.TEXT : Theme.MUTED));
            g.drawString(text, 44, 26);
            g.dispose();
        }
    }

    private final class AccountChip extends JComponent {
        AccountChip() {
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            addMouseListener(new MouseAdapter() { @Override public void mouseClicked(MouseEvent e) { select(3); } });
        }
        @Override public Dimension getPreferredSize() { return new Dimension(190, 52); }
        @Override public Dimension getMaximumSize() { return new Dimension(Integer.MAX_VALUE, 52); }
        @Override protected void paintComponent(Graphics g0) {
            Graphics2D g = (Graphics2D) g0.create(); Theme.aa(g);
            g.setColor(Theme.CARD);
            g.fillRoundRect(0, 0, getWidth(), getHeight(), 14, 14);
            drawAvatar(g, 9, 9, 34);
            g.setFont(Theme.font(Font.BOLD, 13f));
            g.setColor(Theme.TEXT);
            g.drawString(account == null ? "Niezalogowany" : account.name, 52, 23);
            g.setFont(Theme.font(Font.PLAIN, 11.5f));
            g.setColor(account == null ? Theme.MUTED : Theme.GREEN);
            g.drawString(account == null ? "Zaloguj się" : "● Microsoft", 52, 39);
            g.dispose();
        }
    }

    private void drawAvatar(Graphics2D g, int x, int y, int s) {
        if (avatar != null) {
            Shape clip = g.getClip();
            g.setClip(new java.awt.geom.RoundRectangle2D.Float(x, y, s, s, 10, 10));
            g.drawImage(avatar, x, y, s, s, null);
            g.setClip(clip);
        } else {
            g.setColor(Theme.ACCENT_DARK);
            g.fillRoundRect(x, y, s, s, 10, 10);
            g.setColor(Color.WHITE);
            g.setFont(Theme.font(Font.BOLD, s * 0.45f));
            String t = account == null ? "?" : account.name.substring(0, 1).toUpperCase();
            FontMetrics fm = g.getFontMetrics();
            g.drawString(t, x + (s - fm.stringWidth(t)) / 2, y + (s - fm.getHeight()) / 2 + fm.getAscent());
        }
    }

    // ================================================================= Graj

    private JComponent playPage() {
        JPanel page = new JPanel(new BorderLayout(0, 18));
        page.setOpaque(false);
        page.setBorder(new EmptyBorder(24, 26, 22, 26));

        JPanel hero = new JPanel(new BorderLayout()) {
            @Override protected void paintComponent(Graphics g0) {
                Graphics2D g = (Graphics2D) g0.create(); Theme.aa(g);
                g.setPaint(new GradientPaint(0, 0, new Color(0x3B1A7A), getWidth(), getHeight(), new Color(0x120A24)));
                g.fillRoundRect(0, 0, getWidth(), getHeight(), 22, 22);
                g.setPaint(new RadialGradientPaint(new Point(getWidth() - 140, 90), 220,
                        new float[]{0f, 1f}, new Color[]{new Color(167, 139, 250, 90), new Color(167, 139, 250, 0)}));
                g.fillRoundRect(0, 0, getWidth(), getHeight(), 22, 22);
                BufferedImage art = crystals != null ? crystals : logo;
                if (art != null) {
                    int s = Math.min(200, getHeight() - 24);
                    g.drawImage(art, getWidth() - s - 40, (getHeight() - s) / 2, s, s, null);
                }
                g.dispose();
            }
        };
        hero.setOpaque(false);
        hero.setPreferredSize(new Dimension(0, 250));
        JPanel heroText = new JPanel();
        heroText.setOpaque(false);
        heroText.setLayout(new BoxLayout(heroText, BoxLayout.Y_AXIS));
        heroText.setBorder(new EmptyBorder(34, 32, 20, 260));
        JLabel tag = Theme.label("MINECRAFT 1.20.2  ·  FABRIC", Font.BOLD, 11.5f, new Color(0xC4B5FD));
        heroText.add(tag);
        heroText.add(Box.createVerticalStrut(8));
        heroText.add(hello);
        heroText.add(Box.createVerticalStrut(6));
        heroText.add(Theme.label("<html>Gotowa paczka pod <b>fajnemc.pl</b>: Easyfajne (autorynek i auto-skup) + Fabric API.</html>",
                Font.PLAIN, 13.5f, new Color(0xD6D0F0)));
        hero.add(heroText, BorderLayout.CENTER);
        page.add(hero, BorderLayout.NORTH);

        // karty: serwer + mody
        JPanel mid = new JPanel(new GridLayout(1, 2, 16, 0));
        mid.setOpaque(false);
        Theme.Card server = new Theme.Card(18);
        server.setLayout(new BoxLayout(server, BoxLayout.Y_AXIS));
        server.add(Theme.label("SERWER", Font.BOLD, 11f, Theme.DIM));
        server.add(Box.createVerticalStrut(8));
        server.add(Theme.label("fajnemc.pl", Font.BOLD, 20f, Theme.TEXT));
        server.add(Theme.label("Earth SMP  ·  BoxPvP  ·  SkyGen", Font.PLAIN, 12.5f, Theme.MUTED));
        server.add(Box.createVerticalStrut(12));
        JCheckBox autoJoin = Theme.check("Wejdź od razu na serwer po uruchomieniu", settings.autoJoin);
        autoJoin.addActionListener(e -> { settings.autoJoin = autoJoin.isSelected(); settings.save(); });
        server.add(autoJoin);
        mid.add(server);

        Theme.Card mods = new Theme.Card(18);
        mods.setLayout(new BoxLayout(mods, BoxLayout.Y_AXIS));
        mods.add(Theme.label("WBUDOWANE MODY", Font.BOLD, 11f, Theme.DIM));
        mods.add(Box.createVerticalStrut(8));
        mods.add(Theme.label("Easyfajne", Font.BOLD, 16f, Theme.TEXT));
        mods.add(Theme.label("Autorynek, auto-skup, powiadomienia Discord", Font.PLAIN, 12.5f, Theme.MUTED));
        mods.add(Box.createVerticalStrut(6));
        mods.add(Theme.label("Fabric API", Font.BOLD, 16f, Theme.TEXT));
        mods.add(Theme.label("W grze: prawy Shift lub /easyfajne menu", Font.PLAIN, 12.5f, Theme.MUTED));
        mid.add(mods);
        JPanel midWrap = new JPanel(new BorderLayout());
        midWrap.setOpaque(false);
        midWrap.add(mid, BorderLayout.NORTH);
        page.add(midWrap, BorderLayout.CENTER);

        // pasek dolny
        Theme.Card bottom = new Theme.Card(18);
        bottom.setLayout(new BorderLayout(18, 0));
        JPanel prog = new JPanel(new BorderLayout(0, 8));
        prog.setOpaque(false);
        prog.add(status, BorderLayout.NORTH);
        progress.setPreferredSize(new Dimension(0, 8));
        prog.add(progress, BorderLayout.CENTER);
        bottom.add(prog, BorderLayout.CENTER);
        playBtn = new Theme.Btn("GRAJ", Theme.ACCENT, Theme.ACCENT_HOVER, Color.WHITE, 16, 18f, this::play);
        playBtn.setPreferredSize(new Dimension(210, 56));
        bottom.add(playBtn, BorderLayout.EAST);
        page.add(bottom, BorderLayout.SOUTH);
        return page;
    }

    /** Zaokrąglony pasek postępu. */
    private static final class Bar extends JComponent {
        private int value;
        void setValue(int v) { value = v; repaint(); }
        @Override protected void paintComponent(Graphics g0) {
            Graphics2D g = (Graphics2D) g0.create(); Theme.aa(g);
            int h = getHeight();
            g.setColor(Theme.BG);
            g.fillRoundRect(0, 0, getWidth(), h, h, h);
            int w = (int) (getWidth() * value / 1000.0);
            if (w > 0) {
                g.setPaint(new GradientPaint(0, 0, Theme.ACCENT_DARK, getWidth(), 0, Theme.ACCENT_HOVER));
                g.fillRoundRect(0, 0, Math.max(h, w), h, h, h);
            }
            g.dispose();
        }
    }

    private void setStatus(String t, double f) {
        SwingUtilities.invokeLater(() -> {
            status.setText(t);
            progress.setValue((int) Math.round(f * 1000));
        });
    }

    private void play() {
        if (running) return;
        if (account == null) {
            Account a = new LoginDialog(this).showAndWait();
            if (a == null) return;
            account = a;
            refreshAccount();
        }
        running = true;
        playBtn.setEnabled(false);
        playBtn.setText("ŁADOWANIE…");
        new Thread(() -> {
            try {
                if (!account.tokenValid()) {
                    setStatus("Odświeżam logowanie…", 0);
                    try {
                        account = Auth.refresh(account);
                        account.save();
                    } catch (Exception e) {
                        SwingUtilities.invokeLater(() -> {
                            JOptionPane.showMessageDialog(this, "Sesja wygasła - zaloguj się ponownie.\n" + e.getMessage(),
                                    "FajneJava", JOptionPane.WARNING_MESSAGE);
                            Account.delete();
                            account = null;
                            refreshAccount();
                        });
                        throw new InterruptedException();
                    }
                }
                Installer.Spec spec = new Installer(this::setStatus, false).install();
                List<String> cmd = GameLauncher.command(spec, account, settings);
                Path log = Dirs.GAME.resolve("logs").resolve("fajnejava-launcher.log");
                Files.createDirectories(log.getParent());
                ProcessBuilder pb = new ProcessBuilder(cmd).directory(Dirs.GAME.toFile());
                pb.redirectErrorStream(true);
                pb.redirectOutput(log.toFile());
                Process proc = pb.start();
                setStatus("Gra uruchomiona - miłej gry!", 1);
                SwingUtilities.invokeLater(() -> playBtn.setText("GRA DZIAŁA"));
                if (settings.showConsole) SwingUtilities.invokeLater(() -> new ConsoleWindow(log).setVisible(true));
                if (settings.closeOnLaunch) {
                    Thread.sleep(4000);
                    if (proc.isAlive()) System.exit(0);
                }
                long start = System.currentTimeMillis();
                int code = proc.waitFor();
                if (code != 0 && System.currentTimeMillis() - start < 120_000) {
                    String tail = tail(log, 25);
                    SwingUtilities.invokeLater(() -> {
                        JTextArea ta = new JTextArea(tail, 18, 80);
                        ta.setEditable(false);
                        JOptionPane.showMessageDialog(this, new JScrollPane(ta), "Gra zamknęła się z błędem (" + code + ")", JOptionPane.ERROR_MESSAGE);
                    });
                    setStatus("Gra zamknęła się z błędem - szczegóły w logs/fajnejava-launcher.log", 0);
                } else {
                    setStatus("Gotowy do gry", 0);
                }
            } catch (InterruptedException ignored) {
                setStatus("Gotowy do gry", 0);
            } catch (Exception e) {
                e.printStackTrace();
                setStatus("Błąd: " + e.getMessage(), 0);
                SwingUtilities.invokeLater(() -> JOptionPane.showMessageDialog(this,
                        "Nie udało się uruchomić gry:\n" + e.getMessage(), "FajneJava", JOptionPane.ERROR_MESSAGE));
            } finally {
                running = false;
                SwingUtilities.invokeLater(() -> { playBtn.setEnabled(true); playBtn.setText("GRAJ"); });
            }
        }, "launch").start();
    }

    private static String tail(Path f, int n) {
        try {
            List<String> l = Files.readAllLines(f, StandardCharsets.UTF_8);
            return String.join("\n", l.subList(Math.max(0, l.size() - n), l.size()));
        } catch (Exception e) {
            return "(brak logu)";
        }
    }

    // ================================================================= Mody

    private final CardLayout modsCards = new CardLayout();
    private final JPanel modsBody = new JPanel(modsCards);
    private final JPanel browseList = new JPanel();
    private final JTextField searchField = new JTextField();
    private final JLabel browseStatus = Theme.label(" ", Font.PLAIN, 12.5f, Theme.MUTED);
    private final java.util.Map<String, Image> iconCache = new java.util.concurrent.ConcurrentHashMap<>();
    private int browseOffset = 0;
    private boolean browseTab = false;
    private JPanel modsTabs;

    private JComponent modsPage() {
        JPanel page = new JPanel(new BorderLayout(0, 14));
        page.setOpaque(false);
        page.setBorder(new EmptyBorder(26, 28, 22, 28));
        JPanel head = new JPanel(new BorderLayout());
        head.setOpaque(false);
        JPanel titles = new JPanel(new GridLayout(2, 1));
        titles.setOpaque(false);
        titles.add(Theme.label("Mody", Font.BOLD, 24f, Theme.TEXT));
        titles.add(Theme.label("Mody dla Fabric 1.20.2 z Modrinth - jednym kliknięciem.", Font.PLAIN, 13f, Theme.MUTED));
        head.add(titles, BorderLayout.CENTER);
        modsTabs = Theme.row(6);
        head.add(modsTabs, BorderLayout.EAST);
        rebuildModsTabs();
        page.add(head, BorderLayout.NORTH);

        // --- zainstalowane
        JPanel installed = new JPanel(new BorderLayout(0, 10));
        installed.setOpaque(false);
        installed.add(Theme.row(8,
                new Theme.Btn("Odśwież", Theme.CARD, Theme.CARD_HOVER, Theme.TEXT, 12, 13f, this::reloadMods),
                new Theme.Btn("Otwórz folder modów", Theme.CARD, Theme.CARD_HOVER, Theme.TEXT, 12, 13f,
                        () -> openFolder(Dirs.GAME.resolve("mods")))), BorderLayout.NORTH);
        modsList.setOpaque(false);
        modsList.setLayout(new BoxLayout(modsList, BoxLayout.Y_AXIS));
        installed.add(scroll(modsList), BorderLayout.CENTER);
        modsBody.setOpaque(false);
        modsBody.add(installed, "installed");

        // --- przeglądaj Modrinth
        JPanel browse = new JPanel(new BorderLayout(0, 10));
        browse.setOpaque(false);
        JPanel bar = new JPanel(new BorderLayout(8, 0));
        bar.setOpaque(false);
        searchField.putClientProperty("JTextField.placeholderText", "Szukaj modów, np. sodium, minimapa, shadery…");
        searchField.putClientProperty("JTextField.showClearButton", true);
        searchField.setPreferredSize(new Dimension(0, 36));
        searchField.addActionListener(e -> search(true));
        bar.add(searchField, BorderLayout.CENTER);
        bar.add(new Theme.Btn("Szukaj", Theme.ACCENT, Theme.ACCENT_HOVER, Color.WHITE, 12, 13.5f, () -> search(true)), BorderLayout.EAST);
        JPanel top = new JPanel(new BorderLayout(0, 6));
        top.setOpaque(false);
        top.add(bar, BorderLayout.NORTH);
        top.add(browseStatus, BorderLayout.SOUTH);
        browse.add(top, BorderLayout.NORTH);
        browseList.setOpaque(false);
        browseList.setLayout(new BoxLayout(browseList, BoxLayout.Y_AXIS));
        browse.add(scroll(browseList), BorderLayout.CENTER);
        modsBody.add(browse, "browse");

        page.add(modsBody, BorderLayout.CENTER);
        return page;
    }

    private void rebuildModsTabs() {
        modsTabs.removeAll();
        modsTabs.add(new Theme.Btn("Zainstalowane", browseTab ? Theme.CARD : Theme.ACCENT, browseTab ? Theme.CARD_HOVER : Theme.ACCENT_HOVER,
                browseTab ? Theme.MUTED : Color.WHITE, 12, 13f, () -> showModsTab(false)));
        modsTabs.add(new Theme.Btn("Przeglądaj Modrinth", browseTab ? Theme.ACCENT : Theme.CARD, browseTab ? Theme.ACCENT_HOVER : Theme.CARD_HOVER,
                browseTab ? Color.WHITE : Theme.MUTED, 12, 13f, () -> showModsTab(true)));
        modsTabs.revalidate();
        modsTabs.repaint();
    }

    private void showModsTab(boolean browse) {
        browseTab = browse;
        rebuildModsTabs();
        modsCards.show(modsBody, browse ? "browse" : "installed");
        if (browse && browseList.getComponentCount() == 0) search(true);
        if (!browse) reloadMods();
    }

    private static JScrollPane scroll(JComponent c) {
        JPanel holder = new JPanel(new BorderLayout());
        holder.setOpaque(false);
        holder.add(c, BorderLayout.NORTH);
        JScrollPane sp = new JScrollPane(holder);
        sp.setOpaque(false);
        sp.getViewport().setOpaque(false);
        sp.setBorder(null);
        sp.getVerticalScrollBar().setUnitIncrement(18);
        return sp;
    }

    private void search(boolean fresh) {
        if (fresh) { browseOffset = 0; browseList.removeAll(); browseList.revalidate(); browseList.repaint(); }
        String q = searchField.getText().trim();
        browseStatus.setForeground(Theme.MUTED);
        browseStatus.setText(q.isEmpty() ? "Najpopularniejsze mody dla Fabric 1.20.2…" : "Szukam „" + q + "”…");
        int offset = browseOffset;
        new Thread(() -> {
            try {
                List<Modrinth.Hit> hits = Modrinth.search(q, offset);
                SwingUtilities.invokeLater(() -> {
                    // usuń stary przycisk "Pokaż więcej"
                    int n = browseList.getComponentCount();
                    if (n > 0 && browseList.getComponent(n - 1) instanceof JPanel last && "more".equals(last.getName())) browseList.remove(n - 1);
                    for (Modrinth.Hit h : hits) { browseList.add(modCard(h)); browseList.add(Box.createVerticalStrut(8)); }
                    browseOffset += hits.size();
                    if (hits.size() == 20) {
                        JPanel more = Theme.row(0, new Theme.Btn("Pokaż więcej", Theme.CARD, Theme.CARD_HOVER, Theme.TEXT, 12, 13f, () -> search(false)));
                        more.setName("more");
                        more.setAlignmentX(LEFT_ALIGNMENT);
                        browseList.add(more);
                    }
                    browseStatus.setText(browseOffset == 0 ? "Nic nie znaleziono dla Fabric 1.20.2." :
                            (q.isEmpty() ? "Najpopularniejsze mody" : "Wyniki dla „" + q + "”") + " · Fabric 1.20.2 · źródło: modrinth.com");
                    browseList.revalidate();
                    browseList.repaint();
                });
            } catch (Exception e) {
                SwingUtilities.invokeLater(() -> {
                    browseStatus.setForeground(Theme.RED);
                    browseStatus.setText("Nie udało się połączyć z Modrinth: " + e.getMessage());
                });
            }
        }, "modrinth-search").start();
    }

    private JComponent modCard(Modrinth.Hit h) {
        Theme.Card c = new Theme.Card(16);
        c.setLayout(new BorderLayout(14, 0));
        c.setAlignmentX(LEFT_ALIGNMENT);
        c.setMaximumSize(new Dimension(Integer.MAX_VALUE, 84));
        c.setPreferredSize(new Dimension(100, 84));
        JComponent icon = new JComponent() {
            @Override public Dimension getPreferredSize() { return new Dimension(52, 52); }
            @Override protected void paintComponent(Graphics g0) {
                Graphics2D g = (Graphics2D) g0.create(); Theme.aa(g);
                int y = (getHeight() - 52) / 2;
                Image img = h.iconUrl() == null ? null : iconCache.get(h.iconUrl());
                g.setClip(new java.awt.geom.RoundRectangle2D.Float(0, y, 52, 52, 14, 14));
                if (img != null) g.drawImage(img, 0, y, 52, 52, null);
                else {
                    g.setColor(Theme.CARD_HOVER); g.fillRect(0, y, 52, 52);
                    g.setColor(Theme.MUTED); g.setFont(Theme.font(Font.BOLD, 20f));
                    String t = h.title().substring(0, 1).toUpperCase();
                    FontMetrics fm = g.getFontMetrics();
                    g.drawString(t, (52 - fm.stringWidth(t)) / 2, y + (52 - fm.getHeight()) / 2 + fm.getAscent());
                }
                g.dispose();
            }
        };
        if (h.iconUrl() != null && !iconCache.containsKey(h.iconUrl())) {
            new Thread(() -> {
                try {
                    BufferedImage img = ImageIO.read(URI.create(h.iconUrl()).toURL());
                    if (img != null) { iconCache.put(h.iconUrl(), img.getScaledInstance(104, 104, Image.SCALE_SMOOTH)); icon.repaint(); }
                } catch (Exception ignored) {}
            }, "icon").start();
        }
        c.add(icon, BorderLayout.WEST);
        JPanel txt = new JPanel();
        txt.setOpaque(false);
        txt.setLayout(new BoxLayout(txt, BoxLayout.Y_AXIS));
        JLabel title = Theme.label("<html><b>" + esc(h.title()) + "</b> <span style='color:#8C8CA0'>od " + esc(h.author())
                + "</span> <span style='color:#5C5C70'>&nbsp;·&nbsp; ⬇ " + Modrinth.formatDownloads(h.downloads()) + "</span></html>",
                Font.PLAIN, 14.5f, Theme.TEXT);
        String d = h.description() == null ? "" : h.description();
        if (d.length() > 120) d = d.substring(0, 117) + "…";
        txt.add(title);
        txt.add(Box.createVerticalStrut(3));
        txt.add(Box.createVerticalGlue());
        txt.add(Theme.label(d, Font.PLAIN, 12.5f, Theme.MUTED));
        txt.add(Box.createVerticalGlue());
        c.add(txt, BorderLayout.CENTER);

        JPanel right = new JPanel(new GridBagLayout());
        right.setOpaque(false);
        if ("P7dR8mSH".equals(h.id())) {
            Theme.Btn b = new Theme.Btn("✓ W paczce", Theme.CARD_HOVER, Theme.CARD_HOVER, Theme.GREEN, 12, 13f, null);
            b.setPreferredSize(new Dimension(122, 36));
            right.add(b);
            c.add(right, BorderLayout.EAST);
            return c;
        }
        boolean inst = Modrinth.isInstalled(h.id());
        Theme.Btn btn = new Theme.Btn(inst ? "Usuń" : "Zainstaluj",
                inst ? Theme.CARD_HOVER : Theme.ACCENT, inst ? Theme.RED : Theme.ACCENT_HOVER, Color.WHITE, 12, 13f, null);
        btn.setPreferredSize(new Dimension(122, 36));
        Runnable[] act = new Runnable[1];
        act[0] = () -> {
            btn.setEnabled(false);
            boolean installedNow = Modrinth.isInstalled(h.id());
            btn.setText(installedNow ? "Usuwam…" : "Instaluję…");
            new Thread(() -> {
                try {
                    if (installedNow) {
                        Modrinth.uninstall(h.id());
                        SwingUtilities.invokeLater(() -> { btn.setText("Zainstaluj"); btn.setColors(Theme.ACCENT, Theme.ACCENT_HOVER); });
                    } else {
                        List<String> files = Modrinth.install(h.id());
                        SwingUtilities.invokeLater(() -> {
                            btn.setText("Usuń");
                            btn.setColors(Theme.CARD_HOVER, Theme.RED);
                            browseStatus.setForeground(Theme.GREEN);
                            browseStatus.setText("Zainstalowano: " + String.join(", ", files));
                        });
                    }
                } catch (Exception e) {
                    SwingUtilities.invokeLater(() -> {
                        btn.setText(installedNow ? "Usuń" : "Zainstaluj");
                        browseStatus.setForeground(Theme.RED);
                        browseStatus.setText(h.title() + ": " + e.getMessage());
                    });
                } finally {
                    SwingUtilities.invokeLater(() -> btn.setEnabled(true));
                }
            }, "modrinth-install").start();
        };
        setAction(btn, act[0]);
        right.add(btn);
        c.add(right, BorderLayout.EAST);
        return c;
    }

    private static void setAction(Theme.Btn b, Runnable r) {
        b.addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent e) { if (b.isEnabled()) r.run(); }
        });
    }

    private static String esc(String s) {
        return s == null ? "" : s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    private void reloadMods() {
        modsList.removeAll();
        Path dir = Dirs.GAME.resolve("mods");
        List<Path> files = new ArrayList<>();
        try {
            Files.createDirectories(dir);
            try (var st = Files.list(dir)) {
                st.filter(p -> p.toString().endsWith(".jar") || p.toString().endsWith(".jar.disabled")).sorted().forEach(files::add);
            }
        } catch (Exception ignored) {}
        if (files.isEmpty()) {
            Theme.Card c = new Theme.Card(16);
            c.setLayout(new BorderLayout());
            c.add(Theme.label("Mody pojawią się po pierwszym kliknięciu GRAJ albo po instalacji z Modrinth.", Font.PLAIN, 13.5f, Theme.MUTED));
            c.setMaximumSize(new Dimension(Integer.MAX_VALUE, 56));
            c.setAlignmentX(LEFT_ALIGNMENT);
            modsList.add(c);
        }
        for (Path f : files) {
            String n = f.getFileName().toString();
            boolean on = n.endsWith(".jar");
            Theme.Card row = new Theme.Card(14);
            row.setLayout(new BorderLayout(12, 0));
            row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 58));
            row.setAlignmentX(LEFT_ALIGNMENT);
            JPanel txt = new JPanel(new GridLayout(2, 1));
            txt.setOpaque(false);
            String pretty = n.replace(".disabled", "").replace(".jar", "");
            txt.add(Theme.label(pretty, Font.BOLD, 14f, on ? Theme.TEXT : Theme.DIM));
            txt.add(Theme.label(Installer.isBundled(n) ? "wbudowany w FajneJava" : "własny mod", Font.PLAIN, 11.5f,
                    Installer.isBundled(n) ? Theme.ACCENT_HOVER : Theme.MUTED));
            row.add(txt, BorderLayout.CENTER);
            JCheckBox cb = Theme.check(on ? "Włączony" : "Wyłączony", on);
            cb.addActionListener(e -> {
                try {
                    Path target = on ? f.resolveSibling(n + ".disabled") : f.resolveSibling(n.replace(".disabled", ""));
                    Files.move(f, target);
                } catch (Exception ex) {
                    JOptionPane.showMessageDialog(this, "Nie można zmienić: " + ex.getMessage());
                }
                reloadMods();
            });
            JPanel actions = Theme.row(8, cb);
            if (!Installer.isBundled(n)) {
                actions.add(new Theme.Btn("Usuń", Theme.CARD_HOVER, Theme.RED, Theme.TEXT, 10, 12.5f, () -> {
                    try {
                        Files.deleteIfExists(f);
                        Modrinth.forgetFile(n);
                    } catch (Exception ex) {
                        JOptionPane.showMessageDialog(this, "Nie można usunąć: " + ex.getMessage());
                    }
                    reloadMods();
                }));
            }
            row.add(actions, BorderLayout.EAST);
            modsList.add(row);
            modsList.add(Box.createVerticalStrut(8));
        }
        modsList.revalidate();
        modsList.repaint();
    }

    // ================================================================= Ustawienia

    private JComponent settingsPage() {
        JPanel page = new JPanel();
        page.setOpaque(false);
        page.setLayout(new BoxLayout(page, BoxLayout.Y_AXIS));
        page.setBorder(new EmptyBorder(26, 28, 22, 28));
        page.add(left(Theme.label("Ustawienia", Font.BOLD, 24f, Theme.TEXT)));
        page.add(Box.createVerticalStrut(18));

        long totalMb = totalMemoryMb();
        int max = (int) Math.max(2048, Math.min(16384, totalMb - 2048));
        Theme.Card ram = new Theme.Card(18);
        ram.setLayout(new BorderLayout(0, 10));
        ram.setMaximumSize(new Dimension(Integer.MAX_VALUE, 120));
        ram.setAlignmentX(LEFT_ALIGNMENT);
        JLabel ramLbl = Theme.label("", Font.BOLD, 15f, Theme.TEXT);
        JSlider slider = new JSlider(1024, max, Math.min(max, Math.max(1024, settings.ramMb)));
        slider.setOpaque(false);
        slider.setMajorTickSpacing(1024);
        slider.setSnapToTicks(false);
        Runnable upd = () -> ramLbl.setText("Pamięć RAM dla gry: " + String.format("%.1f GB", slider.getValue() / 1024.0));
        upd.run();
        slider.addChangeListener(e -> {
            int v = (slider.getValue() / 256) * 256;
            settings.ramMb = v;
            upd.run();
            if (!slider.getValueIsAdjusting()) settings.save();
        });
        ram.add(ramLbl, BorderLayout.NORTH);
        ram.add(slider, BorderLayout.CENTER);
        ram.add(Theme.label("Zalecane 4 GB. Komputer ma " + (totalMb > 0 ? String.format("%.0f GB", totalMb / 1024.0) : "?") + " RAM.",
                Font.PLAIN, 12f, Theme.MUTED), BorderLayout.SOUTH);
        page.add(ram);
        page.add(Box.createVerticalStrut(14));

        Theme.Card opts = new Theme.Card(18);
        opts.setLayout(new GridLayout(3, 1, 0, 6));
        opts.setMaximumSize(new Dimension(Integer.MAX_VALUE, 120));
        opts.setAlignmentX(LEFT_ALIGNMENT);
        JCheckBox c1 = Theme.check("Wejdź od razu na fajnemc.pl po uruchomieniu gry", settings.autoJoin);
        c1.addActionListener(e -> { settings.autoJoin = c1.isSelected(); settings.save(); });
        JCheckBox c2 = Theme.check("Zamknij launcher po uruchomieniu gry", settings.closeOnLaunch);
        c2.addActionListener(e -> { settings.closeOnLaunch = c2.isSelected(); settings.save(); });
        JCheckBox c3 = Theme.check("Pokaż konsolę gry (dla zaawansowanych)", settings.showConsole);
        c3.addActionListener(e -> { settings.showConsole = c3.isSelected(); settings.save(); });
        opts.add(c1); opts.add(c2); opts.add(c3);
        page.add(opts);
        page.add(Box.createVerticalStrut(14));

        page.add(left(Theme.row(10,
                new Theme.Btn("Otwórz folder gry", Theme.CARD, Theme.CARD_HOVER, Theme.TEXT, 12, 13f, () -> openFolder(Dirs.GAME)),
                new Theme.Btn("Napraw instalację", Theme.CARD, Theme.CARD_HOVER, Theme.TEXT, 12, 13f, this::repair))));
        page.add(Box.createVerticalGlue());
        return page;
    }

    private void repair() {
        if (running) return;
        running = true;
        select(0);
        playBtn.setEnabled(false);
        new Thread(() -> {
            try {
                new Installer(this::setStatus, true).install();
                setStatus("Instalacja sprawdzona i naprawiona", 1);
            } catch (Exception e) {
                setStatus("Błąd naprawy: " + e.getMessage(), 0);
            } finally {
                running = false;
                SwingUtilities.invokeLater(() -> playBtn.setEnabled(true));
            }
        }, "repair").start();
    }

    private static long totalMemoryMb() {
        try {
            java.lang.management.OperatingSystemMXBean os = java.lang.management.ManagementFactory.getOperatingSystemMXBean();
            if (os instanceof com.sun.management.OperatingSystemMXBean sun) return sun.getTotalMemorySize() / (1024 * 1024);
        } catch (Throwable ignored) {}
        return -1;
    }

    // ================================================================= Konto

    private void rebuildAccountPage() {
        accountPage.removeAll();
        JPanel page = new JPanel();
        page.setOpaque(false);
        page.setLayout(new BoxLayout(page, BoxLayout.Y_AXIS));
        page.setBorder(new EmptyBorder(26, 28, 22, 28));
        page.add(left(Theme.label("Konto", Font.BOLD, 24f, Theme.TEXT)));
        page.add(Box.createVerticalStrut(18));

        Theme.Card card = new Theme.Card(20);
        card.setLayout(new BorderLayout(18, 0));
        card.setMaximumSize(new Dimension(Integer.MAX_VALUE, 120));
        card.setAlignmentX(LEFT_ALIGNMENT);
        JComponent av = new JComponent() {
            @Override public Dimension getPreferredSize() { return new Dimension(80, 80); }
            @Override protected void paintComponent(Graphics g0) {
                Graphics2D g = (Graphics2D) g0.create(); Theme.aa(g);
                drawAvatar(g, 0, 0, 80);
                g.dispose();
            }
        };
        card.add(av, BorderLayout.WEST);
        JPanel info = new JPanel(new GridLayout(3, 1));
        info.setOpaque(false);
        if (account != null) {
            info.add(Theme.label(account.name, Font.BOLD, 22f, Theme.TEXT));
            info.add(Theme.label("Konto Microsoft  ·  Minecraft: Java Edition", Font.PLAIN, 13f, Theme.GREEN));
            info.add(Theme.label("UUID: " + account.uuid, Font.PLAIN, 11.5f, Theme.DIM));
            card.add(info, BorderLayout.CENTER);
            card.add(new Theme.Btn("Wyloguj", Theme.CARD_HOVER, Theme.RED, Theme.TEXT, 12, 13f, () -> {
                Account.delete();
                account = null;
                refreshAccount();
                rebuildAccountPage();
            }), BorderLayout.EAST);
        } else {
            info.add(Theme.label("Nie jesteś zalogowany", Font.BOLD, 20f, Theme.TEXT));
            info.add(Theme.label("Zaloguj się kontem Microsoft z kupionym Minecraft: Java Edition.", Font.PLAIN, 13f, Theme.MUTED));
            info.add(new JLabel());
            card.add(info, BorderLayout.CENTER);
            JPanel bw = new JPanel(new GridBagLayout());
            bw.setOpaque(false);
            bw.add(new Theme.Btn("Zaloguj przez Microsoft", Theme.ACCENT, Theme.ACCENT_HOVER, Color.WHITE, 12, 14f, () -> {
                Account a = new LoginDialog(this).showAndWait();
                if (a != null) { account = a; refreshAccount(); rebuildAccountPage(); }
            }));
            card.add(bw, BorderLayout.EAST);
        }
        page.add(card);
        page.add(Box.createVerticalStrut(14));
        page.add(left(Theme.label("<html>Dane logowania są zapisane tylko na tym komputerze (" + Dirs.ROOT + ").</html>",
                Font.PLAIN, 12f, Theme.DIM)));
        accountPage.add(page, BorderLayout.NORTH);
        accountPage.revalidate();
        accountPage.repaint();
    }

    private void refreshAccount() {
        hello.setText(account == null ? "Zaloguj się, aby grać" : "Cześć, " + account.name + "!");
        avatar = null;
        chip.repaint();
        if (account != null) {
            String uuid = account.uuid;
            new Thread(() -> {
                try {
                    Image img = ImageIO.read(URI.create("https://mc-heads.net/avatar/" + uuid + "/128").toURL());
                    if (img != null) SwingUtilities.invokeLater(() -> { avatar = img; chip.repaint(); accountPage.repaint(); });
                } catch (Exception ignored) {}
            }, "avatar").start();
        }
    }

    // ================================================================= pomocnicze

    private static JComponent left(JComponent c) { c.setAlignmentX(LEFT_ALIGNMENT); return c; }

    private void openFolder(Path p) {
        try {
            Files.createDirectories(p);
            Desktop.getDesktop().open(p.toFile());
        } catch (Exception e) {
            JOptionPane.showMessageDialog(this, p.toString());
        }
    }

    private static BufferedImage loadImage(String res) {
        try (var in = Main.class.getResourceAsStream(res)) {
            return in == null ? null : ImageIO.read(in);
        } catch (Exception e) {
            return null;
        }
    }

    /** Okno z podglądem logu gry. */
    private static final class ConsoleWindow extends JFrame {
        ConsoleWindow(Path log) {
            super("FajneJava - konsola gry");
            JTextArea ta = new JTextArea();
            ta.setEditable(false);
            ta.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
            ta.setBackground(Theme.BG);
            ta.setForeground(Theme.TEXT);
            add(new JScrollPane(ta));
            setSize(900, 500);
            Timer t = new Timer(1000, e -> {
                try {
                    String s = Files.readString(log, StandardCharsets.UTF_8);
                    if (s.length() != ta.getText().length()) { ta.setText(s); ta.setCaretPosition(s.length()); }
                } catch (Exception ignored) {}
            });
            t.start();
            addWindowListener(new java.awt.event.WindowAdapter() {
                @Override public void windowClosed(java.awt.event.WindowEvent e) { t.stop(); }
            });
            setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        }
    }

    // ================================================================= test CI

    /** Instaluje wszystko i składa polecenie startowe (bez uruchamiania gry). Dla GitHub Actions. */
    private static void selftest() throws Exception {
        Installer.Spec s = new Installer((t, f) -> System.out.printf("[%3.0f%%] %s%n", f * 100, t), false).install();
        Account a = new Account();
        a.name = "SelfTest";
        a.uuid = "00000000-0000-0000-0000-000000000000";
        a.mcToken = "x";
        List<String> cmd = GameLauncher.command(s, a, new Settings());
        System.out.println("Main class: " + s.mainClass);
        System.out.println("Java: " + s.java + " exists=" + Files.exists(s.java));
        System.out.println("Classpath entries: " + s.classpath.size());
        int missing = 0;
        for (Path p : s.classpath) if (!Files.exists(p)) { System.out.println("BRAK: " + p); missing++; }
        System.out.println("Mods: " + String.join(", ", new File(Dirs.GAME.resolve("mods").toString()).list()));
        System.out.println("Command (" + cmd.size() + " args):");
        for (String c : cmd) System.out.println("  " + (c.length() > 160 ? c.substring(0, 160) + "…" : c));
        if (missing > 0 || !Files.exists(s.java) || s.mainClass == null) throw new IllegalStateException("Selftest nieudany");
        // sprawdź, że Java działa
        Process p = new ProcessBuilder(s.java.toString().replace("javaw.exe", "java.exe"), "-version").redirectErrorStream(true).start();
        System.out.println(new String(p.getInputStream().readAllBytes()));
        if (p.waitFor() != 0) throw new IllegalStateException("Java nie działa");
        List<Modrinth.Hit> hits = Modrinth.search("sodium", 0);
        System.out.println("Modrinth: " + hits.size() + " wyników, pierwszy: " + (hits.isEmpty() ? "-" : hits.get(0).title()));
        if (hits.isEmpty()) throw new IllegalStateException("Modrinth nic nie zwrócił");
        List<Modrinth.Hit> popular = Modrinth.search("", 0);
        System.out.println("Popularne: " + popular.stream().limit(5).map(Modrinth.Hit::title).toList());
        System.out.println("Instaluję Mod Menu (wymaga zależności)…");
        List<String> got = Modrinth.install("mOgUt4GM");
        System.out.println("Zainstalowano: " + got);
        for (String g : got) if (!Files.exists(Dirs.GAME.resolve("mods").resolve(g))) throw new IllegalStateException("Brak " + g);
        if (!Modrinth.isInstalled("mOgUt4GM")) throw new IllegalStateException("isInstalled=false");
        Modrinth.uninstall("mOgUt4GM");
        System.out.println("SELFTEST OK");
        Map.of(); // nic
    }
}
