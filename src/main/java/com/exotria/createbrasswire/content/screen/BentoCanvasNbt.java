package com.exotria.createbrasswire.content.screen;

import com.exotria.createbrasswire.core.screen.BentoCanvasLayout;
import com.exotria.createbrasswire.core.screen.BentoCanvasLayout.BentoPage;
import com.exotria.createbrasswire.core.screen.BentoCanvasLayout.BentoWidget;
import com.exotria.createbrasswire.core.screen.BentoCanvasLayout.ButtonAction;
import com.exotria.createbrasswire.core.screen.BentoCanvasLayout.CanvasDocument;
import com.exotria.createbrasswire.core.screen.BentoCanvasLayout.PanelStyle;
import com.exotria.createbrasswire.core.screen.BentoCanvasLayout.PlacementDepth;
import com.exotria.createbrasswire.core.screen.BentoCanvasLayout.WidgetKind;
import com.exotria.createbrasswire.core.screen.WireScreenLayout;
import com.exotria.createbrasswire.core.screen.WireScreenLedger;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

import java.util.ArrayList;
import java.util.List;

/**
 * NBT serializer/deserializer for {@link BentoCanvasLayout.CanvasDocument}.
 * Shared by {@code WireTouchscreenBlockEntity}, {@code ModuleConfigPayload}, and Clipboard copy/paste.
 */
public final class BentoCanvasNbt {

    private BentoCanvasNbt() {
    }

    public static CompoundTag writeDocument(CanvasDocument doc) {
        CanvasDocument safe = doc == null ? BentoCanvasLayout.defaultDocument() : doc;
        CompoundTag tag = new CompoundTag();
        tag.putInt("Schema", BentoCanvasLayout.SCHEMA_VERSION);
        tag.putString("Style", safe.style().serializedName());
        tag.putString("Depth", safe.depth().serializedName());
        tag.putString("Theme", safe.theme().serializedName());
        tag.putInt("GlassTint", safe.glassTintRgb() & 0xFFFFFF);
        tag.putInt("GlassOpacity", safe.glassOpacityPct());
        tag.putBoolean("LockPage", safe.lockPageToWire());
        tag.putString("Title", safe.title());
        tag.putBoolean("AutoSpan", safe.autoSpan());
        tag.putString("Scale", safe.scaleMode().serializedName());
        if (!safe.ledger().equals(WireScreenLedger.LedgerDocument.DEFAULT)) {
            tag.putString("Ledger", WireScreenLedger.encodeCompact(safe.ledger()));
        }

        ListTag pageList = new ListTag();
        for (int i = 0; i < BentoCanvasLayout.MAX_PAGES; i++) {
            BentoPage page = safe.page(i);
            CompoundTag pt = new CompoundTag();
            pt.putInt("Idx", page.index());
            pt.putString("Name", page.name());
            ListTag wList = new ListTag();
            for (BentoWidget w : page.widgets()) {
                CompoundTag wt = new CompoundTag();
                wt.putInt("Id", w.id());
                wt.putString("K", w.kind().serializedName());
                wt.putInt("X", w.x());
                wt.putInt("Y", w.y());
                wt.putInt("W", w.w());
                wt.putInt("H", w.h());
                if (!w.label().isEmpty()) {
                    wt.putString("L", w.label());
                }
                wt.putInt("Ch", w.channel());
                wt.putString("Act", w.action().serializedName());
                wt.putInt("TP", w.targetPage());
                wt.putDouble("Min", w.minValue());
                wt.putDouble("Max", w.maxValue());
                if (w.accentRgb() != 0) {
                    wt.putInt("Rgb", w.accentRgb() & 0xFFFFFF);
                }
                wList.add(wt);
            }
            pt.put("Widgets", wList);
            pageList.add(pt);
        }
        tag.put("Pages", pageList);
        return tag;
    }

    public static CanvasDocument readDocument(CompoundTag tag) {
        if (tag == null || tag.isEmpty()) {
            return BentoCanvasLayout.defaultDocument();
        }
        int schema = tag.contains("Schema") ? tag.getInt("Schema") : BentoCanvasLayout.SCHEMA_VERSION;
        PanelStyle style = PanelStyle.byName(tag.getString("Style"));
        PlacementDepth depth = PlacementDepth.byName(tag.getString("Depth"));
        WireScreenLayout.PhosphorTheme theme = WireScreenLayout.PhosphorTheme.byName(tag.getString("Theme"));
        int tint = tag.contains("GlassTint") ? (tag.getInt("GlassTint") & 0xFFFFFF) : BentoCanvasLayout.TINT_CYAN;
        int opacity = tag.contains("GlassOpacity") ? tag.getInt("GlassOpacity") : 22;
        boolean lockPage = tag.getBoolean("LockPage");
        String title = tag.getString("Title");
        boolean autoSpan = !tag.contains("AutoSpan") || tag.getBoolean("AutoSpan");
        com.exotria.createbrasswire.core.screen.ScreenSpanLayout.ScaleMode scaleMode =
                com.exotria.createbrasswire.core.screen.ScreenSpanLayout.ScaleMode.byName(tag.getString("Scale"));
        WireScreenLedger.LedgerDocument ledger = tag.contains("Ledger", Tag.TAG_STRING)
                ? WireScreenLedger.decodeCompact(tag.getString("Ledger"))
                : WireScreenLedger.LedgerDocument.DEFAULT;

        List<BentoPage> pages = new ArrayList<>(BentoCanvasLayout.MAX_PAGES);
        ListTag pageList = tag.getList("Pages", Tag.TAG_COMPOUND);
        for (int i = 0; i < pageList.size() && i < BentoCanvasLayout.MAX_PAGES; i++) {
            CompoundTag pt = pageList.getCompound(i);
            int idx = pt.contains("Idx") ? pt.getInt("Idx") : i;
            String name = pt.getString("Name");
            ListTag wList = pt.getList("Widgets", Tag.TAG_COMPOUND);
            List<BentoWidget> widgets = new ArrayList<>(Math.min(wList.size(), BentoCanvasLayout.MAX_WIDGETS_PER_PAGE));
            for (int j = 0; j < wList.size() && widgets.size() < BentoCanvasLayout.MAX_WIDGETS_PER_PAGE; j++) {
                CompoundTag wt = wList.getCompound(j);
                BentoWidget candidate = new BentoWidget(
                        wt.contains("Id") ? wt.getInt("Id") : (j + 1),
                        WidgetKind.byName(wt.getString("K")),
                        wt.getInt("X"),
                        wt.getInt("Y"),
                        wt.contains("W") ? wt.getInt("W") : 2,
                        wt.contains("H") ? wt.getInt("H") : 2,
                        wt.getString("L"),
                        wt.contains("Ch") ? wt.getInt("Ch") : 1,
                        ButtonAction.byName(wt.getString("Act")),
                        wt.getInt("TP"),
                        wt.contains("Min") ? wt.getDouble("Min") : 0.0,
                        wt.contains("Max") ? wt.getDouble("Max") : 1.0,
                        wt.contains("Rgb") ? wt.getInt("Rgb") : 0
                );
                // Enforce overlap invariant on load so malformed NBT cannot corrupt hit testing
                BentoPage temp = new BentoPage(idx, name, widgets);
                if (BentoCanvasLayout.canPlaceWidget(temp, candidate.x(), candidate.y(), candidate.w(), candidate.h(), -1)) {
                    widgets.add(candidate);
                }
            }
            pages.add(new BentoPage(idx, name, widgets));
        }

        if (pages.isEmpty()) {
            return BentoCanvasLayout.defaultDocument()
                    .withStyle(style)
                    .withDepth(depth)
                    .withTheme(theme)
                    .withTint(tint, opacity)
                    .withLockPageToWire(lockPage)
                    .withTitle(title)
                    .withAutoSpan(autoSpan)
                    .withScaleMode(scaleMode)
                    .withLedger(ledger);
        }

        return new CanvasDocument(schema, style, depth, theme, tint, opacity, lockPage, title, pages, autoSpan, scaleMode, ledger);
    }
}
