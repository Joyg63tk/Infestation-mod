package com.joyg63tk.jginfest.entity.behemoth;

/**
 * What a body part of a Behemoth is like. Shares are fractions of the Behemoth's max health, so parts scale with it.
 *
 * @param name        unique within the species, lower case (also names the loot table of its drop)
 * @param breakShare  damage it takes to break, or 0 if it can't break
 * @param takes       damage multiplier of hits on it: below 1 is armour, above 1 a weak spot
 * @param takesBroken the same once it is broken
 * @param flinchShare damage to this part that makes the Behemoth flinch (or topple), or 0 if it never does
 * @param topples     whether it topples the Behemoth (legs, wings) instead of only making it flinch
 * @param regrowTicks ticks until it recovers after breaking, once per fight, or 0 if it stays broken
 */
public record PartSpec(String name, float breakShare, float takes, float takesBroken, float flinchShare, boolean topples, int regrowTicks) {
    /** The part that hits on the main hitbox count for. A species may give its own spec with this name. */
    public static final String BODY = "body";

    public PartSpec {
        if (!name.matches("[a-z0-9_]+")) throw new IllegalArgumentException("Bad part name: " + name);
        if (breakShare < 0 || takes < 0 || takesBroken < 0 || flinchShare < 0 || regrowTicks < 0) {
            throw new IllegalArgumentException("Negative value in part " + name);
        }
    }

    /** Plain hide: normal damage, can't break, never flinches. Add to it with the methods below. */
    public static PartSpec of(String name) {
        return new PartSpec(name, 0f, 1f, 1f, 0f, false, 0);
    }

    public PartSpec breaksAt(float share) {
        return new PartSpec(name, share, takes, takesBroken, flinchShare, topples, regrowTicks);
    }

    /** Damage multiplier of hits on it, whole and broken. */
    public PartSpec takes(float whole, float broken) {
        return new PartSpec(name, breakShare, whole, broken, flinchShare, topples, regrowTicks);
    }

    public PartSpec flinchesAt(float share) {
        return new PartSpec(name, breakShare, takes, takesBroken, share, false, regrowTicks);
    }

    public PartSpec topplesAt(float share) {
        return new PartSpec(name, breakShare, takes, takesBroken, share, true, regrowTicks);
    }

    public PartSpec regrowsAfter(int ticks) {
        return new PartSpec(name, breakShare, takes, takesBroken, flinchShare, topples, ticks);
    }
}
