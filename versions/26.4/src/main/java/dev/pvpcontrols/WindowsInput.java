package dev.pvpcontrols;

import com.mojang.blaze3d.platform.InputConstants;
import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

final class WindowsInput {
    private static final Logger LOGGER = LoggerFactory.getLogger("PVP Controller");

    private static final int INPUT_SIZE = 40;
    private static final int INPUT_MOUSE = 0;
    private static final int INPUT_KEYBOARD = 1;

    private static final int MOUSEEVENTF_MOVE = 0x0001;
    private static final int MOUSEEVENTF_LEFTDOWN = 0x0002;
    private static final int MOUSEEVENTF_LEFTUP = 0x0004;
    private static final int MOUSEEVENTF_RIGHTDOWN = 0x0008;
    private static final int MOUSEEVENTF_RIGHTUP = 0x0010;
    private static final int MOUSEEVENTF_MIDDLEDOWN = 0x0020;
    private static final int MOUSEEVENTF_MIDDLEUP = 0x0040;
    private static final int MOUSEEVENTF_XDOWN = 0x0080;
    private static final int MOUSEEVENTF_XUP = 0x0100;

    private static final int KEYEVENTF_EXTENDEDKEY = 0x0001;
    private static final int KEYEVENTF_KEYUP = 0x0002;
    private static final int MAPVK_VK_TO_VSC = 0;

    private static final long EXTRA_TAG = 0x5056_5043_0001L;

    private static final MethodHandle SEND_INPUT;
    private static final MethodHandle MAP_VK;
    private static final Set<Output> PRESSED = new HashSet<>();

    static {
        MethodHandle send = null;
        MethodHandle map = null;
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        if (os.contains("win") && ValueLayout.ADDRESS.byteSize() == 8) {
            try {
                SymbolLookup user32 = SymbolLookup.libraryLookup("user32", Arena.global());
                Linker linker = Linker.nativeLinker();
                MemorySegment sendAddr = user32.find("SendInput").orElse(null);
                if (sendAddr != null) {
                    send = linker.downcallHandle(sendAddr, FunctionDescriptor.of(
                            ValueLayout.JAVA_INT,
                            ValueLayout.JAVA_INT,
                            ValueLayout.ADDRESS,
                            ValueLayout.JAVA_INT));
                }
                MemorySegment mapAddr = user32.find("MapVirtualKeyW").orElse(null);
                if (mapAddr != null) {
                    map = linker.downcallHandle(mapAddr, FunctionDescriptor.of(
                            ValueLayout.JAVA_INT,
                            ValueLayout.JAVA_INT,
                            ValueLayout.JAVA_INT));
                }
                if (send != null) {
                    LOGGER.info("Windows SendInput backend ready");
                }
            } catch (Throwable ex) {
                LOGGER.warn("Windows SendInput unavailable, falling back to in-game input: {}", ex.toString());
                send = null;
                map = null;
            }
        }
        SEND_INPUT = send;
        MAP_VK = map;
        if (SEND_INPUT != null) {
            Runtime.getRuntime().addShutdownHook(new Thread(WindowsInput::releaseAll, "pvpcontrols-release"));
        }
    }

    private WindowsInput() {}

    static boolean isAvailable() {
        return SEND_INPUT != null;
    }

    static synchronized boolean sendEdge(Output out, boolean down) {
        if (SEND_INPUT == null || out == null) {
            return false;
        }
        boolean changed = down ? PRESSED.add(out) : PRESSED.remove(out);
        if (!changed) {
            return true;
        }
        return out.mouse() ? sendMouseButton(out.code(), down) : sendKey(out.code(), down);
    }

    static synchronized boolean sendMouseMove(int dx, int dy) {
        if (SEND_INPUT == null || (dx == 0 && dy == 0)) {
            return SEND_INPUT != null;
        }
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment input = arena.allocate(INPUT_SIZE, 8);
            input.set(ValueLayout.JAVA_INT, 0, INPUT_MOUSE);
            input.set(ValueLayout.JAVA_INT, 8, dx);
            input.set(ValueLayout.JAVA_INT, 12, dy);
            input.set(ValueLayout.JAVA_INT, 16, 0);
            input.set(ValueLayout.JAVA_INT, 20, MOUSEEVENTF_MOVE);
            input.set(ValueLayout.JAVA_INT, 24, 0);
            input.set(ValueLayout.JAVA_LONG, 32, EXTRA_TAG);
            return (int) SEND_INPUT.invokeExact(1, input, INPUT_SIZE) == 1;
        } catch (Throwable ex) {
            LOGGER.warn("SendInput move failed: {}", ex.toString());
            return false;
        }
    }

    static synchronized void releaseAll() {
        if (SEND_INPUT == null || PRESSED.isEmpty()) {
            PRESSED.clear();
            return;
        }
        for (Output out : List.copyOf(PRESSED)) {
            if (out.mouse()) {
                sendMouseButton(out.code(), false);
            } else {
                sendKey(out.code(), false);
            }
        }
        PRESSED.clear();
    }

    private static boolean sendMouseButton(int button, boolean down) {
        int mouseData = 0;
        int flag = switch (button) {
            case InputConstants.MOUSE_BUTTON_LEFT -> down ? MOUSEEVENTF_LEFTDOWN : MOUSEEVENTF_LEFTUP;
            case InputConstants.MOUSE_BUTTON_RIGHT -> down ? MOUSEEVENTF_RIGHTDOWN : MOUSEEVENTF_RIGHTUP;
            case InputConstants.MOUSE_BUTTON_MIDDLE -> down ? MOUSEEVENTF_MIDDLEDOWN : MOUSEEVENTF_MIDDLEUP;
            case InputConstants.MOUSE_BUTTON_4 -> {
                mouseData = 1;
                yield down ? MOUSEEVENTF_XDOWN : MOUSEEVENTF_XUP;
            }
            case InputConstants.MOUSE_BUTTON_5 -> {
                mouseData = 2;
                yield down ? MOUSEEVENTF_XDOWN : MOUSEEVENTF_XUP;
            }
            default -> 0;
        };
        if (flag == 0) {
            return false;
        }
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment input = arena.allocate(INPUT_SIZE, 8);
            input.set(ValueLayout.JAVA_INT, 0, INPUT_MOUSE);
            input.set(ValueLayout.JAVA_INT, 8, 0);
            input.set(ValueLayout.JAVA_INT, 12, 0);
            input.set(ValueLayout.JAVA_INT, 16, mouseData);
            input.set(ValueLayout.JAVA_INT, 20, flag);
            input.set(ValueLayout.JAVA_INT, 24, 0);
            input.set(ValueLayout.JAVA_LONG, 32, EXTRA_TAG);
            return (int) SEND_INPUT.invokeExact(1, input, INPUT_SIZE) == 1;
        } catch (Throwable ex) {
            LOGGER.warn("SendInput mouse button failed: {}", ex.toString());
            return false;
        }
    }

    private static int scanCode(int vk) {
        if (MAP_VK == null) return 0;
        try {
            return (int) MAP_VK.invokeExact(vk, MAPVK_VK_TO_VSC) & 0xFF;
        } catch (Throwable ex) {
            return 0;
        }
    }

    private static boolean sendKey(int key, boolean down) {
        int vk = toVirtualKey(key);
        if (vk == 0) {
            return false;
        }
        int scan = scanCode(vk);
        int flags = (isExtended(key) ? KEYEVENTF_EXTENDEDKEY : 0) | (down ? 0 : KEYEVENTF_KEYUP);
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment input = arena.allocate(INPUT_SIZE, 8);
            input.set(ValueLayout.JAVA_INT, 0, INPUT_KEYBOARD);
            input.set(ValueLayout.JAVA_SHORT, 8, (short) vk);
            input.set(ValueLayout.JAVA_SHORT, 10, (short) scan);
            input.set(ValueLayout.JAVA_INT, 12, flags);
            input.set(ValueLayout.JAVA_INT, 16, 0);
            input.set(ValueLayout.JAVA_LONG, 24, EXTRA_TAG);
            return (int) SEND_INPUT.invokeExact(1, input, INPUT_SIZE) == 1;
        } catch (Throwable ex) {
            LOGGER.warn("SendInput key failed: {}", ex.toString());
            return false;
        }
    }

    private static boolean isExtended(int key) {
        return switch (key) {
            case InputConstants.KEY_RCONTROL, InputConstants.KEY_RALT,
                 InputConstants.KEY_UP, InputConstants.KEY_DOWN, InputConstants.KEY_LEFT, InputConstants.KEY_RIGHT,
                 InputConstants.KEY_INSERT, InputConstants.KEY_DELETE, InputConstants.KEY_HOME, InputConstants.KEY_END,
                 InputConstants.KEY_PAGEUP, InputConstants.KEY_PAGEDOWN -> true;
            default -> false;
        };
    }

    static int toVirtualKey(int scancode) {
        if (scancode >= InputConstants.KEY_A && scancode <= InputConstants.KEY_Z) {
            return 'A' + (scancode - InputConstants.KEY_A);
        }
        if (scancode >= InputConstants.KEY_1 && scancode <= InputConstants.KEY_9) {
            return '1' + (scancode - InputConstants.KEY_1);
        }
        if (scancode >= InputConstants.KEY_F1 && scancode <= InputConstants.KEY_F12) {
            return 0x70 + (scancode - InputConstants.KEY_F1);
        }
        return switch (scancode) {
            case InputConstants.KEY_0 -> '0';
            case InputConstants.KEY_SPACE -> 0x20;
            case InputConstants.KEY_TAB -> 0x09;
            case InputConstants.KEY_ESCAPE -> 0x1B;
            case InputConstants.KEY_RETURN -> 0x0D;
            case InputConstants.KEY_BACKSPACE -> 0x08;
            case InputConstants.KEY_CAPSLOCK -> 0x14;
            case InputConstants.KEY_LSHIFT -> 0xA0;
            case InputConstants.KEY_RSHIFT -> 0xA1;
            case InputConstants.KEY_LCONTROL -> 0xA2;
            case InputConstants.KEY_RCONTROL -> 0xA3;
            case InputConstants.KEY_LALT -> 0xA4;
            case InputConstants.KEY_RALT -> 0xA5;
            case InputConstants.KEY_UP -> 0x26;
            case InputConstants.KEY_DOWN -> 0x28;
            case InputConstants.KEY_LEFT -> 0x25;
            case InputConstants.KEY_RIGHT -> 0x27;
            case InputConstants.KEY_INSERT -> 0x2D;
            case InputConstants.KEY_DELETE -> 0x2E;
            case InputConstants.KEY_HOME -> 0x24;
            case InputConstants.KEY_END -> 0x23;
            case InputConstants.KEY_PAGEUP -> 0x21;
            case InputConstants.KEY_PAGEDOWN -> 0x22;
            case InputConstants.KEY_MINUS -> 0xBD;
            case InputConstants.KEY_EQUALS -> 0xBB;
            case InputConstants.KEY_COMMA -> 0xBC;
            case InputConstants.KEY_PERIOD -> 0xBE;
            case InputConstants.KEY_SLASH -> 0xBF;
            case InputConstants.KEY_SEMICOLON -> 0xBA;
            case InputConstants.KEY_APOSTROPHE -> 0xDE;
            case InputConstants.KEY_LBRACKET -> 0xDB;
            case InputConstants.KEY_RBRACKET -> 0xDD;
            case InputConstants.KEY_BACKSLASH -> 0xDC;
            case InputConstants.KEY_GRAVE -> 0xC0;
            default -> 0;
        };
    }
}
