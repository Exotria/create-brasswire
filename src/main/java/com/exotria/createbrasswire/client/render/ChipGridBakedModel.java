package com.exotria.createbrasswire.client.render;

import com.exotria.createbrasswire.CreateBrasswire;
import com.exotria.createbrasswire.content.base.AbstractWireBlock;
import com.exotria.createbrasswire.content.base.ChipGridGeometry;
import com.exotria.createbrasswire.content.base.SlotVisual;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.Material;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.neoforged.neoforge.client.ChunkRenderTypeSet;
import net.neoforged.neoforge.client.model.BakedModelWrapper;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.pipeline.QuadBakingVertexConsumer;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

/**
 * Dynamic chunk-baked model for all 3x3 Create: Brasswire chip blocks.
 *
 * <p>Reads per-slot {@link SlotVisual} entries from NeoForge {@link ModelData} and emits
 * compact 4x2x4 px micro-chip boxes mapped directly to each chip's live function/mode/state
 * sprite from {@code assets/create_brasswire/textures/block/chip/*.png} with zero per-frame BER overhead.
 */
public class ChipGridBakedModel extends BakedModelWrapper<BakedModel> {

    private static final ChunkRenderTypeSet RENDER_TYPES = ChunkRenderTypeSet.of(RenderType.cutout());

    private static final float[][] BASE_UVS = {
            {0.0f, 0.0f},
            {0.0f, 1.0f},
            {1.0f, 1.0f},
            {1.0f, 0.0f}
    };

    private final Function<Material, TextureAtlasSprite> spriteGetter;
    private final TextureAtlasSprite sideSprite;
    private final TextureAtlasSprite fallbackFaceSprite;
    private final Map<String, TextureAtlasSprite> spriteCache = new ConcurrentHashMap<>();

    public ChipGridBakedModel(BakedModel originalModel, Function<Material, TextureAtlasSprite> spriteGetter) {
        super(originalModel);
        this.spriteGetter = spriteGetter;
        this.sideSprite = resolveSprite("chip_side", originalModel.getParticleIcon());
        this.fallbackFaceSprite = originalModel.getParticleIcon();
    }

    private TextureAtlasSprite resolveSprite(String spriteKey, TextureAtlasSprite fallback) {
        if (spriteKey == null || spriteKey.isEmpty()) {
            return fallback;
        }
        return spriteCache.computeIfAbsent(spriteKey, key -> {
            ResourceLocation loc = ResourceLocation.fromNamespaceAndPath(CreateBrasswire.MOD_ID, "block/chip/" + key);
            TextureAtlasSprite found = spriteGetter.apply(new Material(InventoryMenu.BLOCK_ATLAS, loc));
            if (found == null || found.contents().name().getPath().equals("missingno")) {
                return fallback;
            }
            return found;
        });
    }

    @Override
    public ChunkRenderTypeSet getRenderTypes(BlockState state, RandomSource rand, ModelData data) {
        return RENDER_TYPES;
    }

    @Override
    public List<BakedQuad> getQuads(
            @Nullable BlockState state,
            @Nullable Direction side,
            RandomSource rand,
            ModelData extraData,
            @Nullable RenderType renderType
    ) {
        // Inventory / hand item rendering delegates to the clean single-chip item model
        if (state == null || !state.hasProperty(AbstractWireBlock.FACE) || !state.hasProperty(AbstractWireBlock.FACING)) {
            return originalModel.getQuads(state, side, rand, extraData, renderType);
        }
        // Micro-chips sit strictly inside [1..15] so they are never face-culled; emit once on side == null
        if (side != null) {
            return Collections.emptyList();
        }
        SlotVisual[] visuals = extraData.get(SlotVisual.MODEL_DATA_PROPERTY);
        if (visuals == null) {
            return originalModel.getQuads(state, null, rand, extraData, renderType);
        }

        AttachFace face = state.getValue(AbstractWireBlock.FACE);
        Direction facing = state.getValue(AbstractWireBlock.FACING);
        Direction exposedFace = getExposedFace(face, facing);
        int topUvRotSteps = getExposedUvRotationSteps(face, facing);

        List<BakedQuad> quads = new ArrayList<>(30);
        for (int s = 0; s < Math.min(ChipGridGeometry.MAX_SLOTS, visuals.length); s++) {
            SlotVisual vis = visuals[s];
            if (vis == null || !vis.occupied()) {
                continue;
            }
            float[] box = ChipGridGeometry.getSlotBoxUnit(face, facing, s);
            TextureAtlasSprite topSprite = resolveSprite(vis.spriteKey(), fallbackFaceSprite);
            emitChipBox(quads, box, exposedFace, topUvRotSteps, topSprite, sideSprite, vis.tintRgb());
        }
        return quads;
    }

    private static Direction getExposedFace(AttachFace face, Direction facing) {
        return switch (face) {
            case FLOOR -> Direction.UP;
            case CEILING -> Direction.DOWN;
            case WALL -> facing;
        };
    }

    private static int getExposedUvRotationSteps(AttachFace face, Direction facing) {
        if (face == AttachFace.WALL) {
            return 0;
        }
        // Align texture top (v=0) toward FACING on floor/ceiling so arrows & labels face the right way
        return switch (facing) {
            case EAST -> 1;
            case SOUTH -> 2;
            case WEST -> 3;
            default -> 0; // NORTH
        };
    }

    private static void emitChipBox(
            List<BakedQuad> out,
            float[] b,
            Direction exposedFace,
            int exposedUvRot,
            TextureAtlasSprite topSprite,
            TextureAtlasSprite sideSprite,
            int tintRgb
    ) {
        float x1 = b[0], y1 = b[1], z1 = b[2];
        float x2 = b[3], y2 = b[4], z2 = b[5];

        for (Direction dir : Direction.values()) {
            boolean isExposed = (dir == exposedFace);
            TextureAtlasSprite sprite = isExposed ? topSprite : sideSprite;
            int rgb = isExposed ? tintRgb : 0xFFFFFF;
            int uvRot = isExposed ? exposedUvRot : 0;
            out.add(bakeFace(dir, x1, y1, z1, x2, y2, z2, sprite, rgb, uvRot));
        }
    }

    private static BakedQuad bakeFace(
            Direction dir,
            float x1, float y1, float z1,
            float x2, float y2, float z2,
            TextureAtlasSprite sprite,
            int rgb,
            int uvRotSteps
    ) {
        float[][] pos = switch (dir) {
            case UP -> new float[][]{
                    {x1, y2, z1}, {x1, y2, z2}, {x2, y2, z2}, {x2, y2, z1}
            };
            case DOWN -> new float[][]{
                    {x1, y1, z2}, {x1, y1, z1}, {x2, y1, z1}, {x2, y1, z2}
            };
            case NORTH -> new float[][]{
                    {x2, y2, z1}, {x2, y1, z1}, {x1, y1, z1}, {x1, y2, z1}
            };
            case SOUTH -> new float[][]{
                    {x1, y2, z2}, {x1, y1, z2}, {x2, y1, z2}, {x2, y2, z2}
            };
            case WEST -> new float[][]{
                    {x1, y2, z1}, {x1, y1, z1}, {x1, y1, z2}, {x1, y2, z2}
            };
            case EAST -> new float[][]{
                    {x2, y2, z2}, {x2, y1, z2}, {x2, y1, z1}, {x2, y2, z1}
            };
        };

        int r = (rgb >> 16) & 0xFF;
        int g = (rgb >> 8) & 0xFF;
        int bl = rgb & 0xFF;
        float nx = dir.getStepX();
        float ny = dir.getStepY();
        float nz = dir.getStepZ();

        QuadBakingVertexConsumer baker = new QuadBakingVertexConsumer();
        baker.setSprite(sprite);
        baker.setDirection(dir);
        baker.setTintIndex(-1);
        baker.setShade(true);
        baker.setHasAmbientOcclusion(true);

        for (int i = 0; i < 4; i++) {
            float[] uv = BASE_UVS[(i + uvRotSteps) & 3];
            baker.addVertex(pos[i][0], pos[i][1], pos[i][2])
                    .setColor(r, g, bl, 255)
                    .setUv(sprite.getU(uv[0]), sprite.getV(uv[1]))
                    .setNormal(nx, ny, nz);
        }
        return baker.bakeQuad();
    }
}
