package com.exotria.createbrasswire.client.render;

import com.exotria.createbrasswire.compat.sable.SableHelper;
import com.exotria.createbrasswire.config.BrasswireConfig;
import com.exotria.createbrasswire.content.base.ChipGridGeometry;
import com.exotria.createbrasswire.content.fx.IFxEmitterHost;
import com.exotria.createbrasswire.core.fx.FxEmitterSpec;
import com.exotria.createbrasswire.core.fx.FxEmitterSpec.FxMode;
import com.exotria.createbrasswire.core.value.TargetRef;
import com.exotria.createbrasswire.core.value.Vec3d;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Client-side FPS-budgeted particle spawner and registry browser helper for {@link FxEmitterBlockEntity}.
 *
 * <p>Runs purely on the client from compact synced emitter state so active particle streams incur
 * zero continuous server packet spam and obey each player's personal {@code fxRenderDistance} and
 * {@code maxFxParticlesPerTick} caps.
 */
public final class ClientFxParticleEngine {

    public record BrowsableParticle(String id, String displayName, boolean curated, boolean colorable) {}

    private static final Map<Long, Double> SLOT_ACCUMULATORS = new HashMap<>();

    private ClientFxParticleEngine() {}

    public static void clear() {
        SLOT_ACCUMULATORS.clear();
    }

    /**
     * Resolves a safe {@link ParticleOptions} for the given ID, supporting {@code minecraft:dust}
     * with live RGB color + scale and every {@link SimpleParticleType} in {@code BuiltInRegistries.PARTICLE_TYPE}.
     */
    public static ParticleOptions resolveParticleOptions(String rawId, int colorRgb, double size) {
        String id = FxEmitterSpec.sanitizeParticleId(rawId);
        if (FxEmitterSpec.DEFAULT_PARTICLE_ID.equals(id)) {
            return makeDust(colorRgb, size);
        }
        ResourceLocation rl = ResourceLocation.tryParse(id);
        if (rl != null && BuiltInRegistries.PARTICLE_TYPE.containsKey(rl)) {
            ParticleType<?> type = BuiltInRegistries.PARTICLE_TYPE.get(rl);
            if (type == ParticleTypes.DUST) {
                return makeDust(colorRgb, size);
            }
            if (type instanceof SimpleParticleType simple) {
                return simple;
            }
        }
        return makeDust(colorRgb, size);
    }

    private static DustParticleOptions makeDust(int colorRgb, double size) {
        float r = ((colorRgb >> 16) & 0xFF) / 255.0f;
        float g = ((colorRgb >> 8) & 0xFF) / 255.0f;
        float b = (colorRgb & 0xFF) / 255.0f;
        float scale = (float) FxEmitterSpec.clampSize(size);
        return new DustParticleOptions(new Vector3f(r, g, b), scale);
    }

    /**
     * Builds the Searchable Particle Browser list: curated survival-safe presets pinned at the top,
     * followed by all registered {@link SimpleParticleType}s (from vanilla and installed mods) when
     * {@code allowFullRegistry} is {@code true}.
     */
    public static List<BrowsableParticle> listBrowsableParticles(boolean allowFullRegistry) {
        List<BrowsableParticle> result = new ArrayList<>();
        Set<String> seen = new HashSet<>();

        for (FxEmitterSpec.ParticlePreset preset : FxEmitterSpec.CURATED_PRESETS) {
            ResourceLocation rl = ResourceLocation.tryParse(preset.id());
            if (rl != null && BuiltInRegistries.PARTICLE_TYPE.containsKey(rl)) {
                result.add(new BrowsableParticle(preset.id(), preset.displayName(), true, preset.colorable()));
                seen.add(preset.id());
            }
        }

        if (allowFullRegistry) {
            List<BrowsableParticle> extras = new ArrayList<>();
            for (ResourceLocation rl : BuiltInRegistries.PARTICLE_TYPE.keySet()) {
                String id = rl.toString();
                if (seen.contains(id)) {
                    continue;
                }
                ParticleType<?> type = BuiltInRegistries.PARTICLE_TYPE.get(rl);
                if (type instanceof SimpleParticleType || type == ParticleTypes.DUST) {
                    boolean colorable = (type == ParticleTypes.DUST);
                    String pretty = prettifyParticlePath(rl);
                    extras.add(new BrowsableParticle(id, pretty, false, colorable));
                }
            }
            extras.sort(Comparator.comparing(BrowsableParticle::id));
            result.addAll(extras);
        }
        return result;
    }

    private static String prettifyParticlePath(ResourceLocation rl) {
        String path = rl.getPath().replace('_', ' ');
        String[] words = path.split("\\s+");
        StringBuilder sb = new StringBuilder();
        for (String w : words) {
            if (w.isEmpty()) continue;
            if (!sb.isEmpty()) sb.append(' ');
            sb.append(Character.toUpperCase(w.charAt(0))).append(w.substring(1).toLowerCase(Locale.ROOT));
        }
        if (!"minecraft".equals(rl.getNamespace())) {
            sb.append(" [").append(rl.getNamespace()).append(']');
        }
        return sb.toString();
    }

    /**
     * Local-only preview burst triggered from {@code FxEmitterScreen} (zero network traffic).
     */
    public static void spawnLocalPreviewBurst(
            ClientLevel level,
            BlockPos pos,
            BlockState state,
            int slot,
            String particleId,
            int colorRgb,
            double size,
            double spread
    ) {
        if (level == null || pos == null || state == null) {
            return;
        }
        Vec3 localAnchor = Vec3.atLowerCornerOf(pos).add(ChipGridGeometry.getSlotAnchorLocal(state, slot));
        Vec3 origin = SableHelper.projectToGlobal(level, localAnchor);
        ParticleOptions opts = resolveParticleOptions(particleId, colorRgb, size);
        RandomSource rand = level.random;
        double sp = Math.max(0.08, FxEmitterSpec.clampSpread(spread));
        for (int i = 0; i < 8; i++) {
            double ox = (rand.nextDouble() - 0.5) * 2.0 * sp;
            double oy = rand.nextDouble() * sp + 0.08;
            double oz = (rand.nextDouble() - 0.5) * 2.0 * sp;
            double vx = (rand.nextDouble() - 0.5) * 0.06;
            double vy = 0.04 + rand.nextDouble() * 0.06;
            double vz = (rand.nextDouble() - 0.5) * 0.06;
            level.addParticle(opts, origin.x + ox, origin.y + oy, origin.z + oz, vx, vy, vz);
        }
    }

    /**
     * Per-client-tick particle emitter pass obeying {@code fxRenderDistance} and {@code maxFxParticlesPerTick}.
     */
    public static void onClientTick() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.isPaused() || !(mc.level instanceof ClientLevel level) || mc.player == null) {
            return;
        }
        int budget = BrasswireConfig.CLIENT_SPEC.isLoaded() ? BrasswireConfig.CLIENT.maxFxParticlesPerTick.get() : 64;
        if (budget <= 0) {
            return;
        }
        double renderDist = BrasswireConfig.CLIENT_SPEC.isLoaded() ? BrasswireConfig.CLIENT.fxRenderDistance.get() : 48.0;
        double renderDistSq = renderDist * renderDist;
        double maxRadius = BrasswireConfig.SERVER_SPEC.isLoaded() ? BrasswireConfig.SERVER.fxMaxEffectRadius.get() : 32.0;

        Vec3 camPos = mc.gameRenderer.getMainCamera().getPosition();
        RandomSource rand = level.random;
        int spawnedThisTick = 0;

        for (BlockPos pos : ClientWireRegistry.getNodesNearGlobal(level, camPos, renderDist + 2.0)) {
            if (spawnedThisTick >= budget) {
                break;
            }
            if (!(level.getBlockEntity(pos) instanceof IFxEmitterHost fxHost) || !fxHost.hasAnyFxEmitter()) {
                continue;
            }
            Vec3 blockGlobal = SableHelper.projectToGlobal(level, Vec3.atCenterOf(pos));
            if (camPos.distanceToSqr(blockGlobal) > renderDistSq) {
                continue;
            }

            BlockState state = fxHost.getBlockState();
            for (int s = 0; s < ChipGridGeometry.MAX_SLOTS; s++) {
                if (spawnedThisTick >= budget) {
                    break;
                }
                IFxEmitterHost.SlotView slot = fxHost.getFxSlotView(s);
                long key = (pos.asLong() * 31L) ^ s;
                if (slot == null || !slot.isActive() || slot.getMode() != FxMode.PARTICLES) {
                    SLOT_ACCUMULATORS.remove(key);
                    continue;
                }

                double acc = SLOT_ACCUMULATORS.getOrDefault(key, 0.0) + (slot.getLiveRateHz() / 20.0);
                int count = (int) Math.floor(acc);
                if (count <= 0) {
                    SLOT_ACCUMULATORS.put(key, acc);
                    continue;
                }
                SLOT_ACCUMULATORS.put(key, acc - count);

                Vec3 origin = resolveEmissionOrigin(level, pos, state, s, slot, maxRadius);
                ParticleOptions opts = resolveParticleOptions(slot.getLiveParticleId(), slot.getLiveColorRgb(), slot.getLiveSize());
                double spread = slot.getLiveSpread();
                Vec3d vel = slot.getLiveVelocity();

                int toSpawn = Math.min(count, budget - spawnedThisTick);
                for (int i = 0; i < toSpawn; i++) {
                    double ox = (rand.nextDouble() - 0.5) * 2.0 * spread;
                    double oy = (rand.nextDouble() - 0.5) * 2.0 * spread;
                    double oz = (rand.nextDouble() - 0.5) * 2.0 * spread;
                    level.addParticle(opts, origin.x + ox, origin.y + oy, origin.z + oz, vel.x(), vel.y(), vel.z());
                    spawnedThisTick++;
                }
            }
        }
    }

    /**
     * Resolves the world-space emission point for a slot (Target entity/block → wired Pos → chip face anchor).
     */
    public static Vec3 resolveEmissionOrigin(
            ClientLevel level,
            BlockPos pos,
            BlockState state,
            int slotIndex,
            IFxEmitterHost.SlotView slot,
            double maxRadius
    ) {
        Vec3 chipGlobal = SableHelper.projectToGlobal(
                level,
                Vec3.atLowerCornerOf(pos).add(ChipGridGeometry.getSlotAnchorLocal(state, slotIndex))
        );
        Vec3d originRef = new Vec3d(chipGlobal.x, chipGlobal.y, chipGlobal.z);

        TargetRef target = slot.getLiveTarget();
        if (target != null && target.isValid()) {
            Vec3 resolvedTarget = resolveClientTargetPos(level, target);
            if (resolvedTarget != null) {
                Vec3d clamped = FxEmitterSpec.clampPointWithinRadius(
                        originRef, new Vec3d(resolvedTarget.x, resolvedTarget.y, resolvedTarget.z), maxRadius);
                return new Vec3(clamped.x(), clamped.y(), clamped.z());
            }
        }

        if (slot.hasCustomPos()) {
            Vec3d clamped = FxEmitterSpec.clampPointWithinRadius(originRef, slot.getLivePos(), maxRadius);
            return new Vec3(clamped.x(), clamped.y(), clamped.z());
        }
        return chipGlobal;
    }

    public static Vec3 resolveClientTargetPos(ClientLevel level, TargetRef target) {
        if (target == null || !target.isValid() || level == null) {
            return null;
        }
        if (target.kind() == TargetRef.Kind.ENTITY && target.uuid() != null) {
            UUID id = target.uuid();
            for (Entity e : level.entitiesForRendering()) {
                if (id.equals(e.getUUID())) {
                    return e.getBoundingBox().getCenter();
                }
            }
        } else if (target.kind() == TargetRef.Kind.BLOCK && target.blockPos() != null) {
            BlockPos bp = new BlockPos(target.blockPos().x(), target.blockPos().y(), target.blockPos().z());
            return SableHelper.projectToGlobal(level, Vec3.atCenterOf(bp));
        }
        return null;
    }
}
