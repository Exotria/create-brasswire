package com.exotria.createbrasswire.core;

import com.exotria.createbrasswire.core.hud.WireHudLogic;
import com.exotria.createbrasswire.core.hud.WireHudLogic.ArBearing;
import com.exotria.createbrasswire.core.hud.WireHudLogic.HudBox;
import com.exotria.createbrasswire.core.hud.WireHudLogic.LinkStatus;
import com.exotria.createbrasswire.core.value.Vec3d;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class WireHudLogicTest {

    @Test
    void linkStatusClassifiesGreenAmberAndRedStaleness() {
        assertEquals(LinkStatus.GREEN, WireHudLogic.classifyLinkStatus(120L, 100L, true));
        assertEquals(LinkStatus.AMBER, WireHudLogic.classifyLinkStatus(160L, 100L, true));
        assertEquals(LinkStatus.RED, WireHudLogic.classifyLinkStatus(250L, 100L, true));
        assertEquals(LinkStatus.RED, WireHudLogic.classifyLinkStatus(105L, 100L, false));
    }

    @Test
    void screenLayoutStaysInsideViewportAcross720pAnd1080pGuiScales() {
        int[][] viewports = {{320, 180}, {427, 240}, {640, 360}, {960, 540}};
        for (int[] vp : viewports) {
            for (int corner = 0; corner < 3; corner++) {
                HudBox box = WireHudLogic.computeScreenLayout(vp[0], vp[1], corner, true, true);
                assertTrue(box.x() >= 0 && box.y() >= 0, "Box must have non-negative origin");
                assertTrue(box.x() + box.width() <= vp[0], "Box must fit horizontally in " + vp[0]);
                assertTrue(box.y() + box.height() <= vp[1], "Box must fit vertically in " + vp[1]);
            }
        }
    }

    @Test
    void arBearingProjectsForwardAndSideTargetsAccurately() {
        // Facing South (+Z, yaw=0) looking at target directly South
        ArBearing ahead = WireHudLogic.projectArBearing(new Vec3d(0, 64, 0), 0.0f, new Vec3d(0, 64, 50), "DOCK");
        assertEquals(50.0, ahead.distance(), 1e-4);
        assertEquals("▲", ahead.arrow());
        assertTrue(ahead.formatted().contains("50m"));
        assertTrue(ahead.formatted().contains("DOCK"));

        // Target directly behind (North, -Z)
        ArBearing behind = WireHudLogic.projectArBearing(new Vec3d(0, 64, 0), 0.0f, new Vec3d(0, 64, -30), "HOME");
        assertEquals("▼", behind.arrow());
    }

    @Test
    void colorPaletteAndBarClampingHandleBounds() {
        assertEquals(-1.0, WireHudLogic.clampBarValue(-0.5));
        assertEquals(0.0, WireHudLogic.clampBarValue(0.0));
        assertEquals(1.0, WireHudLogic.clampBarValue(2.5));
        assertEquals(0xF05454, WireHudLogic.sanitizeAccentRgb(4.0));
        assertEquals(0x123456, WireHudLogic.sanitizeAccentRgb(0x123456));
    }
}
