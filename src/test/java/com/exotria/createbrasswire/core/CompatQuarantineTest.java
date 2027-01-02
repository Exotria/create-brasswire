package com.exotria.createbrasswire.core;

import com.exotria.createbrasswire.content.foreign.DormantCompatWireNode;
import com.exotria.createbrasswire.core.compat.CompatQuarantine;
import com.exotria.createbrasswire.core.value.WireValue;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit tests for Fault-Tolerant Cross-Mod Compat Hygiene:
 * per-module {@link LinkageError} / {@link RuntimeException} circuit breaker, server config
 * {@code disabledCompatModules} kill-switch, {@link DormantCompatWireNode} fail-safe zero defaults,
 * and non-nagging once-per-session player join notice deduplication.
 */
class CompatQuarantineTest {

    @AfterEach
    void cleanup() {
        CompatQuarantine.resetAll();
    }

    @Test
    void circuitBreakerQuarantinesOnFirstLinkageErrorAndSkipsSubsequentCalls() {
        CompatQuarantine.resetAll();
        AtomicInteger calls = new AtomicInteger(0);

        boolean ok1 = CompatQuarantine.guardCall("broken_mod", "register", () -> {
            calls.incrementAndGet();
            throw new NoSuchMethodError("OldApi.removedMethod()");
        });
        assertFalse(ok1);
        assertTrue(CompatQuarantine.isQuarantined("broken_mod"));
        assertEquals(1, calls.get());

        // Subsequent calls short-circuit at zero cost without invoking the broken bridge again
        boolean ok2 = CompatQuarantine.guardCall("broken_mod", "poll", calls::incrementAndGet);
        assertFalse(ok2);
        assertEquals(1, calls.get());

        // Other mods stay completely unaffected
        String healthy = CompatQuarantine.guardSupply("healthy_mod", "poll", () -> "OK", "FALLBACK");
        assertEquals("OK", healthy);
        assertFalse(CompatQuarantine.isQuarantined("healthy_mod"));
    }

    @Test
    void configKillSwitchAndDormantStubProvideSafeZeroDefaults() {
        CompatQuarantine.resetAll();
        CompatQuarantine.setConfigDisabledModules(List.of("AE2", " gadgetsngizmos "));
        assertTrue(CompatQuarantine.isConfigDisabled("ae2"));
        assertTrue(CompatQuarantine.isDisabledOrQuarantined("gadgetsngizmos"));
        assertFalse(CompatQuarantine.isDisabledOrQuarantined("create"));

        DormantCompatWireNode stub = DormantCompatWireNode.of("gadgetsngizmos");
        assertEquals(WireValue.ZERO, stub.getOutputValue("Throttle"));
        assertEquals(WireValue.ZERO, stub.getOutputValue("AnyPort"));
        assertTrue(stub.getInspectTitle(0).contains("COMPAT OFFLINE"));
        assertEquals("[COMPAT OFFLINE]", stub.getExtraStatusBadge(0));
    }

    @Test
    void joinNoticeFiresAtMostOncePerPlayerSession() {
        CompatQuarantine.resetAll();
        UUID alice = UUID.randomUUID();
        assertFalse(CompatQuarantine.shouldNotifyPlayerOnJoin(alice), "No notice when 0 mods quarantined");

        CompatQuarantine.quarantine("sable", "API changed", new RuntimeException("boom"));
        assertTrue(CompatQuarantine.shouldNotifyPlayerOnJoin(alice), "First login notifies player");
        assertFalse(CompatQuarantine.shouldNotifyPlayerOnJoin(alice), "Dimension hops/respawns never re-nag");

        String notice = CompatQuarantine.formatJoinNotice();
        assertTrue(notice.contains("sable"));
        assertTrue(notice.contains("/brasswire compat"));
    }
}
