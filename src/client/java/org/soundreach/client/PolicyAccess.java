package org.soundreach.client;

import org.soundreach.core.Policy;

/** Attached only to the individual client sound instance created for an authorized event. */
public interface PolicyAccess {
    Policy soundreach$getPolicy();

    void soundreach$setPolicy(Policy policy);
}
