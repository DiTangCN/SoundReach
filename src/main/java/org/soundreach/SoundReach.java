package org.soundreach;

import net.fabricmc.api.ModInitializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class SoundReach implements ModInitializer {
    public static final String MOD_ID = "soundreach";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    @Override
    public void onInitialize() {
        org.soundreach.server.ServerBootstrap.init();
        LOGGER.info("SoundReach initialized");
    }
}
