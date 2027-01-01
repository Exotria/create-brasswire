package com.exotria.createbrasswire.client.render;

import com.exotria.createbrasswire.CreateBrasswire;
import com.exotria.createbrasswire.content.base.AbstractWireBlock;
import com.exotria.createbrasswire.content.base.ChipGridGeometry;
import com.exotria.createbrasswire.content.base.SlotVisual;
import net.minecraft.client.renderer.LightTexture;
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
 * <p>Emits standard 4x2x4 micro-chips, raised/depressed 3D push-button plungers (with press
 * animation), and raised glowing jewel indicator lamps, applying per-slot RGB colors through
 * Minecraft's official {@code BlockColors} ({@code tintIndex = slot}) for 100% Vanilla,
 * NeoForge, Sodium/Embeddium, and shader compatibility with zero BER overhead.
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
        if (state == null || !state.hasProperty(AbstractWireBlock.FACE) || !state.hasProperty(AbstractWireBlock.FACING)) {
            return originalModel.getQuads(state, side, rand, extraData, renderType);
        }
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

        List<BakedQuad> quads = new ArrayList<>(48);
        for (int s = 0; s < Math.min(ChipGridGeometry.MAX_SLOTS, visuals.length); s++) {
            SlotVisual vis = visuals[s];
            if (vis == null || !vis.occupied()) {
                continue;
            }
            float[] box = ChipGridGeometry.getSlotBoxUnit(face, facing, s);
            TextureAtlasSprite topSprite = resolveSprite(vis.spriteKey(), fallbackFaceSprite);

            switch (vis.style()) {
                case CHIP -> emitChipBox(
                        quads, box, exposedFace, topUvRotSteps, topSprite, sideSprite,
                        vis.tintRgb() != 0xFFFFFF ? s : -1, vis.emissive()
                );
                case BUTTON_UP -> emitTwoTierSlot(
                        quads, box, face, facing, exposedFace, topUvRotSteps,
                        1.1f / 16.0f, // brass collar base height
                        0.65f / 16.0f, // inset on tangential axes
                        3.5f / 16.0f, // raised plunger height (tall pushable button!)
                        topSprite, sideSprite, s, vis.emissive()
                );
                case BUTTON_DOWN -> emitTwoTierSlot(
                        quads, box, face, facing, exposedFace, topUvRotSteps,
                        1.1f / 16.0f, // brass collar base height
                        0.65f / 16.0f, // inset on tangential axes
                        1.75f / 16.0f, // depressed plunger height (visibly pushed in!)
                        topSprite, sideSprite, s, vis.emissive()
                );
                case BUTTON_GUARDED -> {
                    emitTwoTierSlot(
                            quads, box, face, facing, exposedFace, topUvRotSteps,
                            1.1f / 16.0f,
                            0.65f / 16.0f,
                            3.5f / 16.0f,
                            topSprite, sideSprite, s, vis.emissive()
                    );
                    emitGuardHood(quads, box, face, facing, exposedFace, topUvRotSteps, 3.8f / 16.0f);
                }
                case INDICATOR_LAMP -> emitTwoTierSlot(
                        quads, box, face, facing, exposedFace, topUvRotSteps,
                        1.2f / 16.0f, // brass lamp socket base
                        0.45f / 16.0f, // slight inset for raised glass jewel
                        2.9f / 16.0f, // proud glowing lamp jewel dome
                        topSprite, sideSprite, vis.emissive() ? s : -1, vis.emissive()
                );
                case MICRO_CONTROL -> emitTwoTierSlot(
                        quads, box, face, facing, exposedFace, topUvRotSteps,
                        1.0f / 16.0f,
                        0.15f / 16.0f,
                        2.4f / 16.0f,
                        topSprite, sideSprite, vis.tintRgb() != 0xFFFFFF ? s : -1, false
                );
                case MICRO_CONTROL_GUARDED -> {
                    emitTwoTierSlot(
                            quads, box, face, facing, exposedFace, topUvRotSteps,
                            1.0f / 16.0f,
                            0.15f / 16.0f,
                            2.4f / 16.0f,
                            topSprite, sideSprite, vis.tintRgb() != 0xFFFFFF ? s : -1, false
                    );
                    emitGuardHood(quads, box, face, facing, exposedFace, topUvRotSteps, 3.4f / 16.0f);
                }
                case TERMINAL_POST -> emitTwoTierSlot(
                        quads, box, face, facing, exposedFace, topUvRotSteps,
                        1.0f / 16.0f, // brass base plate
                        0.9f / 16.0f, // inset narrow binding-post shaft
                        3.3f / 16.0f, // proud sculpted binding post crown
                        topSprite, sideSprite, -1, false
                );
            }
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
        return switch (facing) {
            case EAST -> 1;
            case SOUTH -> 2;
            case WEST -> 3;
            default -> 0;
        };
    }

    /**
     * Emits a 2-tier 3D widget (untinted brass base collar + inset raised/depressed tinted cap)
     * aligned cleanly to any floor, ceiling, or wall surface.
     */
    private static void emitTwoTierSlot(
            List<BakedQuad> out,
            float[] baseBox,
            AttachFace face,
            Direction facing,
            Direction exposedFace,
            int exposedUvRot,
            float baseThickness,
            float capInset,
            float capTotalHeight,
            TextureAtlasSprite capSprite,
            TextureAtlasSprite baseSprite,
            int capTintIndex,
            boolean capEmissive
    ) {
        float[] collar = adjustHeight(baseBox, face, facing, 0.0f, baseThickness);
        float[] cap = insetAndSetHeight(baseBox, face, facing, capInset, baseThickness * 0.85f, capTotalHeight);

        // Tier 1: Untinted brass socket base
        for (Direction dir : Direction.values()) {
            out.add(bakeFace(dir, collar[0], collar[1], collar[2], collar[3], collar[4], collar[5],
                    baseSprite, -1, false, 0));
        }

        // Tier 2: Tinted 3D plunger cap or glowing jewel lamp (all 5 visible faces tinted!)
        for (Direction dir : Direction.values()) {
            if (dir == exposedFace.getOpposite()) {
                continue;
            }
            int uvRot = (dir == exposedFace) ? exposedUvRot : 0;
            out.add(bakeFace(dir, cap[0], cap[1], cap[2], cap[3], cap[4], cap[5],
                    capSprite, capTintIndex, capEmissive, uvRot));
        }
    }

    private void emitGuardHood(
            List<BakedQuad> out,
            float[] baseBox,
            AttachFace face,
            Direction facing,
            Direction exposedFace,
            int exposedUvRot,
            float hoodTopHeight
    ) {
        TextureAtlasSprite guardSprite = resolveSprite("micro_guard_closed", sideSprite);
        float[] hood = insetAndSetHeight(baseBox, face, facing, 0.05f / 16.0f, 1.0f / 16.0f, hoodTopHeight);
        for (Direction dir : Direction.values()) {
            if (dir == exposedFace.getOpposite()) {
                continue;
            }
            int uvRot = (dir == exposedFace) ? exposedUvRot : 0;
            out.add(bakeFace(dir, hood[0], hood[1], hood[2], hood[3], hood[4], hood[5],
                    guardSprite, -1, false, uvRot));
        }
    }

    private static float[] adjustHeight(float[] b, AttachFace face, Direction facing, float hMin, float hMax) {
        return insetAndSetHeight(b, face, facing, 0.0f, hMin, hMax);
    }

    private static float[] insetAndSetHeight(
            float[] b,
            AttachFace face,
            Direction facing,
            float inset,
            float hMin,
            float hMax
    ) {
        float x1 = b[0], y1 = b[1], z1 = b[2], x2 = b[3], y2 = b[4], z2 = b[5];
        return switch (face) {
            case FLOOR -> new float[]{x1 + inset, hMin, z1 + inset, x2 - inset, hMax, z2 - inset};
            case CEILING -> new float[]{x1 + inset, 1.0f - hMax, z1 + inset, x2 - inset, 1.0f - hMin, z2 - inset};
            case WALL -> switch (facing) {
                case NORTH -> new float[]{x1 + inset, y1 + inset, 1.0f - hMax, x2 - inset, y2 - inset, 1.0f - hMin};
                case SOUTH -> new float[]{x1 + inset, y1 + inset, hMin, x2 - inset, y2 - inset, hMax};
                case WEST -> new float[]{1.0f - hMax, y1 + inset, z1 + inset, 1.0f - hMin, y2 - inset, z2 - inset};
                default -> new float[]{hMin, y1 + inset, z1 + inset, hMax, y2 - inset, z2 - inset}; // EAST
            };
        };
    }

    private static void emitChipBox(
            List<BakedQuad> out,
            float[] b,
            Direction exposedFace,
            int exposedUvRot,
            TextureAtlasSprite topSprite,
            TextureAtlasSprite sideSprite,
            int exposedTintIndex,
            boolean exposedEmissive
    ) {
        float x1 = b[0], y1 = b[1], z1 = b[2];
        float x2 = b[3], y2 = b[4], z2 = b[5];

        for (Direction dir : Direction.values()) {
            boolean isExposed = (dir == exposedFace);
            TextureAtlasSprite sprite = isExposed ? topSprite : sideSprite;
            int tintIdx = isExposed ? exposedTintIndex : -1;
            boolean emissive = isExposed && exposedEmissive;
            int uvRot = isExposed ? exposedUvRot : 0;
            out.add(bakeFace(dir, x1, y1, z1, x2, y2, z2, sprite, tintIdx, emissive, uvRot));
        }
    }

    private static BakedQuad bakeFace(
            Direction dir,
            float x1, float y1, float z1,
            float x2, float y2, float z2,
            TextureAtlasSprite sprite,
            int tintIndex,
            boolean emissive,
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

        float nx = dir.getStepX();
        float ny = dir.getStepY();
        float nz = dir.getStepZ();

        QuadBakingVertexConsumer baker = new QuadBakingVertexConsumer();
        baker.setSprite(sprite);
        baker.setDirection(dir);
        baker.setTintIndex(tintIndex);
        baker.setShade(!emissive);
        baker.setHasAmbientOcclusion(!emissive);

        for (int i = 0; i < 4; i++) {
            float[] uv = BASE_UVS[(i + uvRotSteps) & 3];
            var v = baker.addVertex(pos[i][0], pos[i][1], pos[i][2])
                    .setColor(255, 255, 255, 255)
                    .setUv(sprite.getU(uv[0]), sprite.getV(uv[1]))
                    .setNormal(nx, ny, nz);
            if (emissive) {
                v.setLight(LightTexture.FULL_BRIGHT);
            }
        }
        return baker.bakeQuad();
    }
}
