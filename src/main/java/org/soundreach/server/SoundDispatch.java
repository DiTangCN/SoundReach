package org.soundreach.server;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.network.protocol.game.ClientboundLevelEventPacket;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import org.soundreach.Diagnostics;
import org.soundreach.core.JukeboxReconcile;
import org.soundreach.core.Policy;
import org.soundreach.core.RegionConfig;
import org.soundreach.core.SoundKind;
import org.soundreach.net.CompanionRegistry;
import org.soundreach.net.PolicyPayload;
import org.soundreach.persist.RegionService;

/** Server-thread-only packet selection. Vanilla packets are rebuilt with their vanilla constructors. */
public final class SoundDispatch {
    private static final Map<ResourceKey<Level>, Map<BlockPos, Playback>> PLAYING_JUKEBOXES = new HashMap<>();
    private SoundDispatch() {}

    /** A receipt is bound to the connection that received the 1010, never just to a reusable player UUID. */
    private static final class Receipt {
        final ServerGamePacketListenerImpl connection;
        Policy applied; // companion multiplier currently attached to this client's instance; null means vanilla
        boolean active; // vanilla instance is playing; policy-muted companions keep theirs and stay active
        Receipt(ServerGamePacketListenerImpl connection, Policy applied, boolean active) {
            this.connection = connection;
            this.applied = applied;
            this.active = active;
        }
    }

    private static final class Playback {
        final Map<UUID, Receipt> recipients = new HashMap<>();
        Policy appliedPolicy;
        final int songId; // original 1010 data, needed to start the same track again on a vanilla client
        Playback(Policy policy, int songId) { appliedPolicy = policy; this.songId = songId; }
    }

    public static void playNote(ServerLevel level, Entity except, double x, double y, double z,
            Holder<SoundEvent> sound, SoundSource source, float volume, float pitch, long seed) {
        Optional<RegionConfig.Resolved> found = RegionService.resolve(level, (int) Math.floor(x), (int) Math.floor(y), (int) Math.floor(z), SoundKind.NOTES);
        if (found.isEmpty()) {
            level.playSeededSound(except, x, y, z, sound, source, volume, pitch, seed);
            return;
        }
        Policy policy = found.get().policy();
        ClientboundSoundPacket packet = new ClientboundSoundPacket(sound, source, x, y, z, volume, pitch, seed);
        for (ServerPlayer player : level.getServer().getPlayerList().getPlayers()) {
            if (player == except || !player.level().dimension().equals(level.dimension())) continue;
            double distance = Math.sqrt(player.distanceToSqr(x, y, z));
            boolean companion = CompanionRegistry.isCompanion(player);
            // Ordinary note blocks attenuate over 48 blocks, but custom head sounds may have their own
            // fixed range. Unmodified clients must retain that exact vanilla audience in every mode.
            double vanillaRange = sound.value().getRange(volume);
            boolean allow = companion ? policy.allowsCompanion(distance) : policy.allowsOriginalPacket(distance, vanillaRange);
            if (!allow) continue;
            if (companion) ServerPlayNetworking.send(player, PolicyPayload.start(policy, SoundKind.NOTES, seed));
            player.connection.send(packet);
        }
    }

    /** Redirect entry for the two JukeboxSongPlayer call sites. */
    public static void playEvent(LevelAccessor accessor, Entity except, int event, BlockPos pos, int data) {
        if (!(accessor instanceof ServerLevel level)) {
            accessor.levelEvent(except, event, pos, data);
            return;
        }
        if (event == 1010) startJukebox(level, pos, data, except);
        else if (event == 1011) stopJukebox(level, pos, data);
        else level.levelEvent(except, event, pos, data);
    }

    private static void startJukebox(ServerLevel level, BlockPos pos, int data, Entity except) {
        Policy policy = RegionService.resolve(level, pos.getX(), pos.getY(), pos.getZ(), SoundKind.JUKEBOX)
                .map(RegionConfig.Resolved::policy).orElse(null);
        ClientboundLevelEventPacket packet = new ClientboundLevelEventPacket(1010, pos, data, false);
        Playback current = new Playback(policy, data);
        Playback previous = takeRecord(level, pos);
        // Vanilla broadcast measures from the integer block corner; keep that exact event origin.
        double eventX = pos.getX(), eventY = pos.getY(), eventZ = pos.getZ();
        for (ServerPlayer player : level.getServer().getPlayerList().getPlayers()) {
            if (player == except || !player.level().dimension().equals(level.dimension())) continue;
            double distance = Math.sqrt(player.distanceToSqr(eventX, eventY, eventZ));
            boolean companion = policy != null && CompanionRegistry.isCompanion(player);
            boolean allow = policy == null
                    ? distance < SoundKind.JUKEBOX.vanillaNaturalRange()
                    : companion ? policy.allowsCompanion(distance)
                            : policy.allowsOriginalPacket(distance, SoundKind.JUKEBOX.vanillaNaturalRange());
            if (!allow) continue;
            if (companion) {
                ServerPlayNetworking.send(player, PolicyPayload.start(policy, SoundKind.JUKEBOX, pos.asLong()));
                Diagnostics.log("jukebox={} action=START recipient={} send={} audible={} volume={}", pos.asLong(), player.getName().getString(), policy.sendRadius(), policy.audibleRadius(), policy.volume());
            }
            current.recipients.put(player.getUUID(), new Receipt(player.connection, companion ? policy : null, true));
            player.connection.send(packet);
        }
        if (previous != null) {
            // A repeated 1010 replaces the old instance. Players excluded by the new start do not receive it.
            for (Map.Entry<UUID, Receipt> entry : previous.recipients.entrySet()) {
                if (current.recipients.containsKey(entry.getKey())) continue;
                ServerPlayer old = level.getServer().getPlayerList().getPlayer(entry.getKey());
                Receipt receipt = entry.getValue();
                if (old != null && old.connection == receipt.connection) {
                    old.connection.send(new ClientboundLevelEventPacket(1011, pos, 0, false));
                    Diagnostics.log("jukebox={} action=STOP_ON_REPLACE recipient={}", pos.asLong(), old.getName().getString());
                }
            }
        }
        PLAYING_JUKEBOXES.computeIfAbsent(level.dimension(), ignored -> new HashMap<>()).put(pos.immutable(), current);
    }

    /**
     * Called on the server thread after a successful RegionService update. Reconciles every
     * still-playing jukebox because a region priority/bounds/remove edit can change its effective policy.
     * Only recipients that already received this playback can be reconciled; nobody joins mid-track from thin air.
     */
    public static void onRegionsChanged(MinecraftServer server) {
        for (Map.Entry<ResourceKey<Level>, Map<BlockPos, Playback>> dimension : PLAYING_JUKEBOXES.entrySet()) {
            ServerLevel level = server.getLevel(dimension.getKey());
            if (level == null) continue;
            for (Map.Entry<BlockPos, Playback> entry : dimension.getValue().entrySet()) {
                BlockPos pos = entry.getKey();
                Playback playback = entry.getValue();
                Policy target = RegionService.resolve(level, pos.getX(), pos.getY(), pos.getZ(), SoundKind.JUKEBOX)
                        .map(RegionConfig.Resolved::policy).orElse(null);
                if (Objects.equals(playback.appliedPolicy, target)) continue;
                reconcile(server, level, pos, playback, target);
                playback.appliedPolicy = target;
            }
        }
    }

    private static void reconcile(MinecraftServer server, ServerLevel level, BlockPos pos, Playback playback, Policy target) {
        ClientboundLevelEventPacket stop = new ClientboundLevelEventPacket(1011, pos, 0, false);
        ClientboundLevelEventPacket restart = new ClientboundLevelEventPacket(1010, pos, playback.songId, false);
        double eventX = pos.getX(), eventY = pos.getY(), eventZ = pos.getZ();
        var iterator = playback.recipients.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<UUID, Receipt> entry = iterator.next();
            Receipt receipt = entry.getValue();
            ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
            if (player == null || player.connection != receipt.connection
                    || !player.level().dimension().equals(level.dimension())) {
                // Offline or reconnected with a fresh client state: the old instance is gone.
                iterator.remove();
                continue;
            }
            double distance = Math.sqrt(player.distanceToSqr(eventX, eventY, eventZ));
            boolean companion = CompanionRegistry.isCompanion(player);
            JukeboxReconcile.Action action = JukeboxReconcile.decide(companion, receipt.applied, receipt.active, target, distance, SoundKind.JUKEBOX.vanillaNaturalRange());
            switch (action) {
                case KEEP -> { }
                case ATTACH -> {
                    // target is non-null whenever ATTACH is returned.
                    ServerPlayNetworking.send(player, PolicyPayload.update(target, pos.asLong()));
                    receipt.applied = target;
                    receipt.active = true;
                    Diagnostics.log("jukebox={} action=UPDATE recipient={} send={} audible={} volume={}", pos.asLong(), player.getName().getString(), target.sendRadius(), target.audibleRadius(), target.volume());
                }
                case RESTORE -> {
                    ServerPlayNetworking.send(player, PolicyPayload.restore(pos.asLong()));
                    receipt.applied = null;
                    receipt.active = true;
                    Diagnostics.log("jukebox={} action=RESTORE recipient={}", pos.asLong(), player.getName().getString());
                }
                case STOP -> {
                    player.connection.send(stop);
                    iterator.remove();
                    Diagnostics.log("jukebox={} action=STOP recipient={}", pos.asLong(), player.getName().getString());
                }
                case HALT -> {
                    player.connection.send(stop);
                    receipt.active = false;
                    Diagnostics.log("jukebox={} action=HALT recipient={} (retained for resume)", pos.asLong(), player.getName().getString());
                }
                case RESTART -> {
                    // Vanilla cannot seek or unmute a stopped channel. Re-entering the original audience
                    // starts the same song again from its beginning; companions above resume mid-track.
                    player.connection.send(restart);
                    receipt.active = true;
                    Diagnostics.log("jukebox={} action=RESTART recipient={}", pos.asLong(), player.getName().getString());
                }
            }
        }
    }

    private static Playback takeRecord(ServerLevel level, BlockPos pos) {
        Map<BlockPos, Playback> byPosition = PLAYING_JUKEBOXES.get(level.dimension());
        if (byPosition == null) return null;
        Playback previous = byPosition.remove(pos);
        if (byPosition.isEmpty()) PLAYING_JUKEBOXES.remove(level.dimension());
        return previous;
    }

    private static void stopJukebox(ServerLevel level, BlockPos pos, int data) {
        Playback playback = takeRecord(level, pos);
        if (playback == null) {
            // No record (for example an event started before a server lifecycle reset): preserve vanilla stop.
            level.levelEvent(null, 1011, pos, data);
            return;
        }
        ClientboundLevelEventPacket packet = new ClientboundLevelEventPacket(1011, pos, data, false);
        // Deliberately no distance/config test: every recipient still in this dimension is stopped,
        // including muted companions and vanilla clients already halted by a policy edit (1011 is idempotent).
        for (Map.Entry<UUID, Receipt> entry : playback.recipients.entrySet()) {
            ServerPlayer player = level.getServer().getPlayerList().getPlayer(entry.getKey());
            if (player != null && player.connection == entry.getValue().connection
                    && player.level().dimension().equals(level.dimension())) player.connection.send(packet);
        }
        Diagnostics.log("jukebox={} action=STOP recipients={}", pos.asLong(), playback.recipients.size());
    }

    public static void clear() {
        PLAYING_JUKEBOXES.clear();
        CompanionRegistry.clear();
    }
}
