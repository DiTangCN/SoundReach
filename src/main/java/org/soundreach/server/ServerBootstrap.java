package org.soundreach.server;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import org.soundreach.SoundReach;
import org.soundreach.command.RegionCommands;
import org.soundreach.net.CompanionRegistry;
import org.soundreach.net.HelloPayload;

public final class ServerBootstrap {
    private ServerBootstrap() {}
    public static void init() {
        HelloPayload.registerCodec();
        ServerPlayNetworking.registerGlobalReceiver(HelloPayload.TYPE, (payload, context) -> CompanionRegistry.accept(context.player(), payload.protocolVersion()));
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            if (handler.player != null) CompanionRegistry.remove(handler.player);
        });
        ServerLifecycleEvents.SERVER_STARTING.register(server -> SoundDispatch.clear());
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> SoundDispatch.clear());
        net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback.EVENT.register((dispatcher, registry, environment) ->
                dispatcher.register(Commands.literal(SoundReach.MOD_ID).requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS)).then(RegionCommands.build())));
    }
}
