package org.soundreach.core;

/** Immutable validated policy for one sound kind. */
public record Policy(int sendRadius, int audibleRadius, float volume, VanillaMode vanillaMode) {
    public static final int MAX_RADIUS = 1024;
    public static final float MAX_VOLUME = 4.0f;

    public Policy {
        if (sendRadius < 0 || sendRadius > MAX_RADIUS) {
            throw new ConfigException("sendRadius must be an integer from 0 to " + MAX_RADIUS + ", got: " + sendRadius);
        }
        if (audibleRadius < 0 || audibleRadius > sendRadius) {
            throw new ConfigException("audibleRadius must be from 0 to sendRadius (" + sendRadius + "), got: " + audibleRadius);
        }
        if (!Float.isFinite(volume) || volume < 0.0f || volume > MAX_VOLUME) {
            throw new ConfigException("volume must be a finite number from 0 to " + MAX_VOLUME + ", got: " + volume);
        }
        if (vanillaMode == null) {
            throw new ConfigException("vanillaMode is required: choose keep-original or follow-range");
        }
        sendRadius = sendRadius;
        audibleRadius = audibleRadius;
        volume = volume == 0.0f ? 0.0f : volume;
    }

    /**
     * Eligibility for a companion client. It always follows sendRadius, including
     * when the vanilla baseline is larger and the mode is keep-original.
     */
    public boolean allowsCompanion(double distance) {
        return distance >= 0.0 && distance < sendRadius;
    }

    /**
     * Eligibility for unmodified clients and for original packets sent to them.
     * Keep-original shrinks never touch this set; expanding always uses the
     * larger configured range because the vanilla packet is extended in place.
     */
    public boolean allowsOriginalPacket(double distance, double vanillaNaturalRange) {
        double limit = vanillaMode == VanillaMode.KEEP_ORIGINAL
                ? Math.max(sendRadius, vanillaNaturalRange)
                : sendRadius;
        return distance >= 0.0 && distance < limit;
    }

    /**
     * Companion gain: vanilla base gain times server multiplier and a linear
     * fade to exactly zero at audibleRadius. Distance is source-to-listener.
     */
    public double companionGain(double vanillaBaseGain, double distance) {
        if (volume == 0.0f || audibleRadius == 0 || distance < 0.0 || distance >= audibleRadius) {
            return 0.0;
        }
        return vanillaBaseGain * volume * (1.0 - distance / audibleRadius);
    }

    /** Lowering the sending range also lowers the audible range so it never exceeds the former. */
    public Policy withSendRadius(int value) {
        return new Policy(value, Math.min(audibleRadius, value), volume, vanillaMode);
    }

    /** The radius command changes the whole spatial envelope together; finer tuning uses audible separately. */
    public Policy withRadius(int value) {
        return new Policy(value, value, volume, vanillaMode);
    }

    public Policy withAudibleRadius(int value) {
        return new Policy(sendRadius, value, volume, vanillaMode);
    }

    public Policy withVolume(float value) {
        return new Policy(sendRadius, audibleRadius, value, vanillaMode);
    }

    public Policy withVanillaMode(VanillaMode value) {
        return new Policy(sendRadius, audibleRadius, volume, value);
    }
}
