package dev.pvpcontrols.check;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.api.EnvType;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.impl.launch.knot.Knot;

public final class ClientBoot {
    public static void main(String[] args) throws Exception {
        var game = Files.createTempDirectory(Path.of("."), "instance-").toAbsolutePath().normalize();
        Path mods = Files.createDirectory(game.resolve("mods"));
        Path jar = Path.of(args[0]);
        Files.copy(jar, mods.resolve(jar.getFileName()), StandardCopyOption.COPY_ATTRIBUTES);

        // The client's actual Fabric bootstrap, without the final game-provider launch.
        var target = new Knot(EnvType.CLIENT).init(new String[]{"--gameDir", game.toString()});
        var loader = FabricLoader.getInstance();
        var mod = loader.getModContainer("pvpcontrols").orElseThrow();
        if (!mod.getOrigin().getPaths().equals(java.util.List.of(mods.resolve(jar.getFileName())))) {
            throw new AssertionError("Mod must load from the packaged jar: " + mod.getOrigin());
        }
        var init = loader.getEntrypointContainers("client", ClientModInitializer.class).stream()
                .filter(e -> e.getProvider().equals(mod)).findFirst().orElseThrow();
        init.getEntrypoint().onInitializeClient();
        if (!Files.isRegularFile(game.resolve("config/pvp-controls.properties"))) {
            throw new AssertionError("Client initialization did not write its configuration");
        }

        // Force every required mixin to apply to the actual game classes, without opening a window.
        for (String name : new String[]{
                "net.minecraft.client.Minecraft",
                "com.mojang.blaze3d.platform.Window",
                "com.mojang.blaze3d.platform.InputConstants",
                "net.minecraft.client.KeyboardHandler",
                "net.minecraft.client.MouseHandler",
                "net.minecraft.client.gui.screens.options.controls.ControlsScreen",
                "net.minecraft.client.gui.screens.options.controls.KeyBindsScreen"}) {
            Class<?> type = Class.forName(name, false, target);
            if (java.util.Arrays.stream(type.getDeclaredMethods())
                    .noneMatch(m -> m.getName().contains("pvpcontrols"))) {
                throw new AssertionError("Missing transformed methods on " + name);
            }
        }
        Class<?> mc = target.loadClass("net.minecraft.client.Minecraft");
        Class<?> mouse = target.loadClass("net.minecraft.client.MouseHandler");
        Object handler = mouse.getConstructor(mc).newInstance((Object)null);
        var relative = mouse.getMethod("pvpcontrols$relative", double.class, double.class);
        relative.invoke(handler, 3.75, -1.0);
        relative.invoke(handler, -1.25, 2.0);
        checkDelta(mouse, handler, "accumulatedDX", 2.5);
        checkDelta(mouse, handler, "accumulatedDY", 1.0);
        checkDelta(mouse, handler, "xpos", 0);
        checkDelta(mouse, handler, "ypos", 0);
        System.out.println("Packaged client entrypoint, seven mixin targets and vanilla mouse accumulators verified.");
    }

    private static void checkDelta(Class<?> type, Object handler, String name, double expected)
            throws ReflectiveOperationException {
        var field = type.getDeclaredField(name);
        field.setAccessible(true);
        if (field.getDouble(handler) != expected) throw new AssertionError(name);
    }
}
