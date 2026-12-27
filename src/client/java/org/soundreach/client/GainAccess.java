package org.soundreach.client;

import net.minecraft.sounds.SoundSource;

/** Access to SoundEngine's unmodified gain calculation, for refreshing already playing channels. */
public interface GainAccess {
    float soundreach$vanillaGain(float volume, SoundSource source);
}
