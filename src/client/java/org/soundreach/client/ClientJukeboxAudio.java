package org.soundreach.client;

import java.util.LinkedHashMap;
import java.util.Map;
import com.mojang.blaze3d.audio.Channel;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.ChannelAccess;
import net.minecraft.client.sounds.SoundEngine;
import org.soundreach.core.Policy;
import org.soundreach.core.PolicyAction;

/**
 * Applies server gain/range on real channels and tracks jukeboxes actually playing in this companion client,
 * including vanilla-policy ones. Every targeted note is applied once to its own channel on allocation too.
 * Packets can arrive before the vanilla 1010 creates its sound instance, so a pending START is
 * kept in the same slot until forJukeboxSong opens it. All map access is synchronized; the audio
 * thread reads the volatile policy stored on the instance. Channel updates run on the vanilla
 * channel executor, never by setting OpenAL fields from the network thread.
 */
public final class ClientJukeboxAudio {
    private static final long START_TTL_NANOS = 10_000_000_000L;
    private static final Map<Long, Slot> SLOTS = new LinkedHashMap<>();

    private ClientJukeboxAudio() {}

    private static final class Slot {
        final long key;
        Policy policy; // null = vanilla
        SoundInstance instance;
        SoundEngine engine;
        ChannelAccess.ChannelHandle handle;
        long expiresAt;
        Slot(long key, Policy policy, long expiresAt) {
            this.key = key;
            this.policy = policy;
            this.expiresAt = expiresAt;
        }
    }

    /** Network thread entry. Policy is null only for RESTORE. */
    public static void accept(PolicyAction action, Policy policy, long key) {
        synchronized (SLOTS) {
            if (action == PolicyAction.START) {
                long now = System.nanoTime();
                SLOTS.values().removeIf(slot -> slot.instance == null && slot.expiresAt <= now);
                SLOTS.put(key, new Slot(key, policy, now + START_TTL_NANOS));
                return;
            }
            Slot slot = SLOTS.get(key);
            if (slot == null) return;
            if (slot.instance != null) {
                // Validated immutable record (or null); the volatile write publishes it to the audio thread.
                ((PolicyAccess) slot.instance).soundreach$setPolicy(policy);
            }
            slot.policy = policy;
            schedule(slot);
        }
    }

    /** Called by forJukeboxSong for every jukebox created by the unmodified client handler. */
    public static void opened(SoundInstance instance, long key) {
        synchronized (SLOTS) {
            long now = System.nanoTime();
            Slot slot = SLOTS.get(key);
            if (slot == null || (slot.instance != null && slot.instance != instance) || (slot.instance == null && slot.expiresAt <= now)) {
                slot = new Slot(key, null, 0L);
                SLOTS.put(key, slot);
            }
            slot.instance = instance;
            slot.engine = null;
            slot.handle = null;
            ((PolicyAccess) instance).soundreach$setPolicy(slot.policy);
        }
    }

    /** Called after SoundEngine.play returned STARTED: the channel now exists and has its initial setup queued. */
    public static void started(SoundInstance instance, SoundEngine engine, ChannelAccess.ChannelHandle handle) {
        synchronized (SLOTS) {
            PolicyAccess access = (PolicyAccess) instance;
            Slot slot = SLOTS.get(access.soundreach$getJukeboxKey());
            if (slot == null || slot.instance != instance) return;
            slot.engine = engine;
            slot.handle = handle;
            // Initial apply is queued after play's own setVolume/linearAttenuation task, so our latest policy wins.
            handle.execute(channel -> apply(engine, instance, channel));
        }
    }

    /**
     * Notes are immutable one-shot events and need no update slot. Their vanilla channel setup is followed by
     * the same explicit gain/linear-distance application used for a jukebox, on the same channel executor.
     */
    public static void startedNote(SoundInstance instance, SoundEngine engine, ChannelAccess.ChannelHandle handle) {
        if (!(instance instanceof PolicyAccess access) || access.soundreach$getPolicy() == null) return;
        handle.execute(channel -> apply(engine, instance, channel));
    }

    public static void closed(SoundInstance instance) {
        if (!(instance instanceof PolicyAccess access) || !access.soundreach$isJukebox()) return;
        synchronized (SLOTS) {
            Slot slot = SLOTS.get(access.soundreach$getJukeboxKey());
            if (slot != null && slot.instance == instance) SLOTS.remove(slot.key);
        }
    }

    public static void clear() {
        synchronized (SLOTS) {
            SLOTS.clear();
        }
    }

    /** Caller holds SLOTS. The lambda reads the newest volatile policy when the audio executor runs it. */
    private static void schedule(Slot slot) {
        if (slot.handle == null || slot.engine == null || slot.instance == null) return;
        SoundEngine engine = slot.engine;
        SoundInstance instance = slot.instance;
        // execute is thread-safe and ChannelHandle checks for a released/null channel before calling us.
        slot.handle.execute(channel -> apply(engine, instance, channel));
    }

    private static void apply(SoundEngine engine, SoundInstance instance, Channel channel) {
        Policy policy = ((PolicyAccess) instance).soundreach$getPolicy();
        float vanillaGain = ((GainAccess) (Object) engine).soundreach$vanillaGain(instance.getVolume(), instance.getSource());
        if (policy == null) {
            // RESTORE: the exact attenuation radius and unmultiplied gain used by SoundEngine.play.
            float vanillaRadius = Math.max(instance.getVolume(), 1.0f) * (float) instance.getSound().getAttenuationDistance();
            channel.setVolume(vanillaGain);
            channel.linearAttenuation(vanillaRadius);
            return;
        }
        if (policy.volume() == 0.0f || policy.audibleRadius() == 0) {
            // Keep the stream alive while muted so a later UPDATE can bring this jukebox back mid-track.
            channel.setVolume(0.0f);
            channel.linearAttenuation(1.0f);
        } else {
            channel.setVolume(vanillaGain * policy.volume());
            channel.linearAttenuation((float) policy.audibleRadius());
        }
    }
}
