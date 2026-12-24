package com.joyg63tk.jginfest.entity.behemoth;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PartHealthTest {
    private static final int HORN = 0, WING = 1, BELLY = 2;
    private static final float GROWTH = 1.5f;

    private final PartHealth parts = new PartHealth(List.of(
            PartSpec.of("horn").breaksAt(0.10f).takes(0.5f, 1f).flinchesAt(0.04f),
            PartSpec.of("wing").breaksAt(0.50f).topplesAt(0.04f).regrowsAfter(3),
            PartSpec.of("belly").takes(2f, 2f)));

    private PartHealth.Hit hit(int part, float share) {
        return parts.hit(part, share, false, true, GROWTH);
    }

    @Test
    void breakingAPartJoltsItAndSoftensIt() {
        assertEquals(0.5f, parts.takes(HORN));
        assertEquals(new PartHealth.Hit(false, Down.NONE), hit(HORN, 0.03f));
        assertEquals(new PartHealth.Hit(true, Down.FLINCH), hit(HORN, 0.08f));
        assertEquals(1f, parts.takes(HORN));
        assertEquals(1, parts.brokenMask());
        assertFalse(hit(HORN, 0.01f).broke(), "a broken part can't break again");
        for (int i = 0; i < 1000; i++) assertTrue(parts.tick().isEmpty(), "a horn stays broken");
    }

    @Test
    void flinchCountsFocusedDamageThenStartsOver() {
        assertEquals(Down.NONE, hit(HORN, 0.03f).down());
        assertEquals(Down.NONE, hit(WING, 0.03f).down());
        assertEquals(Down.FLINCH, hit(HORN, 0.02f).down());
        assertEquals(Down.NONE, hit(HORN, 0.03f).down());
        assertEquals(new PartHealth.Hit(false, Down.NONE), hit(BELLY, 0.5f));
    }

    @Test
    void eachToppleMakesTheNextHarder() {
        assertEquals(Down.TOPPLE, hit(WING, 0.041f).down());
        assertEquals(Down.NONE, hit(WING, 0.041f).down());
        assertEquals(Down.TOPPLE, hit(WING, 0.02f).down());
        assertEquals(2, parts.topples());
    }

    @Test
    void hitsWhileDownWearPartsButDoNotBuildFlinches() {
        for (int i = 0; i < 4; i++) assertEquals(Down.NONE, parts.hit(WING, 0.1f, true, true, GROWTH).down());
        assertEquals(new PartHealth.Hit(true, Down.NONE), parts.hit(WING, 0.11f, true, true, GROWTH));
        assertEquals(Down.NONE, hit(WING, 0.03f).down());
    }

    @Test
    void anEarnedFlinchWaitsForTheEndOfAnUninterruptibleAttack() {
        assertEquals(new PartHealth.Hit(true, Down.NONE), parts.hit(HORN, 0.2f, false, false, GROWTH));
        assertEquals(Down.FLINCH, hit(HORN, 0.001f).down());
    }

    @Test
    void aWingRecoversOnlyOnce() {
        assertTrue(hit(WING, 0.6f).broke());
        assertTrue(parts.tick().isEmpty());
        assertTrue(parts.tick().isEmpty());
        assertEquals(List.of(WING), parts.tick());
        assertFalse(parts.broken(WING));
        assertFalse(hit(WING, 0.45f).broke(), "it recovers at full health");
        assertTrue(hit(WING, 0.1f).broke());
        for (int i = 0; i < 100; i++) assertTrue(parts.tick().isEmpty());
        assertTrue(parts.broken(WING));
    }

    @Test
    void savesAndLoads() {
        hit(WING, 0.6f);
        hit(HORN, 0.03f);
        PartHealth copy = new PartHealth(List.of(parts.spec(0), parts.spec(1), parts.spec(2)));
        for (int i = 0; i < parts.size(); i++) copy.load(i, parts.save(i));
        assertEquals(parts.brokenMask(), copy.brokenMask());
        assertEquals(Down.FLINCH, copy.hit(HORN, 0.011f, false, true, GROWTH).down());
        copy.tick();
        copy.tick();
        assertEquals(List.of(WING), copy.tick());
    }

    @Test
    void rejectsBadSpecs() {
        assertThrows(IllegalArgumentException.class, () -> new PartHealth(List.of(PartSpec.of("a"), PartSpec.of("a"))));
        assertThrows(IllegalArgumentException.class, () -> PartSpec.of("Left Wing"));
    }
}
