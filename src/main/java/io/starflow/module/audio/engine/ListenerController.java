package io.starflow.module.audio.engine;

import io.starflow.module.audio.engine.IAudioEngine;
import net.minecraft.entity.player.EntityPlayer;

public class ListenerController {

    private final IAudioEngine engine;

    public ListenerController(IAudioEngine engine) {
        this.engine = engine;
    }

    public void updateListener(EntityPlayer player) {
        if (player != null) {
            setListener(player, 1.0F);
        } else {
            engine.updateListener(0.0f, 0.0f, 0.0f,
                    new float[]{0.0f, 0.0f, -1.0f, 0.0f, 1.0f, 0.0f});
        }
    }

    public void setListener(EntityPlayer player, float partialTicks) {
        if (player == null) return;

        float x = (float) (player.prevPosX + (player.posX - player.prevPosX) * partialTicks);
        float y = (float) (player.prevPosY + (player.posY - player.prevPosY) * partialTicks + player.getEyeHeight());
        float z = (float) (player.prevPosZ + (player.posZ - player.prevPosZ) * partialTicks);

        float[] orientation = getOrientation(player, partialTicks);

        engine.updateListener(x, y, z, orientation);
    }

    private float[] getOrientation(EntityPlayer player, float partialTicks) {
        float yaw = player.prevRotationYaw + (player.rotationYaw - player.prevRotationYaw) * partialTicks;
        float pitch = player.prevRotationPitch + (player.rotationPitch - player.prevRotationPitch) * partialTicks;

        float cosYaw = (float) Math.cos(-yaw * 0.017453292F - Math.PI);
        float sinYaw = (float) Math.sin(-yaw * 0.017453292F - Math.PI);
        float cosPitch = (float) -Math.cos(-pitch * 0.017453292F);
        float sinPitch = (float) Math.sin(-pitch * 0.017453292F);

        return new float[]{
                sinYaw * cosPitch, sinPitch, cosYaw * cosPitch,
                0.0f, 1.0f, 0.0f
        };
    }
}