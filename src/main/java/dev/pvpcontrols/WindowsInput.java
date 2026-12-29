package dev.pvpcontrols;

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
import static org.lwjgl.glfw.GLFW.*;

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

    private static final long EXTRA_TAG = 0x5056_5043_0001L;

    private static final MethodHandle SEND_INPUT = initSendInput();
    private static final Set<Output> PRESSED = new HashSet<>();

    static {
        if (SEND_INPUT != null) {
            Runtime.getRuntime().addShutdownHook(new Thread(WindowsInput::releaseAll, "pvpcontrols-release"));
        }
    }

    private WindowsInput() {}

    private static MethodHandle initSendInput() {
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        if (!os.contains("win") || ValueLayout.ADDRESS.byteSize() != 8) {
            return null;
        }
        try {
            SymbolLookup user32 = SymbolLookup.libraryLookup("user32", Arena.global());
            MemorySegment addr = user32.find("SendInput").orElse(null);
            if (addr == null) {
                return null;
            }
            FunctionDescriptor desc = FunctionDescriptor.of(
                    ValueLayout.JAVA_INT,
                    ValueLayout.JAVA_INT,
                    ValueLayout.ADDRESS,
                    ValueLayout.JAVA_INT);
            MethodHandle handle = Linker.nativeLinker().downcallHandle(addr, desc);
            LOGGER.info("Windows SendInput backend ready");
            return handle;
        } catch (Throwable ex) {
            LOGGER.warn("Windows SendInput unavailable, falling back to in-game input: {}", ex.toString());
            return null;
        }
    }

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
            case GLFW_MOUSE_BUTTON_LEFT -> down ? MOUSEEVENTF_LEFTDOWN : MOUSEEVENTF_LEFTUP;
            case GLFW_MOUSE_BUTTON_RIGHT -> down ? MOUSEEVENTF_RIGHTDOWN : MOUSEEVENTF_RIGHTUP;
            case GLFW_MOUSE_BUTTON_MIDDLE -> down ? MOUSEEVENTF_MIDDLEDOWN : MOUSEEVENTF_MIDDLEUP;
            case GLFW_MOUSE_BUTTON_4 -> {
                mouseData = 1;
                yield down ? MOUSEEVENTF_XDOWN : MOUSEEVENTF_XUP;
            }
            case GLFW_MOUSE_BUTTON_5 -> {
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

    private static boolean sendKey(int glfwKey, boolean down) {
        int vk = toVirtualKey(glfwKey);
        if (vk == 0) {
            return false;
        }
        int scan = Math.max(0, glfwGetKeyScancode(glfwKey));
        int flags = (isExtended(glfwKey) ? KEYEVENTF_EXTENDEDKEY : 0) | (down ? 0 : KEYEVENTF_KEYUP);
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

    private static boolean isExtended(int glfwKey) {
        return switch (glfwKey) {
            case GLFW_KEY_RIGHT_CONTROL, GLFW_KEY_RIGHT_ALT,
                 GLFW_KEY_UP, GLFW_KEY_DOWN, GLFW_KEY_LEFT, GLFW_KEY_RIGHT,
                 GLFW_KEY_INSERT, GLFW_KEY_DELETE, GLFW_KEY_HOME, GLFW_KEY_END,
                 GLFW_KEY_PAGE_UP, GLFW_KEY_PAGE_DOWN -> true;
            default -> false;
        };
    }

    static int toVirtualKey(int glfwKey) {
        if (glfwKey >= GLFW_KEY_A && glfwKey <= GLFW_KEY_Z) return glfwKey;
        if (glfwKey >= GLFW_KEY_0 && glfwKey <= GLFW_KEY_9) return glfwKey;
        if (glfwKey >= GLFW_KEY_F1 && glfwKey <= GLFW_KEY_F12) return 0x70 + (glfwKey - GLFW_KEY_F1);
        return switch (glfwKey) {
            case GLFW_KEY_SPACE -> 0x20;
            case GLFW_KEY_TAB -> 0x09;
            case GLFW_KEY_ESCAPE -> 0x1B;
            case GLFW_KEY_ENTER -> 0x0D;
            case GLFW_KEY_BACKSPACE -> 0x08;
            case GLFW_KEY_CAPS_LOCK -> 0x14;
            case GLFW_KEY_LEFT_SHIFT -> 0xA0;
            case GLFW_KEY_RIGHT_SHIFT -> 0xA1;
            case GLFW_KEY_LEFT_CONTROL -> 0xA2;
            case GLFW_KEY_RIGHT_CONTROL -> 0xA3;
            case GLFW_KEY_LEFT_ALT -> 0xA4;
            case GLFW_KEY_RIGHT_ALT -> 0xA5;
            case GLFW_KEY_UP -> 0x26;
            case GLFW_KEY_DOWN -> 0x28;
            case GLFW_KEY_LEFT -> 0x25;
            case GLFW_KEY_RIGHT -> 0x27;
            case GLFW_KEY_INSERT -> 0x2D;
            case GLFW_KEY_DELETE -> 0x2E;
            case GLFW_KEY_HOME -> 0x24;
            case GLFW_KEY_END -> 0x23;
            case GLFW_KEY_PAGE_UP -> 0x21;
            case GLFW_KEY_PAGE_DOWN -> 0x22;
            case GLFW_KEY_MINUS -> 0xBD;
            case GLFW_KEY_EQUAL -> 0xBB;
            case GLFW_KEY_COMMA -> 0xBC;
            case GLFW_KEY_PERIOD -> 0xBE;
            case GLFW_KEY_SLASH -> 0xBF;
            case GLFW_KEY_SEMICOLON -> 0xBA;
            case GLFW_KEY_APOSTROPHE -> 0xDE;
            case GLFW_KEY_LEFT_BRACKET -> 0xDB;
            case GLFW_KEY_RIGHT_BRACKET -> 0xDD;
            case GLFW_KEY_BACKSLASH -> 0xDC;
            case GLFW_KEY_GRAVE_ACCENT -> 0xC0;
            default -> 0;
        };
    }
}
