package com.joyg63tk.jginfest.entity.behemoth;

/**
 * An extra hitbox of a Behemoth, past its main one. A part can have several.
 *
 * @param part    the name of the {@link PartSpec} that hits on it count for
 * @param width   in blocks, like height
 * @param forward offset of its bottom centre from the Behemoth's position, along the way its body faces
 * @param up      the same, upwards
 * @param right   the same, to its right
 */
public record Hitbox(String part, float width, float height, double forward, double up, double right) {
}
