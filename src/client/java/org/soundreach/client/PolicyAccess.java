package org.soundreach.client;

import org.soundreach.core.Policy;

/** Attached only to the individual client sound instance created for an authorized event. */
public interface PolicyAccess {
    Policy soundreach$getPolicy();

    void soundreach$setPolicy(Policy policy);

    /** True only for the instance produced by SimpleSoundInstance.forJukeboxSong. */
    boolean soundreach$isJukebox();

    long soundreach$getJukeboxKey();

    void soundreach$markJukebox(long blockPosKey);
}
