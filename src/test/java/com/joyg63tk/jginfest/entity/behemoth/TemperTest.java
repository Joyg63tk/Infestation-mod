package com.joyg63tk.jginfest.entity.behemoth;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TemperTest {
    private final Temper temper = new Temper();

    private boolean tick() {
        return temper.tick(true, 0.25f, 30, 15);
    }

    /** Ticks until its mood changes, and returns how many that took. */
    private int untilChange() {
        for (int i = 1; i < 1000; i++) if (tick()) return i;
        return -1;
    }

    @Test
    void ragesThenTiresThenSettles() {
        temper.hurt(0.2f);
        assertEquals(-1, untilChange());
        temper.hurt(0.05f);
        assertTrue(tick());
        assertEquals(Temper.Mood.RAGE, temper.mood());
        temper.hurt(0.9f);
        assertEquals(30, untilChange());
        assertEquals(Temper.Mood.TIRED, temper.mood());
        temper.hurt(0.9f);
        assertEquals(15, untilChange());
        assertEquals(Temper.Mood.CALM, temper.mood());
        assertEquals(-1, untilChange(), "damage during rage and tiredness builds no anger");
    }

    @Test
    void doesNotRageWhileDown() {
        temper.hurt(0.5f);
        assertFalse(temper.tick(false, 0.25f, 30, 15));
        assertTrue(tick());
    }

    @Test
    void aStaggerEndsRageButKeepsBuiltUpAnger() {
        assertFalse(temper.endRage());
        temper.hurt(0.2f);
        assertFalse(temper.endRage(), "a stagger every 20% must not stop anger reaching 25%");
        temper.hurt(0.05f);
        tick();
        assertTrue(temper.endRage());
        assertEquals(Temper.Mood.CALM, temper.mood());
    }

    /** A steady 8 minute hunt has the two or three rages the design asks for. */
    @Test
    void anEightMinuteHuntHasTwoOrThreeRages() {
        int rages = 0, ticks = 8 * 60 * 20;
        for (int i = 0; i < ticks; i++) {
            temper.hurt(1f / ticks);
            if (temper.tick(true, 0.25f, 600, 300) && temper.mood() == Temper.Mood.RAGE) rages++;
        }
        assertTrue(rages == 2 || rages == 3, "rages: " + rages);
    }
}
