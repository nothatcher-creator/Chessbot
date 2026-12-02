package com.simbuild.furniture;

import com.simbuild.build.BuildSettings;
import com.simbuild.build.Edit;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.List;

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
    public boolean detailed() {
        return false;
    }

    @Override
    public List<BlockPos> cells(BlockPos origin, Direction facing) {
        List<BlockPos> out = new ArrayList<>();
        int s = shiftR();
        for (Piece p : pieces) out.add(local(origin, facing, p.r() + s, p.y(), p.f()));
        return out;
    }

    public String place(Edit edit, BlockPos origin, Direction facing, BuildSettings settings) {
        int s = shiftR();
        for (Piece p : pieces) {
            BlockState st = Specs.state(Specs.expand(p.spec(), facing, settings));
            if (st != null) edit.set(local(origin, facing, p.r() + s, p.y(), p.f()), st);
        }
        return null;
    }
}
