package org.soundreach.net;

import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** C2S declaration. Protocol compatibility is checked again by the server; this only advertises support. */
public record HelloPayload(int protocolVersion) implements CustomPacketPayload {
    /** v2 adds START / UPDATE / RESTORE so an already playing jukebox can be changed live. */
    public static final int PROTOCOL_VERSION = 2;
    public static final HelloPayload CURRENT = new HelloPayload(PROTOCOL_VERSION);
    @Override
    public Type<HelloPayload> type() { return TYPE; }

    public static final Type<HelloPayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath("soundreach", "hello"));
    public static final StreamCodec<RegistryFriendlyByteBuf, HelloPayload> CODEC = StreamCodec.of(
            (buf, value) -> buf.writeVarInt(value.protocolVersion), buf -> new HelloPayload(buf.readVarInt()));

    public static void registerCodec() {
        PayloadTypeRegistry.serverboundPlay().register(TYPE, CODEC);
        PayloadTypeRegistry.clientboundPlay().register(PolicyPayload.TYPE, PolicyPayload.CODEC);
    }
}
