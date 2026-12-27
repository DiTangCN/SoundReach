package org.soundreach.core;

import java.util.Locale;

/** How shrinking below the vanilla distance affects unmodified clients. */
public enum VanillaMode {
    KEEP_ORIGINAL("keep-original"),
    FOLLOW_RANGE("follow-range");

    private final String wireName;

    VanillaMode(String wireName) {
        this.wireName = wireName;
    }

    public String wireName() {
        return wireName;
    }

    public static VanillaMode parse(String raw) {
        if (raw != null) {
            for (VanillaMode mode : values()) {
                if (mode.wireName.equals(raw.toLowerCase(Locale.ROOT))) {
                    return mode;
                }
            }
        }
        throw new ConfigException("vanilla mode must be keep-original or follow-range, got: " + raw);
    }
}
