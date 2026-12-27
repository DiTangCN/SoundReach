package org.soundreach.net;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;

/** A connection becomes a companion only after the client explicitly declares the supported version. */
public final class CompanionRegistry {
    private static final Set<ServerGamePacketListenerImpl> CONNECTIONS =
            Collections.synchronizedSet(Collections.newSetFromMap(new IdentityHashMap<>()));
    private CompanionRegistry() {}

    public static void accept(ServerPlayer player, int protocolVersion) {
        if (protocolVersion == HelloPayload.PROTOCOL_VERSION) CONNECTIONS.add(player.connection);
    }

    public static boolean isCompanion(ServerPlayer player) {
        return CONNECTIONS.contains(player.connection);
    }

    public static void remove(ServerPlayer player) {
        CONNECTIONS.remove(player.connection);
    }

    public static void clear() {
        CONNECTIONS.clear();
    }
}
