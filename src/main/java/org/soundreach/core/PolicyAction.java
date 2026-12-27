package org.soundreach.core;

/** Wire-level meaning of an ephemeral policy packet. Ordinals are protocol v2. */
public enum PolicyAction {
    /** Attach a policy to the next sound instance created for this event. */
    START,
    /** Replace the policy on an already playing companion jukebox instance. */
    UPDATE,
    /** Remove the policy from an already playing instance and restore vanilla gain and attenuation. */
    RESTORE
}
