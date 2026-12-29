package dev.pvpcontrols;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonInfo;
import org.lwjgl.sdl.SDLKeyboard;
import org.lwjgl.sdl.SDLKeycode;

public final class ClientInputs implements PadMapper.Sink {
    public interface Keyboard {
        void pvpcontrols$key(long window, int action, KeyEvent event);
    }
    public interface Mouse {
        void pvpcontrols$button(long window, MouseButtonInfo event, int action);
        void pvpcontrols$relative(double dx, double dy);
        void pvpcontrols$cursor(double dx, double dy);
    }

    private final InputOwners owners = new InputOwners();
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
            case KEYBOARD -> Output.fromKeyCode(key.getValue());
            case MOUSE -> Output.fromMouseButton(key.getValue());
        };
    }

    static InputConstants.Key toInputKey(Output out) {
        if (out == null) return InputConstants.UNKNOWN;
        return (out.mouse() ? InputConstants.Type.MOUSE : InputConstants.Type.KEYBOARD).getOrCreate(out.code());
    }

    boolean physical(Output out, Object event, int action) {
        if (useOsInput) return true;
        if (simulatedEvent == event) return true;
        if (action == InputConstants.REPEAT) return true;
        return owners.physicalEdge(out, action == InputConstants.PRESS);
    }

    boolean simulatedKey(int key) {
        return !useOsInput && owners.simulatedDown(Output.key(key));
    }

    void releaseOs() {
        WindowsInput.releaseAll();
    }

    void focusLost() {
        owners.forgetPhysical();
        WindowsInput.releaseAll();
    }

    private int modifier(int left, int right, int flag) {
        return owners.down(Output.key(left)) || owners.down(Output.key(right)) ? flag : 0;
    }

    @Override
    public void edge(Output out, boolean down) {
        if (useOsInput && WindowsInput.sendEdge(out, down)) {
            return;
        }
        if (!owners.simulatedEdge(out, down)) return;
        Minecraft mc = Minecraft.getInstance();
        long window = mc.getWindow().handle();
        if (window == 0L) return;
        int mods = modifier(InputConstants.KEY_LSHIFT, InputConstants.KEY_RSHIFT, SDLKeycode.SDL_KMOD_SHIFT)
                | modifier(InputConstants.KEY_LCONTROL, InputConstants.KEY_RCONTROL, SDLKeycode.SDL_KMOD_CTRL)
                | modifier(InputConstants.KEY_LALT, InputConstants.KEY_RALT, SDLKeycode.SDL_KMOD_ALT)
                | modifier(InputConstants.KEY_LGUI, InputConstants.KEY_RGUI, SDLKeycode.SDL_KMOD_GUI);
        int action = down ? InputConstants.PRESS : InputConstants.RELEASE;

        Object previous = simulatedEvent;
        try {
            if (out.mouse()) {
                var button = new MouseButtonInfo(out.code(), mods);
                simulatedEvent = button;
                ((Mouse) mc.mouseHandler).pvpcontrols$button(window, button, action);
            } else {
                int keycode = SDLKeyboard.SDL_GetKeyFromScancode(out.code(), (short) mods, false);
                var key = new KeyEvent(out.code(), keycode, mods, false);
                simulatedEvent = key;
                ((Keyboard) mc.keyboardHandler).pvpcontrols$key(window, action, key);
            }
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
