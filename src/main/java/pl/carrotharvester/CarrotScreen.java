package pl.carrotharvester;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;

/** Menu moda (domyślnie klawisz O). */
public class CarrotScreen extends Screen {
    private final CarrotHarvesterClient mod;

    private ButtonWidget toggleButton;
    private ButtonWidget radiusButton;
    private ButtonWidget replantButton;
    private ButtonWidget pickupButton;
    private ButtonWidget hudButton;
    private TextFieldWidget priceField;
    private boolean priceValid = true;

    public CarrotScreen(CarrotHarvesterClient mod) {
        super(Text.literal("Carrot Harvester"));
        this.mod = mod;
    }

    private int top() {
        return Math.max(24, this.height / 2 - 105);
    }

    @Override
    protected void init() {
        CarrotConfig cfg = mod.config;
        int w = 200;
        int x = this.width / 2 - w / 2;
        int y = top();

        toggleButton = addDrawableChild(ButtonWidget.builder(Text.empty(), b -> {
            mod.setEnabled(!mod.isEnabled());
            refreshLabels();
        }).dimensions(x, y, w, 20).build());
        y += 30;

        priceField = new TextFieldWidget(this.textRenderer, x + 120, y, w - 120, 20, Text.literal("Cena"));
        priceField.setMaxLength(12);
        priceField.setText(CarrotHarvesterClient.formatNumber(cfg.pricePerCarrot));
        priceField.setChangedListener(text -> {
            try {
                double value = Double.parseDouble(text.trim().replace(',', '.'));
                priceValid = value >= 0;
                if (priceValid) {
                    cfg.pricePerCarrot = value;
                    cfg.save();
                }
            } catch (NumberFormatException e) {
                priceValid = false;
            }
            priceField.setEditableColor(priceValid ? 0xFFFFFF : 0xFF5555);
        });
        addDrawableChild(priceField);
        y += 24;

        addDrawableChild(ButtonWidget.builder(Text.literal("-"), b -> changeRadius(-2))
                .dimensions(x, y, 20, 20).build());
        radiusButton = addDrawableChild(ButtonWidget.builder(Text.empty(), b -> { })
                .dimensions(x + 22, y, w - 44, 20).build());
        radiusButton.active = false;
        addDrawableChild(ButtonWidget.builder(Text.literal("+"), b -> changeRadius(2))
                .dimensions(x + w - 20, y, 20, 20).build());
        y += 24;

        replantButton = addDrawableChild(ButtonWidget.builder(Text.empty(), b -> {
            cfg.replant = !cfg.replant;
            cfg.save();
            refreshLabels();
        }).dimensions(x, y, w, 20).build());
        y += 24;

        pickupButton = addDrawableChild(ButtonWidget.builder(Text.empty(), b -> {
            cfg.pickupDrops = !cfg.pickupDrops;
            cfg.save();
            refreshLabels();
        }).dimensions(x, y, w, 20).build());
        y += 24;

        hudButton = addDrawableChild(ButtonWidget.builder(Text.empty(), b -> {
            cfg.showHud = !cfg.showHud;
            cfg.save();
            refreshLabels();
        }).dimensions(x, y, w, 20).build());
        y += 28;

        addDrawableChild(ButtonWidget.builder(Text.literal("§cResetuj statystyki"), b -> mod.resetStats())
                .dimensions(x, y, w / 2 - 2, 20).build());
        addDrawableChild(ButtonWidget.builder(Text.literal("Gotowe"), b -> close())
                .dimensions(x + w / 2 + 2, y, w / 2 - 2, 20).build());

        refreshLabels();
    }

    private void changeRadius(int delta) {
        CarrotConfig cfg = mod.config;
        cfg.searchRadius = Math.max(4, Math.min(32, cfg.searchRadius + delta));
        cfg.save();
        refreshLabels();
    }

    private void refreshLabels() {
        CarrotConfig cfg = mod.config;
        toggleButton.setMessage(Text.literal(mod.isEnabled() ? "Zbieranie: §aWŁĄCZONE" : "Zbieranie: §cWYŁĄCZONE"));
        radiusButton.setMessage(Text.literal("Zasięg szukania: " + cfg.searchRadius + " bloków"));
        replantButton.setMessage(Text.literal("Sadź z powrotem: " + onOff(cfg.replant)));
        pickupButton.setMessage(Text.literal("Podnoś marchewki: " + onOff(cfg.pickupDrops)));
        hudButton.setMessage(Text.literal("Panel z zyskiem: " + onOff(cfg.showHud)));
    }

    private static String onOff(boolean value) {
        return value ? "§aTAK" : "§cNIE";
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        this.renderBackground(context, mouseX, mouseY, delta);
        super.render(context, mouseX, mouseY, delta);

        int x = this.width / 2 - 100;
        int y = top();
        context.drawCenteredTextWithShadow(this.textRenderer, this.title, this.width / 2, y - 14, 0xFFAA00);
        context.drawTextWithShadow(this.textRenderer, Text.literal("Cena za marchewkę:"), x, y + 30 + 6,
                priceValid ? 0xFFFFFF : 0xFF5555);

        int statsY = y + 30 + 24 * 4 + 28 + 26;
        for (String line : mod.statsLines()) {
            context.drawCenteredTextWithShadow(this.textRenderer, Text.literal(line), this.width / 2, statsY, 0xFFFFFF);
            statsY += 10;
        }
    }

    @Override
    public boolean shouldPause() {
        return false;
    }
}
