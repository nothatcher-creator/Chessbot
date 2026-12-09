package com.simbuild.build;

import com.simbuild.build.Palette.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import java.util.*;
import java.util.function.Predicate;

/** The Edit tool: change things that are already built. Every action is undoable. */
public final class Modify {
    private Modify() {}

    public enum Action {
        PAINT_WALL("Repaint wall", "Swap this wall's material for your wall choice"),
        PAINT_TRIM("Change trim", "Swap these posts/beams for your trim choice"),
        REFLOOR("Re-floor room", "Relay this room's whole floor with your floor + pattern"),
        REROOF("Change roof", "Swap the roof material, keeping its shape"),
        REGLASS("Change glass", "Swap this window's glass"),
        REWOOD("Change wood", "Change the wood of this piece of furniture"),
        RECOLOR("Change colour", "Change the fabric colour of this piece"),
        ROTATE("Rotate", "Turn this piece of furniture 90 degrees"),
        REMOVE_OBJECT("Remove object", "Delete this piece of furniture"),
        REMOVE_SAME("Remove connected", "Delete every connected block of this exact type"),
        LIGHT_ROOM("Light up room", "Hang lanterns from the ceiling all over this room"),
        WALLPAPER_ROOM("Wallpaper room", "Repaint every wall of this room in your wall material"),
        CARPET_ROOM("Carpet room", "Lay carpet in your fabric colour across the whole floor"),
        FURNISH_ROOM("Furnish room", "Fill this room with furniture that suits it"),
        FIT_ROOF("Fit a roof", "Put a roof over this whole building, whatever its shape, with the slopes joined up");

        public final String label, help;
        Action(String label, String help) { this.label = label; this.help = help; }
    }

    private static final int LIMIT = 8192;

    public static void handle(ServerPlayer player, Action action, BlockPos pos, Direction side, BuildSettings s) {
        if (!Builder.checkPlayer(player, pos, pos)) return;
        ServerLevel level = player.serverLevel();
        BlockState clicked = level.getBlockState(pos);
        if (clicked.isAir()) return;
        Edit e = new Edit(level);
        String err = switch (action) {
            case PAINT_WALL -> replaceSame(e, pos, clicked, 48, st -> Blocksmith.swap(st, s.wall.block));
            case PAINT_TRIM -> s.trim.block == null ? "Pick a trim in the catalog first."
                    : replaceSame(e, pos, clicked, 48, st -> Blocksmith.swap(st, s.trim.block));
            case REFLOOR -> {
                Rooms.Room r = side == Direction.UP ? Rooms.flood(level, pos.above()) : null;
                yield r != null ? Rooms.refloor(e, r, s) : refloor(e, pos, clicked, s);
            }
            case FURNISH_ROOM -> {
                Rooms.Room r = Rooms.around(level, pos, side);
                if (r == null) yield "That isn't inside a closed room (check for gaps, open doorways or a missing ceiling).";
                yield Furnisher.furnish(e, r, Furnisher.Preset.values()[s.furnish], s, pos.asLong() ^ System.nanoTime());
            }
            case FIT_ROOF -> Roofer.fit(e, pos, side, s);
            case WALLPAPER_ROOM, CARPET_ROOM -> {
                Rooms.Room r = Rooms.around(level, pos, side);
                if (r == null) yield "That isn't inside a closed room (check for gaps, open doorways or a missing ceiling).";
                yield action == Action.CARPET_ROOM ? Rooms.carpet(e, r, s) : Rooms.wallpaper(e, r, s);
            }
            case REROOF -> reroof(e, pos, clicked, s);
            case REGLASS -> reglass(e, pos, s);
            case REWOOD -> rename(e, pos, s, Modify::woodSwap);
            case RECOLOR -> rename(e, pos, s, Modify::colorSwap);
            case ROTATE -> rotate(e, pos);
            case REMOVE_OBJECT -> {
                if (structural(clicked)) yield "That's part of a room - use Remove connected instead.";
                Set<BlockPos> obj = object(level, pos);
                for (BlockPos p : obj) e.set(p, Blocks.AIR.defaultBlockState());
                yield null;
            }
            case REMOVE_SAME -> replaceSame(e, pos, clicked, 32, st -> Blocks.AIR.defaultBlockState());
            case LIGHT_ROOM -> Outdoors.lightRoom(e, pos);
        };
        Builder.commit(player, e, err, action.label, clicked, pos);
    }

    /** Connected blocks (6 directions) matching a test, within a radius. */
    public static Set<BlockPos> flood(BlockGetter level, BlockPos start, int radius, Predicate<BlockPos> test) {
        Set<BlockPos> seen = new LinkedHashSet<>();
        ArrayDeque<BlockPos> q = new ArrayDeque<>();
        if (!test.test(start)) return seen;
        q.add(start);
        seen.add(start);
        while (!q.isEmpty() && seen.size() < LIMIT) {
            BlockPos c = q.poll();
            for (Direction d : Direction.values()) {
                BlockPos n = c.relative(d);
                if (n.distManhattan(start) > radius * 3 || Math.abs(n.getX() - start.getX()) > radius
                        || Math.abs(n.getY() - start.getY()) > radius || Math.abs(n.getZ() - start.getZ()) > radius) continue;
                if (!seen.contains(n) && test.test(n)) {
                    seen.add(n);
                    q.add(n);
                }
            }
        }
        return seen;
    }

    private interface Mapper { BlockState map(BlockState st); }

    private static String replaceSame(Edit e, BlockPos pos, BlockState clicked, int radius, Mapper m) {
        Block b = clicked.getBlock();
        for (BlockPos p : flood(e.world(), pos, radius, p -> e.world().getBlockState(p).is(b))) {
            e.set(p, m.map(e.world().getBlockState(p)));
        }
        return null;
    }

    private static String refloor(Edit e, BlockPos pos, BlockState clicked, BuildSettings s) {
        Block b = clicked.getBlock();
        Set<BlockPos> cells = flood(e.world(), pos, 48, p -> p.getY() == pos.getY() && e.world().getBlockState(p).is(b));
        int x0 = Integer.MAX_VALUE, z0 = Integer.MAX_VALUE, x1 = Integer.MIN_VALUE, z1 = Integer.MIN_VALUE;
        for (BlockPos p : cells) {
            x0 = Math.min(x0, p.getX()); x1 = Math.max(x1, p.getX());
            z0 = Math.min(z0, p.getZ()); z1 = Math.max(z1, p.getZ());
        }
        for (BlockPos p : cells) e.set(p, Builder.floorAt(s, p.getX(), p.getZ(), x0, z0, x1, z1));
        return null;
    }

    private static String reroof(Edit e, BlockPos pos, BlockState clicked, BuildSettings s) {
        RoofMat from = null;
        for (RoofMat m : RoofMat.values())
            if (clicked.is(m.stairs) || clicked.is(m.slab) || clicked.is(m.full)) { from = m; break; }
        if (from == null) return "That isn't part of a roof.";
        RoofMat f = from;
        boolean flatPlate = clicked.is(f.full);
        Set<BlockPos> cells = flood(e.world(), pos, 64, p -> {
            BlockState st = e.world().getBlockState(p);
            // full blocks only count on a flat roof's top layer, so walls made of the same planks are left alone
            return st.is(f.stairs) || st.is(f.slab) || (flatPlate && st.is(f.full) && p.getY() == pos.getY());
        });
        for (BlockPos p : cells) {
            BlockState st = e.world().getBlockState(p);
            Block to = st.is(f.stairs) ? s.roof.stairs : st.is(f.slab) ? s.roof.slab : s.roof.full;
            e.set(p, Blocksmith.swap(st, to));
        }
        return null;
    }

    private static String reglass(Edit e, BlockPos pos, BuildSettings s) {
        Set<BlockPos> cells = flood(e.world(), pos, 16, p -> {
            Block b = e.world().getBlockState(p).getBlock();
            return b instanceof TransparentBlock || b instanceof IronBarsBlock || b instanceof TintedGlassBlock;
        });
        if (cells.isEmpty()) return "That isn't a window.";
        for (BlockPos p : cells) e.set(p, Blocksmith.swap(e.world().getBlockState(p), s.glass.block));
        return null;
    }

    // ------------------------------------------------------------ furniture ("objects")

    /** Blocks that make up rooms rather than furniture: wall/floor/roof/trim materials and terrain. */
    public static boolean structural(BlockState st) {
        if (st.isAir()) return true;
        Block b = st.getBlock();
        for (WallMat m : WallMat.values()) if (m.block == b) return true;
        for (FloorMat m : FloorMat.values()) if (m.block == b) return true;
        for (Foundation m : Foundation.values()) if (m.block == b) return true;
        for (Trim m : Trim.values()) if (m.block == b) return true;
        for (RoofMat m : RoofMat.values()) if (m.full == b) return true;
        return b instanceof DoorBlock || b instanceof GrassBlock || st.is(net.minecraft.tags.BlockTags.DIRT)
                || st.is(net.minecraft.tags.BlockTags.BASE_STONE_OVERWORLD) || st.is(net.minecraft.tags.BlockTags.SAND);
    }

    /** The piece of furniture at {@code pos}: connected non-structural blocks close by. */
    public static Set<BlockPos> object(BlockGetter level, BlockPos pos) {
        BlockState clicked = level.getBlockState(pos);
        return flood(level, pos, 4, p -> {
            BlockState st = level.getBlockState(p);
            if (st.isAir()) return false;
            if (p.equals(pos)) return true;
            // never spread through walls/floors; only pick up loose pieces of furniture
            return !structural(st);
        });
    }

    private interface Renamer { String rename(String id, BuildSettings s); }

    /** Swap the wood/colour of an object by renaming its block ids (oak_stairs -> spruce_stairs...). */
    private static String rename(Edit e, BlockPos pos, BuildSettings s, Renamer r) {
        Set<BlockPos> obj = object(e.world(), pos);
        int n = 0;
        for (BlockPos p : obj) {
            BlockState st = e.world().getBlockState(p);
            String id = Blocksmith.id(st.getBlock());
            String to = r.rename(id, s);
            if (to == null || to.equals(id)) continue;
            Block nb = Blocksmith.block(to);
            if (nb == null) continue;
            e.set(p, Blocksmith.swap(st, nb));
            n++;
        }
        return n == 0 ? "Nothing here to change." : null;
    }

    private static final String[] WOODS = {"dark_oak", "oak", "spruce", "birch", "jungle", "acacia", "mangrove", "cherry", "crimson", "warped"};

    static String woodSwap(String id, BuildSettings s) {
        FurnWood to = s.furnWood;
        for (String w : WOODS) {
            if (!id.contains(w)) continue;
            if (w.equals("oak") && id.contains("dark_oak")) continue;
            FurnWood from = null;
            for (FurnWood fw : FurnWood.values()) if (fw.id.equals(w)) from = fw;
            if (from == null) return null;
            return id.replace(from.log, to.log).replace(from.id, to.id);
        }
        return null;
    }

    static String colorSwap(String id, BuildSettings s) {
        String best = null;
        for (DyeColor c : DyeColor.values()) {
            String pre = c.getName() + "_";
            if (id.startsWith(pre) && (best == null || pre.length() > best.length())) best = pre;
        }
        return best == null ? null : s.fabric.dye.getName() + "_" + id.substring(best.length());
    }

    /** Where each block of an object ends up when moved: offsets turned {@code turns} quarter-turns clockwise. */
    public static BlockPos moved(BlockPos rel, int turns) {
        int dx = rel.getX(), dz = rel.getZ();
        for (int i = 0; i < turns; i++) {
            int t = dx;
            dx = -dz;
            dz = t;
        }
        return new BlockPos(dx, rel.getY(), dz);
    }

    /** {@code turns} quarter-turns clockwise, as a rotation. */
    public static Rotation turned(int turns) {
        return switch (Math.floorMod(turns, 4)) {
            case 1 -> Rotation.CLOCKWISE_90;
            case 2 -> Rotation.CLOCKWISE_180;
            case 3 -> Rotation.COUNTERCLOCKWISE_90;
            default -> Rotation.NONE;
        };
    }

    public static BlockState turned(BlockState st, int turns) {
        for (int i = 0; i < turns; i++) st = st.rotate(Rotation.CLOCKWISE_90);
        return st;
    }

    /** Sims-style move: pick the object at {@code src} up and put it down at {@code dest} (where {@code src} lands), turned. */
    public static void move(ServerPlayer player, BlockPos src, BlockPos dest, int turns) {
        if (!Builder.checkPlayer(player, src, dest)) return;
        ServerLevel level = player.serverLevel();
        BlockState clicked = level.getBlockState(src);
        Edit e = new Edit(level);
        String err = null;
        if (clicked.isAir() || structural(clicked)) err = "Only furniture can be moved.";
        Set<BlockPos> obj = err == null ? object(level, src) : Set.of();
        Map<BlockPos, BlockState> to = new LinkedHashMap<>();
        Map<BlockPos, CompoundTag> nbt = new HashMap<>();
        for (BlockPos p : obj) {
            BlockPos np = dest.offset(moved(p.subtract(src), turns));
            if (!obj.contains(np) && !level.getBlockState(np).canBeReplaced()) {
                err = "Not enough room there.";
                break;
            }
            to.put(np, turned(level.getBlockState(p), turns));
            BlockEntity be = level.getBlockEntity(p);
            if (be != null) nbt.put(np, be.saveWithoutMetadata(com.simbuild.Regs.get()));
        }
        if (err == null) {
            for (BlockPos p : obj) if (!to.containsKey(p)) e.set(p, Blocks.AIR.defaultBlockState());
            Edit.Turn turn = new Edit.Turn(Rotation.NONE, false, turned(turns));
            to.forEach((p, st) -> e.setExact(p, st, nbt.get(p), turn));
        }
        Builder.commit(player, e, err, "Moved", clicked, dest);
    }

    /** Turn an object 90 degrees clockwise about the clicked block. */
    private static String rotate(Edit e, BlockPos pos) {
        if (structural(e.world().getBlockState(pos))) return "Only furniture can be rotated.";
        Set<BlockPos> obj = object(e.world(), pos);
        if (obj.isEmpty()) return "Nothing to rotate.";
        ServerLevel level = e.level();
        Map<BlockPos, BlockState> moved = new LinkedHashMap<>();
        Map<BlockPos, CompoundTag> nbt = new HashMap<>();
        for (BlockPos p : obj) {
            int dx = p.getX() - pos.getX(), dz = p.getZ() - pos.getZ();
            BlockPos to = new BlockPos(pos.getX() - dz, p.getY(), pos.getZ() + dx);
            if (!obj.contains(to) && !e.world().getBlockState(to).canBeReplaced()) return "Not enough room to rotate it.";
            moved.put(to, e.world().getBlockState(p).rotate(Rotation.CLOCKWISE_90));
            BlockEntity be = level.getBlockEntity(p);
            if (be != null) nbt.put(to, be.saveWithoutMetadata(com.simbuild.Regs.get()));
        }
        for (BlockPos p : obj) if (!moved.containsKey(p)) e.set(p, Blocks.AIR.defaultBlockState());
        Edit.Turn turn = new Edit.Turn(Rotation.NONE, false, Rotation.CLOCKWISE_90);
        moved.forEach((p, st) -> e.setExact(p, st, nbt.get(p), turn));
        return null;
    }
}
