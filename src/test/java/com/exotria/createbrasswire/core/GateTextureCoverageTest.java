package com.exotria.createbrasswire.core;

import com.exotria.createbrasswire.core.gate.GateRegistry;
import com.exotria.createbrasswire.core.gate.WireGateOp;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GateTextureCoverageTest {

    private static void assertHiResPng(Path png, String label) throws IOException {
        assertTrue(Files.isRegularFile(png), "Missing texture for " + label + ": " + png);
        BufferedImage img = ImageIO.read(png.toFile());
        assertNotNull(img, "Unreadable PNG for " + label + ": " + png);
        assertTrue(img.getWidth() >= 32 && img.getHeight() >= 32,
                "Expected >= 32x32 high-res texture for " + label + ", found " + img.getWidth() + "x" + img.getHeight());
    }

    @Test
    void everyRegisteredGateAndChipStateHasAHiResTexturePng() throws IOException {
        Path chipDir = Path.of("src/main/resources/assets/create_brasswire/textures/block/chip");
        assertTrue(Files.isDirectory(chipDir), "chip texture directory must exist");

        assertHiResPng(chipDir.resolve("chip_side.png"), "chip_side");

        for (WireGateOp op : GateRegistry.all()) {
            assertHiResPng(chipDir.resolve("gate_" + op.id() + ".png"), "gate_" + op.id());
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
                "vs_idle", "vs_active",
                "pid_needle",
                "fx_particles", "fx_trail", "fx_tesla",
                "black_box_idle", "black_box_active", "black_box_crit",
                "micro_slider_0", "micro_slider_1", "micro_slider_2", "micro_slider_3", "micro_slider_4",
                "micro_lever_0", "micro_lever_1", "micro_lever_2", "micro_lever_3", "micro_lever_4",
                "micro_rotary_0", "micro_rotary_1", "micro_rotary_2", "micro_rotary_3",
                "micro_guard_closed", "micro_locked",
                "terminal_post_closed", "terminal_post_open",
                "keypad_idle", "keypad_ok", "keypad_fail",
                "mini_digits_bg", "micro_dial_bg", "micro_bargraph_bg", "micro_scope_bg",
                "annunciator_off", "annunciator_on",
                "chime_idle", "chime_ring",
                "pod_unlinked", "pod_linked", "pod_occupied", "pod_locked",
                "packager_idle", "packager_active",
                "schematicannon_idle", "schematicannon_running",
                "manifest_empty", "manifest_ready", "manifest_complete",
                "block_reader_idle", "block_reader_active", "block_reader_linked",
                "cam_sequencer_bg", "cam_sequencer_icon",
                "curve_lut_bg", "curve_lut_icon",
                "filter_coupler_idle", "filter_coupler_active",
                "spline_track_idle", "spline_track_active",
                "chronometer_bg",
                "weather_sensor_idle", "weather_sensor_active",
                "accelerometer_idle", "accelerometer_impact",
                "target_inspect_idle", "target_inspect_active",
                "resonance_tag_on", "resonance_tag_off",
                "tag_sensor_idle", "tag_sensor_detected",
                "gps_compass_idle", "gps_compass_locked",
                "wireless_transceiver_idle", "wireless_transceiver_linked", "wireless_transceiver_tx",
                "breach_detector_armed", "breach_detector_alarm",
                "zone_census_idle", "zone_census_active",
                "sublevel_proximity_idle", "sublevel_proximity_active",
                "ultrasonic_idle", "ultrasonic_hit"
        );
        for (String sprite : chipSprites) {
            assertHiResPng(chipDir.resolve(sprite + ".png"), sprite);
        }
        for (com.exotria.createbrasswire.core.port.LabelPlateIcon icon : com.exotria.createbrasswire.core.port.LabelPlateIcon.values()) {
            assertHiResPng(chipDir.resolve(icon.spriteKey() + ".png"), icon.spriteKey());
        }
    }
}
