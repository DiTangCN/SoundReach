package org.soundreach.server;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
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
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import org.soundreach.core.Policy;
import org.soundreach.core.RegionConfig;
import org.soundreach.core.SoundKind;
import org.soundreach.net.CompanionRegistry;
import org.soundreach.net.HelloPayload;
import org.soundreach.net.PolicyPayload;
import org.soundreach.persist.RegionService;

/** Server-thread-only packet selection. Original packets are rebuilt byte-for-byte from the vanilla constructor. */
public final class SoundDispatch {
    private static final Map<ResourceKey<Level>, Map<BlockPos, Set<UUID>>> PLAYING_JUKEBOXES = new HashMap<>();
    private SoundDispatch() {}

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
            if (companion) ServerPlayNetworking.send(player, payload(policy, SoundKind.NOTES, seed));
            player.connection.send(packet);
        }
    }

    private static PolicyPayload payload(Policy policy, SoundKind kind, long key) {
        return new PolicyPayload(HelloPayload.PROTOCOL_VERSION, kind.ordinal(), policy.sendRadius(), policy.audibleRadius(), policy.volume(), policy.vanillaMode().ordinal(), key);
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
        Optional<RegionConfig.Resolved> found = RegionService.resolve(level, pos.getX(), pos.getY(), pos.getZ(), SoundKind.JUKEBOX);
        Policy policy = found.map(RegionConfig.Resolved::policy).orElse(null);
        ClientboundLevelEventPacket packet = new ClientboundLevelEventPacket(1010, pos, data, false);
        Set<UUID> recipients = new HashSet<>();
        Set<UUID> previous = takeRecord(level, pos);
        // Vanilla ServerLevel.levelEvent / PlayerList.broadcast measure from the integer block corner.
        double eventX = pos.getX(), eventY = pos.getY(), eventZ = pos.getZ();
        for (ServerPlayer player : level.getServer().getPlayerList().getPlayers()) {
            if (player == except || !player.level().dimension().equals(level.dimension())) continue;
            double distance = Math.sqrt(player.distanceToSqr(eventX, eventY, eventZ));
            boolean companion = policy != null && CompanionRegistry.isCompanion(player);
            boolean allow = policy == null
                    ? distance < SoundKind.JUKEBOX.vanillaNaturalRange()
                    : companion ? policy.allowsCompanion(distance) : policy.allowsOriginalPacket(distance, SoundKind.JUKEBOX.vanillaNaturalRange());
            if (!allow) continue;
            if (companion) ServerPlayNetworking.send(player, payload(policy, SoundKind.JUKEBOX, pos.asLong()));
            recipients.add(player.getUUID());
            player.connection.send(packet);
        }
        if (previous != null) {
            // Listeners dropped by the new policy must not keep hearing the old song. Players who remain
            // receive the new 1010 (which replaces the old instance); previous-only players receive 1011.
            previous.removeAll(recipients);
            if (!previous.isEmpty()) {
                ClientboundLevelEventPacket stop = new ClientboundLevelEventPacket(1011, pos, 0, false);
                for (ServerPlayer player : level.getServer().getPlayerList().getPlayers()) {
                    if (previous.contains(player.getUUID())) player.connection.send(stop);
                }
            }
        }
        PLAYING_JUKEBOXES.computeIfAbsent(level.dimension(), ignored -> new HashMap<>()).put(pos.immutable(), recipients);
    }

    private static Set<UUID> takeRecord(ServerLevel level, BlockPos pos) {
        Map<BlockPos, Set<UUID>> byPosition = PLAYING_JUKEBOXES.get(level.dimension());
        if (byPosition == null) return null;
        Set<UUID> previous = byPosition.remove(pos);
        if (byPosition.isEmpty()) PLAYING_JUKEBOXES.remove(level.dimension());
        return previous;
    }

    private static void stopJukebox(ServerLevel level, BlockPos pos, int data) {
        Set<UUID> recipients = takeRecord(level, pos);
        if (recipients == null) {
            // No record (for example an event started before a server lifecycle reset): preserve vanilla stop.
            level.levelEvent(null, 1011, pos, data);
            return;
        }
        ClientboundLevelEventPacket packet = new ClientboundLevelEventPacket(1011, pos, data, false);
        // Deliberately no distance/dimension/config test: every original recipient still online is stopped.
        for (ServerPlayer player : level.getServer().getPlayerList().getPlayers()) {
            if (recipients.contains(player.getUUID())) player.connection.send(packet);
        }
    }

    public static void clear() {
        PLAYING_JUKEBOXES.clear();
        CompanionRegistry.clear();
    }
}
