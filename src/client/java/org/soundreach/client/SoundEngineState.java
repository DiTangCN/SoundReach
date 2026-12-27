package org.soundreach.client;

import org.soundreach.core.Policy;

/** Per-play-call server policy; only accessed on the client audio thread. */
public final class SoundEngineState {
    public static final ThreadLocal<Policy> CURRENT = new ThreadLocal<>();

    private SoundEngineState() {}
}
