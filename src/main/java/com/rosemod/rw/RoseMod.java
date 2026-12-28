// ============================================================
// RoseMod — AutoCrystal + KillAura + ESP для ReallyWorld
// Minecraft Java 1.21.x (Fabric client mod)
// Один файл, всё внутри. Java 21.
// ============================================================

package com.rosemod.rw;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferRenderer;
import com.mojang.blaze3d.vertex.Tessellator;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexFormats;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.block.Blocks;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.GameRenderer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.Items;
import net.minecraft.network.packet.c2s.play.PlayerMoveC2SPacket;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class RoseMod implements ClientModInitializer {

    public static final MinecraftClient mc = MinecraftClient.getInstance();

    // ---------- КОНФИГ ----------
    public static boolean autoCrystal = true;
    public static boolean killAura    = true;
    public static boolean esp         = true;

    public static double crystalRange = 4.5;
    public static double attackRange  = 3.0;
    public static double espRange     = 64.0;

    public static long placeDelay  = 80;
    public static long breakDelay  = 120;
    public static long attackDelay = 90;

    public static final Set<UUID> targets = ConcurrentHashMap.newKeySet();

    private static long lastPlace = 0, lastBreak = 0, lastAttack = 0;

    @id86240433 (@Override)
    public void onInitializeClient() {
        ClientTickEvents.END_CLIENT_TICK.register(this::onTick);
        WorldRenderEvents.AFTER_ENTITIES.register(ctx -> EspRenderer.render(ctx));
    }

    // ============================================================
    // ОСНОВНОЙ ТИК
    // ============================================================
    private void onTick(MinecraftClient client) {
        if (client.player == null || client.world == null) return;
        if (client.currentScreen != null) return;

        long now = System.currentTimeMillis();
        updateTargets(client);

        if (killAura && now - lastAttack >= attackDelay) {
            PlayerEntity t = nearestTarget(client);
            if (t != null && client.player.distanceTo(t) <= attackRange) {
                attack(client, t);
                lastAttack = now;
            }
        }

        if (autoCrystal) {
            PlayerEntity t = nearestTarget(client);
            if (t != null) {
                if (now - lastPlace >= placeDelay) {
                    if (placeObsidian(client, t)) lastPlace = now;
                }
                if (now - lastBreak >= breakDelay) {
                    if (placeAndBreakCrystal(client, t)) lastBreak = now;
                }
            }
        }
    }

    // ============================================================
    // ЦЕЛИ
    // ============================================================
    private void updateTargets(MinecraftClient client) {
        targets.clear();
        for (Entity e : client.wo


rld.getEntities()) {
            if (!(e instanceof PlayerEntity p)) continue;
            if (p == client.player) continue;
            if (p.isDead() || !p.isAlive()) continue;
            if (client.player.distanceTo(p) > espRange) continue;
            targets.add(p.getUuid());
        }
    }

    private PlayerEntity nearestTarget(MinecraftClient client) {
        PlayerEntity best = null;
        double bestD = Double.MAX_VALUE;
        for (Entity e : client.world.getEntities()) {
            if (!(e instanceof PlayerEntity p)) continue;
            if (p == client.player || p.isDead() || !p.isAlive()) continue;
            double d = client.player.distanceTo(p);
            if (d < bestD) { bestD = d; best = p; }
        }
        return best;
    }

    // ============================================================
    // KILLAURA
    // ============================================================
    private void attack(MinecraftClient client, PlayerEntity target) {
        Vec3d eye = client.player.getEyePos();
        Vec3d tgt = target.getPos().add(0, target.getHeight() * 0.8, 0);
        Vec3d dir = tgt.subtract(eye).normalize();

        float yaw   = (float) Math.toDegrees(Math.atan2(-dir.x, dir.z));
        float pitch = (float) Math.toDegrees(-Math.asin(dir.y));

        float dYaw   = clampAngle(yaw   - client.player.getYaw(),   -25f, 25f);
        float dPitch = clampAngle(pitch - client.player.getPitch(), -15f, 15f);

        client.player.networkHandler.sendPacket(new PlayerMoveC2SPacket.LookAndOnGround(
                client.player.getYaw() + dYaw,
                client.player.getPitch() + dPitch,
                client.player.isOnGround()
        ));
        client.player.setYaw(client.player.getYaw() + dYaw);
        client.player.setPitch(client.player.getPitch() + dPitch);

        client.player.swingHand(Hand.MAIN_HAND);
        client.interactionManager.attackEntity(client.player, target);
    }

    // ============================================================
    // AUTOCRYSTAL
    // ============================================================
    private boolean placeObsidian(MinecraftClient client, PlayerEntity target) {
        BlockPos base = findPlacementPos(client, target);
        if (base == null) return false;

        BlockHitResult hit = findClickFace(client, base);
        if (hit == null) return false;

        int slot = findSlot(client, Items.OBSIDIAN);
        if (slot < 0) return false;
        client.player.getInventory().selectedSlot = slot;

        client.interactionManager.interactBlock(client.player, Hand.MAIN_HAND, hit);
        client.player.swingHand(Hand.MAIN_HAND);
        return true;
    }

    private boolean placeAndBreakCrystal(MinecraftClient client, PlayerEntity target) {
        BlockPos base = findExistingBase(client, target);
        if (base == null) return false;

        int slot = findSlot(client, Items.END_CRYSTAL);
        if (slot < 0) return false;
        client.player.getInventory().selectedSlot = slot;

        BlockHitResult hit = new BlockHitResult(
                Vec3d.ofCenter(base).add(0, 0.5, 0),
                Direction.UP, base, false
        );
        client.interactionManager.interactBlock(client.player, Hand.MAIN_HAND, hit);
        client.player.swingHand(Hand.MAIN_HAND);

        try { Thread.sleep(30); } catch (InterruptedException ignored) {}

        Entity crystal = findCrystalNear(client, base);
        if (crystal != null) {
            Vec3d eye = client.player.getEyePos();
            Vec3d cpos = crystal.getPos();
            Vec3d dir = cpos.subtract(eye).normalize();
            float yaw   = (float) Math.toDegrees(Math.atan2(-dir.x, dir.z));
            float pitch = (float) Math.toDegrees(-Math.asin(dir.y));

            client.player.networkHandler.sendPacket(new PlayerMoveC2SPacket.LookAndOnGround(
                    yaw, pitch, client.player.isOnGround()));
            client.player.setYaw(yaw);
            c


lient.player.setPitch(pitch);

            client.interactionManager.attackEntity(client.player, crystal);
            client.player.swingHand(Hand.MAIN_HAND);
            return true;
        }
        return false;
    }

    // ============================================================
    // ПОИСК ПОЗИЦИЙ
    // ============================================================
    private BlockPos findPlacementPos(MinecraftClient client, PlayerEntity target) {
        BlockPos tpos = target.getBlockPos();
        BlockPos[] cands = {
                tpos.down(), tpos.down(2),
                tpos.add(1, -1, 0), tpos.add(-1, -1, 0),
                tpos.add(0, -1, 1), tpos.add(0, -1, -1)
        };
        for (BlockPos p : cands) {
            if (client.world.getBlockState(p).isAir()
                    && !client.world.getBlockState(p.down()).isAir()
                    && client.player.squaredDistanceTo(Vec3d.ofCenter(p)) <= crystalRange * crystalRange) {
                return p;
            }
        }
        return null;
    }

    private BlockPos findExistingBase(MinecraftClient client, PlayerEntity target) {
        BlockPos tpos = target.getBlockPos();
        for (int dx = -2; dx <= 2; dx++) {
            for (int dy = -2; dy <= 1; dy++) {
                for (int dz = -2; dz <= 2; dz++) {
                    BlockPos p = tpos.add(dx, dy, dz);
                    var st = client.world.getBlockState(p);
                    if (st.isOf(Blocks.OBSIDIAN) || st.isOf(Blocks.BEDROCK)) {
                        if (client.world.getBlockState(p.up()).isAir()) return p;
                    }
                }
            }
        }
        return null;
    }

    private BlockHitResult findClickFace(MinecraftClient client, BlockPos target) {
        Direction[] dirs = {Direction.DOWN, Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST};
        for (Direction d : dirs) {
            BlockPos neighbor = target.offset(d);
            if (!client.world.getBlockState(neighbor).isAir()) {
                return new BlockHitResult(
                        Vec3d.ofCenter(neighbor).add(Vec3d.of(d.getOpposite().getVector()).multiply(0.5)),
                        d.getOpposite(), neighbor, false
                );
            }
        }
        return null;
    }

    private Entity findCrystalNear(MinecraftClient client, BlockPos base) {
        Box box = new Box(base).expand(1.5);
        for (Entity e : client.world.getEntities()) {
            if (e.getType().toString().contains("end_crystal") && box.contains(e.getPos())) {
                return e;
            }
        }
        return null;
    }

    private int findSlot(MinecraftClient client, Item item) {
        for (int i = 0; i < 9; i++) {
            if (client.player.getInventory().getStack(i).isOf(item)) return i;
        }
        return -1;
    }

    private float clampAngle(float v, float min, float max) {
        return Math.max(min, Math.min(max, v));
    }

    // ============================================================
    // ESP — рендер боксов
    // ============================================================
    public static class EspRenderer {
        public static void render(WorldRenderEvents.AfterEntities ctx) {
            if (!esp) return;
            MinecraftClient c = MinecraftClient.getInstance();
            if (c.player == null || c.world == null) return;

            MatrixStack ms = ctx.matrixStack();
            Vec3d cam = ctx.camera().getPos();

            for (Entity e : c.world.getEntities()) {
                if (!(e instanceof PlayerEntity p)) continue;
                if (p == c.player || p.isDead() || !p.isAlive()) continue;
                if (c.player.distanceTo(p) > espRange) continue;

                Box box = p.getBoundingBox().offset(-cam.x, -cam.y, -cam.z);
                drawBox(ms, box, 0xFF00FF00);
            }
        }

        private static void drawBox(MatrixStack ms, Box box, int color) {


Matrix4f mat = ms.peek().getPositionMatrix();
            VertexConsumer vc = Tessellator.getInstance().begin(
                    VertexFormat.DrawMode.DEBUG_LINES, VertexFormats.POSITION_COLOR);

            float r = ((color » 16) & 0xFF) / 255f;
            float g = ((color » 8)  & 0xFF) / 255f;
            float b = ( color        & 0xFF) / 255f;
            float a = ((color » 24) & 0xFF) / 255f;

            float x1 = (float) box.minX, y1 = (float) box.minY, z1 = (float) box.minZ;
            float x2 = (float) box.maxX, y2 = (float) box.maxY, z2 = (float) box.maxZ;

            line(vc, mat, x1, y1, z1, x2, y1, z1, r, g, b, a);
            line(vc, mat, x2, y1, z1, x2, y1, z2, r, g, b, a);
            line(vc, mat, x2, y1, z2, x1, y1, z2, r, g, b, a);
            line(vc, mat, x1, y1, z2, x1, y1, z1, r, g, b, a);
            line(vc, mat, x1, y2, z1, x2, y2, z1, r, g, b, a);
            line(vc, mat, x2, y2, z1, x2, y2, z2, r, g, b, a);
            line(vc, mat, x2, y2, z2, x1, y2, z2, r, g, b, a);
            line(vc, mat, x1, y2, z2, x1, y2, z1, r, g, b, a);
            line(vc, mat, x1, y1, z1, x1, y2, z1, r, g, b, a);
            line(vc, mat, x2, y1, z1, x2, y2, z1, r, g, b, a);
            line(vc, mat, x2, y1, z2, x2, y2, z2, r, g, b, a);
            line(vc, mat, x1, y1, z2, x1, y2, z2, r, g, b, a);

            BufferBuilder bb = (BufferBuilder) vc;
            RenderSystem.setShader(GameRenderer::getPositionColorShader);
            BufferRenderer.drawWithGlobalProgram(bb.end());
        }

        private static void line(VertexConsumer vc, Matrix4f mat,
                                 float x1, float y1, float z1,
                                 float x2, float y2, float z2,
                                 float r, float g, float b, float a) {
            vc.vertex(mat, x1, y1, z1).color(r, g, b, a);
            vc.vertex(mat, x2, y2, z2).color(r, g, b, a);
        }
    }
}
