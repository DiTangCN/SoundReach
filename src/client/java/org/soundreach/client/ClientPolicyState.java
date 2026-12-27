package org.soundreach.client;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import org.soundreach.core.Policy;
import org.soundreach.core.PolicyAction;
import org.soundreach.core.SoundKind;
import org.soundreach.core.VanillaMode;
import org.soundreach.net.HelloPayload;
import org.soundreach.net.PolicyPayload;

/** Client-main-thread hints from the server, scoped to individual sound instances. */
public final class ClientPolicyState {
    private static final long TTL_NANOS = 10_000_000_000L;
    private static final int MAX_PENDING = 4096;
    private static final Map<Long, Pending> NOTES = new LinkedHashMap<>();
    private static final ThreadLocal<Policy> NOTE_HINT = new ThreadLocal<>();

    private ClientPolicyState() {}

    private record Pending(Policy policy, long expiresAt) {}

    /** Called on the network thread. Invalid versions and numeric fields are dropped without throwing. */
    public static void accept(PolicyPayload payload) {
        Policy policy = null;
        SoundKind kind;
        PolicyAction action;
        try {
            if (payload.protocolVersion() != HelloPayload.PROTOCOL_VERSION) return;
            SoundKind[] kinds = SoundKind.values();
            if (payload.kind() < 0 || payload.kind() >= kinds.length) return;
            PolicyAction[] actions = PolicyAction.values();
            if (payload.action() < 0 || payload.action() >= actions.length) return;
            VanillaMode[] modes = VanillaMode.values();
            if (payload.mode() < 0 || payload.mode() >= modes.length) return;
            kind = kinds[payload.kind()];
            action = actions[payload.action()];
            // RESTORE ignores the numeric placeholder; all other actions must pass Policy validation.
            if (action != PolicyAction.RESTORE) {
                policy = new Policy(payload.sendRadius(), payload.audibleRadius(), payload.volume(), modes[payload.mode()]);
            }
        } catch (RuntimeException ignored) {
            return;
        }
        if (kind == SoundKind.NOTES) {
            if (action == PolicyAction.START) put(NOTES, payload.key(), policy);
        } else {
            ClientJukeboxAudio.accept(action, policy, payload.key());
        }
    }

    private static synchronized void put(Map<Long, Pending> map, long key, Policy policy) {
        long now = System.nanoTime();
        purge(map, now);
        map.remove(key);
        while (map.size() >= MAX_PENDING) map.remove(map.keySet().iterator().next());
        map.put(key, new Pending(policy, now + TTL_NANOS));
    }

    private static synchronized Policy take(Map<Long, Pending> map, long key) {
        Pending pending = map.remove(key);
        return pending != null && pending.expiresAt() > System.nanoTime() ? pending.policy() : null;
    }

    private static void purge(Map<Long, Pending> map, long now) {
        Iterator<Pending> iterator = map.values().iterator();
        while (iterator.hasNext()) if (iterator.next().expiresAt() <= now) iterator.remove();
    }

    /** ClientLevel consumes the packet seed immediately before constructing the sound instance. */
    public static void prepareNote(long seed) {
        Policy policy = take(NOTES, seed);
        if (policy == null) NOTE_HINT.remove();
        else NOTE_HINT.set(policy);
    }

    /** SimpleSoundInstance takes ownership once, at the end of its public positional constructor. */
    public static Policy consumeNoteHint() {
        Policy policy = NOTE_HINT.get();
        NOTE_HINT.remove();
        return policy;
    }

    public static synchronized void clear() {
        NOTES.clear();
        NOTE_HINT.remove();
        ClientJukeboxAudio.clear();
    }
}
