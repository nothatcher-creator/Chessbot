package com.simbuild.client;

import com.simbuild.SimBuild;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Marker;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.event.RenderHandEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Sims-style Build Mode: an overhead camera you steer with WASD / Q,E / scroll, and a mouse cursor
 * that does all the building. The camera is an invisible marker entity the game renders from.
 */
@Mod.EventBusSubscriber(modid = SimBuild.MODID, value = Dist.CLIENT)
public final class BuildView {
    private BuildView() {}

    static boolean active;
    private static Marker cam;
    /** The point the camera looks at, and how it looks at it. */
    static double fx, fy, fz;
    static float yaw = 45, pitch = 55;
    static double dist = 20;
    /** Cursor position (GUI coordinates) and whether the left button is held over the world. */
    static double mouseX, mouseY;
    static boolean leftDown;

    public static boolean active() {
        return active;
    }

    public static void toggle() {
        Minecraft mc = Minecraft.getInstance();
        if (active) exit();
        else enter(mc);
    }

    private static void enter(Minecraft mc) {
        if (mc.player == null || mc.level == null || !ClientBuild.holdingWand(mc.player)) return;
        cam = new Marker(EntityType.MARKER, mc.level);
        Vec3 p = mc.player.position();
        fx = p.x;
        fy = p.y;
        fz = p.z;
        yaw = mc.player.getYRot();
        pitch = 55;
        dist = 20;
        active = true;
        leftDown = false;
        place(cam);
        mc.setCameraEntity(cam);
        mc.setScreen(new BuildViewScreen());
    }

    public static void exit() {
        Minecraft mc = Minecraft.getInstance();
        active = false;
        leftDown = false;
        if (mc.player != null) mc.setCameraEntity(mc.player);
        if (mc.screen instanceof BuildViewScreen) mc.setScreen(null);
        cam = null;
    }

    static Vec3 forward() {
        return Vec3.directionFromRotation(pitch, yaw);
    }

    static Vec3 cameraPos() {
        return new Vec3(fx, fy, fz).subtract(forward().scale(dist));
    }

    private static void place(Marker m) {
        Vec3 c = cameraPos();
        m.setPos(c.x, c.y, c.z);
        m.xo = c.x;
        m.yo = c.y;
        m.zo = c.z;
        m.xOld = c.x;
        m.yOld = c.y;
        m.zOld = c.z;
        m.setYRot(yaw);
        m.setXRot(pitch);
        m.yRotO = yaw;
        m.xRotO = pitch;
    }

    /** Direction of the ray under the mouse cursor. */
    static Vec3 cursorDir() {
        Minecraft mc = Minecraft.getInstance();
        int w = mc.getWindow().getGuiScaledWidth(), h = mc.getWindow().getGuiScaledHeight();
        double nx = mouseX / w * 2 - 1, ny = 1 - mouseY / h * 2;
        double tanV = Math.tan(Math.toRadians(mc.options.fov().get()) / 2);
        double aspect = (double) mc.getWindow().getWidth() / Math.max(1, mc.getWindow().getHeight());
        Vec3 f = forward();
        Vec3 r = f.cross(new Vec3(0, 1, 0)).normalize();
        Vec3 u = r.cross(f).normalize();
        return f.add(r.scale(nx * tanV * aspect)).add(u.scale(ny * tanV)).normalize();
    }

    /** The block under the cursor. */
    static BlockHitResult pick() {
        Minecraft mc = Minecraft.getInstance();
        Vec3 from = cameraPos(), to = from.add(cursorDir().scale(160));
        BlockHitResult r = mc.level.clip(new ClipContext(from, to, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, mc.player));
        return r.getType() == HitResult.Type.BLOCK ? r : null;
    }

    /** Pan relative to where the camera faces. */
    static void pan(double right, double ahead) {
        double rad = Math.toRadians(yaw);
        double sx = -Math.sin(rad), sz = Math.cos(rad); // forward on the ground
        fx += sx * ahead - sz * right;
        fz += sz * ahead + sx * right;
        // don't wander off further than the server lets you build
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) {
            double dx = fx - mc.player.getX(), dz = fz - mc.player.getZ(), d = Math.sqrt(dx * dx + dz * dz), max = 100;
            if (d > max) {
                fx = mc.player.getX() + dx / d * max;
                fz = mc.player.getZ() + dz / d * max;
            }
        }
    }

    @SubscribeEvent
    public static void onTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !active) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || cam == null || cam.level() != mc.level || !mc.player.isAlive()
                || !ClientBuild.holdingWand(mc.player)) {
            exit();
            return;
        }
        if (mc.getCameraEntity() != cam) mc.setCameraEntity(cam);
        // closing a popup (catalog, edit menu, save) comes back to Build Mode
        if (mc.screen == null) mc.setScreen(new BuildViewScreen());
    }

    @SubscribeEvent
    public static void onFrame(TickEvent.RenderTickEvent event) {
        if (event.phase == TickEvent.Phase.START && active && cam != null) place(cam);
    }

    @SubscribeEvent
    public static void hideHand(RenderHandEvent event) {
        if (active) event.setCanceled(true);
    }

    @SubscribeEvent
    public static void hideHud(RenderGuiOverlayEvent.Pre event) {
        if (active) event.setCanceled(true);
    }
}
