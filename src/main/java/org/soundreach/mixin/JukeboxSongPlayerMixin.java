package org.soundreach.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.JukeboxSongPlayer;
import net.minecraft.world.level.LevelAccessor;
import org.soundreach.server.SoundDispatch;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(JukeboxSongPlayer.class)
abstract class JukeboxSongPlayerMixin {
    @Redirect(method = "play", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/LevelAccessor;levelEvent(Lnet/minecraft/world/entity/Entity;ILnet/minecraft/core/BlockPos;I)V"))
    private void soundreach$selectJukeboxStart(LevelAccessor accessor, Entity entity, int event, BlockPos pos, int data) {
        SoundDispatch.playEvent(accessor, entity, event, pos, data);
    }

    @Redirect(method = "stop", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/LevelAccessor;levelEvent(ILnet/minecraft/core/BlockPos;I)V"))
    private void soundreach$selectJukeboxStop(LevelAccessor accessor, int event, BlockPos pos, int data) {
        SoundDispatch.playEvent(accessor, null, event, pos, data);
    }
}
