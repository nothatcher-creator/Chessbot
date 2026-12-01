package com.hideandhue.client;

import com.hideandhue.HideAndHue;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.model.BakedModel;
import net.minecraft.client.render.model.BakedQuad;
import net.minecraft.client.texture.Sprite;
import net.minecraft.client.texture.SpriteAtlasTexture;
import net.minecraft.registry.Registries;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.World;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Looks up (and caches) the texture a block shows on each face, so body parts can wear it. */
public final class BlockSprites {
    public static final Identifier BLANK = HideAndHue.id("block/paint_white");

    public record Face(Sprite sprite, int tintIndex) {}

    private static final Map<Identifier, Face[]> CACHE = new HashMap<>();

    private BlockSprites() {}

    public static void clear() {
        CACHE.clear();
    }

    public static Sprite blank() {
        return MinecraftClient.getInstance().getSpriteAtlas(SpriteAtlasTexture.BLOCK_ATLAS_TEXTURE).apply(BLANK);
    }

    public static Face face(Identifier blockId, Direction dir) {
        return CACHE.computeIfAbsent(blockId, BlockSprites::build)[dir.ordinal()];
    }

    private static Face[] build(Identifier blockId) {
        Block block = Registries.BLOCK.get(blockId);
        BlockState state = block.getDefaultState();
        BakedModel model = MinecraftClient.getInstance().getBlockRenderManager().getModel(state);
        Random random = Random.create(42L);
        Face[] faces = new Face[Direction.values().length];
        for (Direction dir : Direction.values()) {
            List<BakedQuad> quads = model.getQuads(state, dir, random);
            if (quads.isEmpty()) {
                quads = model.getQuads(state, null, random).stream().filter(q -> q.getFace() == dir).toList();
            }
            if (quads.isEmpty()) {
                faces[dir.ordinal()] = new Face(model.getParticleSprite(), -1);
            } else {
                BakedQuad q = quads.get(0);
                faces[dir.ordinal()] = new Face(q.getSprite(), q.hasColor() ? q.getColorIndex() : -1);
            }
        }
        return faces;
    }

    /** Biome/block tint (grass, leaves, water…) at {@code pos}, or white. */
    public static int tint(Identifier blockId, int tintIndex, World world, BlockPos pos) {
        if (tintIndex < 0) return 0xFFFFFF;
        BlockState state = Registries.BLOCK.get(blockId).getDefaultState();
        int c = MinecraftClient.getInstance().getBlockColors().getColor(state, world, pos, tintIndex);
        return c == -1 ? 0xFFFFFF : c & 0xFFFFFF;
    }
}
