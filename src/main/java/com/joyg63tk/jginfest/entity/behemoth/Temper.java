package com.joyg63tk.jginfest.entity.behemoth;

/**
 * The rhythm of a Behemoth fight: damage makes it angry until it rages, rage wears it out, and it is tired for a while
 * before it settles again. Plain Java, no Minecraft classes.
 */
public final class Temper {
    public enum Mood {
        CALM, RAGE, TIRED;

        private static final Mood[] VALUES = values();

        static Mood byId(int id) {
            return id >= 0 && id < VALUES.length ? VALUES[id] : CALM;
        }
    }

    private Mood mood = Mood.CALM;
    /** Damage taken while calm, as a share of max health. */
    private float anger;
    private int ticksLeft;

    public Mood mood() {
        return mood;
    }

    public float anger() {
        return anger;
    }

    public int ticksLeft() {
        return ticksLeft;
    }

    /** Damage taken, as a share of max health. Only builds anger while it is calm. */
    public void hurt(float share) {
        if (mood == Mood.CALM) anger += share;
    }

    /**
     * One tick. It only flies into a rage while {@code ready} (not while it is down).
     *
     * @return whether its mood changed
     */
    public boolean tick(boolean ready, float rageAt, int rageTicks, int tiredTicks) {
        if (mood == Mood.CALM) {
            if (!ready || anger < rageAt) return false;
            anger = 0;
            set(Mood.RAGE, rageTicks);
            return true;
        }
        if (--ticksLeft > 0) return false;
        if (mood == Mood.RAGE && tiredTicks > 0) set(Mood.TIRED, tiredTicks);
        else set(Mood.CALM, 0);
        return true;
    }

    /** Ends a rage at once, without tiring it (a phase stagger is opening enough). Returns whether it was raging. */
    public boolean endRage() {
        if (mood != Mood.RAGE) return false;
        set(Mood.CALM, 0);
        return true;
    }

    /** Ends its tiredness early. Returns whether it was tired. */
    public boolean endTired() {
        if (mood != Mood.TIRED) return false;
        set(Mood.CALM, 0);
        return true;
    }

    private void set(Mood mood, int ticks) {
        this.mood = mood;
        this.ticksLeft = ticks;
    }

    public void load(int mood, float anger, int ticksLeft) {
        set(Mood.byId(mood), ticksLeft);
        this.anger = anger;
    }
}
