package com.exotria.createbrasswire.network;

import com.exotria.createbrasswire.CreateBrasswire;
import com.exotria.createbrasswire.content.screen.WireTouchscreenBlockEntity;
import com.exotria.createbrasswire.core.screen.BentoCanvasLayout;
import com.exotria.createbrasswire.core.screen.WireScreenLedger;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.Arrays;

/**
 * Lightweight S2C delta packet for {@link WireTouchscreenBlockEntity} runtime telemetry.
 *
 * <p>Transmits only live channel numbers, touch state, active page, packed Ledger cursor/scroll
 * state, and (only when dirty) text feeds—avoiding re-serializing the static 4-page
 * {@code CanvasDocument} widget tree or triggering chunk updates on 5 Hz numeric ticks.
 */
public record TouchscreenStatePayload(
        BlockPos pos,
        int activePage,
        int accentRgb,
        boolean cameraLinked,
        double touchX,
        double touchY,
        boolean touchPulsing,
        double[] outValues,
        double[] inNumbers,
        boolean includeStrings,
        String[] inText,
        String screenFeed,
        int[] scrollKeys,
        int[] scrollValues,
        int ledgerPacked
) implements CustomPacketPayload {

    private static final int MAX_SCROLL_ENTRIES = 48;

    public static final Type<TouchscreenStatePayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(CreateBrasswire.MOD_ID, "touchscreen_state"));

    public TouchscreenStatePayload(
            BlockPos pos,
            int activePage,
            int accentRgb,
            boolean cameraLinked,
            double touchX,
            double touchY,
            boolean touchPulsing,
            double[] outValues,
            double[] inNumbers,
            boolean includeStrings,
            String[] inText,
            String screenFeed,
            int[] scrollKeys,
            int[] scrollValues
    ) {
        this(pos, activePage, accentRgb, cameraLinked, touchX, touchY, touchPulsing,
                outValues, inNumbers, includeStrings, inText, screenFeed, scrollKeys, scrollValues,
                packLedgerState(-1, -1, 0, 0));
    }

    public TouchscreenStatePayload {
        pos = pos == null ? BlockPos.ZERO : pos.immutable();
        activePage = BentoCanvasLayout.clampInt(activePage, 0, BentoCanvasLayout.MAX_PAGES - 1);
        accentRgb = accentRgb & 0xFFFFFF;
        touchX = BentoCanvasLayout.clamp01(touchX);
        touchY = BentoCanvasLayout.clamp01(touchY);
        outValues = copyFixedDoubles(outValues, BentoCanvasLayout.MAX_CHANNELS);
        inNumbers = copyFixedDoubles(inNumbers, BentoCanvasLayout.MAX_CHANNELS);
        if (includeStrings) {
            String[] safeText = new String[BentoCanvasLayout.MAX_CHANNELS];
            for (int i = 0; i < BentoCanvasLayout.MAX_CHANNELS; i++) {
                String raw = (inText != null && i < inText.length && inText[i] != null) ? inText[i] : "";
                safeText[i] = raw.length() > BentoCanvasLayout.MAX_TEXT_BOX_CHARS
                        ? raw.substring(0, BentoCanvasLayout.MAX_TEXT_BOX_CHARS)
                        : raw;
            }
            inText = safeText;
            String rawFeed = screenFeed == null ? "" : screenFeed;
            screenFeed = rawFeed.length() > BentoCanvasLayout.MAX_TEXT_BOX_CHARS
                    ? rawFeed.substring(0, BentoCanvasLayout.MAX_TEXT_BOX_CHARS)
                    : rawFeed;
        } else {
            inText = new String[0];
            screenFeed = "";
        }
        int scrollLen = (scrollKeys == null || scrollValues == null)
                ? 0
                : Math.min(MAX_SCROLL_ENTRIES, Math.min(scrollKeys.length, scrollValues.length));
        scrollKeys = scrollLen == 0 ? new int[0] : Arrays.copyOf(scrollKeys, scrollLen);
        scrollValues = scrollLen == 0 ? new int[0] : Arrays.copyOf(scrollValues, scrollLen);
    }

    public static int packLedgerState(int selectedCol, int selectedRow, int scrollCol, int scrollRow) {
        int sc = BentoCanvasLayout.clampInt(selectedCol + 1, 0, WireScreenLedger.MAX_COLS);
        int sr = BentoCanvasLayout.clampInt(selectedRow + 1, 0, WireScreenLedger.MAX_ROWS);
        int vc = BentoCanvasLayout.clampInt(scrollCol, 0, WireScreenLedger.MAX_COLS - 1);
        int vr = BentoCanvasLayout.clampInt(scrollRow, 0, WireScreenLedger.MAX_ROWS - 1);
        return (sc & 0xFF) | ((sr & 0xFF) << 8) | ((vc & 0xFF) << 16) | ((vr & 0xFF) << 24);
    }

    public int ledgerSelectedCol() {
        int raw = ledgerPacked & 0xFF;
        return (raw >= 1 && raw <= WireScreenLedger.MAX_COLS) ? (raw - 1) : -1;
    }

    public int ledgerSelectedRow() {
        int raw = (ledgerPacked >>> 8) & 0xFF;
        return (raw >= 1 && raw <= WireScreenLedger.MAX_ROWS) ? (raw - 1) : -1;
    }

    public int ledgerScrollCol() {
        return BentoCanvasLayout.clampInt((ledgerPacked >>> 16) & 0xFF, 0, WireScreenLedger.MAX_COLS - 1);
    }

    public int ledgerScrollRow() {
        return BentoCanvasLayout.clampInt((ledgerPacked >>> 24) & 0xFF, 0, WireScreenLedger.MAX_ROWS - 1);
    }

    private static double[] copyFixedDoubles(double[] src, int len) {
        double[] dst = new double[len];
        if (src != null) {
            System.arraycopy(src, 0, dst, 0, Math.min(src.length, len));
        }
        return dst;
    }

    public static final StreamCodec<FriendlyByteBuf, TouchscreenStatePayload> STREAM_CODEC = new StreamCodec<>() {
        @Override
        public TouchscreenStatePayload decode(FriendlyByteBuf buf) {
            BlockPos pos = buf.readBlockPos();
            int activePage = buf.readVarInt();
            int accentRgb = buf.readInt() & 0xFFFFFF;
            byte flags = buf.readByte();
            boolean cam = (flags & 1) != 0;
            boolean pulsing = (flags & 2) != 0;
            boolean includeStrings = (flags & 4) != 0;
            double tx = buf.readDouble();
            double ty = buf.readDouble();
            double[] outs = new double[BentoCanvasLayout.MAX_CHANNELS];
            double[] ins = new double[BentoCanvasLayout.MAX_CHANNELS];
            for (int i = 0; i < BentoCanvasLayout.MAX_CHANNELS; i++) {
                outs[i] = buf.readDouble();
            }
            for (int i = 0; i < BentoCanvasLayout.MAX_CHANNELS; i++) {
                ins[i] = buf.readDouble();
            }
            String[] texts = new String[0];
            String feed = "";
            if (includeStrings) {
                texts = new String[BentoCanvasLayout.MAX_CHANNELS];
                for (int i = 0; i < BentoCanvasLayout.MAX_CHANNELS; i++) {
                    texts[i] = buf.readUtf(BentoCanvasLayout.MAX_TEXT_BOX_CHARS);
                }
                feed = buf.readUtf(BentoCanvasLayout.MAX_TEXT_BOX_CHARS);
            }
            int scrollCount = BentoCanvasLayout.clampInt(buf.readVarInt(), 0, MAX_SCROLL_ENTRIES);
            int[] sKeys = new int[scrollCount];
            int[] sVals = new int[scrollCount];
            for (int i = 0; i < scrollCount; i++) {
                sKeys[i] = buf.readVarInt();
                sVals[i] = Math.max(0, buf.readVarInt());
            }
            int ledgerPacked = buf.readInt();
            return new TouchscreenStatePayload(
                    pos, activePage, accentRgb, cam, tx, ty, pulsing,
                    outs, ins, includeStrings, texts, feed, sKeys, sVals, ledgerPacked
            );
        }

        @Override
        public void encode(FriendlyByteBuf buf, TouchscreenStatePayload p) {
            buf.writeBlockPos(p.pos());
            buf.writeVarInt(p.activePage());
            buf.writeInt(p.accentRgb() & 0xFFFFFF);
            int flags = (p.cameraLinked() ? 1 : 0)
                    | (p.touchPulsing() ? 2 : 0)
                    | (p.includeStrings() ? 4 : 0);
            buf.writeByte(flags);
            buf.writeDouble(p.touchX());
            buf.writeDouble(p.touchY());
            for (int i = 0; i < BentoCanvasLayout.MAX_CHANNELS; i++) {
                buf.writeDouble(p.outValues()[i]);
            }
            for (int i = 0; i < BentoCanvasLayout.MAX_CHANNELS; i++) {
                buf.writeDouble(p.inNumbers()[i]);
            }
            if (p.includeStrings()) {
                for (int i = 0; i < BentoCanvasLayout.MAX_CHANNELS; i++) {
                    buf.writeUtf(p.inText()[i], BentoCanvasLayout.MAX_TEXT_BOX_CHARS);
                }
                buf.writeUtf(p.screenFeed(), BentoCanvasLayout.MAX_TEXT_BOX_CHARS);
            }
            int scrollCount = Math.min(p.scrollKeys().length, p.scrollValues().length);
            buf.writeVarInt(scrollCount);
            for (int i = 0; i < scrollCount; i++) {
                buf.writeVarInt(p.scrollKeys()[i]);
                buf.writeVarInt(p.scrollValues()[i]);
            }
            buf.writeInt(p.ledgerPacked());
        }
    };

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(TouchscreenStatePayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            Player player = context.player();
            if (player != null && player.level() != null && player.level().isClientSide
                    && player.level().getBlockEntity(payload.pos()) instanceof WireTouchscreenBlockEntity touchBe) {
                touchBe.applyClientLiveState(payload);
            }
        });
    }
}
