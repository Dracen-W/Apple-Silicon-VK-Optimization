package io.github.dracenw.asvo.mixin;

import com.mojang.renderpearl.backend.vulkan.VulkanCommandEncoder;
import io.github.dracenw.asvo.config.AsvoConfig;
import io.github.dracenw.asvo.tbdr.AsvoTbdrContext;
import io.github.dracenw.asvo.tbdr.AsvoTbdrStats;
import io.github.dracenw.asvo.uma.AsvoUmaContext;
import io.github.dracenw.asvo.uma.AsvoUmaStats;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.VkCommandBuffer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(value = VulkanCommandEncoder.class, remap = false)
public abstract class VulkanCommandEncoderMixin {
    @Shadow
    protected abstract VkCommandBuffer commandBuffer();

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
