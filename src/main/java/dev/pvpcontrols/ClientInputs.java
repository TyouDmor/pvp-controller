package dev.pvpcontrols;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Iterator;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonInfo;
import org.lwjgl.glfw.GLFWKeyCallbackI;
import org.lwjgl.glfw.GLFWMouseButtonCallbackI;
import org.lwjgl.system.Callback;

import static org.lwjgl.glfw.GLFW.*;

public final class ClientInputs implements PadMapper.Sink {
    public interface Keyboard {
        void pvpcontrols$key(long window, int action, KeyEvent event);
    }
    public interface Mouse {
        void pvpcontrols$button(long window, MouseButtonInfo event, int action);
        void pvpcontrols$relative(double dx, double dy);
        void pvpcontrols$cursor(double dx, double dy);
    }

    private record Pending(Output out, int action, long expiresAt) {}

    private static final long PENDING_TTL_NANOS = 250_000_000L;

    private final InputOwners owners = new InputOwners();
    private final Deque<Pending> pending = new ArrayDeque<>();
    private Object simulatedEvent;
    private volatile boolean useOsInput;

    void setOsInput(boolean enabled) {
        boolean next = enabled && WindowsInput.isAvailable();
        if (this.useOsInput && !next) {
            WindowsInput.releaseAll();
        }
        this.useOsInput = next;
    }

    boolean isOsInputActive() {
        return useOsInput;
    }

    static Output fromInputKey(InputConstants.Key key) {
        if (key == null || key == InputConstants.UNKNOWN) return null;
        return switch (key.getType()) {
            case KEYSYM -> Output.fromKeyCode(key.getValue());
            case MOUSE -> Output.fromMouseButton(key.getValue());
            default -> null;
        };
    }

    static InputConstants.Key toInputKey(Output out) {
        if (out == null) return InputConstants.UNKNOWN;
        return (out.mouse() ? InputConstants.Type.MOUSE : InputConstants.Type.KEYSYM).getOrCreate(out.code());
    }

    boolean physical(Output out, Object event, int action) {
        if (useOsInput) return true;
        if (simulatedEvent == event) return true;
        if (action == GLFW_REPEAT) return true;
        if (consumePending(out, action)) return true;
        return owners.physicalEdge(out, action == GLFW_PRESS);
    }

    private boolean consumePending(Output out, int action) {
        if (pending.isEmpty()) return false;
        long now = System.nanoTime();
        Iterator<Pending> it = pending.iterator();
        while (it.hasNext()) {
            Pending p = it.next();
            if (p.expiresAt() < now) {
                it.remove();
            } else if (p.action() == action && p.out().equals(out)) {
                it.remove();
                return true;
            }
        }
        return false;
    }

    private void queuePending(Output out, int action) {
        pending.addLast(new Pending(out, action, System.nanoTime() + PENDING_TTL_NANOS));
    }

    boolean simulatedKey(int key) {
        return !useOsInput && owners.simulatedDown(Output.key(key));
    }

    void releaseOs() {
        WindowsInput.releaseAll();
    }

    void focusLost() {
        owners.forgetPhysical();
        pending.clear();
        WindowsInput.releaseAll();
    }

    private int modifier(int left, int right, int flag) {
        return owners.down(Output.key(left)) || owners.down(Output.key(right)) ? flag : 0;
    }

    private static GLFWKeyCallbackI activeKeyCallback(long window) {
        long ptr = nglfwSetKeyCallback(window, 0L);
        nglfwSetKeyCallback(window, ptr);
        if (ptr == 0L) return null;
        try {
            return Callback.getSafe(ptr) instanceof GLFWKeyCallbackI cb ? cb : null;
        } catch (Throwable ex) {
            return null;
        }
    }

    private static GLFWMouseButtonCallbackI activeMouseCallback(long window) {
        long ptr = nglfwSetMouseButtonCallback(window, 0L);
        nglfwSetMouseButtonCallback(window, ptr);
        if (ptr == 0L) return null;
        try {
            return Callback.getSafe(ptr) instanceof GLFWMouseButtonCallbackI cb ? cb : null;
        } catch (Throwable ex) {
            return null;
        }
    }

    @Override
    public void edge(Output out, boolean down) {
        if (useOsInput) {
            if (WindowsInput.sendEdge(out, down)) return;
        }
        if (!owners.simulatedEdge(out, down)) return;
        Minecraft mc = Minecraft.getInstance();
        long window = mc.getWindow().handle();
        if (window == 0L) return;
        int mods = modifier(GLFW_KEY_LEFT_SHIFT, GLFW_KEY_RIGHT_SHIFT, GLFW_MOD_SHIFT)
                | modifier(GLFW_KEY_LEFT_CONTROL, GLFW_KEY_RIGHT_CONTROL, GLFW_MOD_CONTROL)
                | modifier(GLFW_KEY_LEFT_ALT, GLFW_KEY_RIGHT_ALT, GLFW_MOD_ALT)
                | modifier(GLFW_KEY_LEFT_SUPER, GLFW_KEY_RIGHT_SUPER, GLFW_MOD_SUPER);
        int action = down ? GLFW_PRESS : GLFW_RELEASE;

        if (out.mouse()) {
            GLFWMouseButtonCallbackI cb = activeMouseCallback(window);
            if (cb != null) {
                queuePending(out, action);
                cb.invoke(window, out.code(), action, mods);
                return;
            }
            Object previous = simulatedEvent;
            try {
                var button = new MouseButtonInfo(out.code(), mods);
                simulatedEvent = button;
                ((Mouse) mc.mouseHandler).pvpcontrols$button(window, button, action);
            } finally {
                simulatedEvent = previous;
            }
            return;
        }

        int scancode = Math.max(0, glfwGetKeyScancode(out.code()));
        GLFWKeyCallbackI cb = activeKeyCallback(window);
        if (cb != null) {
            queuePending(out, action);
            cb.invoke(window, out.code(), scancode, action, mods);
            return;
        }
        Object previous = simulatedEvent;
        try {
            var key = new KeyEvent(out.code(), scancode, mods);
            simulatedEvent = key;
            ((Keyboard) mc.keyboardHandler).pvpcontrols$key(window, action, key);
        } finally {
            simulatedEvent = previous;
        }
    }

    @Override
    public void move(double dx, double dy, boolean cursor) {
        Mouse mouse = (Mouse) Minecraft.getInstance().mouseHandler;
        if (cursor) {
            mouse.pvpcontrols$cursor(dx, dy);
            return;
        }
        if (useOsInput && WindowsInput.sendMouseMove((int) Math.round(dx), (int) Math.round(dy))) {
            return;
        }
        mouse.pvpcontrols$relative(dx, dy);
    }
}
