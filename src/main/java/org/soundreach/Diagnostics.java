package org.soundreach;

/** Opt-in diagnostics: -Dsoundreach.debug=true. Silent during normal play. */
public final class Diagnostics {
    private static final boolean ENABLED = Boolean.getBoolean("soundreach.debug");
    private Diagnostics() {}
    public static boolean enabled() { return ENABLED; }
    public static void log(String message, Object... args) {
        if (ENABLED) SoundReach.LOGGER.info("SoundReach debug: " + message, args);
    }
}
