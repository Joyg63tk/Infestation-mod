/**
 * Hive mobs breaking into vehicles and player bases: the baseline every attacking hive mob gets.
 * <ul>
 *   <li>{@link com.joyg63tk.jginfest.siege.SableCompat}: the only code that talks to Sable (Create Aeronautics
 *       airships, planes, tanks and walkers), through the bundled Sable Companion. Without Sable there are no vehicles.</li>
 *   <li>{@link com.joyg63tk.jginfest.siege.HullDamage}: block health. Hits add damage, cracks show, the block breaks
 *       at its hull HP (hardness times a config value), so tougher materials last longer.</li>
 *   <li>{@link com.joyg63tk.jginfest.siege.Breach}: finds the hull or wall between a mob and its target. Melee mobs
 *       keep a {@link com.joyg63tk.jginfest.siege.Breach.Tracker} in their attack goal and, when it returns a block,
 *       aim their normal attack at it and call {@code HullDamage.hit} on the hit frame. Ranged mobs fire at
 *       {@link com.joyg63tk.jginfest.siege.Breach#between} when the target is out of sight.</li>
 * </ul>
 * A new attacking mob should do the same, with a hull multiplier per attack in its config section (block damage =
 * attack damage times the attack's multiplier times its hull multiplier). Explosions need nothing: vanilla and Sable
 * already break blocks, vehicle blocks included, by blast resistance.
 */
package com.joyg63tk.jginfest.siege;
