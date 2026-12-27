package org.soundreach.client.mixin;

import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import org.soundreach.client.ClientJukeboxAudio;
import org.soundreach.client.ClientPolicyState;
import org.soundreach.client.PolicyAccess;
import org.soundreach.core.Policy;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(SimpleSoundInstance.class)
public abstract class SimpleSoundInstanceMixin implements PolicyAccess {
    @Unique private volatile Policy soundreach$policy;
    @Unique private boolean soundreach$jukebox;
    @Unique private long soundreach$jukeboxKey;

    @Override
    public Policy soundreach$getPolicy() {
        return soundreach$policy;
    }

    @Override
    public void soundreach$setPolicy(Policy policy) {
        soundreach$policy = policy;
    }

    @Override
    public boolean soundreach$isJukebox() {
        return soundreach$jukebox;
    }

    @Override
    public long soundreach$getJukeboxKey() {
        return soundreach$jukeboxKey;
    }

    @Override
    public void soundreach$markJukebox(long blockPosKey) {
        soundreach$jukebox = true;
        soundreach$jukeboxKey = blockPosKey;
    }

    @Inject(method = "<init>(Lnet/minecraft/sounds/SoundEvent;Lnet/minecraft/sounds/SoundSource;FFLnet/minecraft/util/RandomSource;DDD)V", at = @At("RETURN"))
    private void soundreach$attachNote(SoundEvent sound, SoundSource source, float volume, float pitch, RandomSource random,
                                      double x, double y, double z, CallbackInfo ci) {
        soundreach$policy = ClientPolicyState.consumeNoteHint();
    }

    @Inject(method = "forJukeboxSong", at = @At("RETURN"))
    private static void soundreach$attachJukebox(SoundEvent sound, Vec3 pos, CallbackInfoReturnable<SimpleSoundInstance> cir) {
        SimpleSoundInstance instance = cir.getReturnValue();
        if (instance == null) return;
        long key = BlockPos.asLong((int) Math.floor(pos.x), (int) Math.floor(pos.y), (int) Math.floor(pos.z));
        PolicyAccess access = (PolicyAccess) instance;
        access.soundreach$markJukebox(key);
        ClientJukeboxAudio.opened(instance, key);
    }
}
