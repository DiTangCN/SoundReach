package org.soundreach.core;

import java.util.regex.Pattern;

/** Immutable region definition. A null bounds means "not positioned yet" and never matches. */
public record Region(String id, String dimension, Bounds bounds, int priority, Policy notes, Policy jukebox) {
    public static final int MIN_PRIORITY = 0;
    public static final int MAX_PRIORITY = 1_000_000;
    public static final Pattern ID_PATTERN = Pattern.compile("[a-z0-9_.-]{1,32}");

    public Region {
        validateId(id);
        if (dimension == null || dimension.isBlank()) {
            throw new ConfigException("dimension is required");
        }
        if (priority < MIN_PRIORITY || priority > MAX_PRIORITY) {
            throw new ConfigException("priority must be from " + MIN_PRIORITY + " to " + MAX_PRIORITY + ", got: " + priority);
        }
    }

    public static void validateId(String id) {
        if (id == null || !ID_PATTERN.matcher(id).matches()) {
            throw new ConfigException("region id must match [a-z0-9_.-]{1,32}, got: " + id);
        }
    }

    public Policy policy(SoundKind kind) {
        return kind == SoundKind.NOTES ? notes : jukebox;
    }

    public boolean matches(String eventDimension, int x, int y, int z) {
        return bounds != null && dimension.equals(eventDimension) && bounds.contains(x, y, z);
    }

    public Region withBounds(Bounds value) {
        return new Region(id, dimension, value, priority, notes, jukebox);
    }

    public Region withPriority(int value) {
        return new Region(id, dimension, bounds, value, notes, jukebox);
    }

    public Region withPolicy(SoundKind kind, Policy policy) {
        return kind == SoundKind.NOTES
                ? new Region(id, dimension, bounds, priority, policy, jukebox)
                : new Region(id, dimension, bounds, priority, notes, policy);
    }
}
