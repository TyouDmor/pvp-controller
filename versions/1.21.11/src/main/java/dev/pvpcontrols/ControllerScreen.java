package dev.pvpcontrols;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Options;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.OptionsSubScreen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

public final class ControllerScreen extends OptionsSubScreen {
    private static final double MIN_MOVE_DEADZONE = 0.01;
    private static final double MIN_LOOK_DEADZONE = 0.0;
    private static final double MAX_DEADZONE = 0.95;
    private static final double MIN_LOOK_RATE = 10.0;
    private static final double MAX_LOOK_RATE = 100000.0;
    private static final double MIN_CURVE = 0.5;
    private static final double MAX_CURVE = 4.0;
    private static final double MIN_AXIS_SCALE = 0.0;
    private static final double MAX_AXIS_SCALE = 1.0;
    private static final double MIN_TRIGGER = 0.05;
    private static final double MAX_TRIGGER = 1.0;

    private final List<Button> bindButtons = new ArrayList<>();
    private final List<ControlLabel> bindLabels = new ArrayList<>();
    private int listeningControl = -1;
    private EditableSlider editingSlider;
    private EditBox activeInput;

    public ControllerScreen(Screen lastScreen, Options options) {
        super(lastScreen, options, Component.literal("PVP Controller"));
    }

    @Override
    protected void addOptions() {
        bindButtons.clear();
        bindLabels.clear();
        Settings s = PadClient.settings();
        if (s == null) {
            this.list.addHeader(Component.literal("Couldn't load settings. Reset to fix."));
            this.list.addSmall(List.of(Button.builder(Component.literal("Reset"), b -> {
                PadClient.updateSettings(Settings.defaults());
                this.minecraft.setScreen(new ControllerScreen(this.lastScreen, this.options));
            }).width(310).build()));
            return;
        }

        if (PadClient.isActive()) {
            this.list.addHeader(Component.literal("Connected: " + GamepadBrand.displayName(PadClient.activeName())));
        } else {
            String detected = PadClient.detectedName();
            if (detected != null) {
                this.list.addSmall(
                        new StringWidget(150, 20,
                                Component.literal(GamepadBrand.displayName(detected)), this.font),
                        Button.builder(Component.literal("Enable"), b -> {
                            PadClient.activateDetected();
                            this.minecraft.setScreen(new ControllerScreen(this.lastScreen, this.options));
                        }).width(150).build());
            } else {
                this.list.addHeader(Component.literal("No controller connected"));
            }
        }

        this.list.addHeader(Component.literal("Sensitivity"));
        this.list.addSmall(
                tuningSlider("Move Deadzone", s.moveZone(), MIN_MOVE_DEADZONE, MAX_DEADZONE, SliderFormat.PERCENT,
                        v -> updateTuning(v, null, null, null, null, null, null, null)),
                tuningSlider("Look Deadzone", s.lookZone(), MIN_LOOK_DEADZONE, MAX_DEADZONE, SliderFormat.PERCENT,
                        v -> updateTuning(null, v, null, null, null, null, null, null))
        );
        this.list.addSmall(
                tuningSlider("Mouse Sensitivity", s.lookRate(), MIN_LOOK_RATE, MAX_LOOK_RATE, SliderFormat.MOUSE_PERCENT,
                        v -> updateTuning(null, null, Math.rint(v / 10.0) * 10.0, null, null, null, null, null)),
                tuningSlider("MC Sensitivity", this.options.sensitivity().get(), 0.0, 1.0, SliderFormat.MC_SENS,
                        v -> this.options.sensitivity().set(v))
        );
        this.list.addSmall(
                tuningSlider("Horizontal Scale", s.lookHorizontalScale(), MIN_AXIS_SCALE, MAX_AXIS_SCALE, SliderFormat.HUNDRED,
                        v -> updateTuning(null, null, null, null, Math.rint(v * 100.0) / 100.0, null, null, null)),
                tuningSlider("Vertical Scale", s.lookVerticalScale(), MIN_AXIS_SCALE, MAX_AXIS_SCALE, SliderFormat.HUNDRED,
                        v -> updateTuning(null, null, null, null, null, Math.rint(v * 100.0) / 100.0, null, null))
        );
        this.list.addSmall(
                Button.builder(Component.literal("Curve: " + s.curvePreset().label), b -> {
                    stopListening();
                    closeEditor(true);
                    this.minecraft.setScreen(new ResponseCurveScreen(this.lastScreen, this.options));
                }).width(150).build(),
                tuningSlider("Custom Curve", s.lookCurve(), MIN_CURVE, MAX_CURVE, SliderFormat.DECIMAL,
                        v -> updateTuning(null, null, null, v, null, null, null, null))
        );
        this.list.addSmall(
                tuningSlider("Trigger Point", s.triggerPoint(), MIN_TRIGGER, MAX_TRIGGER, SliderFormat.PERCENT,
                        v -> updateTuning(null, null, null, null, null, null, null, v)),
                Button.builder(Component.literal("Mode: " + inputModeLabel(s)), b -> {
                    Settings cur = PadClient.settings();
                    if (cur != null && WindowsInput.isAvailable()) {
                        Settings next = cur.withOsInput(!cur.osInput());
                        PadClient.updateSettings(next);
                        b.setMessage(Component.literal("Mode: " + inputModeLabel(next)));
                    }
                }).width(150).tooltip(Tooltip.create(Component.literal(
                        WindowsInput.isAvailable()
                                ? "System input works with Lunar Tab, Zoom, and Keystrokes"
                                : "Only available on Windows"))).build()
        );
        Button antiDriftBtn = Button.builder(Component.literal("Anti-Drift: " + (s.antiDrift() ? "ON" : "OFF")), b -> {
            Settings cur = PadClient.settings();
            if (cur != null) {
                PadClient.updateSettings(cur.withAntiDrift(!cur.antiDrift()));
                this.minecraft.setScreen(new ControllerScreen(this.lastScreen, this.options));
            }
        }).width(150).build();
        if (s.antiDrift()) {
            this.list.addSmall(
                    antiDriftBtn,
                    Button.builder(Component.literal("Configure Drift..."), b -> {
                        stopListening();
                        closeEditor(true);
                        this.minecraft.setScreen(new DriftCalibrationScreen(this.lastScreen, this.options));
                    }).width(150).build()
            );
        } else {
            this.list.addSmall(List.of(antiDriftBtn));
        }

        String layout = GamepadBrand.layout(
                PadClient.isActive() ? PadClient.activeName() : PadClient.detectedName(),
                PadClient.isActive() ? PadClient.activeGuid() : PadClient.detectedGuid());
        this.list.addHeader(Component.literal("Buttons"));
        for (int i = 0; i < Settings.CONTROLS.length; i++) {
            final int idx = i;
            ControlLabel label = new ControlLabel(150, 20, layout, idx, this.font);
            Button btn = Button.builder(Component.empty(), b -> startListening(idx)).width(150).build();
            bindLabels.add(label);
            bindButtons.add(btn);
            this.list.addSmall(label, btn);
        }
        refreshBindings();

        this.list.addSmall(List.of(Button.builder(Component.literal("Reset..."), b -> {
            stopListening();
            this.minecraft.setScreen(new ResetPromptScreen(this.lastScreen, this.options));
        }).width(310).build()));
    }

    private static String inputModeLabel(Settings s) {
        return s.osInput() && WindowsInput.isAvailable() ? "Windows" : "In-Game";
    }

    private enum SliderFormat {
        PERCENT,
        HUNDRED,
        MOUSE_PERCENT,
        MC_SENS,
        DECIMAL
    }

    private AbstractSliderButton tuningSlider(String label, double current, double min, double max,
                                              SliderFormat format, java.util.function.DoubleConsumer apply) {
        return new EditableSlider(label, current, min, max, format, apply);
    }

    private void openEditor(EditableSlider slider) {
        stopListening();
        closeEditor(false);
        this.editingSlider = slider;
        slider.visible = false;
        EditBox box = new EditBox(this.font, slider.getX(), slider.getY(),
                slider.getWidth(), slider.getHeight(), Component.literal(slider.label));
        box.setMaxLength(10);
        box.setValue(slider.editText());
        box.moveCursorToEnd(false);
        box.setHighlightPos(0);
        box.setFocused(true);
        this.activeInput = box;
        PadClient.setUiCapture(true);
    }

    private void closeEditor(boolean commit) {
        if (this.editingSlider != null) {
            if (commit && this.activeInput != null) {
                this.editingSlider.applyText(this.activeInput.getValue());
            }
            this.editingSlider.clearEditFocus();
            this.editingSlider.visible = true;
            this.editingSlider = null;
        }
        this.activeInput = null;
        this.setFocused(null);
        PadClient.setUiCapture(this.listeningControl >= 0);
    }

    private final class EditableSlider extends AbstractSliderButton {
        private final String label;
        private final double min;
        private final double max;
        private final SliderFormat format;
        private final java.util.function.DoubleConsumer apply;

        EditableSlider(String label, double current, double min, double max,
                       SliderFormat format, java.util.function.DoubleConsumer apply) {
            super(0, 0, 150, 20, Component.empty(), Math.clamp((current - min) / (max - min), 0.0, 1.0));
            this.label = label;
            this.min = min;
            this.max = max;
            this.format = format;
            this.apply = apply;
            setTooltip(Tooltip.create(Component.literal("Right-click to type a value")));
            updateMessage();
        }

        private double raw() {
            return min + this.value * (max - min);
        }

        private String displayValue() {
            double v = raw();
            return switch (format) {
                case PERCENT -> Math.round(v * 100.0) + "%";
                case HUNDRED -> String.valueOf(Math.round(v * 100.0));
                case MOUSE_PERCENT -> Math.round(v / 10.0) + "%";
                case MC_SENS -> Math.round(v * 200.0) + "%";
                case DECIMAL -> String.format(Locale.ROOT, "%.1f", v);
            };
        }

        private String editText() {
            double v = raw();
            return switch (format) {
                case PERCENT, HUNDRED -> String.valueOf(Math.round(v * 100.0));
                case MOUSE_PERCENT -> String.valueOf(Math.round(v / 10.0));
                case MC_SENS -> String.valueOf(Math.round(v * 200.0));
                case DECIMAL -> String.format(Locale.ROOT, "%.2f", v);
            };
        }

        private void clearEditFocus() {
            this.canChangeValue = false;
            this.setFocused(false);
        }

        private void applyText(String text) {
            String clean = text.strip().replace('%', ' ').replace(',', '.').strip();
            if (clean.isEmpty()) return;
            try {
                double parsed = Double.parseDouble(clean);
                if (!Double.isFinite(parsed)) return;
                double next = switch (format) {
                    case PERCENT, HUNDRED -> parsed / 100.0;
                    case MOUSE_PERCENT -> parsed * 10.0;
                    case MC_SENS -> parsed / 200.0;
                    case DECIMAL -> parsed;
                };
                next = Math.clamp(next, min, max);
                this.value = Math.clamp((next - min) / (max - min), 0.0, 1.0);
                updateMessage();
                apply.accept(next);
                PadClient.saveSettings();
            } catch (NumberFormatException ignored) {
            }
        }

        @Override
        public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
            if (this.active && this.visible && this.isMouseOver(event.x(), event.y())
                    && event.button() == GLFW.GLFW_MOUSE_BUTTON_RIGHT) {
                openEditor(this);
                return true;
            }
            return super.mouseClicked(event, doubleClick);
        }

        @Override
        public void onRelease(MouseButtonEvent event) {
            super.onRelease(event);
            PadClient.saveSettings();
        }

        @Override
        protected void updateMessage() {
            setMessage(Component.literal(label + ": " + displayValue()));
        }

        @Override
        protected void applyValue() {
            apply.accept(raw());
        }
    }

    private void updateTuning(Double moveZone, Double lookZone, Double lookRate, Double lookCurve,
                              Double lookHorizontalScale, Double lookVerticalScale,
                              Double menuCursorSpeed, Double triggerPoint) {
        Settings cur = PadClient.settings();
        if (cur == null) return;
        PadClient.updateSettings(cur.withTuning(
                moveZone != null ? moveZone : cur.moveZone(),
                lookZone != null ? lookZone : cur.lookZone(),
                lookRate != null ? lookRate : cur.lookRate(),
                lookCurve != null ? lookCurve : cur.lookCurve(),
                lookHorizontalScale != null ? lookHorizontalScale : cur.lookHorizontalScale(),
                lookVerticalScale != null ? lookVerticalScale : cur.lookVerticalScale(),
                menuCursorSpeed != null ? menuCursorSpeed : cur.menuCursorSpeed(),
                triggerPoint != null ? triggerPoint : cur.triggerPoint()
        ), false);
    }

    private void startListening(int control) {
        closeEditor(true);
        listeningControl = control;
        PadClient.setUiCapture(true);
        refreshBindings();
    }

    private void stopListening() {
        listeningControl = -1;
        PadClient.setUiCapture(false);
        refreshBindings();
    }

    private void assignAndFinish(Output out) {
        Settings cur = PadClient.settings();
        if (cur != null && listeningControl >= 0) {
            PadClient.updateSettings(cur.withBinding(listeningControl, out));
        }
        stopListening();
    }

    private void refreshBindings() {
        Settings s = PadClient.settings();
        if (s == null) return;
        for (int i = 0; i < bindButtons.size(); i++) {
            Output out = s.bindings()[i];
            Button btn = bindButtons.get(i);
            StringWidget label = bindLabels.get(i);
            if (i == listeningControl) {
                btn.setMessage(Component.literal("> Press a key <"));
            } else {
                btn.setMessage(Component.literal(describeOutput(out)));
            }
            String actions = describeActions(out);
            label.setTooltip(actions.isEmpty() ? null : Tooltip.create(Component.literal(actions)));
            btn.setTooltip(actions.isEmpty() ? null : Tooltip.create(Component.literal(actions)));
        }
    }

    private static String describeOutput(Output out) {
        if (out == null) return "Unbound";
        InputConstants.Key key = ClientInputs.toInputKey(out);
        return key == InputConstants.UNKNOWN ? Output.configName(out) : key.getDisplayName().getString();
    }

    private String describeActions(Output out) {
        if (out == null || this.options == null) return "";
        StringBuilder sb = new StringBuilder();
        for (KeyMapping km : this.options.keyMappings) {
            boolean match = out.mouse()
                    ? km.matchesMouse(new MouseButtonEvent(0, 0,
                            new net.minecraft.client.input.MouseButtonInfo(out.code(), 0)))
                    : km.matches(new KeyEvent(out.code(), 0, 0));
            if (match) {
                if (!sb.isEmpty()) sb.append(", ");
                sb.append(Component.translatable(km.getName()).getString());
            }
        }
        return sb.toString();
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        if (activeInput != null && editingSlider != null) {
            activeInput.setPosition(editingSlider.getX(), editingSlider.getY());
            activeInput.setSize(editingSlider.getWidth(), editingSlider.getHeight());
            activeInput.render(g, mouseX, mouseY, partialTick);
        }
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (activeInput != null) {
            switch (event.key()) {
                case GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER -> closeEditor(true);
                case GLFW.GLFW_KEY_ESCAPE -> closeEditor(false);
                default -> activeInput.keyPressed(event);
            }
            return true;
        }
        if (listeningControl >= 0) {
            if (event.key() == GLFW.GLFW_KEY_ESCAPE) {
                assignAndFinish(null);
            } else {
                Output out = Output.fromKeyCode(event.key());
                if (out != null) assignAndFinish(out);
                else stopListening();
            }
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public boolean charTyped(CharacterEvent event) {
        if (activeInput != null) {
            int cp = event.codepoint();
            if ((cp >= '0' && cp <= '9') || cp == '.' || cp == ',' || cp == '%') {
                activeInput.charTyped(event);
            }
            return true;
        }
        return super.charTyped(event);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (activeInput != null) {
            if (activeInput.isMouseOver(event.x(), event.y())) {
                if (event.button() == GLFW.GLFW_MOUSE_BUTTON_RIGHT) {
                    closeEditor(true);
                } else {
                    activeInput.mouseClicked(event, doubleClick);
                }
            } else {
                closeEditor(true);
            }
            return true;
        }
        if (listeningControl >= 0) {
            Output out = Output.fromMouseButton(event.button());
            if (out != null) assignAndFinish(out);
            else stopListening();
            return true;
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public void removed() {
        closeEditor(false);
        PadClient.saveSettings();
        if (this.options != null) this.options.save();
        PadClient.setUiCapture(false);
        listeningControl = -1;
        super.removed();
    }

    @Override
    public void onClose() {
        closeEditor(false);
        PadClient.saveSettings();
        if (this.options != null) this.options.save();
        PadClient.setUiCapture(false);
        listeningControl = -1;
        super.onClose();
    }

    private static final class ControlLabel extends StringWidget {
        private final String layout;
        private final int controlIndex;

        ControlLabel(int width, int height, String layout, int controlIndex, Font font) {
            super(width, height, Component.literal(GamepadBrand.buttonLabel(layout, controlIndex)), font);
            this.layout = layout;
            this.controlIndex = controlIndex;
        }

        @Override
        public void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
            int x = this.getX();
            int y = this.getY() + (this.getHeight() - 9) / 2;
            int color = 0xFFE6EAF2;
            int textX = x + drawGlyph(g, x, y, color);
            g.drawString(this.getFont(), this.getMessage(), textX, this.getY() + (this.getHeight() - 8) / 2, color);
        }

        private int drawGlyph(GuiGraphics g, int x, int y, int color) {
            return switch (layout) {
                case "xbox" -> switch (controlIndex) {
                    case 6 -> {
                        g.renderOutline(x, y, 6, 6, color);
                        g.renderOutline(x + 2, y + 2, 6, 6, color);
                        yield 13;
                    }
                    case 7 -> {
                        g.fill(x, y + 1, x + 8, y + 2, color);
                        g.fill(x, y + 4, x + 8, y + 5, color);
                        g.fill(x, y + 7, x + 8, y + 8, color);
                        yield 13;
                    }
                    default -> 0;
                };
                case "playstation" -> switch (controlIndex) {
                    case 0 -> {
                        for (int i = 0; i < 7; i++) {
                            g.fill(x + i, y + 1 + i, x + i + 1, y + 2 + i, 0xFF7CA7F8);
                            g.fill(x + 6 - i, y + 1 + i, x + 7 - i, y + 2 + i, 0xFF7CA7F8);
                        }
                        yield 12;
                    }
                    case 1 -> {
                        g.renderOutline(x, y + 1, 7, 7, 0xFFF26D7D);
                        yield 12;
                    }
                    case 2 -> {
                        g.renderOutline(x, y + 1, 7, 7, 0xFFD98CEB);
                        yield 12;
                    }
                    case 3 -> {
                        g.fill(x + 3, y + 1, x + 4, y + 2, 0xFF5DD39E);
                        g.fill(x + 2, y + 2, x + 3, y + 4, 0xFF5DD39E);
                        g.fill(x + 4, y + 2, x + 5, y + 4, 0xFF5DD39E);
                        g.fill(x + 1, y + 4, x + 2, y + 6, 0xFF5DD39E);
                        g.fill(x + 5, y + 4, x + 6, y + 6, 0xFF5DD39E);
                        g.fill(x, y + 6, x + 7, y + 7, 0xFF5DD39E);
                        yield 12;
                    }
                    default -> 0;
                };
                default -> 0;
            };
        }
    }
}
