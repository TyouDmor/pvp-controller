# pvp-controller

Fabric mod that lets you play Minecraft on a controller using normal keyboard and mouse inputs. Left stick maps to WASD (8 directions) and every button maps to one key or mouse button, both in game and in menus.

Keyboard and mouse still work normally alongside it, and nothing gets sent outside the game window.

## Install

Grab the jar for your version from [Releases](https://github.com/TyouDmor/pvp-controller/releases) and put it in your mods folder. Mod Menu is optional.

- 1.21.11 (Java 21, Fabric Loader 0.20.1+)
- 26.2 (Java 25, Fabric Loader 0.19.5+)
- 26.4 (Java 25, Fabric Loader 0.20.1+, uses SDL3)

It stays off until you plug in a controller. When one connects, a popup asks if you want to use it (Accept / Deny, or Enter / Esc). If you hit Deny it stays off until you reconnect or turn it on in settings.

## Default binds

Left stick is W/A/S/D, right stick looks around in game and moves the cursor in menus. A is Space, B is Left Shift, X is F, Y is E. LT is Right Click, RT is Left Click. LB is 1, RB is 2. Left stick click is Left Ctrl, right stick click is Middle Click. D-pad is 3, 4, 5, 6 (Up, Right, Down, Left). Back is Tab, Start is Esc, Guide is unbound.

On Windows it uses SendInput by default so keystrokes, CPS counters, and Lunar's tab and zoom work like a real mouse and keyboard. You can switch it to In-Game mode if you want.

## Settings

Mod Menu or Options -> Controls -> PVP Controller. Saves to `config/pvp-controls.properties`.

You can change deadzones, mouse sensitivity (applies to both camera and cursor, with a shortcut to MC's own sensitivity right next to it), horizontal and vertical scale, response curve, and trigger threshold. Right-click any slider to type a value. Enter, right-click again, or clicking outside saves; Esc cancels.

If your sticks drift, turn on Anti-Drift and run Configure Drift to record a resting baseline for that controller.

Click any button row and press a key or mouse button to rebind (Esc clears it). You can also bind from Minecraft's Key Binds screen by clicking an action and pressing a controller button.

## Building

Run `.\gradlew.bat build` (or `sh gradlew build`) from the root folder for 26.2, `versions/1.21.11` for 1.21.11, or `versions/26.4` for 26.4. Use JDK 21 for 1.21.11 and JDK 25 for 26.2 and 26.4. Jars end up in `build/libs/`.
