package com.simbuild.furniture;

import com.simbuild.build.BuildSettings;
import com.simbuild.build.Edit;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Furniture made of whole vanilla blocks (stairs, slabs, trapdoors...). */
public class BlockFurniture extends Furniture {
    public record Piece(int r, int y, int f, String spec) {}

    public final List<Piece> pieces = new ArrayList<>();

    public BlockFurniture(String id, String name, String iconSpec, Category category, Mount mount) {
        super(id, name, iconSpec, category, mount);
    }

    public void add(Piece p) {
        pieces.add(p);
        include(p.r(), p.y(), p.f());
    }

    @Override
    protected String materialText() {
        StringBuilder b = new StringBuilder(iconSpec);
        for (Piece p : pieces) b.append(' ').append(p.spec());
        return b.toString();
    }

    @Override
    public boolean detailed() {
        return false;
    }

    @Override
    public List<BlockPos> cells(BlockPos origin, Direction facing, boolean mirror) {
        List<BlockPos> out = new ArrayList<>();
        for (Piece p : pieces) out.add(local(origin, facing, mapR(p.r(), mirror), p.y(), p.f()));
        return out;
    }

    @Override
    public Map<BlockPos, BlockState> previewBlocks(BlockPos origin, Direction facing, BuildSettings s) {
        Map<BlockPos, BlockState> out = new LinkedHashMap<>();
        for (Piece p : pieces) {
            BlockState st = Specs.state(Specs.expand(p.spec(), facing, s, s.mirror));
            if (st != null) out.put(local(origin, facing, mapR(p.r(), s.mirror), p.y(), p.f()), st);
        }
        return out;
    }

    public String place(Edit edit, BlockPos origin, Direction facing, BuildSettings settings) {
        previewBlocks(origin, facing, settings).forEach(edit::set);
        return null;
    }
}
