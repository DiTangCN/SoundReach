package org.soundreach.client.mixin;

import java.util.Map;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.ChannelAccess;
import net.minecraft.client.sounds.SoundEngine;
import net.minecraft.sounds.SoundSource;
import org.soundreach.client.ClientJukeboxAudio;
import org.soundreach.client.GainAccess;
import org.soundreach.client.PolicyAccess;
import org.soundreach.client.SoundEngineState;
import org.soundreach.core.Policy;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(SoundEngine.class)
public abstract class SoundEngineMixin implements GainAccess {
    private static final String PLAY = "play(Lnet/minecraft/client/resources/sounds/SoundInstance;)Lnet/minecraft/client/sounds/SoundEngine$PlayResult;";

    @Shadow private float calculateVolume(float volume, SoundSource source) { throw new AssertionError(); }
    @Shadow @Final private Map<SoundInstance, ChannelAccess.ChannelHandle> instanceToChannel;

    /** Unmodified SoundEngine gain (category controls, master gain), without our server multiplier. */
    @Override
    public float soundreach$vanillaGain(float volume, SoundSource source) {
        return this.calculateVolume(volume, source);
    }

    @Inject(method = PLAY, at = @At("HEAD"))
    private void soundreach$begin(SoundInstance instance, CallbackInfoReturnable<SoundEngine.PlayResult> cir) {
        SoundEngineState.CURRENT.remove();
        Policy policy = policyOf(instance);
        if (policy != null) SoundEngineState.CURRENT.set(policy);
    }

    @Inject(method = PLAY, at = @At("RETURN"))
    private void soundreach$end(SoundInstance instance, CallbackInfoReturnable<SoundEngine.PlayResult> cir) {
        try {
            if (cir.getReturnValue() == SoundEngine.PlayResult.STARTED
                    && instance instanceof PolicyAccess access && access.soundreach$isJukebox()) {
                ChannelAccess.ChannelHandle handle = this.instanceToChannel.get(instance);
                if (handle != null) ClientJukeboxAudio.started(instance, (SoundEngine) (Object) this, handle);
            }
        } finally {
            SoundEngineState.CURRENT.remove();
        }
    }

    @Redirect(method = PLAY, at = @At(value = "INVOKE", target = "Ljava/lang/Math;max(FF)F", ordinal = 0))
    private static float soundreach$attenuationDistance(float first, float second) {
        Policy policy = SoundEngineState.CURRENT.get();
        if (policy == null) return Math.max(first, second);
        // OpenAL must not receive a zero maximum distance. A zero audible radius is muted by gain instead.
        return policy.audibleRadius() > 0 ? (float) policy.audibleRadius() : 1.0f;
    }

    @Redirect(method = PLAY, at = @At(value = "INVOKE", target = "Lnet/minecraft/client/sounds/SoundEngine;calculateVolume(FLnet/minecraft/sounds/SoundSource;)F"))
    private float soundreach$gain(SoundEngine receiver, float volume, SoundSource source) {
        float vanilla = this.calculateVolume(volume, source);
        Policy policy = SoundEngineState.CURRENT.get();
        if (policy == null) return vanilla;
        float gain = vanilla * policy.volume();
        if (gain == 0.0f && vanilla != 0.0f && (policy.volume() == 0.0f || policy.audibleRadius() == 0)) {
            // Vanilla refuses to allocate a channel for zero gain. Keep a real stream for a muted
            // policy so a later UPDATE can unmute it; started() immediately queues its true gain (0).
            return Float.MIN_NORMAL;
        }
        return gain;
    }

    /** Category/options refreshes use this overload and must keep the same server gain. */
    @Inject(method = "calculateVolume(Lnet/minecraft/client/resources/sounds/SoundInstance;)F", at = @At("HEAD"), cancellable = true)
    private void soundreach$refreshVolume(SoundInstance instance, CallbackInfoReturnable<Float> cir) {
        Policy policy = policyOf(instance);
        if (policy != null) {
            float vanilla = this.calculateVolume(instance.getVolume(), instance.getSource());
            // A live channel muted for audibleRadius=0 stays muted across F11 / volume-slider refreshes.
            cir.setReturnValue(policy.audibleRadius() == 0 ? 0.0f : vanilla * policy.volume());
        }
    }

    /** The vanilla stop/1011 path releases the channel; discard our reference to that exact instance. */
    @Inject(method = "stop(Lnet/minecraft/client/resources/sounds/SoundInstance;)V", at = @At("HEAD"))
    private void soundreach$forget(SoundInstance instance, CallbackInfo ci) {
        ClientJukeboxAudio.closed(instance);
    }

    private static Policy policyOf(SoundInstance instance) {
        return instance instanceof PolicyAccess access ? access.soundreach$getPolicy() : null;
    }
}
