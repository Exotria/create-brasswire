package com.exotria.createbrasswire.client.screen;

import com.exotria.createbrasswire.client.render.ClientFxParticleEngine;
import com.exotria.createbrasswire.config.BrasswireConfig;
import com.exotria.createbrasswire.content.fx.IFxEmitterHost;
import com.exotria.createbrasswire.content.gate.WireGateBlockEntity;
import com.exotria.createbrasswire.core.fx.FxEmitterSpec;
import com.exotria.createbrasswire.core.fx.FxEmitterSpec.FxMode;
import com.exotria.createbrasswire.core.value.WireColor;
import com.exotria.createbrasswire.core.value.WireValue;
import com.exotria.createbrasswire.network.FxEmitterConfigPayload;
import com.exotria.createbrasswire.network.ModuleConfigPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Configuration & Searchable Particle Browser GUI for the 3x3 Consolidated FX Emitter chip.
 *
 * <p>Supports all 3 modes ({@code Particles}, {@code Trail}, {@code Tesla Arc}), a searchable
 * particle browser populated from {@code BuiltInRegistries.PARTICLE_TYPE} (curated survival-safe
 * presets pinned at top; full modded registry unlocked for Creative/OP or server config), and a
 * zero-packet local-only {@code Preview} burst button.
 */
public class FxEmitterScreen extends AbstractBrasswireScreen {

    private static final int PANEL_W = 384;
    private static final int PANEL_H = 234;
    private static final int VISIBLE_PARTICLE_ROWS = 6;

    private static final int[] COLOR_PRESETS = {
            0xFBBF24, // Brass Amber
            0x38BDF8, // Avionics Cyan
            0x34D399, // Emerald
            0xEF4444, // Alert Crimson
            0xA78BFA, // Violet
            0xF8FAFC  // Crisp White
    };

    private final IFxEmitterHost fxBe;
    private final int slot;
    private final boolean allowFullRegistry;
    private final List<ClientFxParticleEngine.BrowsableParticle> allParticles;

    private FxMode mode;
    private String selectedParticleId;
    private String searchQuery = "";
    private int scrollOffset = 0;

    private String draftColorHex;
    private String draftRate;
    private String draftSize;
    private String draftSpread;
    private String draftWidth;
    private String draftLifetime;
    private String draftIntensity;
    private String draftLabel;

    private final List<Button> particleRowButtons = new ArrayList<>();
    private List<ClientFxParticleEngine.BrowsableParticle> filteredParticles = new ArrayList<>();

    public FxEmitterScreen(IFxEmitterHost fxBe, int slot) {
        super(Component.translatable("screen.create_brasswire.fx_emitter"));
        this.fxBe = fxBe;
        this.slot = slot;

        Minecraft mc = Minecraft.getInstance();
        boolean creativeOrOp = mc.player != null && (mc.player.isCreative() || mc.player.hasPermissions(2));
        boolean serverAllowAll = BrasswireConfig.SERVER_SPEC.isLoaded() && BrasswireConfig.SERVER.fxAllowAllParticlesInSurvival.get();
        this.allowFullRegistry = creativeOrOp || serverAllowAll;
        this.allParticles = ClientFxParticleEngine.listBrowsableParticles(this.allowFullRegistry);

        IFxEmitterHost.SlotView fs = fxBe.getFxSlotView(slot);
        this.mode = fs != null ? fs.getMode() : FxMode.PARTICLES;
        this.selectedParticleId = fs != null ? fs.getParticleId() : FxEmitterSpec.DEFAULT_PARTICLE_ID;
        this.draftColorHex = String.format(Locale.ROOT, "#%06X", (fs != null ? fs.getDefaultColorRgb() : FxEmitterSpec.DEFAULT_PARTICLE_RGB) & 0xFFFFFF);
        this.draftRate = formatNum(fs != null ? fs.getDefaultRateHz() : FxEmitterSpec.DEFAULT_RATE_HZ);
        this.draftSize = formatNum(fs != null ? fs.getDefaultSize() : FxEmitterSpec.DEFAULT_SIZE);
        this.draftSpread = formatNum(fs != null ? fs.getDefaultSpread() : FxEmitterSpec.DEFAULT_SPREAD);
        this.draftWidth = formatNum(fs != null ? fs.getDefaultWidth() : FxEmitterSpec.DEFAULT_WIDTH);
        this.draftLifetime = formatNum(fs != null ? fs.getDefaultLifetimeSec() : FxEmitterSpec.DEFAULT_LIFETIME_SEC);
        this.draftIntensity = formatNum(fs != null ? fs.getDefaultIntensity() : FxEmitterSpec.DEFAULT_ARC_INTENSITY);
        this.draftLabel = fs != null ? fs.getLabel() : "";
    }

    @Override
    protected void init() {
        clearWidgets();
        particleRowButtons.clear();

        int left = (width - PANEL_W) / 2;
        int top = (height - PANEL_H) / 2;

        // --- Mode selector tabs across top (left + 8 .. left + 376) ---
        int tabW = 118;
        FxMode[] modes = FxMode.values();
        for (int i = 0; i < modes.length; i++) {
            FxMode m = modes[i];
            Button tabBtn = Button.builder(
                    Component.literal((m == mode ? "> " : "") + m.displayName()),
                    btn -> {
                        if (this.mode != m) {
                            this.mode = m;
                            init();
                        }
                    }
            ).bounds(left + 8 + i * (tabW + 6), top + 20, tabW, 18).build();
            tabBtn.active = (m != mode);
            addRenderableWidget(tabBtn);
        }

        // --- Mode-specific left pane ---
        if (mode == FxMode.PARTICLES) {
            initParticleBrowserPane(left, top);
        }

        // --- Right pane: shared Label + Color + Mode numeric parameters ---
        initParametersPane(left, top);

        // --- Bottom Apply / Cancel ---
        addRenderableWidget(Button.builder(Component.literal("Apply"), btn -> applyAndClose())
                .bounds(left + 194, top + 210, 88, 18).build());
        addRenderableWidget(Button.builder(Component.literal("Cancel"), btn -> onClose())
                .bounds(left + 288, top + 210, 88, 18).build());

        if (mode == FxMode.PARTICLES) {
            refreshParticleList();
        }
    }

    private void initParticleBrowserPane(int left, int top) {
        EditBox searchBox = new EditBox(font, left + 8, top + 44, 152, 16, Component.literal("Search particles"));
        searchBox.setValue(searchQuery);
        searchBox.setHint(Component.literal("Search particles..."));
        searchBox.setResponder(s -> {
            searchQuery = s;
            scrollOffset = 0;
            refreshParticleList();
        });
        addRenderableWidget(searchBox);

        addRenderableWidget(Button.builder(Component.literal("^"), btn -> {
            if (scrollOffset > 0) {
                scrollOffset--;
                refreshParticleList();
            }
        }).bounds(left + 164, top + 64, 20, 20).build());

        addRenderableWidget(Button.builder(Component.literal("v"), btn -> {
            if (scrollOffset + VISIBLE_PARTICLE_ROWS < filteredParticles.size()) {
                scrollOffset++;
                refreshParticleList();
            }
        }).bounds(left + 164, top + 164, 20, 20).build());

        for (int i = 0; i < VISIBLE_PARTICLE_ROWS; i++) {
            int rowIdx = i;
            Button rowBtn = Button.builder(Component.empty(), btn -> {
                int idx = scrollOffset + rowIdx;
                if (idx >= 0 && idx < filteredParticles.size()) {
                    selectedParticleId = filteredParticles.get(idx).id();
                    refreshParticleList();
                }
            }).bounds(left + 8, top + 64 + i * 20, 152, 18).build();
            particleRowButtons.add(rowBtn);
            addRenderableWidget(rowBtn);
        }

        // Local-only Preview burst button (zero server packets)
        addRenderableWidget(Button.builder(Component.translatable("ui.create_brasswire.fx.preview"), btn -> triggerLocalPreview())
                .bounds(left + 8, top + 210, 88, 18).build());
    }

    private void initParametersPane(int left, int top) {
        int rx = left + 194;

        EditBox labelBox = new EditBox(font, rx + 42, top + 44, 140, 16, Component.literal("Label"));
        labelBox.setMaxLength(48);
        labelBox.setValue(draftLabel);
        labelBox.setHint(Component.literal("Optional slot label"));
        labelBox.setResponder(s -> draftLabel = s);
        addRenderableWidget(labelBox);

        // Color hex input + 6 quick preset swatches
        EditBox colorBox = new EditBox(font, rx + 42, top + 66, 118, 16, Component.literal("Color"));
        colorBox.setMaxLength(24);
        colorBox.setValue(draftColorHex);
        colorBox.setResponder(s -> draftColorHex = s);
        addRenderableWidget(colorBox);

        for (int i = 0; i < COLOR_PRESETS.length; i++) {
            int rgb = COLOR_PRESETS[i];
            addRenderableWidget(Button.builder(Component.literal(" "), btn -> {
                draftColorHex = String.format(Locale.ROOT, "#%06X", rgb);
                colorBox.setValue(draftColorHex);
            }).bounds(rx + i * 31, top + 86, 27, 14).build());
        }

        // Mode-specific numeric defaults
        int py = top + 108;
        switch (mode) {
            case PARTICLES -> {
                addNumericField(rx, py, "Rate", draftRate, val -> draftRate = val, "5");
                addNumericField(rx, py + 22, "Size", draftSize, val -> draftSize = val, "1.0");
                addNumericField(rx, py + 44, "Spread", draftSpread, val -> draftSpread = val, "0.15");
            }
            case TRAIL -> {
                addNumericField(rx, py, "Width", draftWidth, val -> draftWidth = val, "0.14");
                addNumericField(rx, py + 22, "Life(s)", draftLifetime, val -> draftLifetime = val, "1.5");
            }
            case TESLA_ARC -> {
                addNumericField(rx, py, "Power", draftIntensity, val -> draftIntensity = val, "1.0");
            }
        }
    }

    private void addNumericField(int rx, int y, String name, String initial, java.util.function.Consumer<String> onChange, String hint) {
        EditBox box = new EditBox(font, rx + 68, y, 114, 16, Component.literal(name));
        box.setMaxLength(16);
        box.setValue(initial);
        box.setHint(Component.literal(hint));
        box.setResponder(onChange);
        addRenderableWidget(box);
    }

    private void triggerLocalPreview() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level instanceof ClientLevel clientLevel) {
            ClientFxParticleEngine.spawnLocalPreviewBurst(
                    clientLevel,
                    fxBe.getBlockPos(),
                    fxBe.getBlockState(),
                    slot,
                    selectedParticleId,
                    resolveDraftColorRgb(),
                    parseDouble(draftSize, FxEmitterSpec.DEFAULT_SIZE),
                    parseDouble(draftSpread, FxEmitterSpec.DEFAULT_SPREAD)
            );
        }
    }

    private void refreshParticleList() {
        filteredParticles = new ArrayList<>();
        String q = searchQuery.trim().toLowerCase(Locale.ROOT);
        for (ClientFxParticleEngine.BrowsableParticle p : allParticles) {
            if (!q.isEmpty()
                    && !p.id().toLowerCase(Locale.ROOT).contains(q)
                    && !p.displayName().toLowerCase(Locale.ROOT).contains(q)) {
                continue;
            }
            filteredParticles.add(p);
        }
        scrollOffset = Math.max(0, Math.min(scrollOffset, Math.max(0, filteredParticles.size() - VISIBLE_PARTICLE_ROWS)));
        for (int i = 0; i < particleRowButtons.size(); i++) {
            Button btn = particleRowButtons.get(i);
            int idx = scrollOffset + i;
            if (idx < filteredParticles.size()) {
                ClientFxParticleEngine.BrowsableParticle p = filteredParticles.get(idx);
                boolean sel = p.id().equals(selectedParticleId);
                String prefix = sel ? "> " : (p.curated() ? "* " : "");
                btn.setMessage(Component.literal(trimEllipsis(prefix + p.displayName(), 22)));
                btn.visible = true;
                btn.active = !sel;
            } else {
                btn.visible = false;
            }
        }
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (mode == FxMode.PARTICLES && scrollY != 0) {
            int left = (width - PANEL_W) / 2;
            if (mouseX < left + 188) {
                int delta = scrollY > 0 ? -1 : 1;
                int max = Math.max(0, filteredParticles.size() - VISIBLE_PARTICLE_ROWS);
                int next = Math.max(0, Math.min(max, scrollOffset + delta));
                if (next != scrollOffset) {
                    scrollOffset = next;
                    refreshParticleList();
                    return true;
                }
            }
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    private int resolveDraftColorRgb() {
        return WireColor.decodeRgb(WireValue.ofString(draftColorHex == null ? "" : draftColorHex.trim()), FxEmitterSpec.DEFAULT_PARTICLE_RGB);
    }

    private void applyAndClose() {
        int colorRgb = resolveDraftColorRgb();
        double rate = FxEmitterSpec.clampRateHz(parseDouble(draftRate, FxEmitterSpec.DEFAULT_RATE_HZ));
        double size = FxEmitterSpec.clampSize(parseDouble(draftSize, FxEmitterSpec.DEFAULT_SIZE));
        double spread = FxEmitterSpec.clampSpread(parseDouble(draftSpread, FxEmitterSpec.DEFAULT_SPREAD));
        double widthVal = FxEmitterSpec.clampWidth(parseDouble(draftWidth, FxEmitterSpec.DEFAULT_WIDTH));
        double life = FxEmitterSpec.clampLifetimeSec(parseDouble(draftLifetime, FxEmitterSpec.DEFAULT_LIFETIME_SEC));
        double intensity = FxEmitterSpec.clampArcIntensity(parseDouble(draftIntensity, FxEmitterSpec.DEFAULT_ARC_INTENSITY));
        String label = draftLabel == null ? "" : draftLabel;
        if (fxBe instanceof WireGateBlockEntity) {
            CompoundTag cfg = new CompoundTag();
            cfg.putString("Mode", mode.serializedName());
            cfg.putString("ParticleId", selectedParticleId);
            cfg.putInt("DefColor", colorRgb);
            cfg.putDouble("DefRate", rate);
            cfg.putDouble("DefSize", size);
            cfg.putDouble("DefSpread", spread);
            cfg.putDouble("DefWidth", widthVal);
            cfg.putDouble("DefLife", life);
            cfg.putDouble("DefIntensity", intensity);
            cfg.putString("Label", label);
            PacketDistributor.sendToServer(new ModuleConfigPayload(fxBe.getBlockPos(), slot, "fx_emitter", cfg));
        } else {
            PacketDistributor.sendToServer(new FxEmitterConfigPayload(
                    fxBe.getBlockPos(),
                    slot,
                    mode,
                    selectedParticleId,
                    colorRgb,
                    rate,
                    size,
                    spread,
                    widthVal,
                    life,
                    intensity,
                    label
            ));
        }
        onClose();
    }

    @Override
    protected void renderPanelBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        int left = (width - PANEL_W) / 2;
        int top = (height - PANEL_H) / 2;
        drawBrassPanel(graphics, left, top, PANEL_W, PANEL_H);
        graphics.fill(left + 188, top + 42, left + 189, top + PANEL_H - 8, 0xFF334155);

        if (mode != FxMode.PARTICLES) {
            int bx = left + 8;
            int by = top + 44;
            graphics.fill(bx, by, bx + 174, by + 160, 0xFF0F172A);
            graphics.renderOutline(bx, by, 174, 160, 0xFF475569);
        }
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        int left = (width - PANEL_W) / 2;
        int top = (height - PANEL_H) / 2;
        int rx = left + 194;

        graphics.drawString(font, "FX Emitter [#" + (slot + 1) + "] - " + mode.displayName(), left + 8, top + 5, 0xFBBF24, false);

        // Right-pane labels
        graphics.drawString(font, "Label:", rx, top + 48, 0xCBD5E1, false);
        graphics.drawString(font, "Color:", rx, top + 70, 0xCBD5E1, false);

        // Live color swatch box next to Color field
        int liveRgb = resolveDraftColorRgb();
        graphics.fill(rx + 164, top + 66, rx + 182, top + 82, 0xFF000000 | liveRgb);
        graphics.renderOutline(rx + 164, top + 66, 18, 16, 0xFFD9A441);

        // Paint color pips on top of the 6 preset buttons
        for (int i = 0; i < COLOR_PRESETS.length; i++) {
            int px = rx + i * 31;
            graphics.fill(px + 3, top + 89, px + 24, top + 97, 0xFF000000 | COLOR_PRESETS[i]);
        }

        int py = top + 112;
        switch (mode) {
            case PARTICLES -> {
                graphics.drawString(font, "Rate (Hz):", rx, py, 0xCBD5E1, false);
                graphics.drawString(font, "Size:", rx, py + 22, 0xCBD5E1, false);
                graphics.drawString(font, "Spread:", rx, py + 44, 0xCBD5E1, false);
                graphics.drawString(font, "ID: " + trimEllipsis(selectedParticleId, 24), rx, top + 176, 0x38BDF8, false);
                String gateNote = allowFullRegistry
                        ? "Full registry (" + allParticles.size() + " types)"
                        : "Curated presets (*); OP for all";
                graphics.drawString(font, gateNote, left + 8, top + 190, 0x94A3B8, false);
                graphics.drawString(font, "Local-only burst", left + 100, top + 215, 0x64748B, false);
            }
            case TRAIL -> {
                graphics.drawString(font, "Width:", rx, py, 0xCBD5E1, false);
                graphics.drawString(font, "Life (s):", rx, py + 22, 0xCBD5E1, false);
                graphics.drawString(font, "Trail Ribbon Mode", left + 16, top + 54, 0x38BDF8, false);
                graphics.drawWordWrap(font, Component.literal(
                        "Draws a glowing ribbon behind moving Sable airships, contraptions, or a wired Target entity.\n\nPorts: Active, Target, Color, Width, Lifetime."),
                        left + 16, top + 72, 158, 0xCBD5E1);
            }
            case TESLA_ARC -> {
                graphics.drawString(font, "Intensity:", rx, py, 0xCBD5E1, false);
                graphics.drawString(font, "Tesla Arc Mode", left + 16, top + 54, 0x60A5FA, false);
                graphics.drawWordWrap(font, Component.literal(
                        "Projects a jagged electric bolt between StartPos (or this chip) and EndPos or a wired Target.\n\nPorts: Active, StartPos, EndPos, Target, Color, Intensity."),
                        left + 16, top + 72, 158, 0xCBD5E1);
            }
        }
    }

    private static double parseDouble(String raw, double def) {
        if (raw == null || raw.isBlank()) return def;
        try {
            double v = Double.parseDouble(raw.trim());
            return Double.isFinite(v) ? v : def;
        } catch (NumberFormatException ignored) {
            return def;
        }
    }

    private static String formatNum(double v) {
        if (Math.abs(v - Math.rint(v)) < 1e-6) {
            return Long.toString(Math.round(v));
        }
        String s = String.format(Locale.ROOT, "%.2f", v);
        while (s.contains(".") && (s.endsWith("0") || s.endsWith("."))) {
            s = s.substring(0, s.length() - 1);
        }
        return s;
    }

    private static String trimEllipsis(String s, int maxChars) {
        if (s == null || s.length() <= maxChars) return s == null ? "" : s;
        return s.substring(0, Math.max(1, maxChars - 1)) + "~";
    }
}
