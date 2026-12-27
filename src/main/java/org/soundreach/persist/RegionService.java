package org.soundreach.persist;

import java.util.Optional;
import java.util.function.UnaryOperator;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import org.soundreach.core.RegionConfig;
import org.soundreach.core.SoundKind;
import org.soundreach.server.SoundDispatch;

/** Small integration facade; persistence is owned by the overworld data storage, independent of event dimension. */
public final class RegionService {
    private RegionService() {
    }

    private static RegionSavedData data(MinecraftServer server) {
        return server.getDataStorage().computeIfAbsent(RegionSavedData.TYPE);
    }

    public static RegionConfig config(MinecraftServer server) {
        return data(server).config();
    }

    public static RegionConfig config(ServerLevel level) {
        return config(level.getServer());
    }

    public static RegionConfig update(MinecraftServer server, UnaryOperator<RegionConfig> operation) {
        RegionConfig next = data(server).update(operation);
        // Only after validation/save-marking succeeded. The same server thread immediately
        // reconciles active jukebox instances affected by policy, priority, bounds or removal changes.
        SoundDispatch.onRegionsChanged(server);
        return next;
    }

    public static String dimension(ServerLevel level) {
        return level.dimension().identifier().toString();
    }

    public static Optional<RegionConfig.Resolved> resolve(ServerLevel level, int x, int y, int z, SoundKind kind) {
        return config(level).resolve(dimension(level), x, y, z, kind);
    }
}
