package org.soundreach.core;

/** The only two vanilla server event families this mod is allowed to intercept. */
public enum SoundKind {
    NOTES("notes", "note block", 48),
    JUKEBOX("jukebox", "jukebox", 64);

    private final String commandName;
    private final String displayName;
    private final int vanillaNaturalRange;

    SoundKind(String commandName, String displayName, int vanillaNaturalRange) {
        this.commandName = commandName;
        this.displayName = displayName;
        this.vanillaNaturalRange = vanillaNaturalRange;
    }

    public String commandName() {
        return commandName;
    }

    public String displayName() {
        return displayName;
    }

    /** Official default attenuation distance, used only for unmodified-client eligibility. */
    public int vanillaNaturalRange() {
        return vanillaNaturalRange;
    }

    public static SoundKind parse(String raw) {
        for (SoundKind kind : values()) {
            if (kind.commandName.equals(raw)) {
                return kind;
            }
        }
        throw new ConfigException("sound kind must be notes or jukebox, got: " + raw);
    }
}
