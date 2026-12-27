package org.soundreach.net;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * S2C ephemeral parameters for exactly one event on this connection.
 * kind: 0 notes (key is the vanilla packet seed), 1 jukebox (key is BlockPos.asLong).
 * mode: 0 KEEP_ORIGINAL, 1 FOLLOW_RANGE. Numeric wire fields keep malformed packets from throwing during decode.
 */
public record PolicyPayload(int protocolVersion, int kind, int sendRadius, int audibleRadius, float volume, int mode, long key)
        implements CustomPacketPayload {
    @Override
    public Type<PolicyPayload> type() { return TYPE; }

    public static final Type<PolicyPayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath("soundreach", "policy"));
    public static final StreamCodec<RegistryFriendlyByteBuf, PolicyPayload> CODEC = StreamCodec.of(
            (buf, value) -> {
                buf.writeVarInt(value.protocolVersion);
                buf.writeVarInt(value.kind);
                buf.writeVarInt(value.sendRadius);
                buf.writeVarInt(value.audibleRadius);
                buf.writeFloat(value.volume);
                buf.writeVarInt(value.mode);
                buf.writeLong(value.key);
            },
            buf -> new PolicyPayload(buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(),
                    buf.readFloat(), buf.readVarInt(), buf.readLong()));
}
