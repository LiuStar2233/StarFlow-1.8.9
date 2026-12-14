package io.starflow.module.audio.util;

import net.minecraft.client.audio.ISound;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.Vec3;

public final class OcclusionCalculator {
    private OcclusionCalculator() {
    }

    public static float calculateOcclusion(EntityPlayer player, ISound sound) {
        if (player == null || player.worldObj == null || sound == null) {
            return 0.0F;
        }

        Vec3 listener = new Vec3(player.posX, player.posY + player.getEyeHeight(), player.posZ);
        Vec3 source = new Vec3(sound.getXPosF(), sound.getYPosF(), sound.getZPosF());
        return player.worldObj.rayTraceBlocks(listener, source) == null ? 0.0F : 1.0F;
    }
}
