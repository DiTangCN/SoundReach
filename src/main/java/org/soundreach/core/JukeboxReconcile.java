package org.soundreach.core;

import java.util.Objects;

/** Pure decision for one recipient of a jukebox that is already playing. */
public final class JukeboxReconcile {
    public enum Action {
        KEEP, STOP,
        /** Companion: replace the policy on its live channel, also while that policy fades it to zero. */ ATTACH,
        /** Companion: restore vanilla gain and natural attenuation on the still-live channel. */ RESTORE,
        /** Vanilla client: send 1011 to silence it now, but remember it for a possible later resume. */ HALT,
        /** Vanilla client: send 1010 again after a policy edit makes it eligible once more. */ RESTART
    }

    private JukeboxReconcile() {}

    /**
     * @param companion whether this connection currently advertises the matching companion protocol
     * @param applied companion multiplier currently attached to this recipient's channel; null for vanilla audio
     * @param active whether a vanilla client currently has a live local instance; companions always have one while tracked
     * @param target the effective policy after the configuration edit, or null when vanilla should apply
     * @param distance current listener-to-event distance in blocks
     * @param vanillaRange natural vanilla event range (64 for a jukebox)
     */
    public static Action decide(boolean companion, Policy applied, boolean active, Policy target, double distance, double vanillaRange) {
        if (!Double.isFinite(distance) || distance < 0.0) return Action.STOP;
        if (companion) {
            if (target == null) {
                if (distance >= vanillaRange) return Action.STOP;
                return applied == null ? Action.KEEP : Action.RESTORE;
            }
            // Silence outside the new radius is a gain of zero on the existing stream, not a reason to
            // destroy it. Keeping the same channel lets a later edit restore mid-track playback.
            return Objects.equals(applied, target) ? Action.KEEP : Action.ATTACH;
        }
        // A multiplied instance cannot be handed back to a vanilla-only connection. Production only
        // records non-null applied for verified companions, so this guards a protocol withdrawal.
        if (applied != null) return Action.STOP;
        if (target == null) {
            // Vanilla attenuation already handles the natural range; disabling a custom policy never sends 1011.
            return active || distance >= vanillaRange ? Action.KEEP : Action.RESTART;
        }
        if (target.allowsOriginalPacket(distance, vanillaRange)) return active ? Action.KEEP : Action.RESTART;
        return active ? Action.HALT : Action.KEEP;
    }
}
