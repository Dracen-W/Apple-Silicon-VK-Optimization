package io.github.dracenw.asvo.mixin;

import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.backend.vulkan.VulkanCommandEncoder;
import com.mojang.renderpearl.backend.vulkan.VulkanGpuTexture;
import io.github.dracenw.asvo.config.AsvoConfig;
import io.github.dracenw.asvo.tbdr.AsvoTbdrContext;
import io.github.dracenw.asvo.tbdr.AsvoTbdrStats;
import io.github.dracenw.asvo.uma.AsvoUmaContext;
import io.github.dracenw.asvo.uma.AsvoUmaStats;
import io.github.dracenw.asvo.upscale.AsvoMetalFxEncoder;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.VK10;
import org.lwjgl.vulkan.VkCommandBuffer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = VulkanCommandEncoder.class, remap = false)
public abstract class VulkanCommandEncoderMixin implements AsvoMetalFxEncoder {
    private static final long ASVO_KK_MFX_SPATIAL_LAYOUT = 0x4153564F4D465853L;
    private static final int ASVO_KK_MFX_SPATIAL_MAGIC = 0x5358464D;
    private static final int ASVO_KK_MFX_SPATIAL_INFO_BYTES = 48;

    @Shadow
    protected abstract VkCommandBuffer commandBuffer();

    @Override
    public boolean asvo$encodeMetalFxSpatial(
            GpuTexture src, GpuTexture dst, int inW, int inH, int outW, int outH) {
        if (inW <= 0 || inH <= 0 || outW <= 0 || outH <= 0) {
            return false;
        }
        if (!(src instanceof VulkanGpuTexture vkSrc) || !(dst instanceof VulkanGpuTexture vkDst)) {
            return false;
        }
        if (vkSrc.isClosed() || vkDst.isClosed() || vkSrc.vkImage() == 0L || vkDst.vkImage() == 0L) {
            return false;
        }
        VkCommandBuffer cb = this.commandBuffer();
        if (cb == null) {
            return false;
        }
        try (MemoryStack stack = MemoryStack.stackPush()) {
            AsvoUmaContext.recordNarrowTransferBarrier(cb, stack);
            ByteBuffer payload = stack.malloc(ASVO_KK_MFX_SPATIAL_INFO_BYTES).order(ByteOrder.LITTLE_ENDIAN);
            payload.putInt(ASVO_KK_MFX_SPATIAL_MAGIC);
            payload.putInt(ASVO_KK_MFX_SPATIAL_INFO_BYTES);
            payload.putLong(vkSrc.vkImage());
            payload.putLong(vkDst.vkImage());
            payload.putInt(inW);
            payload.putInt(inH);
            payload.putInt(outW);
            payload.putInt(outH);
            payload.putInt(0);
            payload.putInt(0);
            payload.flip();
            VK10.vkCmdPushConstants(cb, ASVO_KK_MFX_SPATIAL_LAYOUT, VK10.VK_SHADER_STAGE_ALL, 0, payload);
            AsvoUmaContext.recordNarrowTransferBarrier(cb, stack);
        }
        return true;
    }

    @Shadow
    protected abstract void memoryBarrier(MemoryStack stack);

    @Redirect(
            method = "writeToBuffer",
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/mojang/renderpearl/backend/vulkan/VulkanCommandEncoder;memoryBarrier(Lorg/lwjgl/system/MemoryStack;)V"
            )
    )
    private void asvo$narrowWriteBufferBarrier(VulkanCommandEncoder instance, MemoryStack stack) {
        if (AsvoConfig.isActive() && AsvoConfig.umaZeroCopy) {
            AsvoUmaContext.recordNarrowTransferBarrier(this.commandBuffer(), stack);
            AsvoUmaStats.recordNarrowedBarrier();
            return;
        }
        this.memoryBarrier(stack);
    }

    @Redirect(
            method = "submitRenderPass",
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/mojang/renderpearl/backend/vulkan/VulkanCommandEncoder;memoryBarrier(Lorg/lwjgl/system/MemoryStack;)V"
            )
    )
    private void asvo$narrowRenderPassBarrier(VulkanCommandEncoder instance, MemoryStack stack) {
        if (AsvoConfig.isActive() && AsvoConfig.tbdrMemoryless) {
            AsvoTbdrContext.recordRenderPassEndBarrier(this.commandBuffer(), stack);
            AsvoTbdrStats.recordRenderPassBarrier();
            return;
        }
        this.memoryBarrier(stack);
    }

    @Redirect(
            method = {
                    "copyToBuffer",
                    "writeToTexture",
                    "copyBufferToTexture",
                    "copyTextureToBuffer(Lcom/mojang/renderpearl/api/textures/GpuTexture;Lcom/mojang/renderpearl/api/buffers/GpuBuffer;JLjava/lang/Runnable;IIIII)V",
                    "copyTextureToTexture",
                    "clearColorTexture",
                    "clearColorAndDepthTextures(Lcom/mojang/renderpearl/api/textures/GpuTexture;Lorg/joml/Vector4fc;Lcom/mojang/renderpearl/api/textures/GpuTexture;D)V",
                    "clearDepthTexture"
            },
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/mojang/renderpearl/backend/vulkan/VulkanCommandEncoder;memoryBarrier(Lorg/lwjgl/system/MemoryStack;)V"
            )
    )
    private void asvo$narrowTransferClearBarrier(VulkanCommandEncoder instance, MemoryStack stack) {
        if (AsvoConfig.isActive() && AsvoConfig.tbdrMemoryless) {
            AsvoUmaContext.recordNarrowTransferBarrier(this.commandBuffer(), stack);
            AsvoTbdrStats.recordTransferClearBarrier();
            return;
        }
        this.memoryBarrier(stack);
    }
}
