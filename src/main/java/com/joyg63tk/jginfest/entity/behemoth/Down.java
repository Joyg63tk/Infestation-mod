package com.joyg63tk.jginfest.entity.behemoth;

/** Ways a Behemoth is knocked out of what it was doing, weakest first. A stronger one replaces a weaker one. */
public enum Down {
    NONE,
    /** A short jolt from focused damage to one part. */
    FLINCH,
    /** Off its feet (or out of the air): a long opening. */
    TOPPLE,
    /** The stagger between two phases. */
    STAGGER;

    private static final Down[] VALUES = values();

    static Down byId(int id) {
        return id >= 0 && id < VALUES.length ? VALUES[id] : NONE;
    }
}
