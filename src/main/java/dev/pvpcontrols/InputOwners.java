package dev.pvpcontrols;

import java.util.HashSet;
import java.util.Set;

final class InputOwners {
    private final Set<Output> physical = new HashSet<>();
    private final Set<Output> simulated = new HashSet<>();

    boolean physicalEdge(Output out, boolean down) {
        if (down) physical.add(out);
        else physical.remove(out);
        return !simulated.contains(out);
    }

    boolean simulatedEdge(Output out, boolean down) {
        boolean changed = down ? simulated.add(out) : simulated.remove(out);
        return changed && !physical.contains(out);
    }

    boolean simulatedDown(Output out) { return simulated.contains(out); }
    boolean down(Output out) { return simulatedDown(out) || physical.contains(out); }
    void forgetPhysical() { physical.clear(); }
}
