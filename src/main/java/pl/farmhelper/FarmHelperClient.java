package pl.farmhelper;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.CropBlock;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.AxeItem;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.text.Text;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;
import org.lwjgl.glfw.GLFW;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Farm Helper (MC 1.20.2): gdy jest włączony (klawisz K), podchodzi do widocznych dojrzałych
 * marchewek i arbuzów, zbiera je, sadzi nowe marchewki, podnosi plony i liczy zysk.
 * Klawisz O otwiera menu z ustawieniami.
 */
public class FarmHelperClient implements ClientModInitializer {

    private static final int SEARCH_HEIGHT = 4;
    /** Odległość (od oczu do środka bloku), z której zbieramy marchewkę. */
    private static final double CARROT_REACH = 3.5;
    /** Odległość, z której niszczymy arbuza. */
    private static final double MELON_REACH = 4.0;
    private static final double PICKUP_RADIUS = 6.0;
    private static final int STUCK_TICKS = 60;
    /** Maksymalny czas niszczenia jednego arbuza (bez siekiery to ok. 1,5 s). */
    private static final int MAX_BREAK_TICKS = 20 * 5;
    private static final int BLACKLIST_TICKS = 20 * 30;
    private static final int REPLANT_TIMEOUT = 20;

    private KeyBinding toggleKey;
    private KeyBinding guiKey;

    public FarmConfig config;

    private boolean enabled = false;
    private long tickCounter = 0;

    private BlockPos target = null;
    private boolean targetIsMelon = false;
    private int breakingTicks = 0;

    private BlockPos replantPos = null;
    private int replantTicks = 0;
    private boolean warnedNoCarrots = false;

    private Object walkTarget = null;
    private double lastDistance = Double.MAX_VALUE;
    private int ticksWithoutProgress = 0;

    private final Map<BlockPos, Long> blacklistBlocks = new HashMap<>();
    private final Map<Integer, Long> blacklistItems = new HashMap<>();

    // --- Statystyki ---
    private long carrotsCollected = 0;
    private long carrotsPlanted = 0;
    private long carrotCropsHarvested = 0;
    private long slicesCollected = 0;
    private long melonsBroken = 0;
    private long activeTicks = 0;
    private int lastCarrotCount = -1;
    private int lastSliceCount = -1;

    @Override
    public void onInitializeClient() {
        config = FarmConfig.load();

        toggleKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.farmhelper.toggle", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_K, "category.farmhelper"));
        guiKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.farmhelper.gui", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_O, "category.farmhelper"));

        ClientTickEvents.END_CLIENT_TICK.register(this::onTick);
        HudRenderCallback.EVENT.register(this::renderHud);
    }

    // ------------------------------------------------------------------ API dla GUI

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean value) {
        enabled = value;
        warnedNoCarrots = false;
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player != null) {
            client.player.sendMessage(Text.literal("Farm Helper: " + (enabled ? "§aWŁĄCZONY" : "§cWYŁĄCZONY")), true);
        }
        if (!enabled) {
            stopAll(client);
        }
    }

    public void resetStats() {
        carrotsCollected = 0;
        carrotsPlanted = 0;
        carrotCropsHarvested = 0;
        slicesCollected = 0;
        melonsBroken = 0;
        activeTicks = 0;
    }

    public List<String> statsLines() {
        // Marchewki liczymy na czysto: zebrane minus te, które poszły z powrotem do ziemi.
        double carrotProfit = (carrotsCollected - carrotsPlanted) * config.pricePerCarrot;
        double melonProfit = slicesCollected * config.pricePerSlice;
        double profit = carrotProfit + melonProfit;
        double hours = activeTicks / 20.0 / 3600.0;
        double perHour = hours > 0 ? profit / hours : 0;
        long seconds = activeTicks / 20;
        String time = String.format(Locale.ROOT, "%d:%02d:%02d", seconds / 3600, (seconds / 60) % 60, seconds % 60);
        return List.of(
                "§aFarm Helper " + (enabled ? "§a[WŁ]" : "§c[WYŁ]"),
                "§6Marchewki: §e" + carrotsCollected + " §7(posadzone: " + carrotsPlanted + ") §f= §6" + formatNumber(carrotProfit),
                "§aArbuzy: §e" + melonsBroken + " §7(plastry: " + slicesCollected + ") §f= §6" + formatNumber(melonProfit),
                "§fZysk razem: §6" + formatNumber(profit),
                "§fZysk/godz.: §6" + formatNumber(perHour),
                "§fCzas: §7" + time
        );
    }

    public static String formatNumber(double value) {
        if (value == Math.rint(value) && Math.abs(value) < 1e15) {
            return String.format(Locale.ROOT, "%,d", (long) value).replace(',', ' ');
        }
        return String.format(Locale.ROOT, "%,.2f", value).replace(',', ' ');
    }

    // ------------------------------------------------------------------ HUD

    private void renderHud(DrawContext context, float tickDelta) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (!config.showHud || client.options.hudHidden || client.player == null) return;
        if (client.currentScreen instanceof FarmScreen) return;

        List<String> lines = statsLines();
        int width = 0;
        for (String line : lines) {
            width = Math.max(width, client.textRenderer.getWidth(line));
        }
        int x = 4;
        int y = 4;
        context.fill(x - 2, y - 2, x + width + 2, y + lines.size() * 10, 0x90000000);
        for (String line : lines) {
            context.drawTextWithShadow(client.textRenderer, Text.literal(line), x, y, 0xFFFFFF);
            y += 10;
        }
    }

    // ------------------------------------------------------------------ Logika

    private void onTick(MinecraftClient client) {
        tickCounter++;
        ClientPlayerEntity player = client.player;
        ClientWorld world = client.world;

        while (toggleKey.wasPressed()) {
            setEnabled(!enabled);
        }
        while (guiKey.wasPressed()) {
            if (client.currentScreen == null) {
                client.setScreen(new FarmScreen(this));
            }
        }

        if (player == null || world == null || client.interactionManager == null) {
            lastCarrotCount = -1;
            lastSliceCount = -1;
            return;
        }

        countItems(player);

        if (!enabled) return;
        activeTicks++;

        if (client.currentScreen != null) {
            stopWalking(client);
            return;
        }

        blacklistBlocks.values().removeIf(until -> until < tickCounter);
        blacklistItems.values().removeIf(until -> until < tickCounter);

        // Arbuz, który niszczyliśmy, zniknął = zebrany.
        if (target != null && targetIsMelon && !world.getBlockState(target).isOf(Blocks.MELON)) {
            melonsBroken++;
            target = null;
        }

        // 1. Posadź marchewkę tam, gdzie właśnie zebraliśmy.
        if (replantPos != null) {
            stopWalking(client);
            handleReplant(client, player, world);
            return;
        }

        // 2. Podnieś plony leżące na ziemi.
        if (config.pickupDrops) {
            ItemEntity drop = findNearestDrop(player, world);
            if (drop != null) {
                clearTarget(client);
                Vec3d dropPos = drop.getPos();
                lookAt(player, dropPos);
                if (!walkTowards(client, player, drop.getId(), dropPos)) {
                    blacklistItems.put(drop.getId(), tickCounter + BLACKLIST_TICKS);
                }
                return;
            }
        }

        // 3. Znajdź marchewkę albo arbuza.
        if (target != null && !isWanted(world.getBlockState(target))) {
            clearTarget(client);
        }
        if (target == null) {
            target = findNearestVisibleTarget(player, world);
            breakingTicks = 0;
            if (target == null) {
                stopWalking(client);
                walkTarget = null;
                return;
            }
            targetIsMelon = world.getBlockState(target).isOf(Blocks.MELON);
        }

        Vec3d center = Vec3d.ofCenter(target);
        double distance = player.getEyePos().distanceTo(center);
        lookAt(player, center);

        if (distance <= (targetIsMelon ? MELON_REACH : CARROT_REACH)) {
            stopWalking(client);
            walkTarget = null;
            if (targetIsMelon) {
                breakMelon(client, player, world);
            } else {
                harvestCarrot(client, player);
            }
            return;
        }

        if (!walkTowards(client, player, target, center)) {
            blacklistBlocks.put(target, tickCounter + BLACKLIST_TICKS);
            clearTarget(client);
        }
    }

    private void harvestCarrot(MinecraftClient client, ClientPlayerEntity player) {
        client.interactionManager.attackBlock(target, Direction.UP);
        player.swingHand(Hand.MAIN_HAND);
        carrotCropsHarvested++;
        if (config.replant) {
            replantPos = target;
            replantTicks = 0;
        }
        target = null;
    }

    private void breakMelon(MinecraftClient client, ClientPlayerEntity player, ClientWorld world) {
        if (config.autoAxe) {
            selectAxe(player.getInventory());
        }
        client.interactionManager.updateBlockBreakingProgress(target, visibleSide(player, world, target));
        player.swingHand(Hand.MAIN_HAND);
        if (++breakingTicks > MAX_BREAK_TICKS) {
            blacklistBlocks.put(target, tickCounter + BLACKLIST_TICKS);
            clearTarget(client);
        }
    }

    private void handleReplant(MinecraftClient client, ClientPlayerEntity player, ClientWorld world) {
        BlockPos farmland = replantPos.down();

        if (!world.getBlockState(farmland).isOf(Blocks.FARMLAND)) {
            replantPos = null;
            return;
        }
        if (!world.getBlockState(replantPos).isAir()) {
            if (++replantTicks > REPLANT_TIMEOUT) {
                replantPos = null;
            }
            return;
        }

        int slot = findInHotbar(player.getInventory(), Items.CARROT);
        if (slot < 0) {
            if (!warnedNoCarrots) {
                player.sendMessage(Text.literal("§eBrak marchewek na pasku szybkiego wyboru – nie mogę sadzić."), true);
                warnedNoCarrots = true;
            }
            replantPos = null;
            return;
        }
        warnedNoCarrots = false;
        player.getInventory().selectedSlot = slot;

        Vec3d hitPos = Vec3d.ofCenter(farmland).add(0, 0.5, 0);
        lookAt(player, hitPos);
        BlockHitResult hit = new BlockHitResult(hitPos, Direction.UP, farmland, false);
        if (client.interactionManager.interactBlock(player, Hand.MAIN_HAND, hit).isAccepted()) {
            carrotsPlanted++;
        }
        player.swingHand(Hand.MAIN_HAND);
        replantPos = null;
    }

    /** Liczy, ile marchewek i plastrów arbuza przybyło w ekwipunku od ostatniego ticka. */
    private void countItems(ClientPlayerEntity player) {
        PlayerInventory inv = player.getInventory();
        int carrots = 0;
        int slices = 0;
        for (int i = 0; i < inv.size(); i++) {
            ItemStack stack = inv.getStack(i);
            if (stack.isOf(Items.CARROT)) carrots += stack.getCount();
            else if (stack.isOf(Items.MELON_SLICE)) slices += stack.getCount();
        }
        if (enabled && lastCarrotCount >= 0 && carrots > lastCarrotCount) {
            carrotsCollected += carrots - lastCarrotCount;
        }
        if (enabled && lastSliceCount >= 0 && slices > lastSliceCount) {
            slicesCollected += slices - lastSliceCount;
        }
        lastCarrotCount = carrots;
        lastSliceCount = slices;
    }

    private static int findInHotbar(PlayerInventory inventory, Item item) {
        if (inventory.getStack(inventory.selectedSlot).isOf(item)) {
            return inventory.selectedSlot;
        }
        for (int i = 0; i < PlayerInventory.getHotbarSize(); i++) {
            if (inventory.getStack(i).isOf(item)) {
                return i;
            }
        }
        return -1;
    }

    private static void selectAxe(PlayerInventory inventory) {
        if (inventory.getStack(inventory.selectedSlot).getItem() instanceof AxeItem) return;
        for (int i = 0; i < PlayerInventory.getHotbarSize(); i++) {
            if (inventory.getStack(i).getItem() instanceof AxeItem) {
                inventory.selectedSlot = i;
                return;
            }
        }
    }

    private boolean walkTowards(MinecraftClient client, ClientPlayerEntity player, Object id, Vec3d point) {
        if (!id.equals(walkTarget)) {
            walkTarget = id;
            lastDistance = Double.MAX_VALUE;
            ticksWithoutProgress = 0;
        }

        client.options.forwardKey.setPressed(true);
        if (player.horizontalCollision && player.isOnGround()) {
            player.jump();
        }

        double distance = player.getPos().distanceTo(point);
        if (distance < lastDistance - 0.05) {
            lastDistance = distance;
            ticksWithoutProgress = 0;
        } else if (++ticksWithoutProgress > STUCK_TICKS) {
            stopWalking(client);
            walkTarget = null;
            return false;
        }
        return true;
    }

    private boolean isWanted(BlockState state) {
        if (config.harvestMelons && state.isOf(Blocks.MELON)) return true;
        return config.harvestCarrots
                && state.isOf(Blocks.CARROTS)
                && state.getBlock() instanceof CropBlock crop
                && crop.isMature(state);
    }

    private ItemEntity findNearestDrop(ClientPlayerEntity player, ClientWorld world) {
        List<ItemEntity> drops = world.getEntitiesByClass(
                ItemEntity.class,
                player.getBoundingBox().expand(PICKUP_RADIUS, 2.0, PICKUP_RADIUS),
                e -> e.isAlive()
                        && ((config.harvestCarrots && e.getStack().isOf(Items.CARROT))
                            || (config.harvestMelons && e.getStack().isOf(Items.MELON_SLICE)))
                        && !blacklistItems.containsKey(e.getId())
                        && raycast(player, world, e.getPos().add(0, 0.25, 0)).getType() == HitResult.Type.MISS);
        return drops.stream()
                .min(Comparator.comparingDouble(e -> e.squaredDistanceTo(player)))
                .orElse(null);
    }

    private BlockPos findNearestVisibleTarget(ClientPlayerEntity player, ClientWorld world) {
        if (!config.harvestCarrots && !config.harvestMelons) return null;

        int r = config.searchRadius;
        BlockPos center = player.getBlockPos();
        BlockPos best = null;
        double bestDist = Double.MAX_VALUE;

        for (BlockPos pos : BlockPos.iterate(
                center.add(-r, -SEARCH_HEIGHT, -r),
                center.add(r, SEARCH_HEIGHT, r))) {
            if (blacklistBlocks.containsKey(pos)) continue;
            if (!isWanted(world.getBlockState(pos))) continue;

            double dist = player.getEyePos().squaredDistanceTo(Vec3d.ofCenter(pos));
            if (dist >= bestDist) continue;
            BlockHitResult hit = raycast(player, world, Vec3d.ofCenter(pos));
            // Marchewki nie mają kolizji, więc promień przez nie przechodzi (MISS).
            if (hit.getType() != HitResult.Type.MISS && !hit.getBlockPos().equals(pos)) continue;

            bestDist = dist;
            best = pos.toImmutable();
        }
        return best;
    }

    private static Direction visibleSide(ClientPlayerEntity player, ClientWorld world, BlockPos pos) {
        BlockHitResult hit = raycast(player, world, Vec3d.ofCenter(pos));
        if (hit.getType() == HitResult.Type.BLOCK && hit.getBlockPos().equals(pos)) {
            return hit.getSide();
        }
        return Direction.UP;
    }

    private static BlockHitResult raycast(ClientPlayerEntity player, ClientWorld world, Vec3d point) {
        return world.raycast(new RaycastContext(
                player.getEyePos(), point,
                RaycastContext.ShapeType.COLLIDER,
                RaycastContext.FluidHandling.NONE,
                player));
    }

    private static void lookAt(ClientPlayerEntity player, Vec3d point) {
        Vec3d eyes = player.getEyePos();
        double dx = point.x - eyes.x;
        double dy = point.y - eyes.y;
        double dz = point.z - eyes.z;
        double horizontal = Math.sqrt(dx * dx + dz * dz);

        float yaw = (float) (MathHelper.atan2(dz, dx) * (180.0 / Math.PI)) - 90.0f;
        float pitch = (float) -(MathHelper.atan2(dy, horizontal) * (180.0 / Math.PI));

        player.setYaw(yaw);
        player.setHeadYaw(yaw);
        player.setPitch(MathHelper.clamp(pitch, -90.0f, 90.0f));
    }

    private void clearTarget(MinecraftClient client) {
        if (target != null && targetIsMelon && client.interactionManager != null) {
            client.interactionManager.cancelBlockBreaking();
        }
        target = null;
    }

    private void stopAll(MinecraftClient client) {
        stopWalking(client);
        clearTarget(client);
        replantPos = null;
        walkTarget = null;
    }

    private static void stopWalking(MinecraftClient client) {
        client.options.forwardKey.setPressed(false);
    }
}
