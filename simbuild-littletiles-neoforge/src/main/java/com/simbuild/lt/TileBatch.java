package com.simbuild.lt;

import com.simbuild.build.Edit;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import team.creative.creativecore.common.util.math.base.Facing;
import team.creative.creativecore.common.util.mc.ColorUtils;
import team.creative.littletiles.common.action.exception.LittleActionException;
import team.creative.littletiles.common.block.little.element.LittleElement;
import team.creative.littletiles.common.block.little.tile.group.LittleGroupAbsolute;
import team.creative.littletiles.common.block.mc.BlockTile;
import team.creative.littletiles.common.grid.LittleGrid;
import team.creative.littletiles.common.math.box.LittleBox;
import team.creative.littletiles.common.math.box.collection.LittleBoxesSimple;
import team.creative.littletiles.common.placement.Placement;
import team.creative.littletiles.common.placement.PlacementPreview;
import team.creative.littletiles.common.placement.mode.PlacementMode;

import java.util.*;

/**
 * Collects boxes in world "pixel" coordinates (1/16 block, so block x = px / 16) and turns them
 * into one LittleTiles placement queued on an {@link Edit}. Boxes are split per block cell so
 * cells we're not allowed to touch (e.g. a solid vanilla wall next to a door casing) can be skipped.
 */
public class TileBatch {
    private static final Logger LOG = LoggerFactory.getLogger("SimBuild-LT");
    public static final int GRID = 16;

    private record Piece(BlockState state, int colour, int x0, int y0, int z0, int x1, int y1, int z1) {}

    private record Key(BlockState state, int colour) {}

    private final Map<BlockPos, List<Piece>> cells = new LinkedHashMap<>();
    private final Set<BlockPos> mayClear = new HashSet<>();
    private final boolean clearAll;

    /** @param clearAll replace any vanilla block in the way (rooms, roofs); otherwise only cells marked with {@link #allowClear}. */
    public TileBatch(boolean clearAll) {
        this.clearAll = clearAll;
    }

    public void allowClear(BlockPos cell) {
        mayClear.add(cell.immutable());
    }

    public boolean isEmpty() {
        return cells.isEmpty();
    }

    /** Add a box given in world pixels, [x0,x1) etc. */
    public void box(BlockState state, int x0, int y0, int z0, int x1, int y1, int z1) {
        box(state, ColorUtils.WHITE, x0, y0, z0, x1, y1, z1);
    }

    /** As {@link #box(BlockState, int, int, int, int, int, int)}, tinted with an ARGB colour (LittleTiles multiplies the texture by it). */
    public void box(BlockState state, int colour, int x0, int y0, int z0, int x1, int y1, int z1) {
        if (state == null || x0 >= x1 || y0 >= y1 || z0 >= z1) return;
        for (int cx = Math.floorDiv(x0, GRID); cx <= Math.floorDiv(x1 - 1, GRID); cx++)
            for (int cy = Math.floorDiv(y0, GRID); cy <= Math.floorDiv(y1 - 1, GRID); cy++)
                for (int cz = Math.floorDiv(z0, GRID); cz <= Math.floorDiv(z1 - 1, GRID); cz++) {
                    int bx = cx * GRID, by = cy * GRID, bz = cz * GRID;
                    Piece p = new Piece(state, colour,
                            Math.max(x0, bx) - bx, Math.max(y0, by) - by, Math.max(z0, bz) - bz,
                            Math.min(x1, bx + GRID) - bx, Math.min(y1, by + GRID) - by, Math.min(z1, bz + GRID) - bz);
                    cells.computeIfAbsent(new BlockPos(cx, cy, cz), k -> new ArrayList<>()).add(p);
                }
    }

    public static boolean isTile(BlockState s) {
        return s.getBlock() instanceof BlockTile;
    }

    /** Queue this batch on the edit. Cells holding vanilla blocks are cleared first (and restored on undo). */
    public void commit(ServerPlayer player, Edit edit) {
        if (cells.isEmpty()) return;
        LittleGrid grid = LittleGrid.get(GRID);
        BlockPos origin = null;
        Map<Key, List<LittleBox>> byState = new LinkedHashMap<>();

        for (Map.Entry<BlockPos, List<Piece>> e : cells.entrySet()) {
            BlockPos cell = e.getKey();
            if (edit.level().isOutsideBuildHeight(cell)) continue;
            BlockState cur = edit.peek(cell);
            if (!cur.isAir() && !isTile(cur)) {
                if (!clearAll && !mayClear.contains(cell)) continue; // leave the vanilla block alone
                edit.set(cell, Blocks.AIR.defaultBlockState());
            } else {
                edit.touch(cell);
            }
            if (origin == null) origin = cell;
            origin = new BlockPos(Math.min(origin.getX(), cell.getX()), Math.min(origin.getY(), cell.getY()), Math.min(origin.getZ(), cell.getZ()));
        }
        if (origin == null) return;

        for (Map.Entry<BlockPos, List<Piece>> e : cells.entrySet()) {
            BlockPos cell = e.getKey();
            BlockState cur = edit.peek(cell);
            if (!cur.isAir() && !isTile(cur)) continue;
            if (edit.level().isOutsideBuildHeight(cell)) continue;
            int ox = (cell.getX() - origin.getX()) * GRID, oy = (cell.getY() - origin.getY()) * GRID, oz = (cell.getZ() - origin.getZ()) * GRID;
            for (Piece p : e.getValue()) {
                byState.computeIfAbsent(new Key(p.state(), p.colour()), k -> new ArrayList<>())
                        .add(new LittleBox(ox + p.x0(), oy + p.y0(), oz + p.z0(), ox + p.x1(), oy + p.y1(), oz + p.z1()));
            }
        }

        final BlockPos at = origin;
        edit.then(() -> {
            try {
                LittleGroupAbsolute group = new LittleGroupAbsolute(at);
                for (Map.Entry<Key, List<LittleBox>> e : byState.entrySet()) {
                    LittleBoxesSimple boxes = new LittleBoxesSimple(at, grid);
                    for (LittleBox b : e.getValue()) boxes.add(b);
                    group.add(grid, new LittleElement(e.getKey().state(), e.getKey().colour()), boxes);
                }
                PlacementPreview preview = PlacementPreview.absolute(edit.level(), PlacementMode.OVERWRITE, group);
                if (new Placement((team.creative.littletiles.common.action.source.LittleActionSource) player, preview).place() == null) {
                    player.displayClientMessage(Component.literal("LittleTiles couldn't place part of that build").withStyle(ChatFormatting.RED), true);
                }
            } catch (LittleActionException ex) {
                player.displayClientMessage(Component.literal("LittleTiles: " + ex.getMessage()).withStyle(ChatFormatting.RED), true);
            } catch (RuntimeException ex) {
                LOG.error("LittleTiles placement failed", ex);
                player.displayClientMessage(Component.literal("LittleTiles placement failed, see log").withStyle(ChatFormatting.RED), true);
            }
        });
    }
}
