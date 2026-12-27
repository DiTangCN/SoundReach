package org.soundreach.client.mixin;

import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundEngine;
import net.minecraft.sounds.SoundSource;
import org.soundreach.client.PolicyAccess;
import org.soundreach.core.Policy;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.soundreach.client.SoundEngineState;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(SoundEngine.class)
public abstract class SoundEngineMixin {
    @Shadow private float calculateVolume(float volume, SoundSource source) { throw new AssertionError(); }

    @Inject(method = "play(Lnet/minecraft/client/resources/sounds/SoundInstance;)Lnet/minecraft/client/sounds/SoundEngine$PlayResult;", at = @At("HEAD"), cancellable = true)
    private void soundreach$begin(SoundInstance instance, CallbackInfoReturnable<SoundEngine.PlayResult> cir) {
        SoundEngineState.CURRENT.remove();
        Policy policy = policyOf(instance);
        if (policy == null) return;
        if (policy.volume() == 0.0f || policy.audibleRadius() == 0) {
            cir.setReturnValue(SoundEngine.PlayResult.NOT_STARTED);
            return;
        }
        SoundEngineState.CURRENT.set(policy);
    }

    @Inject(method = "play(Lnet/minecraft/client/resources/sounds/SoundInstance;)Lnet/minecraft/client/sounds/SoundEngine$PlayResult;", at = @At("RETURN"))
    private void soundreach$end(SoundInstance instance, CallbackInfoReturnable<SoundEngine.PlayResult> cir) {
        SoundEngineState.CURRENT.remove();
    }

    @Redirect(method = "play(Lnet/minecraft/client/resources/sounds/SoundInstance;)Lnet/minecraft/client/sounds/SoundEngine$PlayResult;", at = @At(value = "INVOKE", target = "Ljava/lang/Math;max(FF)F", ordinal = 0))
    private static float soundreach$attenuationDistance(float first, float second) {
        Policy policy = SoundEngineState.CURRENT.get();
        return policy == null ? Math.max(first, second) : (float) policy.audibleRadius();
    }

    @Redirect(method = "play(Lnet/minecraft/client/resources/sounds/SoundInstance;)Lnet/minecraft/client/sounds/SoundEngine$PlayResult;", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/sounds/SoundEngine;calculateVolume(FLnet/minecraft/sounds/SoundSource;)F"))
    private float soundreach$gain(SoundEngine receiver, float volume, SoundSource source) {
        float vanilla = this.calculateVolume(volume, source);
        Policy policy = SoundEngineState.CURRENT.get();
        return policy == null ? vanilla : vanilla * policy.volume();
    }

    /** Category/options refreshes use this overload and must keep the same server gain. */
    @Inject(method = "calculateVolume(Lnet/minecraft/client/resources/sounds/SoundInstance;)F", at = @At("HEAD"), cancellable = true)
    private void soundreach$refreshVolume(SoundInstance instance, CallbackInfoReturnable<Float> cir) {
        Policy policy = policyOf(instance);
        if (policy != null) {
            float vanilla = this.calculateVolume(instance.getVolume(), instance.getSource());
            cir.setReturnValue(vanilla * policy.volume());
        }
    }

    private static Policy policyOf(SoundInstance instance) {
        return instance instanceof PolicyAccess access ? access.soundreach$getPolicy() : null;
    }
}
