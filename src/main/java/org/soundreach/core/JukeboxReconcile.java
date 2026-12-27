package org.soundreach.core;

import java.util.Objects;

/** Pure decision for one recipient of a jukebox that is already playing. */
public final class JukeboxReconcile {
    public enum Action { KEEP, STOP, ATTACH, RESTORE }

    private JukeboxReconcile() {}

    /**
     * @param companion whether this connection currently advertises the matching companion protocol
     * @param applied the multiplier policy attached to this recipient's active instance, or null for vanilla audio
     * @param target the effective policy after the configuration edit, or null when vanilla should apply
     * @param distance current listener-to-event distance in blocks
     * @param vanillaRange natural vanilla event range (64 for a jukebox)
     */
    public static Action decide(boolean companion, Policy applied, Policy target, double distance, double vanillaRange) {
        if (!Double.isFinite(distance) || distance < 0.0) return Action.STOP;
        if (companion) {
            if (target == null) {
                if (distance >= vanillaRange) return Action.STOP;
                return applied == null ? Action.KEEP : Action.RESTORE;
            }
            if (!target.allowsCompanion(distance)) return Action.STOP;
            return Objects.equals(applied, target) ? Action.KEEP : Action.ATTACH;
        }
        boolean allowed = target == null ? distance < vanillaRange : target.allowsOriginalPacket(distance, vanillaRange);
        if (!allowed) return Action.STOP;
        // A connection whose companion status was withdrawn must not remain under an old multiplier.
        return applied == null ? Action.KEEP : Action.RESTORE;
    }
}
