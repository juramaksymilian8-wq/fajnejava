package pl.farmhelper;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.text.Text;

import java.util.function.DoubleConsumer;

/** Menu moda (domyślnie klawisz O). */
public class FarmScreen extends Screen {
    private static final int W = 310;
    private static final int COL = 153;

    private final FarmHelperClient mod;

    private ButtonWidget toggleButton;
    private ButtonWidget carrotsButton;
    private ButtonWidget melonsButton;
    private ButtonWidget radiusButton;
    private ButtonWidget replantButton;
    private ButtonWidget axeButton;
    private ButtonWidget pickupButton;
    private ButtonWidget hudButton;
    private TextFieldWidget carrotPriceField;
    private TextFieldWidget slicePriceField;

    public FarmScreen(FarmHelperClient mod) {
        super(Text.literal("Farm Helper"));
        this.mod = mod;
    }

    private int left() {
        return this.width / 2 - W / 2;
    }

    private int top() {
        return Math.max(20, this.height / 2 - 118);
    }

    @Override
    protected void init() {
        FarmConfig cfg = mod.config;
        int x = left();
        int x2 = x + W - COL;
        int y = top();

        toggleButton = addDrawableChild(ButtonWidget.builder(Text.empty(), b -> {
            mod.setEnabled(!mod.isEnabled());
            refreshLabels();
        }).dimensions(x, y, W, 20).build());
        y += 26;

        carrotsButton = addDrawableChild(toggle(x, y, () -> cfg.harvestCarrots = !cfg.harvestCarrots));
        melonsButton = addDrawableChild(toggle(x2, y, () -> cfg.harvestMelons = !cfg.harvestMelons));
        y += 24;

        carrotPriceField = priceField(x + 80, y, cfg.pricePerCarrot, v -> cfg.pricePerCarrot = v);
        slicePriceField = priceField(x2 + 80, y, cfg.pricePerSlice, v -> cfg.pricePerSlice = v);
        y += 24;

        addDrawableChild(ButtonWidget.builder(Text.literal("-"), b -> changeRadius(-2))
                .dimensions(x, y, 20, 20).build());
        radiusButton = addDrawableChild(ButtonWidget.builder(Text.empty(), b -> { })
                .dimensions(x + 22, y, W - 44, 20).build());
        radiusButton.active = false;
        addDrawableChild(ButtonWidget.builder(Text.literal("+"), b -> changeRadius(2))
                .dimensions(x + W - 20, y, 20, 20).build());
        y += 24;

        replantButton = addDrawableChild(toggle(x, y, () -> cfg.replant = !cfg.replant));
        axeButton = addDrawableChild(toggle(x2, y, () -> cfg.autoAxe = !cfg.autoAxe));
        y += 24;

        pickupButton = addDrawableChild(toggle(x, y, () -> cfg.pickupDrops = !cfg.pickupDrops));
        hudButton = addDrawableChild(toggle(x2, y, () -> cfg.showHud = !cfg.showHud));
        y += 28;

        addDrawableChild(ButtonWidget.builder(Text.literal("§cResetuj statystyki"), b -> mod.resetStats())
                .dimensions(x, y, COL, 20).build());
        addDrawableChild(ButtonWidget.builder(Text.literal("Gotowe"), b -> close())
                .dimensions(x2, y, COL, 20).build());

        refreshLabels();
    }

    private ButtonWidget toggle(int x, int y, Runnable flip) {
        return ButtonWidget.builder(Text.empty(), b -> {
            flip.run();
            mod.config.save();
            refreshLabels();
        }).dimensions(x, y, COL, 20).build();
    }

    private TextFieldWidget priceField(int x, int y, double initial, DoubleConsumer setter) {
        TextFieldWidget field = new TextFieldWidget(this.textRenderer, x, y, COL - 80, 20, Text.literal("Cena"));
        field.setMaxLength(12);
        field.setText(FarmHelperClient.formatNumber(initial));
        field.setChangedListener(text -> {
            boolean valid;
            try {
                double value = Double.parseDouble(text.trim().replace(',', '.'));
                valid = value >= 0;
                if (valid) {
                    setter.accept(value);
                    mod.config.save();
                }
            } catch (NumberFormatException e) {
                valid = false;
            }
            field.setEditableColor(valid ? 0xFFFFFF : 0xFF5555);
        });
        return addDrawableChild(field);
    }

    private void changeRadius(int delta) {
        FarmConfig cfg = mod.config;
        cfg.searchRadius = Math.max(4, Math.min(32, cfg.searchRadius + delta));
        cfg.save();
        refreshLabels();
    }

    private void refreshLabels() {
        FarmConfig cfg = mod.config;
        toggleButton.setMessage(Text.literal(mod.isEnabled() ? "Zbieranie: §aWŁĄCZONE" : "Zbieranie: §cWYŁĄCZONE"));
        carrotsButton.setMessage(Text.literal("Marchewki: " + onOff(cfg.harvestCarrots)));
        melonsButton.setMessage(Text.literal("Arbuzy: " + onOff(cfg.harvestMelons)));
        radiusButton.setMessage(Text.literal("Zasięg szukania: " + cfg.searchRadius + " bloków"));
        replantButton.setMessage(Text.literal("Sadź marchewki: " + onOff(cfg.replant)));
        axeButton.setMessage(Text.literal("Auto siekiera: " + onOff(cfg.autoAxe)));
        pickupButton.setMessage(Text.literal("Podnoś plony: " + onOff(cfg.pickupDrops)));
        hudButton.setMessage(Text.literal("Panel z zyskiem: " + onOff(cfg.showHud)));
    }

    private static String onOff(boolean value) {
        return value ? "§aTAK" : "§cNIE";
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        this.renderBackground(context, mouseX, mouseY, delta);
        super.render(context, mouseX, mouseY, delta);

        int x = left();
        int x2 = x + W - COL;
        int y = top();
        context.drawCenteredTextWithShadow(this.textRenderer, this.title, this.width / 2, y - 13, 0x55FF55);

        int priceY = y + 26 + 24 + 6;
        context.drawTextWithShadow(this.textRenderer, Text.literal("Marchewka $:"), x, priceY, 0xFFFFFF);
        context.drawTextWithShadow(this.textRenderer, Text.literal("Plaster $:"), x2, priceY, 0xFFFFFF);

        int statsY = y + 26 + 24 * 4 + 28 + 26;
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
