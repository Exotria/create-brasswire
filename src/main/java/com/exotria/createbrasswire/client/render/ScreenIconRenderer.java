package com.exotria.createbrasswire.client.render;

import com.exotria.createbrasswire.config.BrasswireConfig;
import com.exotria.createbrasswire.content.logistics.ManifestRecipeSeeder;
import com.exotria.createbrasswire.core.value.MatchSpec;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.client.extensions.common.IClientFluidTypeExtensions;
import org.joml.Matrix4f;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Shared distance-culled flat-glass icon widget renderer for {@code ItemFilter} (with 1 Hz cycling
 * {@code #tag} candidates), {@code FluidId}, and {@code EffectId} across {@code WireScreen} modes.
 */
public final class ScreenIconRenderer {

    private static final int MAX_CACHE_ENTRIES = 256;

    private static final Map<String, List<ItemStack>> TAG_ICON_CACHE = new LinkedHashMap<>(64, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, List<ItemStack>> eldest) {
            return size() > MAX_CACHE_ENTRIES;
        }
    };

    private static final Map<String, ItemStack> ITEM_ICON_CACHE = new LinkedHashMap<>(64, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, ItemStack> eldest) {
            return size() > MAX_CACHE_ENTRIES;
        }
    };

    private ScreenIconRenderer() {}

    public static void clearCache() {
        TAG_ICON_CACHE.clear();
        ITEM_ICON_CACHE.clear();
    }

    public static double maxIconRenderDistance() {
        double configured = BrasswireConfig.CLIENT_SPEC.isLoaded()
                ? BrasswireConfig.CLIENT.screenRenderDistance.get()
                : 32.0;
        return Math.min(48.0, configured);
    }

    public static boolean isWithinIconDistance(double camDistSqr) {
        double max = maxIconRenderDistance();
        return camDistSqr <= max * max;
    }

    public static ItemStack resolveMatchSpecStack(MatchSpec spec) {
        if (spec == null || spec.isEmpty()) {
            return ItemStack.EMPTY;
        }
        if (spec.isTag()) {
            List<ItemStack> stacks = TAG_ICON_CACHE.computeIfAbsent(spec.id(), tagId -> {
                List<String> cands = ManifestRecipeSeeder.resolveTagCandidates(tagId);
                if (cands.isEmpty()) {
                    return List.of();
                }
                List<ItemStack> resolved = new ArrayList<>(Math.min(16, cands.size()));
                for (int i = 0; i < cands.size() && resolved.size() < 16; i++) {
                    ItemStack st = lookupItemStack(cands.get(i));
                    if (!st.isEmpty()) {
                        resolved.add(st);
                    }
                }
                return resolved.isEmpty() ? List.of() : List.copyOf(resolved);
            });
            if (stacks.isEmpty()) {
                return ItemStack.EMPTY;
            }
            int idx = (int) ((System.currentTimeMillis() / 1000L) % stacks.size());
            return stacks.get(Math.max(0, idx));
        }
        return lookupItemStack(spec.id());
    }

    private static ItemStack lookupItemStack(String itemId) {
        if (itemId == null || itemId.isBlank()) {
            return ItemStack.EMPTY;
        }
        return ITEM_ICON_CACHE.computeIfAbsent(itemId, id -> {
            ResourceLocation rl = ResourceLocation.tryParse(id);
            if (rl == null) {
                return ItemStack.EMPTY;
            }
            Item item = BuiltInRegistries.ITEM.getOptional(rl).orElse(null);
            return item != null ? new ItemStack(item) : ItemStack.EMPTY;
        });
    }

    public static boolean drawMatchSpecIcon(
            MatchSpec spec,
            float x,
            float y,
            float size,
            float z,
            PoseStack poseStack,
            MultiBufferSource buffers,
            @Nullable Level level,
            double camDistSqr
    ) {
        if (spec == null || spec.isEmpty()) {
            return false;
        }
        if (!isWithinIconDistance(camDistSqr)) {
            drawFallbackPip(buffers, poseStack.last().pose(), x, y, size, z,
                    spec.isTag() ? 0xFFD97706 : 0xFF38BDF8);
            return true;
        }
        ItemStack stack = resolveMatchSpecStack(spec);
        if (stack.isEmpty()) {
            drawFallbackPip(buffers, poseStack.last().pose(), x, y, size, z,
                    spec.isTag() ? 0xFFD97706 : 0xFF64748B);
            return false;
        }
        poseStack.pushPose();
        poseStack.translate(x + size * 0.5f, y + size * 0.5f, z);
        poseStack.scale(size, -size, 0.01f);
        Minecraft.getInstance().getItemRenderer().renderStatic(
                stack, ItemDisplayContext.GUI, LightTexture.FULL_BRIGHT,
                OverlayTexture.NO_OVERLAY, poseStack, buffers, level, 0
        );
        poseStack.popPose();
        return true;
    }

    public static boolean drawFluidIcon(
            String fluidId,
            float x,
            float y,
            float size,
            float z,
            PoseStack poseStack,
            MultiBufferSource buffers,
            double camDistSqr
    ) {
        if (fluidId == null || fluidId.isBlank()) {
            return false;
        }
        if (!isWithinIconDistance(camDistSqr)) {
            drawFallbackPip(buffers, poseStack.last().pose(), x, y, size, z, 0xFF38BDF8);
            return true;
        }
        ResourceLocation rl = ResourceLocation.tryParse(fluidId.trim());
        if (rl == null) {
            return false;
        }
        Fluid fluid = BuiltInRegistries.FLUID.getOptional(rl).orElse(Fluids.EMPTY);
        if (fluid == Fluids.EMPTY) {
            drawFallbackPip(buffers, poseStack.last().pose(), x, y, size, z, 0xFF38BDF8);
            return false;
        }
        IClientFluidTypeExtensions ext = IClientFluidTypeExtensions.of(fluid);
        ResourceLocation still = ext.getStillTexture();
        if (still == null) {
            drawFallbackPip(buffers, poseStack.last().pose(), x, y, size, z, 0xFF38BDF8);
            return false;
        }
        Minecraft mc = Minecraft.getInstance();
        TextureAtlasSprite sprite = mc.getTextureAtlas(InventoryMenu.BLOCK_ATLAS).apply(still);
        int tint = ext.getTintColor();
        if ((tint & 0xFF000000) == 0) {
            tint |= 0xFF000000;
        }
        drawTexturedQuad(buffers, poseStack.last().pose(), InventoryMenu.BLOCK_ATLAS, sprite, x, y, size, z, tint);
        return true;
    }

    public static boolean drawEffectIcon(
            String effectId,
            float x,
            float y,
            float size,
            float z,
            PoseStack poseStack,
            MultiBufferSource buffers,
            double camDistSqr
    ) {
        if (effectId == null || effectId.isBlank()) {
            return false;
        }
        if (!isWithinIconDistance(camDistSqr)) {
            drawFallbackPip(buffers, poseStack.last().pose(), x, y, size, z, 0xFFC084FC);
            return true;
        }
        ResourceLocation rl = ResourceLocation.tryParse(effectId.trim());
        if (rl == null) {
            return false;
        }
        Holder<MobEffect> holder = BuiltInRegistries.MOB_EFFECT.getHolder(rl).orElse(null);
        if (holder == null) {
            drawFallbackPip(buffers, poseStack.last().pose(), x, y, size, z, 0xFFC084FC);
            return false;
        }
        TextureAtlasSprite sprite = Minecraft.getInstance().getMobEffectTextures().get(holder);
        drawTexturedQuad(buffers, poseStack.last().pose(), sprite.atlasLocation(), sprite, x, y, size, z, 0xFFFFFFFF);
        return true;
    }

    public static boolean drawIconToken(
            String token,
            float x,
            float y,
            float size,
            float z,
            PoseStack poseStack,
            MultiBufferSource buffers,
            @Nullable Level level,
            double camDistSqr
    ) {
        if (token == null || token.isEmpty()) {
            return false;
        }
        if (token.startsWith("item:")) {
            return drawMatchSpecIcon(MatchSpec.ofItem(token.substring(5)), x, y, size, z, poseStack, buffers, level, camDistSqr);
        }
        if (token.startsWith("tag:")) {
            return drawMatchSpecIcon(MatchSpec.ofTag(token.substring(4)), x, y, size, z, poseStack, buffers, level, camDistSqr);
        }
        if (token.startsWith("fluid:")) {
            return drawFluidIcon(token.substring(6), x, y, size, z, poseStack, buffers, camDistSqr);
        }
        if (token.startsWith("effect:")) {
            return drawEffectIcon(token.substring(7), x, y, size, z, poseStack, buffers, camDistSqr);
        }
        return false;
    }

    private static void drawTexturedQuad(
            MultiBufferSource buffers,
            Matrix4f mat,
            ResourceLocation atlas,
            TextureAtlasSprite sprite,
            float x,
            float y,
            float size,
            float z,
            int argb
    ) {
        VertexConsumer vc = buffers.getBuffer(RenderType.text(atlas));
        int a = (argb >>> 24) & 0xFF;
        int r = (argb >>> 16) & 0xFF;
        int g = (argb >>> 8) & 0xFF;
        int b = argb & 0xFF;
        float u0 = sprite.getU0();
        float u1 = sprite.getU1();
        float v0 = sprite.getV0();
        float v1 = sprite.getV1();
        int light = LightTexture.FULL_BRIGHT;
        vc.addVertex(mat, x, y + size, z).setColor(r, g, b, a).setUv(u0, v1).setLight(light);
        vc.addVertex(mat, x + size, y + size, z).setColor(r, g, b, a).setUv(u1, v1).setLight(light);
        vc.addVertex(mat, x + size, y, z).setColor(r, g, b, a).setUv(u1, v0).setLight(light);
        vc.addVertex(mat, x, y, z).setColor(r, g, b, a).setUv(u0, v0).setLight(light);
    }

    private static void drawFallbackPip(
            MultiBufferSource buffers,
            Matrix4f mat,
            float x,
            float y,
            float size,
            float z,
            int argb
    ) {
        float inset = size * 0.22f;
        VertexConsumer vc = buffers.getBuffer(RenderType.textBackground());
        int a = (argb >>> 24) & 0xFF;
        int r = (argb >>> 16) & 0xFF;
        int g = (argb >>> 8) & 0xFF;
        int b = argb & 0xFF;
        int light = LightTexture.FULL_BRIGHT;
        vc.addVertex(mat, x + inset, y + size - inset, z).setColor(r, g, b, a).setLight(light);
        vc.addVertex(mat, x + size - inset, y + size - inset, z).setColor(r, g, b, a).setLight(light);
        vc.addVertex(mat, x + size - inset, y + inset, z).setColor(r, g, b, a).setLight(light);
        vc.addVertex(mat, x + inset, y + inset, z).setColor(r, g, b, a).setLight(light);
    }
}
