package dev.pvpcontrols;

import com.mojang.blaze3d.platform.InputConstants;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.options.controls.KeyBindsScreen;
import net.minecraft.util.Util;
import org.lwjgl.sdl.SDLGUID;
import org.lwjgl.sdl.SDLGamepad;
import org.lwjgl.sdl.SDLInit;
import org.lwjgl.sdl.SDLJoystick;
import org.lwjgl.sdl.SDLStdinc;
import org.lwjgl.sdl.SDL_GUID;
import org.lwjgl.system.MemoryStack;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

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
    private static boolean sdlReady;
    private static long lastScanNanos;

    private static Path configPath;
    private static Settings settings;
    private static PadMapper mapper;
    private static int configuredSlot = -1;
    private static int activeId = -1;
    private static long activeHandle;
    private static String activeKey;
    private static String activeGuid;
    private static String activeName;
    private static boolean activeMapped;
    private static int pendingId = -1;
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

    private static void ensureSdlReady() {
        if (sdlReady) {
            return;
        }
        sdlReady = true;
        try {
            int want = SDLInit.SDL_INIT_JOYSTICK | SDLInit.SDL_INIT_GAMEPAD;
            if ((SDLInit.SDL_WasInit(want) & want) != want) {
                boolean ok = SDLInit.SDL_InitSubSystem(want);
                LOGGER.info("SDL gamepad subsystem initialized (ok={})", ok);
            }
            loadGamepadDb();
        } catch (Throwable ex) {
            LOGGER.warn("Could not initialize SDL gamepad subsystem", ex);
        }
    }

    private static void loadGamepadDb() {
        int loaded = 0;
        try (InputStream in = PadClient.class.getResourceAsStream("/assets/pvpcontrols/gamecontrollerdb.txt")) {
            if (in == null) {
                return;
            }
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    String trimmed = line.strip();
                    if (trimmed.isEmpty() || trimmed.startsWith("#")) {
                        continue;
                    }
                    if (SDLGamepad.SDL_AddGamepadMapping(trimmed) > 0) {
                        loaded++;
                    }
                }
            }
            LOGGER.info("Loaded bundled controller database (mappings={})", loaded);
        } catch (IOException | RuntimeException ex) {
            LOGGER.warn("Could not load bundled controller database", ex);
        }
    }

    static Settings settings() { return settings; }
    static String activeName() { return activeName; }
    static String activeGuid() { return activeGuid; }
    static boolean isActive() { return mapper != null && activeId >= 0 && activeKey != null && ACCEPTED.contains(activeKey); }

    private static IntBuffer getJoystickIds() {
        return SDLJoystick.SDL_GetJoysticks();
    }

    private static boolean isSupportedDevice(int id) {
        if (SDLGamepad.SDL_IsGamepad(id)) return true;
        long j = SDLJoystick.SDL_OpenJoystick(id);
        if (j == 0L) return false;
        try {
            return SDLJoystick.SDL_GetNumJoystickAxes(j) >= 4
                    && SDLJoystick.SDL_GetNumJoystickButtons(j) >= 10;
        } finally {
            SDLJoystick.SDL_CloseJoystick(j);
        }
    }

    private static int findFirstSupportedId() {
        ensureSdlReady();
        IntBuffer ids = getJoystickIds();
        if (ids == null) return -1;
        try {
            int count = ids.remaining();
            int off = ids.position();
            for (int i = 0; i < count; i++) {
                if (configuredSlot >= 0 && i != configuredSlot) continue;
                int id = ids.get(off + i);
                if (isSupportedDevice(id)) {
                    return id;
                }
            }
            return -1;
        } finally {
            SDLStdinc.SDL_free(ids);
        }
    }

    static String detectedName() {
        if (activeId >= 0) return activeName;
        int id = findFirstSupportedId();
        return id < 0 ? null : safeName(id, SDLGamepad.SDL_IsGamepad(id));
    }

    static String detectedGuid() {
        if (activeId >= 0) return activeGuid;
        int id = findFirstSupportedId();
        return id < 0 ? null : safeGuid(id);
    }

    private static void closeActiveHandle() {
        if (activeHandle != 0L) {
            if (activeMapped) SDLGamepad.SDL_CloseGamepad(activeHandle);
            else SDLJoystick.SDL_CloseJoystick(activeHandle);
            activeHandle = 0L;
        }
    }

    private static void activateDevice(int id, String key, String guid, String name, boolean mapped) {
        closeActiveHandle();
        long handle = mapped ? SDLGamepad.SDL_OpenGamepad(id) : SDLJoystick.SDL_OpenJoystick(id);
        if (handle == 0L) {
            LOGGER.warn("Failed to open controller '{}' (id={}, mapped={})", name, id, mapped);
            return;
        }
        DENIED.remove(key);
        ACCEPTED.add(key);
        activeId = id;
        activeHandle = handle;
        activeKey = key;
        activeGuid = guid;
        activeName = name;
        activeMapped = mapped;
        if (mapper != null) mapper.reset();
    }

    static void activateDetected() {
        int id = findFirstSupportedId();
        if (id < 0) return;
        boolean mapped = SDLGamepad.SDL_IsGamepad(id);
        String guid = safeGuid(id);
        activateDevice(id, deviceKey(id, guid), guid, safeName(id, mapped), mapped);
    }

    static void acceptPending() {
        if (pendingKey == null || pendingId < 0) return;
        activateDevice(pendingId, pendingKey, pendingGuid, pendingName, pendingMapped);
        clearPending();
    }

    static void denyPending() {
        if (pendingKey != null) DENIED.add(pendingKey);
        if (activeKey != null && activeKey.equals(pendingKey)) disconnectActive();
        clearPending();
    }

    private static void clearPending() {
        pendingId = -1;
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
        closeActiveHandle();
        activeId = -1;
        activeKey = null;
        activeGuid = null;
        activeName = null;
        activeMapped = false;
    }

    public static void suspend() {
        releaseInputs();
        closeActiveHandle();
    }

    public static void lostFocus() {
        releaseInputs();
        INPUTS.focusLost();
    }

    private static String safeGuid(int id) {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            SDL_GUID guid = SDL_GUID.malloc(stack);
            SDLJoystick.SDL_GetJoystickGUIDForID(id, guid);
            ByteBuffer out = stack.malloc(64);
            SDLGUID.SDL_GUIDToString(guid, out);
            int len = 0;
            while (len < out.capacity() && out.get(len) != 0) {
                len++;
            }
            byte[] bytes = new byte[len];
            out.get(0, bytes);
            return new String(bytes, StandardCharsets.US_ASCII);
        } catch (Throwable ex) {
            return "";
        }
    }

    private static String safeName(int id, boolean mapped) {
        String name = mapped ? SDLGamepad.SDL_GetGamepadNameForID(id) : SDLJoystick.SDL_GetJoystickNameForID(id);
        if (name == null || name.isBlank()) name = SDLJoystick.SDL_GetJoystickNameForID(id);
        return (name == null || name.isBlank()) ? "Controller " + id : name;
    }

    private static String deviceKey(int id, String guid) {
        return id + ":" + guid;
    }

    private static double normAxis(short raw) {
        return Math.clamp(raw / 32767.0, -1.0, 1.0);
    }

    private static double normTrigger(short raw) {
        return Math.clamp(raw / 32767.0, 0.0, 1.0);
    }

    static Sample readRawSample() {
        ensureSdlReady();
        SDLGamepad.SDL_UpdateGamepads();
        if (isActive() && activeHandle != 0L) {
            return readSample(activeHandle, activeMapped);
        }
        int id = findFirstSupportedId();
        if (id < 0) return null;
        boolean mapped = SDLGamepad.SDL_IsGamepad(id);
        long handle = mapped ? SDLGamepad.SDL_OpenGamepad(id) : SDLJoystick.SDL_OpenJoystick(id);
        if (handle == 0L) return null;
        try {
            return readSample(handle, mapped);
        } finally {
            if (mapped) SDLGamepad.SDL_CloseGamepad(handle);
            else SDLJoystick.SDL_CloseJoystick(handle);
        }
    }

    private static Sample readSample(long handle, boolean mapped) {
        if (handle == 0L) return null;
        double lx, ly, rx, ry, lt, rt;
        int buttons = 0;
        if (mapped) {
            for (int i = 0; i <= SDLGamepad.SDL_GAMEPAD_BUTTON_DPAD_RIGHT; i++) {
                if (SDLGamepad.SDL_GetGamepadButton(handle, i)) buttons |= 1 << i;
            }
            lx = normAxis(SDLGamepad.SDL_GetGamepadAxis(handle, SDLGamepad.SDL_GAMEPAD_AXIS_LEFTX));
            ly = normAxis(SDLGamepad.SDL_GetGamepadAxis(handle, SDLGamepad.SDL_GAMEPAD_AXIS_LEFTY));
            rx = normAxis(SDLGamepad.SDL_GetGamepadAxis(handle, SDLGamepad.SDL_GAMEPAD_AXIS_RIGHTX));
            ry = normAxis(SDLGamepad.SDL_GetGamepadAxis(handle, SDLGamepad.SDL_GAMEPAD_AXIS_RIGHTY));
            lt = normTrigger(SDLGamepad.SDL_GetGamepadAxis(handle, SDLGamepad.SDL_GAMEPAD_AXIS_LEFT_TRIGGER));
            rt = normTrigger(SDLGamepad.SDL_GetGamepadAxis(handle, SDLGamepad.SDL_GAMEPAD_AXIS_RIGHT_TRIGGER));
        } else {
            int axisCount = SDLJoystick.SDL_GetNumJoystickAxes(handle);
            int btnCount = SDLJoystick.SDL_GetNumJoystickButtons(handle);
            if (axisCount < 4) return null;
            lx = normAxis(SDLJoystick.SDL_GetJoystickAxis(handle, 0));
            ly = normAxis(SDLJoystick.SDL_GetJoystickAxis(handle, 1));
            rx = normAxis(SDLJoystick.SDL_GetJoystickAxis(handle, 2));
            ry = normAxis(SDLJoystick.SDL_GetJoystickAxis(handle, 3));
            lt = axisCount > 4 ? Math.clamp((normAxis(SDLJoystick.SDL_GetJoystickAxis(handle, 4)) + 1.0) / 2.0, 0.0, 1.0) : 0.0;
            rt = axisCount > 5 ? Math.clamp((normAxis(SDLJoystick.SDL_GetJoystickAxis(handle, 5)) + 1.0) / 2.0, 0.0, 1.0) : 0.0;
            int limit = Math.min(btnCount, 11);
            for (int i = 0; i < limit; i++) {
                if (SDLJoystick.SDL_GetJoystickButton(handle, i)) buttons |= 1 << i;
            }
            if (SDLJoystick.SDL_GetNumJoystickHats(handle) > 0) {
                int hat = SDLJoystick.SDL_GetJoystickHat(handle, 0);
                if ((hat & SDLJoystick.SDL_HAT_UP) != 0) buttons |= 1 << 11;
                if ((hat & SDLJoystick.SDL_HAT_RIGHT) != 0) buttons |= 1 << 12;
                if ((hat & SDLJoystick.SDL_HAT_DOWN) != 0) buttons |= 1 << 13;
                if ((hat & SDLJoystick.SDL_HAT_LEFT) != 0) buttons |= 1 << 14;
            }
        }
        return new Sample(lx, ly, rx, ry, lt, rt, buttons);
    }

    public static void frame(Minecraft mc) {
        if (mapper == null) return;
        ensureSdlReady();
        if (!mc.isWindowActive() || mc.getWindow().shouldClose()) {
            releaseInputs();
            return;
        }

        SDLGamepad.SDL_UpdateGamepads();
        long now = System.nanoTime();
        boolean needScan = !isActive() || (now - lastScanNanos) >= 250_000_000L;
        if (isActive() && activeHandle == 0L) {
            ACCEPTED.remove(activeKey);
            disconnectActive();
            needScan = true;
        }

        if (needScan) {
            lastScanNanos = now;
            Set<String> connected = new HashSet<>();
            Set<String> seenRaw = new HashSet<>();
            int candidateId = -1;
            String candidateKey = null;
            String candidateGuid = null;
            String candidateName = null;
            boolean candidateMapped = false;

            IntBuffer ids = getJoystickIds();
            if (ids != null) {
                try {
                    int count = ids.remaining();
                    int off = ids.position();
                    for (int i = 0; i < count; i++) {
                        int id = ids.get(off + i);
                        boolean mapped = SDLGamepad.SDL_IsGamepad(id);
                        String guid = safeGuid(id);
                        String key = deviceKey(id, guid);
                        String name = safeName(id, mapped);
                        boolean supported = isSupportedDevice(id);
                        seenRaw.add(key);

                        if (LOGGED.add(key)) {
                            LOGGER.info("Detected slot={} id={} mapped={} supported={} name='{}' guid='{}'",
                                    i + 1, id, mapped, supported, name, guid);
                        }
                        if (!supported || (configuredSlot >= 0 && i != configuredSlot)) {
                            continue;
                        }
                        connected.add(key);
                        if (candidateId < 0 && !DENIED.contains(key)) {
                            candidateId = id;
                            candidateKey = key;
                            candidateGuid = guid;
                            candidateName = name;
                            candidateMapped = mapped;
                        }
                    }
                } finally {
                    SDLStdinc.SDL_free(ids);
                }
            }

            if (seenRaw.isEmpty()) {
                if (!loggedEmpty) {
                    loggedEmpty = true;
                    LOGGER.info("No SDL joysticks or gamepads detected");
                }
            } else {
                loggedEmpty = false;
            }

            ACCEPTED.retainAll(connected);
            DENIED.retainAll(connected);
            LOGGED.retainAll(seenRaw);

            if (activeId >= 0 && (activeKey == null || !connected.contains(activeKey))) {
                disconnectActive();
            }

            if (!isActive()) {
                if (candidateId >= 0 && mc.gui.overlay() == null
                        && !(mc.gui.screen() instanceof GamepadPromptScreen)) {
                    pendingId = candidateId;
                    pendingKey = candidateKey;
                    pendingGuid = candidateGuid;
                    pendingName = candidateName;
                    pendingMapped = candidateMapped;
                    mc.gui.setScreen(new GamepadPromptScreen(mc.gui.screen(), candidateName, candidateGuid));
                }
                return;
            }
        }

        Sample raw = readSample(activeHandle, activeMapped);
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
                moveKey(mc.options.keyLeft, InputConstants.KEY_A),
                moveKey(mc.options.keyRight, InputConstants.KEY_D),
                moveKey(mc.options.keyUp, InputConstants.KEY_W),
                moveKey(mc.options.keyDown, InputConstants.KEY_S));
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

    private static Output moveKey(net.minecraft.client.KeyMapping mapping, int fallbackKey) {
        if (mapping != null) {
            Output out = ClientInputs.fromInputKey(InputConstants.getKey(mapping.saveString()));
            if (out != null && !out.mouse()) return out;
        }
        return Output.key(fallbackKey);
    }
}
