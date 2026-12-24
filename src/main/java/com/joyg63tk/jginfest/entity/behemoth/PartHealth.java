package com.joyg63tk.jginfest.entity.behemoth;

import java.util.ArrayList;
import java.util.List;

/**
 * Keeps count of the damage to each part of one Behemoth: when parts break, recover, and make it flinch or topple.
 * Damage is given as a share of the Behemoth's max health. Plain Java, no Minecraft classes.
 */
public final class PartHealth {
    /** What a hit did. */
    public record Hit(boolean broke, Down down) {
    }

    private static final class State {
        /** Damage towards breaking, and towards the next flinch. */
        float wear, flinch;
        boolean broken;
        /** It has recovered once already, so the next break is for good. */
        boolean regrown;
        int regrowIn;
    }

    private final List<PartSpec> specs;
    private final State[] states;
    private int topples;

    public PartHealth(List<PartSpec> specs) {
        this.specs = List.copyOf(specs);
        if (specs.size() > 31) throw new IllegalArgumentException("At most 31 parts");
        if (specs.stream().map(PartSpec::name).distinct().count() != specs.size()) throw new IllegalArgumentException("Two parts share a name");
        states = new State[specs.size()];
        for (int i = 0; i < states.length; i++) states[i] = new State();
    }

    public int size() {
        return states.length;
    }

    public PartSpec spec(int part) {
        return specs.get(part);
    }

    public int indexOf(String name) {
        for (int i = 0; i < specs.size(); i++) if (specs.get(i).name().equals(name)) return i;
        throw new IllegalArgumentException("No part named " + name);
    }

    public boolean broken(int part) {
        return states[part].broken;
    }

    /** Whether it broke before and recovered. */
    public boolean regrown(int part) {
        return states[part].regrown;
    }

    /** Broken parts as bits, by index. */
    public int brokenMask() {
        int mask = 0;
        for (int i = 0; i < states.length; i++) if (states[i].broken) mask |= 1 << i;
        return mask;
    }

    public float takes(int part) {
        return states[part].broken ? spec(part).takesBroken() : spec(part).takes();
    }

    /** Damage to a part before it makes the Behemoth flinch or topple. Each topple makes the next one harder. */
    public float flinchAt(int part, float toppleGrowth) {
        PartSpec spec = spec(part);
        return spec.topples() ? spec.flinchShare() * (float) Math.pow(toppleGrowth, topples) : spec.flinchShare();
    }

    /**
     * Counts a hit.
     *
     * @param down          it is down already: the hit wears the part, but does not build up the next flinch
     * @param interruptible whether it can be knocked out of what it is doing; if not, a flinch it has earned waits for
     *                      the first hit after that
     */
    public Hit hit(int part, float share, boolean down, boolean interruptible, float toppleGrowth) {
        PartSpec spec = spec(part);
        State s = states[part];
        boolean broke = false;
        if (spec.breakShare() > 0 && !s.broken) {
            s.wear += share;
            if (s.wear >= spec.breakShare()) {
                broke = s.broken = true;
                s.regrowIn = s.regrown ? 0 : spec.regrowTicks();
            }
        }
        if (down) return new Hit(broke, Down.NONE);
        // breaking a part always jolts it, even one that never flinches otherwise
        float at = flinchAt(part, toppleGrowth);
        s.flinch = broke ? Math.max(at, s.flinch) : s.flinch + share;
        boolean earned = broke || at > 0 && s.flinch >= at;
        if (!earned || !interruptible) return new Hit(broke, Down.NONE);
        s.flinch = 0;
        if (spec.topples()) topples++;
        return new Hit(broke, spec.topples() ? Down.TOPPLE : Down.FLINCH);
    }

    /** One tick of recovery. Returns the parts that just recovered. */
    public List<Integer> tick() {
        List<Integer> recovered = List.of();
        for (int i = 0; i < states.length; i++) {
            State s = states[i];
            if (!s.broken || s.regrowIn <= 0 || --s.regrowIn > 0) continue;
            s.broken = false;
            s.regrown = true;
            s.wear = s.flinch = 0;
            if (recovered.isEmpty()) recovered = new ArrayList<>();
            recovered.add(i);
        }
        return recovered;
    }

    public int topples() {
        return topples;
    }

    public void setTopples(int topples) {
        this.topples = Math.max(0, topples);
    }

    // Saving: one part as {wear, flinch, broken, regrown, regrowIn}.

    public float[] save(int part) {
        State s = states[part];
        return new float[]{s.wear, s.flinch, s.broken ? 1 : 0, s.regrown ? 1 : 0, s.regrowIn};
    }

    public void load(int part, float[] saved) {
        if (saved.length != 5) return;
        State s = states[part];
        s.wear = saved[0];
        s.flinch = saved[1];
        s.broken = saved[2] > 0;
        s.regrown = saved[3] > 0;
        s.regrowIn = (int) saved[4];
    }
}
