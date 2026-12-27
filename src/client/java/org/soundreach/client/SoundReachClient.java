package org.soundreach.client;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.resource.ResourceManagerHelper;
import net.fabricmc.fabric.api.resource.SimpleSynchronousResourceReloadListener;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.ResourceManager;
import org.soundreach.net.HelloPayload;
import org.soundreach.net.PolicyPayload;

/** Optional on clients: vanilla clients still join; only companions handshake and accept policy packets. */
public final class SoundReachClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        ClientPlayNetworking.registerGlobalReceiver(PolicyPayload.TYPE,
                (payload, context) -> ClientPolicyState.accept(payload));
        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> ClientPlayNetworking.send(HelloPayload.CURRENT));
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> ClientPolicyState.clear());
        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> ClientPolicyState.clear());
        ResourceManagerHelper.get(PackType.CLIENT_RESOURCES).registerReloadListener(new SimpleSynchronousResourceReloadListener() {
            @Override
            public Identifier getFabricId() {
                return Identifier.fromNamespaceAndPath("soundreach", "pending_reset");
            }

            @Override
            public void onResourceManagerReload(ResourceManager manager) {
                ClientPolicyState.clear();
            }
        });
    }
}
