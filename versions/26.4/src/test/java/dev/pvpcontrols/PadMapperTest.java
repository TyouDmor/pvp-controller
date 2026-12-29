package dev.pvpcontrols;

import com.mojang.blaze3d.platform.InputConstants;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class PadMapperTest {
    static final Sample CENTER = new Sample(0, 0, 0, 0, 0, 0, 0);
    static final Output W = Output.key(InputConstants.KEY_W),
            SPACE = Output.key(InputConstants.KEY_SPACE),
            CLICK = Output.button(InputConstants.MOUSE_BUTTON_LEFT);
    @TempDir Path dir;
    Settings settings;
    PadMapper mapper;
    final Set<Output> active = new HashSet<>();
    final List<String> edges = new ArrayList<>();
    final List<double[]> moves = new ArrayList<>();
    final List<Boolean> moveModes = new ArrayList<>();
    long clock;

    @BeforeEach void setup() throws Exception {
        settings = Settings.load(dir.resolve("controls.properties"));
        mapper = new PadMapper(settings, new PadMapper.Sink() {
            public void edge(Output out, boolean down) {
                assertTrue(down ? active.add(out) : active.remove(out), "Unbalanced edge " + out);
                edges.add(out + "/" + down);
            }
            public void move(double x, double y, boolean cursor) {
                moves.add(new double[]{x, y});
                moveModes.add(cursor);
            }
        });
        frame(CENTER);
    }
    void frame(Sample sample) { mapper.frame(sample, clock += 10_000_000); }
    void frame(Sample sample, boolean cursor) { mapper.frame(sample, clock += 10_000_000, cursor); }

    @Test void leftStickSweepHasExactlyEightKeyboardDirectionsAndNeutral() {
        Set<Set<Output>> seen = new HashSet<>();
        for (int radius = 0; radius <= 100; radius += 2) {
            for (int angle = 0; angle < 360; angle++) {
                double x = Math.cos(Math.toRadians(angle))*radius/100;
                double y = Math.sin(Math.toRadians(angle))*radius/100;
                frame(new Sample(x, y, 0, 0, 0, 0, 0));
                seen.add(Set.copyOf(active));
                assertFalse(active.contains(Output.key(x < 0 ? InputConstants.KEY_D : InputConstants.KEY_A)));
                assertFalse(active.contains(Output.key(y < 0 ? InputConstants.KEY_S : InputConstants.KEY_W)));
            }
        }
        var expected = new HashSet<Set<Output>>();
        for (String direction : List.of("", "A", "D", "W", "S", "AW", "AS", "DW", "DS")) {
            var keys = new HashSet<Output>();
            direction.chars().forEach(c -> keys.add(Output.parse(String.valueOf((char) c))));
            expected.add(keys);
        }
        assertEquals(expected, seen);
        assertTrue(moves.isEmpty());
    }

    @Test void sharedButtonsAndTriggerEmitOneDownAndOneUp() {
        settings.bindings()[0] = CLICK;
        var both = new Sample(0, 0, 0, 0, 0, 1, 1);
        for (int i = 0; i < 100; i++) frame(both);
        frame(new Sample(0, 0, 0, 0, 0, 0.50, 0)); // Trigger remains above release threshold.
        assertEquals(Set.of(CLICK), active);
        frame(CENTER);
        assertEquals(List.of(CLICK + "/true", CLICK + "/false"), edges);
    }

    @Test void eachButtonAndTriggerHasAtMostOneDestination() {
        for (int control = 0; control < 17; control++) {
            edges.clear();
            Sample hold = new Sample(0, 0, 0, 0, control == 15 ? 1 : 0,
                    control == 16 ? 1 : 0, control < 15 ? 1 << control : 0);
            for (int tick = 0; tick < 25; tick++) frame(hold);
            var out = settings.bindings()[control];
            assertEquals(out == null ? Set.of() : Set.of(out), active);
            frame(CENTER);
            assertEquals(out == null ? List.of() : List.of(out + "/true", out + "/false"), edges);
        }
    }

    @Test void menuCursorModeUsesSameButtonsAndIntegerMouseDeltas() {
        var held = new Sample(0, 0, 1, 0, 0, 1, 1);
        frame(held, true);
        assertEquals(Set.of(SPACE, CLICK), active);
        assertEquals(Boolean.TRUE, moveModes.getLast());
        assertArrayEquals(new double[]{20, 0}, moves.getLast(), 0);
        frame(CENTER, true);
        assertTrue(active.isEmpty());
        frame(new Sample(0, 0, -1, 0, 0, 0, 0), false);
        assertEquals(Boolean.FALSE, moveModes.getLast());
        assertArrayEquals(new double[]{-20, 0}, moves.getLast(), 0);
    }

    @Test void interruptionDuringAPressCancelsRestOfFrame() {
        mapper = new PadMapper(settings, new PadMapper.Sink() {
            public void edge(Output out, boolean down) {
                edges.add(out + "/" + down);
                if (down) mapper.reset(); // Losing focus or entering capture synchronously.
            }
            public void move(double x, double y, boolean cursor) { fail("Mouse moved after suspension"); }
        });
        frame(CENTER);
        Sample held = new Sample(0, -1, 1, 0, 1, 1, 1);
        frame(held);
        frame(held);
        assertEquals(List.of(W + "/true", W + "/false"), edges);
    }

    @Test void suspensionAndLostSamplesReleaseEverythingAndRequireNeutral() {
        var held = new Sample(0, -1, 0.9, 0, 0, 1, 1);
        for (boolean disconnected : new boolean[]{true, false}) {
            frame(held);
            assertEquals(Set.of(W, SPACE, CLICK), active);
            if (disconnected) frame(null); else mapper.reset();
            mapper.reset();
            assertTrue(active.isEmpty());
            int count = edges.size(), moveCount = moves.size();
            frame(held);
            assertEquals(count, edges.size());
            assertEquals(moveCount, moves.size());
            frame(CENTER);
        }
    }

    @Test void rightStickUsesRelativeIntegerDeltasAndRadialDeadzone() {
        frame(new Sample(0, 0, 0.1, 0.1, 0, 0, 0));
        assertTrue(moves.isEmpty());
        frame(new Sample(0, 0, 0, -1, 0, 0, 0));
        assertArrayEquals(new double[]{0, -20}, moves.getFirst(), 1e-8);
        // 5s clamps to 0.05s (100 counts diagonal -> 70.7106... per axis); remainder carries to next frame.
        mapper.frame(new Sample(0, 0, 1, 1, 0, 0, 0), clock += 5_000_000_000L);
        assertArrayEquals(new double[]{70, 70}, moves.getLast(), 0);
        mapper.frame(new Sample(0, 0, 1, 1, 0, 0, 0), clock += 50_000_000L);
        assertArrayEquals(new double[]{71, 71}, moves.getLast(), 0);
        for (double[] delta : moves) {
            assertEquals(Math.rint(delta[0]), delta[0]);
            assertEquals(Math.rint(delta[1]), delta[1]);
            assertTrue(delta[0] != 0 || delta[1] != 0);
        }
        // Returning to deadzone clears any leftover fractional remainder.
        frame(CENTER);
        int count = moves.size();
        mapper.frame(new Sample(0, 0, 0.17, 0, 0, 0, 0), clock += 10_000_000L);
        assertEquals(count, moves.size());
        assertTrue(edges.isEmpty());
    }

    @Test void responseCurveSoftensLowDeflectionAndClearsReversalRemainder() {
        double half = 0.58; // linear = (0.58 - 0.16) / (1 - 0.16) = 0.5
        Settings linearCfg = settings.withTuning(0.35, 0.16, 900, 1.0, 1.0, 1.0, 900, 0.55);
        Settings expoCfg = settings.withTuning(0.35, 0.16, 900, 2.0, 1.0, 1.0, 900, 0.55);
        List<double[]> linMoves = new ArrayList<>(), expoMoves = new ArrayList<>();
        PadMapper lin = new PadMapper(linearCfg, new PadMapper.Sink() {
            public void edge(Output o, boolean d) {}
            public void move(double x, double y, boolean c) { linMoves.add(new double[]{x, y}); }
        });
        PadMapper expo = new PadMapper(expoCfg, new PadMapper.Sink() {
            public void edge(Output o, boolean d) {}
            public void move(double x, double y, boolean c) { expoMoves.add(new double[]{x, y}); }
        });
        lin.frame(CENTER, 0); expo.frame(CENTER, 0);
        lin.frame(new Sample(0, 0, half, 0, 0, 0, 0), 10_000_000L);
        expo.frame(new Sample(0, 0, half, 0, 0, 0, 0), 10_000_000L);
        assertTrue(Math.abs(expoMoves.getFirst()[0]) < Math.abs(linMoves.getFirst()[0]));

        // Reversal discards opposing sub-count remainder instead of lagging behind.
        List<double[]> revMoves = new ArrayList<>();
        PadMapper rev = new PadMapper(linearCfg, new PadMapper.Sink() {
            public void edge(Output o, boolean d) {}
            public void move(double x, double y, boolean c) { revMoves.add(new double[]{x, y}); }
        });
        rev.frame(CENTER, 0);
        rev.frame(new Sample(0, 0, 0.25, 0, 0, 0, 0), 10_000_000L); // ~0.96 -> remX = +0.96
        rev.frame(new Sample(0, 0, -0.30, 0, 0, 0, 0), 20_000_000L); // ~-1.50 -> resets +0.96, emits -1
        assertEquals(-1.0, revMoves.getFirst()[0], 0);
    }

    @Test void physicalAndSimulatedHoldsCoexistInEitherOrder() {
        for (Output out : List.of(W, CLICK)) {
            var owners = new InputOwners();
            assertTrue(owners.physicalEdge(out, true));
            assertFalse(owners.simulatedEdge(out, true));
            assertFalse(owners.physicalEdge(out, false));
            assertTrue(owners.simulatedEdge(out, false));
            assertTrue(owners.simulatedEdge(out, true));
            assertFalse(owners.physicalEdge(out, true));
            assertFalse(owners.simulatedEdge(out, false));
            assertTrue(owners.physicalEdge(out, false));
            assertFalse(owners.down(out));
        }
    }

    @Test void configurationLoadsSavesAndRejectsCombos() throws Exception {
        Path cfg = dir.resolve("controls.properties");
        Files.writeString(cfg, "bind.a=MOUSE_4\nmoveDeadzone=0.49\n");
        Settings custom = Settings.load(cfg);
        assertEquals(Output.button(InputConstants.MOUSE_BUTTON_4), custom.bindings()[0]);
        assertEquals(0.49, custom.moveZone());
        Settings updated = custom.withBinding(1, Output.parse("F5"))
                .withTuning(0.30, 0.12, 1200, 2.2, 0.96, 0.80, 1100, 0.45);
        updated.save(cfg);
        Settings reloaded = Settings.load(cfg);
        assertEquals("F5", reloaded.bindings()[1].configName());
        assertEquals(0.30, reloaded.moveZone());
        assertEquals(0.12, reloaded.lookZone());
        assertEquals(1200, reloaded.lookRate());
        assertEquals(ResponseCurve.WIDE, reloaded.curvePreset());
        assertEquals(2.2, reloaded.lookCurve());
        assertEquals(0.96, reloaded.lookHorizontalScale());
        assertEquals(0.80, reloaded.lookVerticalScale());
        assertEquals(1100, reloaded.menuCursorSpeed());
        assertEquals(0.45, reloaded.triggerPoint());
        Files.writeString(cfg, "bind.a=W+SPACE\n");
        assertThrows(IllegalArgumentException.class, () -> Settings.load(cfg));
        Files.writeString(cfg, "lookDeadzone=NaN\n");
        assertThrows(IllegalArgumentException.class, () -> Settings.load(cfg));
    }

    @Test void outputNamesRoundTripThroughParse() {
        for (String name : List.of("A", "Z", "0", "9", "F1", "F12", "SPACE", "SHIFT", "RSHIFT",
                "CTRL", "RCTRL", "ALT", "RALT", "TAB", "ESC", "ENTER", "BACKSPACE", "CAPSLOCK",
                "UP", "DOWN", "LEFT", "RIGHT", "INSERT", "DELETE", "HOME", "END", "PAGE_UP", "PAGE_DOWN",
                "MINUS", "EQUAL", "COMMA", "PERIOD", "SLASH", "SEMICOLON", "APOSTROPHE",
                "LEFT_BRACKET", "RIGHT_BRACKET", "BACKSLASH", "GRAVE",
                "MOUSE_LEFT", "MOUSE_RIGHT", "MOUSE_MIDDLE", "MOUSE_4", "MOUSE_5")) {
            Output out = Output.parse(name);
            assertNotNull(out);
            assertEquals(name, out.configName());
        }
        assertNull(Output.parse("NONE"));
        assertEquals("NONE", Output.configName(null));
    }

    @Test void gamepadBrandsSelectExpectedArtwork() {
        assertEquals("razer", GamepadBrand.model("Razer Wolverine V3 Pro"));
        assertEquals("scuf", GamepadBrand.model("SCUF Envision Pro"));
        assertEquals("scuf", GamepadBrand.model("Nacon Revolution 5 Pro"));
        assertEquals("scuf", GamepadBrand.model("Victrix Pro BFG"));
        assertEquals("scuf", GamepadBrand.model("PowerA FUSION Pro Wireless"));
        assertEquals("scuf", GamepadBrand.model("Thrustmaster ESWAP X Pro"));
        assertEquals("gamesir", GamepadBrand.model("GameSir G7 SE"));
        assertEquals("gamesir", GamepadBrand.model("Flydigi Vader 4 Pro"));
        assertEquals("gamesir", GamepadBrand.model("GuliKit KingKong 3 Max"));
        assertEquals("8bitdo", GamepadBrand.model("8BitDo Pro 2 Wired for Xbox"));
        assertEquals("8bitdo", GamepadBrand.model("8BitDo Ultimate 2C"));
        assertEquals("playstation", GamepadBrand.model("DualSense Wireless Controller"));
        assertEquals("switch", GamepadBrand.model("Nintendo Switch Pro Controller"));
        assertEquals("xbox", GamepadBrand.model("Xbox Series X Controller"));
        assertEquals("xbox", GamepadBrand.model("Generic Gamepad"));
        assertEquals("XInput Gamepad", GamepadBrand.displayName("XInput Gamepad (GLFW)"));
        assertEquals("Controller", GamepadBrand.displayName("   "));
        assertEquals("xbox", GamepadBrand.layout("Xbox Series X Controller"));
        assertEquals("xbox", GamepadBrand.layout("Razer Wolverine V3 Pro"));
        assertEquals("playstation", GamepadBrand.layout("DualSense Wireless Controller"));
        assertEquals("playstation", GamepadBrand.layout("SCUF Reflex Pro"));
        assertEquals("switch", GamepadBrand.layout("Nintendo Switch Pro Controller"));
        assertEquals("View", GamepadBrand.buttonLabel("xbox", 6));
        assertEquals("Menu", GamepadBrand.buttonLabel("xbox", 7));
        assertEquals("Cross", GamepadBrand.buttonLabel("playstation", 0));
        assertEquals("L2", GamepadBrand.buttonLabel("playstation", 15));
        assertEquals("ZL", GamepadBrand.buttonLabel("switch", 15));
        // SDL/GLFW GUID Vendor ID fallback (0x1532 little-endian = 3215 at chars 8..11)
        assertEquals(0x1532, GamepadBrand.vendorId("0300000032150000480a000000000000"));
        assertEquals("razer", GamepadBrand.model("XInput Gamepad", "0300000032150000480a000000000000"));
        assertEquals("playstation", GamepadBrand.layout("Unknown Pad", "030000004c050000e60c000000000000"));
        assertEquals(0, GamepadBrand.vendorId("78696e70757401000000000000000000"));
    }

    @Test void leftStickFollowsConfiguredMoveKeys() {
        mapper.setMoveKeys(Output.key(InputConstants.KEY_S), Output.key(InputConstants.KEY_F),
                Output.key(InputConstants.KEY_E), Output.key(InputConstants.KEY_D));
        frame(new Sample(-1, -1, 0, 0, 0, 0, 0));
        assertEquals(Set.of(Output.key(InputConstants.KEY_S), Output.key(InputConstants.KEY_E)), active);
        frame(CENTER);
        assertTrue(active.isEmpty());
    }

    @Test void lookAndCursorScalesNormalizeOutput() {
        mapper.setScales(2.0, 1.5);
        frame(new Sample(0, 0, 1, 0, 0, 0, 0), false);
        assertArrayEquals(new double[]{40, 0}, moves.getLast(), 0);
        frame(new Sample(0, 0, 1, 0, 0, 0, 0), true);
        assertEquals(30.0, moves.getLast()[0], 0);
    }

    @Test void partialResetsPreserveUnselectedSection() {
        Settings custom = Settings.defaults()
                .withBinding(0, Output.parse("F7"))
                .withTuning(0.45, 0.25, 3000, 2.2, 0.96, 0.75, 1400, 0.70);
        Settings tuningReset = custom.resetTuning();
        assertEquals(Output.parse("F7"), tuningReset.bindings()[0]);
        assertEquals(Settings.defaults().lookRate(), tuningReset.lookRate());
        assertEquals(Settings.defaults().menuCursorSpeed(), tuningReset.menuCursorSpeed());
        Settings bindsReset = custom.resetBindings();
        assertEquals(3000, bindsReset.lookRate());
        assertEquals(1400, bindsReset.menuCursorSpeed());
        assertEquals(Output.parse("SPACE"), bindsReset.bindings()[0]);
    }

    @Test void onePercentLookDeadzoneStillArmsWithRestingDrift() {
        Settings low = Settings.defaults().withTuning(0.35, 0.01, 1800, 1.8, 1.0, 1.0, 900, 0.55);
        List<double[]> out = new ArrayList<>();
        PadMapper lowMapper = new PadMapper(low, new PadMapper.Sink() {
            public void edge(Output o, boolean d) {}
            public void move(double x, double y, boolean c) { out.add(new double[]{x, y}); }
        });
        lowMapper.frame(new Sample(0, 0, 0.04, 0.02, 0, 0, 0), 0);
        lowMapper.frame(new Sample(0, 0, 1.0, 0, 0, 0, 0), 10_000_000L);
        assertFalse(out.isEmpty());
    }

    @Test void zeroLookDeadzoneIsAllowedAndRespondsImmediately() throws Exception {
        Path cfg = dir.resolve("zero.properties");
        Files.writeString(cfg, "lookDeadzone=0.0\n");
        Settings zero = Settings.load(cfg);
        assertEquals(0.0, zero.lookZone());
        List<double[]> out = new ArrayList<>();
        PadMapper zeroMapper = new PadMapper(zero, new PadMapper.Sink() {
            public void edge(Output o, boolean d) {}
            public void move(double x, double y, boolean c) { out.add(new double[]{x, y}); }
        });
        zeroMapper.frame(CENTER, 0);
        zeroMapper.frame(new Sample(0, 0, 1.0, 0, 0, 0, 0), 10_000_000L);
        assertArrayEquals(new double[]{20, 0}, out.getFirst(), 0);
    }

    @Test void updatingTuningMidDragKeepsHeldButtonsDown() {
        Sample drag = new Sample(0, 0, 0.5, 0, 0, 1, 0);
        frame(drag, true);
        assertEquals(Set.of(CLICK), active);
        mapper.setSettings(settings.withTuning(0.35, 0.0, 2400, 1.0, 1.0, 1.0, 900, 0.55));
        frame(drag, true);
        assertEquals(Set.of(CLICK), active);
    }

    @Test void curvePresetsAndAxisScalesApplyCorrectly() {
        assertTrue(ResponseCurve.AGGRESSIVE.apply(0.5, 1.0) > ResponseCurve.LINEAR.apply(0.5, 1.0));
        assertTrue(ResponseCurve.RELAXED.apply(0.5, 1.0) < ResponseCurve.LINEAR.apply(0.5, 1.0));
        assertTrue(ResponseCurve.WIDE.apply(0.5, 1.0) < ResponseCurve.RELAXED.apply(0.5, 1.0));
        assertTrue(ResponseCurve.EXTRA_WIDE.apply(0.5, 1.0) < ResponseCurve.WIDE.apply(0.5, 1.0));

        Settings scaled = Settings.defaults().withCurve(ResponseCurve.LINEAR, 1.0)
                .withTuning(0.35, 0.0, 1000, 1.0, 0.5, 1.0, 900, 0.55);
        List<double[]> out = new ArrayList<>();
        PadMapper m = new PadMapper(scaled, new PadMapper.Sink() {
            public void edge(Output o, boolean d) {}
            public void move(double x, double y, boolean c) { out.add(new double[]{x, y}); }
        });
        m.frame(CENTER, 0);
        m.frame(new Sample(0, 0, 0.70710678, 0.70710678, 0, 0, 0), 10_000_000L);
        assertEquals(3, out.getFirst()[0], 0);
        assertEquals(7, out.getFirst()[1], 0);
    }

    @Test void heavyStickDriftDoesNotLockControllerOutForever() {
        PadMapper m = new PadMapper(settings, new PadMapper.Sink() {
            public void edge(Output out, boolean down) { active.add(out); }
            public void move(double x, double y, boolean c) {}
        });
        // Drift above 0.12 would previously keep armed=false forever.
        m.frame(new Sample(0, 0, 0.20, 0, 0, 0, 0), 0);
        m.frame(new Sample(0, 0, 0.20, 0, 0, 0, 0), 600_000_000L);
        active.clear();
        m.frame(new Sample(0, 0, 0.20, 0, 0, 0, 1), 610_000_000L);
        assertEquals(Set.of(SPACE), active);
    }

    @Test void windowsVirtualKeyMappingCoversCoreKeys() {
        assertEquals(0x09, WindowsInput.toVirtualKey(InputConstants.KEY_TAB));
        assertEquals(0x57, WindowsInput.toVirtualKey(InputConstants.KEY_W));
        assertEquals(0x43, WindowsInput.toVirtualKey(InputConstants.KEY_C));
        assertEquals(0x20, WindowsInput.toVirtualKey(InputConstants.KEY_SPACE));
        assertEquals(0xA0, WindowsInput.toVirtualKey(InputConstants.KEY_LSHIFT));
        assertEquals(0x70, WindowsInput.toVirtualKey(InputConstants.KEY_F1));
        assertEquals(0x7B, WindowsInput.toVirtualKey(InputConstants.KEY_F12));
    }

    @Test void antiDriftRecordsOffsetRejectsBumpsAndPreservesIntentionalInput() throws Exception {
        DriftProfile.Recorder rec = new DriftProfile.Recorder();
        for (int i = 0; i < 20; i++) {
            double jitter = (i % 2 == 0) ? 0.005 : -0.005;
            rec.add(0.0, 0.0, 0.07 + jitter, -0.03);
        }
        DriftProfile profile = rec.finish();
        assertNotNull(profile);
        Sample resting = profile.compensate(new Sample(0, 0, 0.07, -0.03, 0, 0, 0));
        assertEquals(0.0, resting.rx(), 1e-8);
        assertEquals(0.0, resting.ry(), 1e-8);
        Sample smallIntentional = profile.compensate(new Sample(0, 0, 0.20, -0.03, 0, 0, 0));
        assertTrue(smallIntentional.rx() > 0.08);

        // Moving the stick sharply during calibration aborts safely.
        DriftProfile.Recorder bumped = new DriftProfile.Recorder();
        bumped.add(0, 0, 0.02, 0);
        bumped.add(0, 0, 0.80, 0);
        assertTrue(bumped.wasBumped());
        assertNull(bumped.finish());

        // Per-controller save/load round-trip.
        Path cfg = dir.resolve("drift.properties");
        Settings saved = Settings.defaults().withAntiDrift(true).withDrift("test_pad", profile);
        saved.save(cfg);
        Settings reloaded = Settings.load(cfg);
        assertTrue(reloaded.antiDrift());
        assertNotNull(reloaded.driftProfile("test_pad"));
        assertEquals(profile.rightX(), reloaded.driftProfile("test_pad").rightX(), 1e-3);

        // Horizontal drift does not inflate the vertical axis threshold.
        DriftProfile.Recorder horiz = new DriftProfile.Recorder();
        for (int i = 0; i < 20; i++) {
            horiz.add(0, 0, (i % 2 == 0) ? 0.04 : -0.04, 0.0);
        }
        DriftProfile hp = horiz.finish();
        assertNotNull(hp);
        assertTrue(hp.rightRadX() > 0.04);
        assertTrue(hp.rightRadY() < 0.01);
        Sample tinyVertical = hp.compensate(new Sample(0, 0, 0.0, 0.01, 0, 0, 0));
        assertTrue(tinyVertical.ry() > 0.0);
    }
}
