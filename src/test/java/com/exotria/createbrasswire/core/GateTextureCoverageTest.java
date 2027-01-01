package com.exotria.createbrasswire.core;

import com.exotria.createbrasswire.core.gate.GateRegistry;
import com.exotria.createbrasswire.core.gate.WireGateOp;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertTrue;

class GateTextureCoverageTest {

    @Test
    void everyRegisteredGateAndChipStateHasATexturePng() {
        Path chipDir = Path.of("src/main/resources/assets/create_brasswire/textures/block/chip");
        assertTrue(Files.isDirectory(chipDir), "chip texture directory must exist");

        assertTrue(Files.isRegularFile(chipDir.resolve("chip_side.png")), "chip_side.png must exist");

        for (WireGateOp op : GateRegistry.all()) {
            Path png = chipDir.resolve("gate_" + op.id() + ".png");
            assertTrue(Files.isRegularFile(png), "Missing gate texture for " + op.id() + ": " + png);
        }

        List<String> chipSprites = List.of(
                "const_num", "const_str", "const_vec", "const_multi",
                "btn_mom_off", "btn_mom_on", "btn_tog_off", "btn_tog_on",
                "btn_cap_up", "btn_cap_down",
                "ind_off", "ind_on",
                "rs_read_off", "rs_read_on", "rs_write_off", "rs_write_on", "rs_split_off", "rs_split_on",
                "dt_idle", "dt_valid", "ds_idle", "ds_active",
                "rl_rx_off", "rl_rx_on", "rl_tx_off", "rl_tx_on",
                "lb_unbound", "lb_offline", "lb_ready",
                "vs_idle", "vs_active"
        );
        for (String sprite : chipSprites) {
            Path png = chipDir.resolve(sprite + ".png");
            assertTrue(Files.isRegularFile(png), "Missing chip state texture: " + png);
        }
        for (com.exotria.createbrasswire.core.port.LabelPlateIcon icon : com.exotria.createbrasswire.core.port.LabelPlateIcon.values()) {
            Path png = chipDir.resolve(icon.spriteKey() + ".png");
            assertTrue(Files.isRegularFile(png), "Missing label plate texture: " + png);
        }
    }
}
