package com.simbuild.build;

import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;

import java.lang.reflect.Method;

/**
 * Turns what's stored inside a block entity when the block is turned. Vanilla block entities keep nothing that
 * depends on direction, but some mods do: a LittleTiles block holds tiny tiles laid out in the block, so turning
 * the block alone leaves its tiles pointing the old way. Those block entities have public
 * {@code rotate(Rotation)} and {@code mirror(Mirror)} methods, which are used here.
 */
public final class BlockEntityTurner {
    private BlockEntityTurner() {}

    private record Methods(Method rotate, Method mirror) {}

    private static final ClassValue<Methods> METHODS = new ClassValue<>() {
        @Override
        protected Methods computeValue(Class<?> type) {
            return new Methods(find(type, "rotate", Rotation.class), find(type, "mirror", Mirror.class));
        }
    };

    private static Method find(Class<?> type, String name, Class<?> arg) {
        try {
            Method m = type.getMethod(name, arg);
            return m.getDeclaringClass() == BlockEntity.class || m.getDeclaringClass() == Object.class ? null : m;
        } catch (NoSuchMethodException e) {
            return null;
        }
    }

    public static void turn(BlockEntity be, Edit.Turn t) {
        Methods m = METHODS.get(be.getClass());
        if (m.rotate() == null && m.mirror() == null) return;
        try {
            if (t.mirror()) {
                rotate(be, m, t.first());
                // the build's own frame faces north, so left/right is the x axis
                if (m.mirror() != null) m.mirror().invoke(be, Mirror.FRONT_BACK);
                rotate(be, m, t.then());
            } else {
                rotate(be, m, t.first().getRotated(t.then()));
            }
        } catch (ReflectiveOperationException | RuntimeException e) {
            org.slf4j.LoggerFactory.getLogger("SimBuild").warn("Couldn't turn the contents of {} at {}", be.getType(), be.getBlockPos(), e);
        }
    }

    private static void rotate(BlockEntity be, Methods m, Rotation r) throws ReflectiveOperationException {
        if (r != Rotation.NONE && m.rotate() != null) m.rotate().invoke(be, r);
    }
}
