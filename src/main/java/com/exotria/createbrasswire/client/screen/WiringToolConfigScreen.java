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

    private EditBox hexBox;
    private Button colorModeBtn;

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
        int top = (height - 236) / 2;

        // Top-right quick mode cycle button (alongside Hold Shift+Right-click Radial Wheel)
        addRenderableWidget(Button.builder(modeLabel(), btn -> {
            mode = mode.step(1);
            btn.setMessage(modeLabel());
        }).bounds(left + 214, top + 2, 104, 14).build());

        addRenderableWidget(Button.builder(visibilityLabel(), btn -> {
            invisible = !invisible;
            btn.setMessage(visibilityLabel());
        }).bounds(left + 10, top + 24, 148, 18).build());

        colorModeBtn = addRenderableWidget(Button.builder(colorModeLabel(), btn -> {
            customColor = !customColor;
            btn.setMessage(colorModeLabel());
        }).bounds(left + 164, top + 24, 150, 18).build());

        addRenderableWidget(Button.builder(thicknessLabel(), btn -> {
            thicknessIdx = (thicknessIdx + 1) % THICKNESS_PRESETS.length;
            btn.setMessage(thicknessLabel());
        }).bounds(left + 10, top + 48, 148, 18).build());

        addRenderableWidget(Button.builder(sagLabel(), btn -> {
            sagIdx = (sagIdx + 1) % SAG_PRESETS.length;
            btn.setMessage(sagLabel());
        }).bounds(left + 164, top + 48, 150, 18).build());

        addRenderableWidget(Button.builder(anchorLabel(), btn -> {
            anchorMode = (anchorMode + 1) % 3;
            btn.setMessage(anchorLabel());
        }).bounds(left + 10, top + 72, 304, 18).build());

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
            }).bounds(bx, top + 106, 22, 18).build());
        }

        hexBox = new EditBox(font, left + 236, top + 107, 78, 16, Component.literal("Hex"));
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

        addRenderableWidget(Button.builder(Component.translatable("ui.create_brasswire.toolgun.open_browser"), btn -> {
            WiringToolSettings current = new WiringToolSettings(
                    invisible, customColor, colorRgb, THICKNESS_PRESETS[thicknessIdx],
                    SAG_PRESETS[sagIdx], anchorMode, mode, selectedChipId, favoriteChipIds,
                    wholeBlockScope, pasteMode, utilitySubMode);
            com.exotria.createbrasswire.client.ClientScreenOpener.openChipBrowser(current);
        }).bounds(left + 10, top + 202, 92, 20).build());

        addRenderableWidget(Button.builder(Component.translatable("ui.create_brasswire.toolgun.save"), btn -> applyAndClose())
                .bounds(left + 108, top + 202, 114, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("gui.cancel"), btn -> onClose())
                .bounds(left + 228, top + 202, 86, 20).build());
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
        String name = switch (anchorMode) {
            case WiringToolSettings.ANCHOR_EXACT_CLICK -> "Exact Click Point (Any Block)";
            case WiringToolSettings.ANCHOR_CENTER -> "Block / Chip Center";
            default -> "Smart (Auto Edge, No Crowding)";
        };
        return Component.literal("Pin Anchor: " + name);
    }

    private void applyAndClose() {
        Integer parsed = parseHexRgb(hexBox.getValue());
        int rgb = parsed != null ? parsed : colorRgb;
        WiringToolSettings next = new WiringToolSettings(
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
                utilitySubMode
        );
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
        int top = (height - 236) / 2;
        drawBrassPanel(graphics, left, top, 324, 236);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        int left = (width - 324) / 2;
        int top = (height - 236) / 2;

        graphics.drawString(font, title, left + 10, top + 5, 0xFBBF24, false);
        graphics.drawString(font, "Custom Wire Color:", left + 10, top + 95, 0xCBD5E1, false);
        graphics.drawString(font, "Hex:", left + 210, top + 111, 0xCBD5E1, false);

        for (int i = 0; i < COLOR_PRESETS.length; i++) {
            int bx = left + 10 + i * 24;
            graphics.fill(bx + 1, top + 126, bx + 21, top + 132, 0xFF000000 | COLOR_PRESETS[i]);
        }

        // Cable style preview bar
        graphics.fill(left + 10, top + 138, left + 314, top + 158, 0xFF0F172A);
        int barThickness = Math.max(1, Math.round(THICKNESS_PRESETS[thicknessIdx] * 1.8f));
        int previewColor = invisible ? 0x5538BDF8 : (0xFF000000 | (customColor ? colorRgb : 0x38BDF8));
        int midY = top + 148;
        graphics.fill(left + 18, midY - barThickness / 2, left + 140, midY - barThickness / 2 + barThickness, previewColor);
        String previewText = invisible ? "Hidden (shows when holding tool)" : (customColor ? String.format(Locale.ROOT, "#%06X", colorRgb) : "Auto Port Color");
        graphics.drawString(font, previewText, left + 148, top + 144, 0xE2E8F0, false);

        graphics.drawString(font, Component.translatable("ui.create_brasswire.toolgun.help_wheel"), left + 10, top + 166, 0x94A3B8, false);
        graphics.drawString(font, Component.translatable("ui.create_brasswire.toolgun.help_wire"), left + 10, top + 178, 0x64748B, false);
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
