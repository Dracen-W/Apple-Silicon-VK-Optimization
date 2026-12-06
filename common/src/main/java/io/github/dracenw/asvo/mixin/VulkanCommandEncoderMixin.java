package io.github.dracenw.asvo.mixin;

import com.mojang.renderpearl.backend.vulkan.VulkanCommandEncoder;
import io.github.dracenw.asvo.config.AsvoConfig;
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
}
