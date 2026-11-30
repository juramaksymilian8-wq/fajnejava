package pl.fajnejava;

import javax.imageio.ImageIO;
import javax.swing.*;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.net.URI;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** Przeglądarka Modrinth (mody / modpacki / shadery) z przyciskiem Zainstaluj. */
public final class BrowsePanel extends JPanel {
    private static final Map<String, Image> ICONS = new ConcurrentHashMap<>();

    private final Modrinth.Type type;
    private final Supplier<Instance> instance;
    private final Consumer<Instance> onPackInstalled;
    private final JPanel list = new JPanel();
    private final JTextField field = new JTextField();
    private final JLabel status = Theme.label(" ", Font.PLAIN, 12.5f, Theme.MUTED);
    private int offset;
    private boolean loaded;

    public BrowsePanel(Modrinth.Type type, String placeholder, Supplier<Instance> instance, Consumer<Instance> onPackInstalled) {
        super(new BorderLayout(0, 10));
        this.type = type;
        this.instance = instance;
        this.onPackInstalled = onPackInstalled;
        setOpaque(false);
        JPanel bar = new JPanel(new BorderLayout(8, 0));
        bar.setOpaque(false);
        field.putClientProperty("JTextField.placeholderText", placeholder);
        field.putClientProperty("JTextField.showClearButton", true);
        field.setPreferredSize(new Dimension(0, 36));
        field.addActionListener(e -> search(true));
        bar.add(field, BorderLayout.CENTER);
        bar.add(new Theme.Btn("Szukaj", Theme.ACCENT, Theme.ACCENT_HOVER, Color.WHITE, 12, 13.5f, () -> search(true)), BorderLayout.EAST);
        JPanel top = new JPanel(new BorderLayout(0, 6));
        top.setOpaque(false);
        top.add(bar, BorderLayout.NORTH);
        top.add(status, BorderLayout.SOUTH);
        add(top, BorderLayout.NORTH);
        list.setOpaque(false);
        list.setLayout(new BoxLayout(list, BoxLayout.Y_AXIS));
        add(Main.scroll(list), BorderLayout.CENTER);
    }

    /** Ładuje listę przy pierwszym pokazaniu albo po zmianie wersji. */
    public void ensureLoaded(boolean force) {
        if (!loaded || force) { loaded = true; search(true); }
    }

    private String mc() { return type == Modrinth.Type.MODPACK ? null : instance.get().mc; }

    private void msg(String t, Color c) { status.setForeground(c); status.setText(t); }

    public void search(boolean fresh) {
        if (fresh) { offset = 0; list.removeAll(); list.revalidate(); list.repaint(); }
        String q = field.getText().trim();
        String mc = mc();
        msg("Szukam…", Theme.MUTED);
        int off = offset;
        new Thread(() -> {
            try {
                Instance in = instance.get();
                if (type != Modrinth.Type.MODPACK && !in.modded()) {
                    SwingUtilities.invokeLater(() -> msg("Wersja „" + in.name + "” jest bez modów (vanilla). Utwórz wersję z Fabric na ekranie Graj.", Theme.MUTED));
                    return;
                }
                if (type == Modrinth.Type.SHADER && !"fabric".equals(in.loader)) {
                    SwingUtilities.invokeLater(() -> msg("Shadery (Iris) działają z Fabric 1.16+. Wybierz nowszą wersję gry.", Theme.MUTED));
                    return;
                }
                List<Modrinth.Hit> hits = Modrinth.search(type, q, mc, type == Modrinth.Type.MODPACK ? null : in.modrinthLoader(), off);
                SwingUtilities.invokeLater(() -> {
                    int n = list.getComponentCount();
                    if (n > 0 && list.getComponent(n - 1) instanceof JPanel last && "more".equals(last.getName())) list.remove(n - 1);
                    for (Modrinth.Hit h : hits) { list.add(card(h)); list.add(Box.createVerticalStrut(8)); }
                    offset += hits.size();
                    if (hits.size() == 20) {
                        JPanel more = Theme.row(0, new Theme.Btn("Pokaż więcej", Theme.CARD, Theme.CARD_HOVER, Theme.TEXT, 12, 13f, () -> search(false)));
                        more.setName("more");
                        more.setAlignmentX(LEFT_ALIGNMENT);
                        list.add(more);
                    }
                    String where = mc == null ? "Fabric" : Instance.loaderLabel(in.loader) + " " + mc + " (" + in.name + ")";
                    msg(offset == 0 ? "Nic nie znaleziono dla " + where + "." :
                            (q.isEmpty() ? "Najpopularniejsze" : "Wyniki dla „" + q + "”") + " · " + where + " · modrinth.com", Theme.MUTED);
                    list.revalidate();
                    list.repaint();
                });
            } catch (Exception e) {
                SwingUtilities.invokeLater(() -> msg("Nie udało się połączyć z Modrinth: " + e.getMessage(), Theme.RED));
            }
        }, "modrinth-search").start();
    }

    private JComponent card(Modrinth.Hit h) {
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
                Image img = h.iconUrl() == null ? null : ICONS.get(h.iconUrl());
                g.setClip(new java.awt.geom.RoundRectangle2D.Float(0, y, 52, 52, 14, 14));
                if (img != null) g.drawImage(img, 0, y, 52, 52, null);
                else {
                    g.setColor(Theme.CARD_HOVER); g.fillRect(0, y, 52, 52);
                    g.setColor(Theme.MUTED); g.setFont(Theme.font(Font.BOLD, 20f));
                    String t = h.title().isEmpty() ? "?" : h.title().substring(0, 1).toUpperCase();
                    FontMetrics fm = g.getFontMetrics();
                    g.drawString(t, (52 - fm.stringWidth(t)) / 2, y + (52 - fm.getHeight()) / 2 + fm.getAscent());
                }
                g.dispose();
            }
        };
        if (h.iconUrl() != null && !ICONS.containsKey(h.iconUrl())) {
            new Thread(() -> {
                try {
                    BufferedImage img = ImageIO.read(URI.create(h.iconUrl()).toURL());
                    if (img != null) { ICONS.put(h.iconUrl(), img.getScaledInstance(104, 104, Image.SCALE_SMOOTH)); icon.repaint(); }
                } catch (Exception ignored) {}
            }, "icon").start();
        }
        c.add(icon, BorderLayout.WEST);
        JPanel txt = new JPanel();
        txt.setOpaque(false);
        txt.setLayout(new BoxLayout(txt, BoxLayout.Y_AXIS));
        txt.add(Theme.label("<html><b>" + esc(h.title()) + "</b> <span style='color:#8C8CA0'>od " + esc(h.author())
                + "</span> <span style='color:#5C5C70'>&nbsp;·&nbsp; ⬇ " + Modrinth.formatDownloads(h.downloads()) + "</span></html>",
                Font.PLAIN, 14.5f, Theme.TEXT));
        String d = h.description() == null ? "" : h.description();
        if (d.length() > 120) d = d.substring(0, 117) + "…";
        txt.add(Box.createVerticalGlue());
        txt.add(Theme.label(d, Font.PLAIN, 12.5f, Theme.MUTED));
        txt.add(Box.createVerticalGlue());
        c.add(txt, BorderLayout.CENTER);

        JPanel right = new JPanel(new GridBagLayout());
        right.setOpaque(false);
        c.add(right, BorderLayout.EAST);
        Instance inst = instance.get();
        if (type == Modrinth.Type.MOD && Modrinth.FABRIC_API.equals(h.id()) && inst.bundled) {
            Theme.Btn b = new Theme.Btn("✓ W paczce", Theme.CARD_HOVER, Theme.CARD_HOVER, Theme.GREEN, 12, 13f, null);
            b.setPreferredSize(new Dimension(128, 36));
            right.add(b);
            return c;
        }
        boolean inst0 = type != Modrinth.Type.MODPACK && Modrinth.isInstalled(inst, h.id());
        Theme.Btn btn = new Theme.Btn(inst0 ? "Usuń" : "Zainstaluj", inst0 ? Theme.CARD_HOVER : Theme.ACCENT,
                inst0 ? Theme.RED : Theme.ACCENT_HOVER, Color.WHITE, 12, 13f, null);
        btn.setPreferredSize(new Dimension(128, 36));
        btn.addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent e) { if (btn.isEnabled()) act(h, btn); }
        });
        right.add(btn);
        return c;
    }

    private void act(Modrinth.Hit h, Theme.Btn btn) {
        Instance inst = instance.get();
        boolean installed = type != Modrinth.Type.MODPACK && Modrinth.isInstalled(inst, h.id());
        btn.setEnabled(false);
        btn.setText(installed ? "Usuwam…" : "Instaluję…");
        new Thread(() -> {
            try {
                if (installed) {
                    Modrinth.uninstall(inst, h.id());
                    SwingUtilities.invokeLater(() -> { btn.setText("Zainstaluj"); btn.setColors(Theme.ACCENT, Theme.ACCENT_HOVER); msg("Usunięto " + h.title() + ".", Theme.MUTED); });
                } else if (type == Modrinth.Type.MODPACK) {
                    Instance created = Modrinth.installModpack(h.id(), h.title(),
                            (t, f) -> SwingUtilities.invokeLater(() -> { btn.setText((int) (f * 100) + "%"); msg(t, Theme.MUTED); }));
                    SwingUtilities.invokeLater(() -> {
                        btn.setText("✓ Gotowe");
                        msg("Zainstalowano modpack „" + h.title() + "” (Minecraft " + created.mc + "). Wybierz go na ekranie Graj.", Theme.GREEN);
                        if (onPackInstalled != null) onPackInstalled.accept(created);
                    });
                } else {
                    List<String> files = type == Modrinth.Type.SHADER ? Modrinth.installShader(inst, h.id()) : Modrinth.install(inst, h.id());
                    SwingUtilities.invokeLater(() -> {
                        btn.setText("Usuń");
                        btn.setColors(Theme.CARD_HOVER, Theme.RED);
                        msg("Zainstalowano: " + String.join(", ", files)
                                + (type == Modrinth.Type.SHADER ? " · W grze: Opcje → Wideo → Shadery" : ""), Theme.GREEN);
                    });
                }
            } catch (Exception e) {
                SwingUtilities.invokeLater(() -> {
                    btn.setText(installed ? "Usuń" : "Zainstaluj");
                    msg(h.title() + ": " + e.getMessage(), Theme.RED);
                });
            } finally {
                SwingUtilities.invokeLater(() -> btn.setEnabled(true));
            }
        }, "modrinth-install").start();
    }

    private static String esc(String s) {
        return s == null ? "" : s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }
}
