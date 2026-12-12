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

import java.util.HashMap;
import java.util.Map;

/**
 * Gdy mod jest włączony (klawisz K), gracz szuka dojrzałych marchewek w zasięgu wzroku,
 * podchodzi do najbliższej i ją niszczy (zbiera).
 */
public class CarrotHarvesterClient implements ClientModInitializer {

    /** Jak daleko (w poziomie) szukamy marchewek. */
    private static final int SEARCH_RADIUS = 16;
    /** Jak daleko w pionie szukamy marchewek. */
    private static final int SEARCH_HEIGHT = 4;
    /** Z jakiej odległości (od oczu do środka bloku) niszczymy marchewkę. */
    private static final double BREAK_DISTANCE = 3.5;
    /** Po ilu tickach bez postępu uznajemy, że utknęliśmy (20 ticków = 1 s). */
    private static final int STUCK_TICKS = 60;
    /** Na ile ticków ignorujemy marchewkę, do której nie dało się dojść. */
    private static final int BLACKLIST_TICKS = 20 * 30;

    private static KeyBinding toggleKey;

    private boolean enabled = false;
    private BlockPos target = null;
    private int ticksWithoutProgress = 0;
    private double lastDistance = Double.MAX_VALUE;
    private long tickCounter = 0;
    private final Map<BlockPos, Long> blacklist = new HashMap<>();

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
            }
        }

        if (!enabled || player == null || world == null || client.interactionManager == null) {
            return;
        }
        // Nie ruszaj się, gdy otwarte jest jakieś menu / ekwipunek / czat.
        if (client.currentScreen != null) {
            stopWalking(client);
            return;
        }

        blacklist.values().removeIf(until -> until < tickCounter);

        // Sprawdź, czy aktualny cel nadal jest dojrzałą marchewką.
        if (target != null && !isMatureCarrot(world.getBlockState(target))) {
            target = null;
        }
        if (target == null) {
            target = findNearestVisibleCarrot(player, world);
            ticksWithoutProgress = 0;
            lastDistance = Double.MAX_VALUE;
            if (target == null) {
                stopWalking(client);
                return;
            }
        }

        Vec3d eyes = player.getEyePos();
        Vec3d targetCenter = Vec3d.ofCenter(target);
        double distance = eyes.distanceTo(targetCenter);

        lookAt(player, targetCenter);

        if (distance <= BREAK_DISTANCE) {
            // Jesteśmy blisko – stój i niszcz marchewkę.
            stopWalking(client);
            client.interactionManager.attackBlock(target, Direction.UP);
            player.swingHand(Hand.MAIN_HAND);
            return;
        }

        // Idź w stronę marchewki.
        client.options.forwardKey.setPressed(true);
        if (player.horizontalCollision && player.isOnGround()) {
            player.jump();
        }

        // Wykrywanie utknięcia.
        if (distance < lastDistance - 0.05) {
            lastDistance = distance;
            ticksWithoutProgress = 0;
        } else if (++ticksWithoutProgress > STUCK_TICKS) {
            blacklist.put(target.toImmutable(), tickCounter + BLACKLIST_TICKS);
            target = null;
            stopWalking(client);
        }
    }

    private static boolean isMatureCarrot(BlockState state) {
        return state.isOf(Blocks.CARROTS)
                && state.getBlock() instanceof CropBlock crop
                && crop.isMature(state);
    }

    private BlockPos findNearestVisibleCarrot(ClientPlayerEntity player, ClientWorld world) {
        BlockPos center = player.getBlockPos();
        BlockPos best = null;
        double bestDist = Double.MAX_VALUE;

        for (BlockPos pos : BlockPos.iterate(
                center.add(-SEARCH_RADIUS, -SEARCH_HEIGHT, -SEARCH_RADIUS),
                center.add(SEARCH_RADIUS, SEARCH_HEIGHT, SEARCH_RADIUS))) {
            if (blacklist.containsKey(pos)) continue;
            if (!isMatureCarrot(world.getBlockState(pos))) continue;

            double dist = player.getEyePos().squaredDistanceTo(Vec3d.ofCenter(pos));
            if (dist >= bestDist) continue;
            if (!canSee(player, world, pos)) continue;

            bestDist = dist;
            best = pos.toImmutable();
        }
        return best;
    }

    /** "Widzi" = nic stałego nie zasłania linii od oczu gracza do marchewki. */
    private static boolean canSee(ClientPlayerEntity player, ClientWorld world, BlockPos pos) {
        Vec3d eyes = player.getEyePos();
        Vec3d targetCenter = Vec3d.ofCenter(pos);
        BlockHitResult hit = world.raycast(new RaycastContext(
                eyes, targetCenter,
                RaycastContext.ShapeType.COLLIDER,
                RaycastContext.FluidHandling.NONE,
                player));
        return hit.getType() == HitResult.Type.MISS || hit.getBlockPos().equals(pos);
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
