package org.soundreach.core;

/** A user-facing validation error; applying a rejected operation must leave the config unchanged. */
public class ConfigException extends IllegalArgumentException {
    public ConfigException(String message) {
        super(message);
    }
}
