package pl.melonfarmer;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.minecraft.block.Blocks;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.AxeItem;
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
 * Melon Farmer: gdy jest włączony (klawisz K), podchodzi do widocznych arbuzów, niszczy je,
 * podnosi plastry i liczy zysk. Klawisz O otwiera menu z ustawieniami.
 */
public class MelonFarmerClient implements ClientModInitializer {

    private static final int SEARCH_HEIGHT = 4;
    /** Z jakiej odległości (od oczu do środka bloku) niszczymy arbuza. */
    private static final double BREAK_DISTANCE = 4.0;
    private static final double PICKUP_RADIUS = 6.0;
    private static final int STUCK_TICKS = 60;
    /** Maksymalny czas niszczenia jednego arbuza (bez siekiery to ok. 1,5 s). */
    private static final int MAX_BREAK_TICKS = 20 * 5;
    private static final int BLACKLIST_TICKS = 20 * 30;

    private KeyBinding toggleKey;
    private KeyBinding guiKey;

    public MelonConfig config;

    private boolean enabled = false;
    private long tickCounter = 0;

    private BlockPos target = null;
    private int breakingTicks = 0;

    private Object walkTarget = null;
    private double lastDistance = Double.MAX_VALUE;
    private int ticksWithoutProgress = 0;

    private final Map<BlockPos, Long> blacklistBlocks = new HashMap<>();
    private final Map<Integer, Long> blacklistItems = new HashMap<>();

    // --- Statystyki ---
    private long slicesCollected = 0;
    private long melonsBroken = 0;
    private long activeTicks = 0;
    private int lastSliceCount = -1;

    @Override
    public void onInitializeClient() {
        config = MelonConfig.load();

        toggleKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.melonfarmer.toggle", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_K, "category.melonfarmer"));
        guiKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.melonfarmer.gui", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_O, "category.melonfarmer"));

        ClientTickEvents.END_CLIENT_TICK.register(this::onTick);
        HudRenderCallback.EVENT.register(this::renderHud);
    }

    // ------------------------------------------------------------------ API dla GUI

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean value) {
        enabled = value;
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player != null) {
            client.player.sendMessage(Text.literal("Melon Farmer: " + (enabled ? "§aWŁĄCZONY" : "§cWYŁĄCZONY")), true);
        }
        if (!enabled) {
            stopAll(client);
        }
    }

    public void resetStats() {
        slicesCollected = 0;
        melonsBroken = 0;
        activeTicks = 0;
    }

    public List<String> statsLines() {
        double profit = slicesCollected * config.pricePerSlice;
        double hours = activeTicks / 20.0 / 3600.0;
        double perHour = hours > 0 ? profit / hours : 0;
        long seconds = activeTicks / 20;
        String time = String.format(Locale.ROOT, "%d:%02d:%02d", seconds / 3600, (seconds / 60) % 60, seconds % 60);
        return List.of(
                "§aMelon Farmer " + (enabled ? "§a[WŁ]" : "§c[WYŁ]"),
                "§fZebrane arbuzy: §e" + melonsBroken,
                "§fPlastry: §e" + slicesCollected,
                "§fZysk: §6" + formatNumber(profit),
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
        if (client.currentScreen instanceof MelonScreen) return;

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
                client.setScreen(new MelonScreen(this));
            }
        }

        if (player == null || world == null || client.interactionManager == null) {
            lastSliceCount = -1;
            return;
        }

        countSlices(player);

        if (!enabled) return;
        activeTicks++;

        if (client.currentScreen != null) {
            stopAll(client);
            return;
        }

        blacklistBlocks.values().removeIf(until -> until < tickCounter);
        blacklistItems.values().removeIf(until -> until < tickCounter);

        // Arbuz, który niszczyliśmy, zniknął = zebrany.
        if (target != null && !world.getBlockState(target).isOf(Blocks.MELON)) {
            melonsBroken++;
            target = null;
        }

        // 1. Podnieś plastry leżące na ziemi.
        if (config.pickupDrops) {
            ItemEntity drop = findNearestDrop(player, world);
            if (drop != null) {
                if (target != null) {
                    client.interactionManager.cancelBlockBreaking();
                    target = null;
                }
                Vec3d dropPos = drop.getPos();
                lookAt(player, dropPos);
                if (!walkTowards(client, player, drop.getId(), dropPos)) {
                    blacklistItems.put(drop.getId(), tickCounter + BLACKLIST_TICKS);
                }
                return;
            }
        }

        // 2. Znajdź i zniszcz arbuza.
        if (target == null) {
            target = findNearestVisibleMelon(player, world);
            breakingTicks = 0;
            if (target == null) {
                stopWalking(client);
                walkTarget = null;
                return;
            }
        }

        Vec3d center = Vec3d.ofCenter(target);
        double distance = player.getEyePos().distanceTo(center);
        lookAt(player, center);

        if (distance <= BREAK_DISTANCE) {
            stopWalking(client);
            walkTarget = null;
            if (config.autoAxe) {
                selectAxe(player.getInventory());
            }
            Direction side = visibleSide(player, world, target);
            client.interactionManager.updateBlockBreakingProgress(target, side);
            player.swingHand(Hand.MAIN_HAND);
            if (++breakingTicks > MAX_BREAK_TICKS) {
                client.interactionManager.cancelBlockBreaking();
                blacklistBlocks.put(target, tickCounter + BLACKLIST_TICKS);
                target = null;
            }
            return;
        }

        if (!walkTowards(client, player, target, center)) {
            blacklistBlocks.put(target, tickCounter + BLACKLIST_TICKS);
            target = null;
        }
    }

    /** Liczy, ile plastrów arbuza przybyło w ekwipunku od ostatniego ticka. */
    private void countSlices(ClientPlayerEntity player) {
        PlayerInventory inv = player.getInventory();
        int count = 0;
        for (int i = 0; i < inv.size(); i++) {
            ItemStack stack = inv.getStack(i);
            if (stack.isOf(Items.MELON_SLICE)) count += stack.getCount();
        }
        if (enabled && lastSliceCount >= 0 && count > lastSliceCount) {
            slicesCollected += count - lastSliceCount;
        }
        lastSliceCount = count;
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

    private ItemEntity findNearestDrop(ClientPlayerEntity player, ClientWorld world) {
        List<ItemEntity> drops = world.getEntitiesByClass(
                ItemEntity.class,
                player.getBoundingBox().expand(PICKUP_RADIUS, 2.0, PICKUP_RADIUS),
                e -> e.isAlive()
                        && e.getStack().isOf(Items.MELON_SLICE)
                        && !blacklistItems.containsKey(e.getId())
                        && raycast(player, world, e.getPos().add(0, 0.25, 0)).getType() == HitResult.Type.MISS);
        return drops.stream()
                .min(Comparator.comparingDouble(e -> e.squaredDistanceTo(player)))
                .orElse(null);
    }

    private BlockPos findNearestVisibleMelon(ClientPlayerEntity player, ClientWorld world) {
        int r = config.searchRadius;
        BlockPos center = player.getBlockPos();
        BlockPos best = null;
        double bestDist = Double.MAX_VALUE;

        for (BlockPos pos : BlockPos.iterate(
                center.add(-r, -SEARCH_HEIGHT, -r),
                center.add(r, SEARCH_HEIGHT, r))) {
            if (blacklistBlocks.containsKey(pos)) continue;
            if (!world.getBlockState(pos).isOf(Blocks.MELON)) continue;

            double dist = player.getEyePos().squaredDistanceTo(Vec3d.ofCenter(pos));
            if (dist >= bestDist) continue;
            BlockHitResult hit = raycast(player, world, Vec3d.ofCenter(pos));
            if (hit.getType() != HitResult.Type.BLOCK || !hit.getBlockPos().equals(pos)) continue;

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

    private void stopAll(MinecraftClient client) {
        stopWalking(client);
        if (target != null && client.interactionManager != null) {
            client.interactionManager.cancelBlockBreaking();
        }
        target = null;
        walkTarget = null;
    }

    private static void stopWalking(MinecraftClient client) {
        client.options.forwardKey.setPressed(false);
    }
}
