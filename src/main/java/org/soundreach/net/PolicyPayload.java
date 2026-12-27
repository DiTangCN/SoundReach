package org.soundreach.net;

import org.soundreach.core.Policy;
import org.soundreach.core.PolicyAction;
import org.soundreach.core.SoundKind;
import org.soundreach.core.VanillaMode;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * S2C ephemeral parameters for exactly one event on this connection.
 * action: 0 START, 1 UPDATE, 2 RESTORE. kind: 0 notes, 1 jukebox.
 * Notes only use START with the vanilla packet seed as key. Jukeboxes use BlockPos.asLong
 * as key: START before the vanilla event, UPDATE/RESTORE for the instance already playing.
 * RESTORE ignores the numeric policy fields, which still contain a valid placeholder policy.
 * mode: 0 KEEP_ORIGINAL, 1 FOLLOW_RANGE. Numeric wire fields keep malformed packets from throwing during decode.
 */
public record PolicyPayload(int protocolVersion, int action, int kind, int sendRadius, int audibleRadius, float volume, int mode, long key)
        implements CustomPacketPayload {
    @Override
    public Type<PolicyPayload> type() { return TYPE; }

    public static final Type<PolicyPayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath("soundreach", "policy"));
    public static final StreamCodec<RegistryFriendlyByteBuf, PolicyPayload> CODEC = StreamCodec.of(
            (buf, value) -> {
                buf.writeVarInt(value.protocolVersion);
                buf.writeVarInt(value.action);
                buf.writeVarInt(value.kind);
                buf.writeVarInt(value.sendRadius);
                buf.writeVarInt(value.audibleRadius);
                buf.writeFloat(value.volume);
                buf.writeVarInt(value.mode);
                buf.writeLong(value.key);
            },
            buf -> new PolicyPayload(buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(),
                    buf.readFloat(), buf.readVarInt(), buf.readLong()));

    private static PolicyPayload of(PolicyAction action, Policy p, SoundKind kind, long key) {
        return new PolicyPayload(HelloPayload.PROTOCOL_VERSION, action.ordinal(), kind.ordinal(),
                p.sendRadius(), p.audibleRadius(), p.volume(), p.vanillaMode().ordinal(), key);
    }

    public static PolicyPayload start(Policy policy, SoundKind kind, long key) {
        return of(PolicyAction.START, policy, kind, key);
    }

    public static PolicyPayload update(Policy policy, long key) {
        return of(PolicyAction.UPDATE, policy, SoundKind.JUKEBOX, key);
    }

    public static PolicyPayload restore(long key) {
        return of(PolicyAction.RESTORE, new Policy(0, 0, 1.0f, VanillaMode.KEEP_ORIGINAL), SoundKind.JUKEBOX, key);
    }
}
