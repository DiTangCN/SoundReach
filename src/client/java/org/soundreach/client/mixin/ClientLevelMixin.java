package org.soundreach.client.mixin;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import org.soundreach.client.ClientPolicyState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientLevel.class)
public abstract class ClientLevelMixin {
    /** Only the positional vanilla packet path reaches this private method with a packet seed. */
    @Inject(method = "playSound(DDDLnet/minecraft/sounds/SoundEvent;Lnet/minecraft/sounds/SoundSource;FFZJ)V", at = @At("HEAD"))
    private void soundreach$rememberNote(double x, double y, double z, SoundEvent sound, SoundSource source,
                                         float volume, float pitch, boolean distanceDelay, long seed, CallbackInfo ci) {
        ClientPolicyState.prepareNote(seed);
    }
}
