package com.exotria.createbrasswire.core.screen;

/**
 * Pure-Java read-only render contract for any {@code 12 × 12} Bento canvas host
 * ({@code WireTouchscreenBlockEntity}, future upgraded {@code WireScreenBlockEntity},
 * and moving Create contraption screen actors).
 */
public interface BentoRenderAccess {

    BentoCanvasLayout.CanvasDocument getDocument();

    int getActivePage();

    int getAccentRgb();

    boolean isCameraLinked();

    double getTouchX();

    double getTouchY();

    boolean isTouchPulsing();

    double getOutputChannel(int channel1Based);

    double getInputNumber(int channel1Based);

    String getCompactInputText(int channel1Based);

    String resolveTextBoxContent(BentoCanvasLayout.BentoWidget widget);

    String getScreenFeed();

    int getWidgetScrollOffset(int pageIndex, int widgetId);

    default int getSpanWidth() {
        return 1;
    }

    default int getSpanHeight() {
        return 1;
    }

    default int getSpanTileCol() {
        return 0;
    }

    default int getSpanTileRow() {
        return 0;
    }

    default WireScreenLedger.LedgerSnapshot getLedgerSnapshot() {
        return WireScreenLedger.evaluate(getDocument().ledger(), null, -1, -1);
    }

    default int getLedgerScrollCol() {
        return 0;
    }

    default int getLedgerScrollRow() {
        return 0;
    }
}
