package dev.pvpcontrols;

import com.mojang.blaze3d.platform.InputConstants;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.options.controls.KeyBindsScreen;
import net.minecraft.util.Util;
import org.lwjgl.glfw.GLFWGamepadState;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import static org.lwjgl.glfw.GLFW.*;

public final class PadClient implements ClientModInitializer {
    public interface KeyBindsAccess {
        void pvpcontrols$refresh();
    }

    private static final Logger LOGGER = LoggerFactory.getLogger("PVP Controller");
    private static final ClientInputs INPUTS = new ClientInputs();
    private static final Set<String> ACCEPTED = new HashSet<>();
    private static final Set<String> DENIED = new HashSet<>();
    private static final Set<String> LOGGED = new HashSet<>();
    private static boolean loggedEmpty;
    private static boolean mappingsLoaded;
    private static long lastScanNanos;

    private static Path configPath;
    private static Settings settings;
    private static PadMapper mapper;
    private static int configuredSlot = -1;
    private static int activeSlot = -1;
    private static String activeKey;
    private static String activeGuid;
    private static String activeName;
    private static boolean activeMapped;
    private static int pendingSlot = -1;
    private static String pendingKey;
    private static String pendingGuid;
    private static String pendingName;
    private static boolean pendingMapped;
    private static boolean uiCapture;
    private static boolean keyBindCapturing;
    private static int captureBaseline;

    @Override
    public void onInitializeClient() {
        configPath = FabricLoader.getInstance().getConfigDir().resolve("pvp-controls.properties");
        try {
            settings = Settings.load(configPath);
        } catch (IOException | RuntimeException ex) {
            LOGGER.error("Invalid config at {}, falling back to defaults", configPath, ex);
            settings = Settings.defaults();
        }
        configuredSlot = settings.slot();
        INPUTS.setOsInput(settings.osInput());
        mapper = new PadMapper(settings, INPUTS);
        LOGGER.info("Initialized (gamepadSlot={}, osInput={})",
                configuredSlot < 0 ? "auto" : configuredSlot + 1, INPUTS.isOsInputActive());
    }

    private static void loadGamepadDb() {
        if (mappingsLoaded) {
            return;
        }
        mappingsLoaded = true;
        try (InputStream in = PadClient.class.getResourceAsStream("/assets/pvpcontrols/gamecontrollerdb.txt")) {
            if (in == null) {
                return;
            }
            byte[] bytes = in.readAllBytes();
            ByteBuffer buf = MemoryUtil.memAlloc(bytes.length + 1);
            try {
                buf.put(bytes).put((byte) 0).flip();
                boolean ok = glfwUpdateGamepadMappings(buf);
                LOGGER.info("Loaded bundled controller database (ok={}, bytes={})", ok, bytes.length);
            } finally {
                MemoryUtil.memFree(buf);
            }
        } catch (IOException | RuntimeException ex) {
            LOGGER.warn("Could not load bundled controller database", ex);
        }
    }

    static Settings settings() { return settings; }
    static String activeName() { return activeName; }
    static String activeGuid() { return activeGuid; }
    static boolean isActive() { return mapper != null && activeSlot >= 0 && activeKey != null && ACCEPTED.contains(activeKey); }

    private static boolean isSupportedDevice(int id) {
        if (glfwJoystickIsGamepad(id)) return true;
        if (!glfwJoystickPresent(id)) return false;
        var axes = glfwGetJoystickAxes(id);
        var buttons = glfwGetJoystickButtons(id);
        return axes != null && axes.remaining() >= 4 && buttons != null && buttons.remaining() >= 10;
    }

    private static int findFirstSupportedSlot() {
        int first = configuredSlot < 0 ? GLFW_JOYSTICK_1 : configuredSlot;
        int last = configuredSlot < 0 ? GLFW_JOYSTICK_LAST : configuredSlot;
        for (int id = first; id <= last; id++) {
            if (isSupportedDevice(id)) {
                return id;
            }
        }
        return -1;
    }

    static String detectedName() {
        if (activeSlot >= 0) return activeName;
        int id = findFirstSupportedSlot();
        return id < 0 ? null : safeName(id, glfwJoystickIsGamepad(id));
    }

    static String detectedGuid() {
        if (activeSlot >= 0) return activeGuid;
        int id = findFirstSupportedSlot();
        return id < 0 ? null : safeGuid(id);
    }

    static void activateDetected() {
        int id = findFirstSupportedSlot();
        if (id < 0) return;
        boolean mapped = glfwJoystickIsGamepad(id);
        String guid = safeGuid(id);
        String key = deviceKey(id, guid);
        DENIED.remove(key);
        ACCEPTED.add(key);
        activeSlot = id;
        activeKey = key;
        activeGuid = guid;
        activeName = safeName(id, mapped);
        activeMapped = mapped;
        if (mapper != null) mapper.reset();
    }

    static void acceptPending() {
        if (pendingKey == null || pendingSlot < 0) return;
        DENIED.remove(pendingKey);
        ACCEPTED.add(pendingKey);
        activeSlot = pendingSlot;
        activeKey = pendingKey;
        activeGuid = pendingGuid;
        activeName = pendingName;
        activeMapped = pendingMapped;
        clearPending();
        if (mapper != null) mapper.reset();
    }

    static void denyPending() {
        if (pendingKey != null) DENIED.add(pendingKey);
        if (activeKey != null && activeKey.equals(pendingKey)) disconnectActive();
        clearPending();
    }

    private static void clearPending() {
        pendingSlot = -1;
        pendingKey = null;
        pendingGuid = null;
        pendingName = null;
        pendingMapped = false;
    }

    static void updateSettings(Settings next) {
        updateSettings(next, true);
    }

    static void updateSettings(Settings next, boolean saveNow) {
        if (next == null) return;
        boolean slotChanged = settings == null || next.slot() != settings.slot();
        settings = next;
        configuredSlot = next.slot();
        INPUTS.setOsInput(next.osInput());
        if (mapper == null || slotChanged) {
            if (mapper != null) {
                mapper.reset();
            }
            mapper = new PadMapper(next, INPUTS);
        } else {
            mapper.setSettings(next);
        }
        if (saveNow) {
            saveSettings();
        }
    }

    static void saveSettings() {
        if (settings == null || configPath == null) return;
        try {
            settings.save(configPath);
        } catch (IOException ex) {
            LOGGER.error("Failed to save {}", configPath, ex);
        }
    }

    static void setUiCapture(boolean active) {
        if (uiCapture != active) {
            uiCapture = active;
            if (active && mapper != null) {
                mapper.reset();
            }
        }
    }

    public static boolean allowPhysical(Output out, Object event, int action) {
        return !isActive() || INPUTS.physical(out, event, action);
    }

    public static boolean simulatedKey(int key) {
        return isActive() && INPUTS.simulatedKey(key);
    }

    private static void releaseInputs() {
        if (mapper != null) mapper.reset();
        INPUTS.releaseOs();
        keyBindCapturing = false;
        captureBaseline = 0;
    }

    private static void disconnectActive() {
        releaseInputs();
        activeSlot = -1;
        activeKey = null;
        activeGuid = null;
        activeName = null;
        activeMapped = false;
    }

    public static void suspend() {
        releaseInputs();
    }

    public static void lostFocus() {
        releaseInputs();
        INPUTS.focusLost();
    }

    private static String safeGuid(int id) {
        String guid = glfwGetJoystickGUID(id);
        return guid == null ? "" : guid;
    }

    private static String safeName(int id, boolean mapped) {
        String name = mapped ? glfwGetGamepadName(id) : glfwGetJoystickName(id);
        if (name == null || name.isBlank()) name = glfwGetJoystickName(id);
        return (name == null || name.isBlank()) ? "Controller " + (id + 1) : name;
    }

    private static String deviceKey(int id, String guid) {
        return id + ":" + guid;
    }

    static Sample readRawSample() {
        int slot = isActive() ? activeSlot : findFirstSupportedSlot();
        if (slot < 0) return null;
        boolean mapped = (slot == activeSlot) ? activeMapped : glfwJoystickIsGamepad(slot);
        try (var stack = MemoryStack.stackPush()) {
            return readSample(slot, mapped, stack);
        }
    }

    private static Sample readSample(int slot, boolean mapped, MemoryStack stack) {
        double lx, ly, rx, ry, lt, rt;
        int buttons = 0;
        if (mapped && glfwJoystickIsGamepad(slot)) {
            var state = GLFWGamepadState.malloc(stack);
            if (!glfwGetGamepadState(slot, state)) {
                return null;
            }
            for (int i = 0; i <= GLFW_GAMEPAD_BUTTON_LAST; i++) {
                if (state.buttons(i) == GLFW_PRESS) buttons |= 1 << i;
            }
            lx = state.axes(GLFW_GAMEPAD_AXIS_LEFT_X);
            ly = state.axes(GLFW_GAMEPAD_AXIS_LEFT_Y);
            rx = state.axes(GLFW_GAMEPAD_AXIS_RIGHT_X);
            ry = state.axes(GLFW_GAMEPAD_AXIS_RIGHT_Y);
            lt = (state.axes(GLFW_GAMEPAD_AXIS_LEFT_TRIGGER) + 1.0) / 2;
            rt = (state.axes(GLFW_GAMEPAD_AXIS_RIGHT_TRIGGER) + 1.0) / 2;
        } else {
            var axes = glfwGetJoystickAxes(slot);
            var btns = glfwGetJoystickButtons(slot);
            if (axes == null || axes.remaining() < 4 || btns == null) {
                return null;
            }
            int axOff = axes.position();
            lx = Math.clamp(axes.get(axOff), -1.0, 1.0);
            ly = Math.clamp(axes.get(axOff + 1), -1.0, 1.0);
            rx = Math.clamp(axes.get(axOff + 2), -1.0, 1.0);
            ry = Math.clamp(axes.get(axOff + 3), -1.0, 1.0);
            lt = axes.remaining() > 4 ? Math.clamp((axes.get(axOff + 4) + 1.0) / 2.0, 0.0, 1.0) : 0.0;
            rt = axes.remaining() > 5 ? Math.clamp((axes.get(axOff + 5) + 1.0) / 2.0, 0.0, 1.0) : 0.0;
            int btnOff = btns.position();
            int limit = Math.min(btns.remaining(), 11);
            for (int i = 0; i < limit; i++) {
                if (btns.get(btnOff + i) == GLFW_PRESS) buttons |= 1 << i;
            }
            var hats = glfwGetJoystickHats(slot);
            if (hats != null && hats.remaining() > 0) {
                int hat = hats.get(hats.position());
                if ((hat & GLFW_HAT_UP) != 0) buttons |= 1 << 11;
                if ((hat & GLFW_HAT_RIGHT) != 0) buttons |= 1 << 12;
                if ((hat & GLFW_HAT_DOWN) != 0) buttons |= 1 << 13;
                if ((hat & GLFW_HAT_LEFT) != 0) buttons |= 1 << 14;
            }
        }
        return new Sample(lx, ly, rx, ry, lt, rt, buttons);
    }

    public static void frame(Minecraft mc) {
        if (mapper == null) return;
        loadGamepadDb();
        if (!mc.isWindowActive() || mc.getWindow().shouldClose()) {
            releaseInputs();
            return;
        }

        long now = System.nanoTime();
        boolean needScan = !isActive() || (now - lastScanNanos) >= 250_000_000L;
        if (isActive()) {
            boolean stillThere = activeMapped ? glfwJoystickIsGamepad(activeSlot) : glfwJoystickPresent(activeSlot);
            if (!stillThere) {
                ACCEPTED.remove(activeKey);
                disconnectActive();
                needScan = true;
            }
        }

        if (needScan) {
            lastScanNanos = now;
            int first = configuredSlot < 0 ? GLFW_JOYSTICK_1 : configuredSlot;
            int last = configuredSlot < 0 ? GLFW_JOYSTICK_LAST : configuredSlot;
            Set<String> connected = new HashSet<>();
            Set<String> seenRaw = new HashSet<>();
            int candidateSlot = -1;
            String candidateKey = null;
            String candidateGuid = null;
            String candidateName = null;
            boolean candidateMapped = false;

            for (int id = GLFW_JOYSTICK_1; id <= GLFW_JOYSTICK_LAST; id++) {
                boolean present = glfwJoystickPresent(id);
                boolean mapped = glfwJoystickIsGamepad(id);
                if (!present && !mapped) {
                    continue;
                }
                var rawAxes = glfwGetJoystickAxes(id);
                var rawBtns = glfwGetJoystickButtons(id);
                var rawHats = glfwGetJoystickHats(id);
                int axisCount = rawAxes == null ? 0 : rawAxes.remaining();
                int btnCount = rawBtns == null ? 0 : rawBtns.remaining();
                int hatCount = rawHats == null ? 0 : rawHats.remaining();
                String guid = safeGuid(id);
                String key = deviceKey(id, guid);
                String name = safeName(id, mapped);
                boolean supported = mapped || (axisCount >= 4 && btnCount >= 10);
                seenRaw.add(key);

                if (LOGGED.add(key)) {
                    LOGGER.info("Detected slot={} mapped={} supported={} name='{}' guid='{}' axes={} buttons={} hats={}",
                            id + 1, mapped, supported, name, guid, axisCount, btnCount, hatCount);
                }
                if (!supported || id < first || id > last) {
                    continue;
                }
                connected.add(key);
                if (candidateSlot < 0 && !DENIED.contains(key)) {
                    candidateSlot = id;
                    candidateKey = key;
                    candidateGuid = guid;
                    candidateName = name;
                    candidateMapped = mapped;
                }
            }

            if (seenRaw.isEmpty()) {
                if (!loggedEmpty) {
                    loggedEmpty = true;
                    LOGGER.info("No GLFW joysticks or gamepads detected in slots 1..16");
                }
            } else {
                loggedEmpty = false;
            }

            ACCEPTED.retainAll(connected);
            DENIED.retainAll(connected);
            LOGGED.retainAll(seenRaw);

            if (activeSlot >= 0 && (activeKey == null || !connected.contains(activeKey))) {
                disconnectActive();
            }

            if (!isActive()) {
                if (candidateSlot >= 0 && mc.gui.overlay() == null
                        && !(mc.gui.screen() instanceof GamepadPromptScreen)) {
                    pendingSlot = candidateSlot;
                    pendingKey = candidateKey;
                    pendingGuid = candidateGuid;
                    pendingName = candidateName;
                    pendingMapped = candidateMapped;
                    mc.gui.setScreen(new GamepadPromptScreen(mc.gui.screen(), candidateName, candidateGuid));
                }
                return;
            }
        }

        try (var stack = MemoryStack.stackPush()) {
            Sample raw = readSample(activeSlot, activeMapped, stack);
            if (raw == null) {
                ACCEPTED.remove(activeKey);
                disconnectActive();
                return;
            }
            int buttons = raw.buttons();
            double lt = raw.lt();
            double rt = raw.rt();

            if (uiCapture || mc.gui.screen() instanceof GamepadPromptScreen) {
                keyBindCapturing = false;
                return;
            }

            if (mc.gui.screen() instanceof KeyBindsScreen kbs && kbs.selectedKey != null) {
                int mask17 = buttons;
                if (lt >= settings.triggerPoint()) mask17 |= 1 << 15;
                if (rt >= settings.triggerPoint()) mask17 |= 1 << 16;
                if (!keyBindCapturing) {
                    keyBindCapturing = true;
                    captureBaseline = mask17;
                    mapper.reset();
                    return;
                }
                int newlyPressed = mask17 & ~captureBaseline;
                captureBaseline = mask17;
                if (newlyPressed != 0) {
                    int control = Integer.numberOfTrailingZeros(newlyPressed);
                    InputConstants.Key mcKey = InputConstants.getKey(kbs.selectedKey.saveString());
                    Output out = ClientInputs.fromInputKey(mcKey);
                    if (out != null) {
                        updateSettings(settings.withBinding(control, out));
                        kbs.selectedKey = null;
                        kbs.lastKeySelection = Util.getMillis();
                        ((KeyBindsAccess) kbs).pvpcontrols$refresh();
                        keyBindCapturing = false;
                    }
                }
                return;
            }
            keyBindCapturing = false;

            boolean cursorMode = mc.level == null || !mc.mouseHandler.isMouseGrabbed()
                    || mc.gui.screen() != null || mc.gui.overlay() != null;
            mapper.setMoveKeys(
                    moveKey(mc.options.keyLeft, 'A'),
                    moveKey(mc.options.keyRight, 'D'),
                    moveKey(mc.options.keyUp, 'W'),
                    moveKey(mc.options.keyDown, 'S'));
            int sw = mc.getWindow().getScreenWidth();
            int sh = mc.getWindow().getScreenHeight();
            double cursorScale = sw > 0 && sh > 0
                    ? Math.clamp(Math.hypot(sw, sh) / Math.hypot(1920.0, 1080.0), 0.5, 4.0)
                    : 1.0;

            // Leave lookScale at 1.0 so Minecraft's own mouse sensitivity scales controller look naturally (like Steam).
            mapper.setScales(1.0, cursorScale);
            Sample sample = raw;
            if (settings.antiDrift()) {
                DriftProfile drift = settings.driftProfile(DriftProfile.deviceId(activeGuid, activeName));
                if (drift != null) {
                    sample = drift.compensate(raw);
                }
            }
            mapper.frame(sample, now, cursorMode);
        }
    }

    private static Output moveKey(net.minecraft.client.KeyMapping mapping, int fallbackKey) {
        if (mapping != null) {
            Output out = ClientInputs.fromInputKey(InputConstants.getKey(mapping.saveString()));
            if (out != null && !out.mouse()) return out;
        }
        return Output.key(fallbackKey);
    }
}
