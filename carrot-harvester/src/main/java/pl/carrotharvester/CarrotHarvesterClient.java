package pl.carrotharvester;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.CropBlock;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.player.PlayerInventory;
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
import java.util.Map;

/**
 * Gdy mod jest włączony (klawisz K), gracz:
 * 1. szuka dojrzałych marchewek w zasięgu wzroku, podchodzi do najbliższej i ją niszczy,
 * 2. od razu sadzi w tym miejscu nową marchewkę (jeśli ma marchewki na pasku szybkiego wyboru),
 * 3. podnosi marchewki, które wypadły na ziemię.
 */
public class CarrotHarvesterClient implements ClientModInitializer {

    /** Jak daleko (w poziomie) szukamy marchewek. */
    private static final int SEARCH_RADIUS = 16;
    /** Jak daleko w pionie szukamy marchewek. */
    private static final int SEARCH_HEIGHT = 4;
    /** Z jakiej odległości (od oczu do środka bloku) niszczymy marchewkę. */
    private static final double BREAK_DISTANCE = 3.5;
    /** Jak daleko szukamy wypadniętych marchewek do podniesienia. */
    private static final double PICKUP_RADIUS = 6.0;
    /** Po ilu tickach bez postępu uznajemy, że utknęliśmy (20 ticków = 1 s). */
    private static final int STUCK_TICKS = 60;
    /** Na ile ticków ignorujemy cel, do którego nie dało się dojść. */
    private static final int BLACKLIST_TICKS = 20 * 30;
    /** Ile ticków czekamy, aż zebrana marchewka zniknie, zanim zrezygnujemy z sadzenia. */
    private static final int REPLANT_TIMEOUT = 20;

    private static KeyBinding toggleKey;

    private boolean enabled = false;
    private long tickCounter = 0;

    /** Marchewka, którą idziemy zebrać. */
    private BlockPos target = null;
    /** Miejsce, gdzie właśnie zebraliśmy marchewkę i trzeba posadzić nową. */
    private BlockPos replantPos = null;
    private int replantTicks = 0;
    private boolean warnedNoCarrots = false;

    /** Wykrywanie utknięcia – wspólne dla chodzenia do marchewek i do przedmiotów. */
    private Object walkTarget = null;
    private double lastDistance = Double.MAX_VALUE;
    private int ticksWithoutProgress = 0;

    private final Map<BlockPos, Long> blacklistBlocks = new HashMap<>();
    private final Map<Integer, Long> blacklistItems = new HashMap<>();

    @Override
    public void onInitializeClient() {
        toggleKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.carrotharvester.toggle",
                InputUtil.Type.KEYSYM,
                GLFW.GLFW_KEY_K,
                "category.carrotharvester"
        ));

        ClientTickEvents.END_CLIENT_TICK.register(this::onTick);
    }

    private void onTick(MinecraftClient client) {
        tickCounter++;
        ClientPlayerEntity player = client.player;
        ClientWorld world = client.world;

        while (toggleKey.wasPressed()) {
            enabled = !enabled;
            if (player != null) {
                player.sendMessage(Text.literal("Zbieranie marchewek: " + (enabled ? "§aWŁĄCZONE" : "§cWYŁĄCZONE")), true);
            }
            if (!enabled) {
                stopWalking(client);
                target = null;
                replantPos = null;
                walkTarget = null;
            }
            warnedNoCarrots = false;
        }

        if (!enabled || player == null || world == null || client.interactionManager == null) {
            return;
        }
        // Nie ruszaj się, gdy otwarte jest jakieś menu / ekwipunek / czat.
        if (client.currentScreen != null) {
            stopWalking(client);
            return;
        }

        blacklistBlocks.values().removeIf(until -> until < tickCounter);
        blacklistItems.values().removeIf(until -> until < tickCounter);

        // 1. Najpierw posadź marchewkę tam, gdzie właśnie zebraliśmy.
        if (replantPos != null) {
            stopWalking(client);
            handleReplant(client, player, world);
            return;
        }

        // 2. Podnieś marchewki leżące na ziemi w pobliżu.
        ItemEntity drop = findNearestCarrotDrop(player, world);
        if (drop != null) {
            target = null;
            Vec3d dropPos = drop.getPos();
            lookAt(player, dropPos);
            if (!walkTowards(client, player, drop.getId(), dropPos)) {
                blacklistItems.put(drop.getId(), tickCounter + BLACKLIST_TICKS);
            }
            return;
        }

        // 3. Szukaj dojrzałych marchewek i je zbieraj.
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

        Vec3d targetCenter = Vec3d.ofCenter(target);
        double distance = player.getEyePos().distanceTo(targetCenter);
        lookAt(player, targetCenter);

        if (distance <= BREAK_DISTANCE) {
            // Jesteśmy blisko – stój, zniszcz marchewkę i zaplanuj sadzenie.
            stopWalking(client);
            client.interactionManager.attackBlock(target, Direction.UP);
            player.swingHand(Hand.MAIN_HAND);
            replantPos = target;
            replantTicks = 0;
            target = null;
            walkTarget = null;
            return;
        }

        if (!walkTowards(client, player, target, targetCenter)) {
            blacklistBlocks.put(target, tickCounter + BLACKLIST_TICKS);
            target = null;
        }
    }

    /** Sadzi marchewkę na ziemi uprawnej pod {@link #replantPos}. */
    private void handleReplant(MinecraftClient client, ClientPlayerEntity player, ClientWorld world) {
        BlockPos farmland = replantPos.down();

        // Ziemia uprawna mogła zostać zniszczona – wtedy nie ma gdzie sadzić.
        if (!world.getBlockState(farmland).isOf(Blocks.FARMLAND)) {
            replantPos = null;
            return;
        }
        // Czekaj, aż marchewka zniknie po zniszczeniu.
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
        // interactBlock sam wysyła serwerowi informację o zmienionym slocie.
        client.interactionManager.interactBlock(player, Hand.MAIN_HAND, hit);
        player.swingHand(Hand.MAIN_HAND);
        replantPos = null;
    }

    /** Zwraca numer slotu (0-8) z marchewkami; najpierw sprawdza aktualnie trzymany. */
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

    /**
     * Idzie w stronę punktu. Zwraca false, jeśli od dłuższego czasu nie zbliżamy się
     * do celu (utknęliśmy) – wtedy cel należy pominąć.
     */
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

    private ItemEntity findNearestCarrotDrop(ClientPlayerEntity player, ClientWorld world) {
        List<ItemEntity> drops = world.getEntitiesByClass(
                ItemEntity.class,
                player.getBoundingBox().expand(PICKUP_RADIUS, 2.0, PICKUP_RADIUS),
                e -> e.isAlive()
                        && e.getStack().isOf(Items.CARROT)
                        && !blacklistItems.containsKey(e.getId())
                        && canSee(player, world, e.getPos().add(0, 0.25, 0), null));
        return drops.stream()
                .min(Comparator.comparingDouble(e -> e.squaredDistanceTo(player)))
                .orElse(null);
    }

    private BlockPos findNearestVisibleCarrot(ClientPlayerEntity player, ClientWorld world) {
        BlockPos center = player.getBlockPos();
        BlockPos best = null;
        double bestDist = Double.MAX_VALUE;

        for (BlockPos pos : BlockPos.iterate(
                center.add(-SEARCH_RADIUS, -SEARCH_HEIGHT, -SEARCH_RADIUS),
                center.add(SEARCH_RADIUS, SEARCH_HEIGHT, SEARCH_RADIUS))) {
            if (blacklistBlocks.containsKey(pos)) continue;
            if (!isMatureCarrot(world.getBlockState(pos))) continue;

            double dist = player.getEyePos().squaredDistanceTo(Vec3d.ofCenter(pos));
            if (dist >= bestDist) continue;
            if (!canSee(player, world, Vec3d.ofCenter(pos), pos)) continue;

            bestDist = dist;
            best = pos.toImmutable();
        }
        return best;
    }

    /** "Widzi" = nic stałego nie zasłania linii od oczu gracza do punktu. */
    private static boolean canSee(ClientPlayerEntity player, ClientWorld world, Vec3d point, BlockPos targetBlock) {
        BlockHitResult hit = world.raycast(new RaycastContext(
                player.getEyePos(), point,
                RaycastContext.ShapeType.COLLIDER,
                RaycastContext.FluidHandling.NONE,
                player));
        return hit.getType() == HitResult.Type.MISS
                || (targetBlock != null && hit.getBlockPos().equals(targetBlock));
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

    private static void stopWalking(MinecraftClient client) {
        client.options.forwardKey.setPressed(false);
    }
}
