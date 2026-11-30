package pl.fajnejava;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;

/** Kolory i małe komponenty w stylu FajneJava. */
public final class Theme {
    public static final Color BG = new Color(0x0E0E13), SIDEBAR = new Color(0x13131A), CARD = new Color(0x1B1B24),
            CARD_HOVER = new Color(0x242431), BORDER = new Color(0x2A2A38), ACCENT = new Color(0x8B5CF6),
            ACCENT_HOVER = new Color(0xA27BFF), ACCENT_DARK = new Color(0x6D28D9), GREEN = new Color(0x22C55E),
            RED = new Color(0xEF4444), TEXT = new Color(0xF1F1F5), MUTED = new Color(0x8C8CA0), DIM = new Color(0x5C5C70);

    private Theme() {}

    public static Font font(int style, float size) {
        Font base = UIManager.getFont("Label.font");
        if (base == null) base = new Font("SansSerif", Font.PLAIN, 13);
        return base.deriveFont(style, size);
    }

    public static JLabel label(String t, int style, float size, Color c) {
        JLabel l = new JLabel(t);
        l.setFont(font(style, size));
        l.setForeground(c);
        return l;
    }

    public static void aa(Graphics2D g) {
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
    }

    /** Zaokrąglony panel-karta. */
    public static class Card extends JPanel {
        private final int arc;
        private Color fill = CARD;
        public Card(int arc) { this.arc = arc; setOpaque(false); setBorder(new EmptyBorder(14, 16, 14, 16)); }
        public Card fill(Color c) { fill = c; return this; }
        @Override protected void paintComponent(Graphics g0) {
            Graphics2D g = (Graphics2D) g0.create(); aa(g);
            g.setColor(fill);
            g.fillRoundRect(0, 0, getWidth(), getHeight(), arc, arc);
            g.dispose();
            super.paintComponent(g0);
        }
    }

    /** Płaski przycisk z płynnym podświetleniem. */
    public static class Btn extends JComponent {
        private String text;
        private Color base, hover, fg;
        private final int arc;
        private float h = 0f;
        private boolean over;
        private Runnable action;
        private final Timer anim;
        private float fontSize;

        public Btn(String text, Color base, Color hover, Color fg, int arc, float fontSize, Runnable action) {
            this.text = text; this.base = base; this.hover = hover; this.fg = fg; this.arc = arc; this.action = action;
            this.fontSize = fontSize;
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setFont(font(Font.BOLD, fontSize));
            anim = new Timer(16, e -> {
                float t = over && isEnabled() ? 1f : 0f;
                h += (t - h) * 0.25f;
                if (Math.abs(t - h) < 0.01f) { h = t; ((Timer) e.getSource()).stop(); }
                repaint();
            });
            addMouseListener(new MouseAdapter() {
                @Override public void mouseEntered(MouseEvent e) { over = true; anim.start(); }
                @Override public void mouseExited(MouseEvent e) { over = false; anim.start(); }
                @Override public void mouseClicked(MouseEvent e) { if (isEnabled() && Btn.this.action != null) Btn.this.action.run(); }
            });
        }
        public void setText(String t) { text = t; repaint(); }
        public void setColors(Color base, Color hover) { this.base = base; this.hover = hover; repaint(); }
        @Override public Dimension getPreferredSize() {
            FontMetrics fm = getFontMetrics(getFont());
            return new Dimension(fm.stringWidth(text) + 36, (int) (fontSize * 2.6f));
        }
        @Override protected void paintComponent(Graphics g0) {
            Graphics2D g = (Graphics2D) g0.create(); aa(g);
            Color c = isEnabled() ? mix(base, hover, h) : new Color(0x2E2E3A);
            g.setColor(c);
            g.fillRoundRect(0, 0, getWidth(), getHeight(), arc, arc);
            g.setFont(getFont());
            g.setColor(isEnabled() ? fg : DIM);
            FontMetrics fm = g.getFontMetrics();
            g.drawString(text, (getWidth() - fm.stringWidth(text)) / 2, (getHeight() - fm.getHeight()) / 2 + fm.getAscent());
            g.dispose();
        }
    }

    public static Color mix(Color a, Color b, float t) {
        t = Math.max(0, Math.min(1, t));
        return new Color((int) (a.getRed() + (b.getRed() - a.getRed()) * t), (int) (a.getGreen() + (b.getGreen() - a.getGreen()) * t),
                (int) (a.getBlue() + (b.getBlue() - a.getBlue()) * t), (int) (a.getAlpha() + (b.getAlpha() - a.getAlpha()) * t));
    }

    public static JPanel row(int gap, Component... cs) {
        JPanel p = new JPanel(new FlowLayout(FlowLayout.LEFT, gap, 0));
        p.setOpaque(false);
        for (Component c : cs) p.add(c);
        return p;
    }

    public static JCheckBox check(String t, boolean v) {
        JCheckBox c = new JCheckBox(t, v);
        c.setOpaque(false);
        c.setForeground(TEXT);
        c.setFont(font(Font.PLAIN, 13.5f));
        c.setFocusPainted(false);
        return c;
    }
}
