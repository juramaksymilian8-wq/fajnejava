package pl.carrotharvester;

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
 * Carrot Harvester (MC 1.20.2): gdy jest włączony (klawisz K), podchodzi do widocznych
 * dojrzałych marchewek, zbiera je, sadzi nowe, podnosi plony i liczy zysk.
 * Klawisz O otwiera menu z ustawieniami.
 */
public class CarrotHarvesterClient implements ClientModInitializer {

    private static final int SEARCH_HEIGHT = 4;
    /** Z jakiej odległości (od oczu do środka bloku) niszczymy marchewkę. */
    private static final double BREAK_DISTANCE = 3.5;
    private static final double PICKUP_RADIUS = 6.0;
    private static final int STUCK_TICKS = 60;
    private static final int BLACKLIST_TICKS = 20 * 30;
    private static final int REPLANT_TIMEOUT = 20;

    private KeyBinding toggleKey;
    private KeyBinding guiKey;

    public CarrotConfig config;

    private boolean enabled = false;
    private long tickCounter = 0;

    private BlockPos target = null;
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
    private long cropsHarvested = 0;
    private long activeTicks = 0;
    private int lastCarrotCount = -1;

    @Override
    public void onInitializeClient() {
        config = CarrotConfig.load();

        toggleKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.carrotharvester.toggle", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_K, "category.carrotharvester"));
        guiKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.carrotharvester.gui", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_O, "category.carrotharvester"));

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
            client.player.sendMessage(Text.literal("Carrot Harvester: " + (enabled ? "§aWŁĄCZONY" : "§cWYŁĄCZONY")), true);
        }
        if (!enabled) {
            stopAll(client);
        }
    }

    public void resetStats() {
        carrotsCollected = 0;
        carrotsPlanted = 0;
        cropsHarvested = 0;
        activeTicks = 0;
    }

    public List<String> statsLines() {
        // Zysk liczymy na czysto: zebrane minus te, które poszły z powrotem do ziemi.
        long net = carrotsCollected - carrotsPlanted;
        double profit = net * config.pricePerCarrot;
        double hours = activeTicks / 20.0 / 3600.0;
        double perHour = hours > 0 ? profit / hours : 0;
        long seconds = activeTicks / 20;
        String time = String.format(Locale.ROOT, "%d:%02d:%02d", seconds / 3600, (seconds / 60) % 60, seconds % 60);
        return List.of(
                "§6Carrot Harvester " + (enabled ? "§a[WŁ]" : "§c[WYŁ]"),
                "§fZebrane krzaki: §e" + cropsHarvested,
                "§fMarchewki: §e" + carrotsCollected + " §7(posadzone: " + carrotsPlanted + ")",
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
        if (client.currentScreen instanceof CarrotScreen) return;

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
                client.setScreen(new CarrotScreen(this));
            }
        }

        if (player == null || world == null || client.interactionManager == null) {
            lastCarrotCount = -1;
            return;
        }

        countCarrots(player);

        if (!enabled) return;
        activeTicks++;

        if (client.currentScreen != null) {
            stopWalking(client);
            return;
        }

        blacklistBlocks.values().removeIf(until -> until < tickCounter);
        blacklistItems.values().removeIf(until -> until < tickCounter);

        // 1. Posadź marchewkę tam, gdzie właśnie zebraliśmy.
        if (replantPos != null) {
            stopWalking(client);
            handleReplant(client, player, world);
            return;
        }

        // 2. Podnieś marchewki leżące na ziemi.
        if (config.pickupDrops) {
            ItemEntity drop = findNearestDrop(player, world);
            if (drop != null) {
                target = null;
                Vec3d dropPos = drop.getPos();
                lookAt(player, dropPos);
                if (!walkTowards(client, player, drop.getId(), dropPos)) {
                    blacklistItems.put(drop.getId(), tickCounter + BLACKLIST_TICKS);
                }
                return;
            }
        }

        // 3. Znajdź dojrzałą marchewkę i ją zbierz.
        if (target != null && !isMatureCarrot(world.getBlockState(target))) {
            target = null;
        }
        if (target == null) {
            target = findNearestVisibleCarrot(player, world);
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
            client.interactionManager.attackBlock(target, Direction.UP);
            player.swingHand(Hand.MAIN_HAND);
            cropsHarvested++;
            if (config.replant) {
                replantPos = target;
                replantTicks = 0;
            }
            target = null;
            walkTarget = null;
            return;
        }

        if (!walkTowards(client, player, target, center)) {
            blacklistBlocks.put(target, tickCounter + BLACKLIST_TICKS);
            target = null;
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

        int slot = findCarrotInHotbar(player.getInventory());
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

    /** Liczy, ile marchewek przybyło w ekwipunku od ostatniego ticka. */
    private void countCarrots(ClientPlayerEntity player) {
        PlayerInventory inv = player.getInventory();
        int count = 0;
        for (int i = 0; i < inv.size(); i++) {
            ItemStack stack = inv.getStack(i);
            if (stack.isOf(Items.CARROT)) count += stack.getCount();
        }
        if (enabled && lastCarrotCount >= 0 && count > lastCarrotCount) {
            carrotsCollected += count - lastCarrotCount;
        }
        lastCarrotCount = count;
    }

    private static int findCarrotInHotbar(PlayerInventory inventory) {
        if (inventory.getStack(inventory.selectedSlot).isOf(Items.CARROT)) {
            return inventory.selectedSlot;
        }
        for (int i = 0; i < PlayerInventory.getHotbarSize(); i++) {
            if (inventory.getStack(i).isOf(Items.CARROT)) {
                return i;
            }
        }
        return -1;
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

    private static boolean isMatureCarrot(BlockState state) {
        return state.isOf(Blocks.CARROTS)
                && state.getBlock() instanceof CropBlock crop
                && crop.isMature(state);
    }

    private ItemEntity findNearestDrop(ClientPlayerEntity player, ClientWorld world) {
        List<ItemEntity> drops = world.getEntitiesByClass(
                ItemEntity.class,
                player.getBoundingBox().expand(PICKUP_RADIUS, 2.0, PICKUP_RADIUS),
                e -> e.isAlive()
                        && e.getStack().isOf(Items.CARROT)
                        && !blacklistItems.containsKey(e.getId())
                        && raycast(player, world, e.getPos().add(0, 0.25, 0)).getType() == HitResult.Type.MISS);
        return drops.stream()
                .min(Comparator.comparingDouble(e -> e.squaredDistanceTo(player)))
                .orElse(null);
    }

    private BlockPos findNearestVisibleCarrot(ClientPlayerEntity player, ClientWorld world) {
        int r = config.searchRadius;
        BlockPos center = player.getBlockPos();
        BlockPos best = null;
        double bestDist = Double.MAX_VALUE;

        for (BlockPos pos : BlockPos.iterate(
                center.add(-r, -SEARCH_HEIGHT, -r),
                center.add(r, SEARCH_HEIGHT, r))) {
            if (blacklistBlocks.containsKey(pos)) continue;
            if (!isMatureCarrot(world.getBlockState(pos))) continue;

            double dist = player.getEyePos().squaredDistanceTo(Vec3d.ofCenter(pos));
            if (dist >= bestDist) continue;
            BlockHitResult hit = raycast(player, world, Vec3d.ofCenter(pos));
            if (hit.getType() != HitResult.Type.MISS && !hit.getBlockPos().equals(pos)) continue;

            bestDist = dist;
            best = pos.toImmutable();
        }
        return best;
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
        target = null;
        replantPos = null;
        walkTarget = null;
    }

    private static void stopWalking(MinecraftClient client) {
        client.options.forwardKey.setPressed(false);
    }
}
