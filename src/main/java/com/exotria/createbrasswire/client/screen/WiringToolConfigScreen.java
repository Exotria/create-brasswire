package com.exotria.createbrasswire.client.screen;

import com.exotria.createbrasswire.content.tool.WiringToolSettings;
import com.exotria.createbrasswire.core.tool.ToolgunMode;
import com.exotria.createbrasswire.network.ToolSettingsPayload;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.Locale;

/**
 * Crisp non-blurred Brass Toolgun configuration screen (opened via Quick-Tap {@code Shift + Right-click}).
 * Lets players switch the active {@link ToolgunMode} and configure wire invisibility, custom color,
 * thickness, sag/tautness, and anchor mode.
 */
public class WiringToolConfigScreen extends AbstractBrasswireScreen {

    private static final float[] THICKNESS_PRESETS = {1.0f, 2.0f, 3.0f, 4.0f};
    private static final float[] SAG_PRESETS = {0.0f, 0.45f, 1.0f};

    private static final int[] COLOR_PRESETS = {
            0xD97706, // Brass / Copper
            0xE11D48, // Crimson
            0x22C55E, // Emerald
            0x38BDF8, // Cyan
            0xA855F7, // Purple
            0xFACC15, // Amber Yellow
            0xF1F5F9, // White
            0x334155  // Dark Conduit
    };
    private static final String[] COLOR_LABELS = {"Br", "R", "G", "C", "P", "Y", "W", "Dk"};

    private boolean invisible;
    private boolean customColor;
    private int colorRgb;
    private int thicknessIdx;
    private int sagIdx;
    private int anchorMode;
    private ToolgunMode mode;
    private final String selectedChipId;
    private final java.util.List<String> favoriteChipIds;
    private final boolean wholeBlockScope;
    private final boolean pasteMode;
    private final com.exotria.createbrasswire.core.tool.ToolgunUtilitySubMode utilitySubMode;
    private com.exotria.createbrasswire.core.tool.ToolgunScreenView screenView;
    private boolean magazineBarGraph;
    private boolean xrayConcealedWires;
    private int telemetryDisplayStyle;
    private boolean hoverFlowAnimation;
    private boolean stickySourceFanOut;
    private boolean allowWireSplice;

    private EditBox hexBox;
    private Button colorModeBtn;
    private Button screenViewBtn;
    private Button screenSubOptBtn;
    private Button lensBtn;

    public WiringToolConfigScreen(WiringToolSettings current) {
        super(Component.translatable("screen.create_brasswire.wiring_tool"));
        WiringToolSettings s = current == null ? WiringToolSettings.DEFAULT : current;
        this.invisible = s.invisible();
        this.customColor = s.customColor();
        this.colorRgb = s.colorRgb();
        this.thicknessIdx = nearestIndex(THICKNESS_PRESETS, s.thickness());
        this.sagIdx = nearestIndex(SAG_PRESETS, s.sag());
        this.anchorMode = s.anchorMode();
        this.mode = s.mode();
        this.selectedChipId = s.selectedChipId();
        this.favoriteChipIds = s.favoriteChipIds();
        this.wholeBlockScope = s.wholeBlockScope();
        this.pasteMode = s.pasteMode();
        this.utilitySubMode = s.utilitySubMode();
        this.screenView = s.screenView();
        this.magazineBarGraph = s.magazineBarGraph();
        this.xrayConcealedWires = s.xrayConcealedWires();
        this.telemetryDisplayStyle = s.telemetryDisplayStyle();
        this.hoverFlowAnimation = s.hoverFlowAnimation();
        this.stickySourceFanOut = s.stickySourceFanOut();
        this.allowWireSplice = s.allowWireSplice();
    }

    private boolean hasLensInstalled() {
        if (minecraft == null || minecraft.player == null) {
            return false;
        }
        var tool = com.exotria.createbrasswire.content.tool.WiringToolItem.findHeldTool(minecraft.player);
        return com.exotria.createbrasswire.content.tool.WiringToolItem.hasPrecisionLens(tool);
    }

    private static int nearestIndex(float[] arr, float val) {
        int best = 0;
        float bestDiff = Float.MAX_VALUE;
        for (int i = 0; i < arr.length; i++) {
            float d = Math.abs(arr[i] - val);
            if (d < bestDiff) {
                bestDiff = d;
                best = i;
            }
        }
        return best;
    }

    @Override
    protected void init() {
        clearWidgets();
        int left = (width - 324) / 2;
        int top = Math.max(2, (height - 236) / 2);

        // Top-right quick mode cycle button (alongside Hold Shift+Right-click Radial Wheel)
        addRenderableWidget(Button.builder(modeLabel(), btn -> {
            mode = mode.step(1);
            btn.setMessage(modeLabel());
        }).bounds(left + 214, top + 2, 104, 14).build());

        addRenderableWidget(Button.builder(visibilityLabel(), btn -> {
            invisible = !invisible;
            btn.setMessage(visibilityLabel());
        }).bounds(left + 10, top + 22, 148, 18).build());

        colorModeBtn = addRenderableWidget(Button.builder(colorModeLabel(), btn -> {
            customColor = !customColor;
            btn.setMessage(colorModeLabel());
        }).bounds(left + 164, top + 22, 150, 18).build());

        addRenderableWidget(Button.builder(thicknessLabel(), btn -> {
            thicknessIdx = (thicknessIdx + 1) % THICKNESS_PRESETS.length;
            btn.setMessage(thicknessLabel());
        }).bounds(left + 10, top + 44, 148, 18).build());

        addRenderableWidget(Button.builder(sagLabel(), btn -> {
            sagIdx = (sagIdx + 1) % SAG_PRESETS.length;
            btn.setMessage(sagLabel());
        }).bounds(left + 164, top + 44, 150, 18).build());

        addRenderableWidget(Button.builder(anchorLabel(), btn -> {
            anchorMode = (anchorMode + 1) % 3;
            btn.setMessage(anchorLabel());
        }).bounds(left + 10, top + 66, 148, 18).build());

        addRenderableWidget(Button.builder(hoverFlowLabel(), btn -> {
            hoverFlowAnimation = !hoverFlowAnimation;
            btn.setMessage(hoverFlowLabel());
        }).bounds(left + 164, top + 66, 150, 18).build());

        // 8 color preset swatches
        for (int i = 0; i < COLOR_PRESETS.length; i++) {
            final int rgb = COLOR_PRESETS[i];
            int bx = left + 10 + i * 24;
            addRenderableWidget(Button.builder(Component.literal(COLOR_LABELS[i]), btn -> {
                colorRgb = rgb;
                customColor = true;
                if (colorModeBtn != null) {
                    colorModeBtn.setMessage(colorModeLabel());
                }
                if (hexBox != null) {
                    hexBox.setValue(String.format(Locale.ROOT, "%06X", rgb));
                }
            }).bounds(bx, top + 98, 22, 18).build());
        }

        hexBox = new EditBox(font, left + 236, top + 99, 78, 16, Component.literal("Hex"));
        hexBox.setMaxLength(7);
        hexBox.setValue(String.format(Locale.ROOT, "%06X", colorRgb));
        hexBox.setResponder(text -> {
            Integer parsed = parseHexRgb(text);
            if (parsed != null) {
                colorRgb = parsed;
                customColor = true;
                if (colorModeBtn != null) {
                    colorModeBtn.setMessage(colorModeLabel());
                }
            }
        });
        addRenderableWidget(hexBox);

        // Diegetic Screen View + Context Display Option
        screenViewBtn = addRenderableWidget(Button.builder(screenViewLabel(), btn -> {
            screenView = screenView.step(1, hasLensInstalled());
            btn.setMessage(screenViewLabel());
            if (screenSubOptBtn != null) {
                screenSubOptBtn.setMessage(screenSubOptLabel());
            }
        }).bounds(left + 10, top + 150, 148, 18).build());

        screenSubOptBtn = addRenderableWidget(Button.builder(screenSubOptLabel(), btn -> {
            var activeView = screenView.resolveAvailable(hasLensInstalled());
            if (activeView == com.exotria.createbrasswire.core.tool.ToolgunScreenView.MAGAZINE) {
                magazineBarGraph = !magazineBarGraph;
            } else if (activeView == com.exotria.createbrasswire.core.tool.ToolgunScreenView.TELEMETRY) {
                telemetryDisplayStyle = (telemetryDisplayStyle + 1) % 4;
            } else {
                xrayConcealedWires = !xrayConcealedWires;
            }
            btn.setMessage(screenSubOptLabel());
        }).bounds(left + 164, top + 150, 150, 18).build());

        // Row: Precision Lens + Sticky Source Fan-Out + Opt-In Allow Wire Splice (off by default)
        lensBtn = addRenderableWidget(Button.builder(lensLabel(), btn -> {
            PacketDistributor.sendToServer(new com.exotria.createbrasswire.network.ToolgunSpecialActionPayload(
                    com.exotria.createbrasswire.network.ToolgunSpecialActionPayload.Action.TOGGLE_PRECISION_LENS,
                    net.minecraft.core.BlockPos.ZERO, 0, 0, ""));
            onClose();
        }).bounds(left + 10, top + 172, 100, 18).build());

        addRenderableWidget(Button.builder(stickyFanOutLabel(), btn -> {
            stickySourceFanOut = !stickySourceFanOut;
            btn.setMessage(stickyFanOutLabel());
        }).bounds(left + 114, top + 172, 98, 18).build());

        addRenderableWidget(Button.builder(allowSpliceLabel(), btn -> {
            allowWireSplice = !allowWireSplice;
            btn.setMessage(allowSpliceLabel());
        }).bounds(left + 216, top + 172, 98, 18).build());

        addRenderableWidget(Button.builder(Component.translatable("ui.create_brasswire.toolgun.open_browser"), btn -> {
            WiringToolSettings current = buildCurrentSettings(colorRgb);
            com.exotria.createbrasswire.client.ClientScreenOpener.openChipBrowser(current);
        }).bounds(left + 10, top + 206, 92, 20).build());

        addRenderableWidget(Button.builder(Component.translatable("ui.create_brasswire.toolgun.save"), btn -> applyAndClose())
                .bounds(left + 108, top + 206, 114, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("gui.cancel"), btn -> onClose())
                .bounds(left + 228, top + 206, 86, 20).build());
    }

    private Component modeLabel() {
        return Component.translatable("ui.create_brasswire.toolgun.mode_button",
                Component.translatable(mode.nameTranslationKey()));
    }

    private Component visibilityLabel() {
        return Component.literal("Wire: " + (invisible ? "Invisible (Tool-Only)" : "Visible"));
    }

    private Component colorModeLabel() {
        return Component.literal("Color: " + (customColor ? "Custom Hex" : "Auto (Port Type)"));
    }

    private Component thicknessLabel() {
        return Component.literal("Size: " + WiringToolSettings.thicknessLabel(THICKNESS_PRESETS[thicknessIdx]));
    }

    private Component sagLabel() {
        return Component.literal("Sag: " + WiringToolSettings.sagLabel(SAG_PRESETS[sagIdx]));
    }

    private Component anchorLabel() {
        return Component.translatable(switch (anchorMode) {
            case WiringToolSettings.ANCHOR_EXACT_CLICK -> "ui.create_brasswire.toolgun.anchor_exact";
            case WiringToolSettings.ANCHOR_CENTER -> "ui.create_brasswire.toolgun.anchor_center";
            default -> "ui.create_brasswire.toolgun.anchor_smart";
        });
    }

    private Component hoverFlowLabel() {
        return Component.translatable(hoverFlowAnimation
                ? "ui.create_brasswire.toolgun.hover_flow_on"
                : "ui.create_brasswire.toolgun.hover_flow_off");
    }

    private Component screenViewLabel() {
        var resolved = screenView.resolveAvailable(hasLensInstalled());
        return Component.translatable("ui.create_brasswire.toolgun.screen_view_btn",
                Component.translatable(resolved.nameTranslationKey()));
    }

    private Component screenSubOptLabel() {
        var resolved = screenView.resolveAvailable(hasLensInstalled());
        if (resolved == com.exotria.createbrasswire.core.tool.ToolgunScreenView.MAGAZINE) {
            return Component.translatable(magazineBarGraph
                    ? "ui.create_brasswire.toolgun.mag_bars"
                    : "ui.create_brasswire.toolgun.mag_nums");
        }
        if (resolved == com.exotria.createbrasswire.core.tool.ToolgunScreenView.TELEMETRY) {
            return Component.translatable("ui.create_brasswire.toolgun.tele_style",
                    WiringToolSettings.telemetryStyleLabel(telemetryDisplayStyle));
        }
        return Component.translatable(xrayConcealedWires
                ? "ui.create_brasswire.toolgun.xray_on"
                : "ui.create_brasswire.toolgun.xray_off");
    }

    private Component lensLabel() {
        return Component.translatable(hasLensInstalled()
                ? "ui.create_brasswire.toolgun.lens_installed_short"
                : "ui.create_brasswire.toolgun.lens_install_short");
    }

    private Component stickyFanOutLabel() {
        return Component.translatable(stickySourceFanOut
                ? "ui.create_brasswire.toolgun.sticky_fanout_on"
                : "ui.create_brasswire.toolgun.sticky_fanout_off");
    }

    private Component allowSpliceLabel() {
        return Component.translatable(allowWireSplice
                ? "ui.create_brasswire.toolgun.splice_on"
                : "ui.create_brasswire.toolgun.splice_off");
    }

    private WiringToolSettings buildCurrentSettings(int rgb) {
        return new WiringToolSettings(
                invisible,
                customColor,
                rgb,
                THICKNESS_PRESETS[thicknessIdx],
                SAG_PRESETS[sagIdx],
                anchorMode,
                mode,
                selectedChipId,
                favoriteChipIds,
                wholeBlockScope,
                pasteMode,
                utilitySubMode,
                screenView.resolveAvailable(hasLensInstalled()),
                magazineBarGraph,
                xrayConcealedWires,
                telemetryDisplayStyle,
                hoverFlowAnimation,
                stickySourceFanOut,
                allowWireSplice
        );
    }

    private void applyAndClose() {
        Integer parsed = parseHexRgb(hexBox.getValue());
        int rgb = parsed != null ? parsed : colorRgb;
        WiringToolSettings next = buildCurrentSettings(rgb);
        if (minecraft != null && minecraft.player != null) {
            net.minecraft.world.item.ItemStack main = minecraft.player.getMainHandItem();
            if (main.getItem() instanceof com.exotria.createbrasswire.content.tool.WiringToolItem) {
                main.set(com.exotria.createbrasswire.registry.ModDataComponents.TOOL_SETTINGS.get(), next);
                if (mode != ToolgunMode.WIRE) {
                    main.remove(com.exotria.createbrasswire.registry.ModDataComponents.PENDING_WIRE.get());
                }
            } else {
                net.minecraft.world.item.ItemStack off = minecraft.player.getOffhandItem();
                if (off.getItem() instanceof com.exotria.createbrasswire.content.tool.WiringToolItem) {
                    off.set(com.exotria.createbrasswire.registry.ModDataComponents.TOOL_SETTINGS.get(), next);
                    if (mode != ToolgunMode.WIRE) {
                        off.remove(com.exotria.createbrasswire.registry.ModDataComponents.PENDING_WIRE.get());
                    }
                }
            }
        }
        PacketDistributor.sendToServer(new ToolSettingsPayload(next));
        onClose();
    }

    @Override
    protected void renderPanelBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        int left = (width - 324) / 2;
        int top = Math.max(2, (height - 236) / 2);
        drawBrassPanel(graphics, left, top, 324, 236);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        int left = (width - 324) / 2;
        int top = Math.max(2, (height - 236) / 2);

        graphics.drawString(font, title, left + 10, top + 5, 0xFBBF24, false);
        graphics.drawString(font, "Custom Wire Color:", left + 10, top + 87, 0xCBD5E1, false);
        graphics.drawString(font, "Hex:", left + 210, top + 103, 0xCBD5E1, false);

        for (int i = 0; i < COLOR_PRESETS.length; i++) {
            int bx = left + 10 + i * 24;
            graphics.fill(bx + 1, top + 118, bx + 21, top + 123, 0xFF000000 | COLOR_PRESETS[i]);
        }

        // Cable style preview bar
        graphics.fill(left + 10, top + 128, left + 314, top + 144, 0xFF0F172A);
        int barThickness = Math.max(1, Math.round(THICKNESS_PRESETS[thicknessIdx] * 1.8f));
        int basePreviewRgb = customColor ? colorRgb : 0x38BDF8;
        int previewColor = invisible ? 0x5538BDF8 : (0xFF000000 | basePreviewRgb);
        int midY = top + 136;
        int barLeft = left + 18;
        int barRight = left + 140;
        int barTop = midY - barThickness / 2;
        graphics.fill(barLeft, barTop, barRight, barTop + barThickness, previewColor);
        if (hoverFlowAnimation) {
            int span = barRight - barLeft;
            int halfSpan = span / 2;
            long period = com.exotria.createbrasswire.core.port.WireFlowBeadMath.CYCLE_PERIOD_MS;
            double frac = Math.floorMod(net.minecraft.Util.getMillis(), period) / (double) period;
            int casingArgb = 0xFF000000 | com.exotria.createbrasswire.core.port.WireFlowBeadMath.computeBeadCasingRgb(basePreviewRgb);
            int coreArgb = 0xFF000000 | com.exotria.createbrasswire.core.port.WireFlowBeadMath.computeBeadHighlightRgb(basePreviewRgb);
            int casingY0 = barTop - 1;
            int casingY1 = barTop + barThickness + 1;
            for (int b = 0; b < 2; b++) {
                int cx = barLeft + (int) Math.round(frac * halfSpan) + b * halfSpan;
                int x0 = Math.max(barLeft, cx - 5);
                int x1 = Math.min(barRight, cx + 5);
                if (x1 > x0) {
                    graphics.fill(x0, casingY0, x1, casingY1, casingArgb);
                }
                int kx0 = Math.max(barLeft, cx - 3);
                int kx1 = Math.min(barRight, cx + 3);
                if (kx1 > kx0) {
                    graphics.fill(kx0, casingY0, kx1, casingY1, coreArgb);
                }
            }
        }
        String previewText = invisible ? "Hidden (shows with tool)" : (customColor ? String.format(Locale.ROOT, "#%06X", colorRgb) : "Auto Port Color");
        graphics.drawString(font, previewText, left + 148, top + 132, 0xE2E8F0, false);

        String helpWheel = font.plainSubstrByWidth(
                Component.translatable("ui.create_brasswire.toolgun.help_wheel").getString(), 304);
        graphics.drawString(font, helpWheel, left + 10, top + 193, 0x94A3B8, false);
    }

    private static Integer parseHexRgb(String s) {
        if (s == null) return null;
        String clean = s.trim();
        if (clean.startsWith("#")) clean = clean.substring(1);
        if (clean.startsWith("0x") || clean.startsWith("0X")) clean = clean.substring(2);
        if (clean.length() != 6) return null;
        try {
            return Integer.parseInt(clean, 16) & 0xFFFFFF;
        } catch (NumberFormatException ignored) {
            return null;
        }
    }
}
