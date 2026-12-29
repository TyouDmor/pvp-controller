package dev.pvpcontrols;

// GLFW stick coordinates, normalized triggers (0..1), and standard GLFW button bits.
record Sample(double x, double y, double rx, double ry, double lt, double rt, int buttons) {
    boolean valid() {
        return axis(x) && axis(y) && axis(rx) && axis(ry) && lt >= 0 && lt <= 1 && rt >= 0 && rt <= 1;
    }
    private static boolean axis(double n) { return n >= -1 && n <= 1; }
}
