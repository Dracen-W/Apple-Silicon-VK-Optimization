package io.github.dracenw.asvo.mixin;

import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.backend.vulkan.VulkanDevice;
import com.mojang.renderpearl.backend.vulkan.VulkanGpuBuffer;
import io.github.dracenw.asvo.cache.AsvoPipelineCacheRegistry;
import io.github.dracenw.asvo.config.AsvoConfig;
import io.github.dracenw.asvo.tbdr.AsvoTbdrStats;
import io.github.dracenw.asvo.uma.AsvoUmaBufferAccess;
import io.github.dracenw.asvo.uma.AsvoUmaContext;
import io.github.dracenw.asvo.uma.AsvoUmaStats;
import org.lwjgl.vulkan.VkDevice;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.nio.ByteBuffer;
import java.util.function.Supplier;

@Mixin(value = VulkanDevice.class, remap = false)
public abstract class VulkanDeviceMixin {
    @Shadow
    @Final
    private VkDevice vkDevice;

    @Shadow
    public abstract VulkanGpuBuffer createBuffer(Supplier<String> label, int usage, long size);

    @Inject(method = "<init>", at = @At("RETURN"))
    private void asvo$onDeviceCreated(CallbackInfo ci) {
        AsvoPipelineCacheRegistry.onDeviceCreated(this.vkDevice);
    }

    @Inject(
            method = "createBuffer(Ljava/util/function/Supplier;ILjava/nio/ByteBuffer;)Lcom/mojang/renderpearl/api/buffers/GpuBuffer;",
            at = @At("HEAD"),
            cancellable = true
    )
    private void asvo$createBufferDirect(
            Supplier<String> label,
            int usage,
            ByteBuffer data,
            CallbackInfoReturnable<GpuBuffer> cir
    ) {
        if (!AsvoConfig.isActive() || !AsvoConfig.umaZeroCopy || data == null || data.remaining() <= 0) {
            return;
        }
        int remaining = data.remaining();
        VulkanGpuBuffer buffer;
        AsvoUmaContext.enterDirectInit();
        try {
            buffer = this.createBuffer(label, usage | 8, remaining);
        } finally {
            AsvoUmaContext.exitDirectInit();
        }
        if (buffer instanceof AsvoUmaBufferAccess access
                && access.asvo$isUmaDirectWritable()
                && access.asvo$writeInitialDirect(data)) {
            AsvoUmaStats.recordDirectInit(remaining);
            cir.setReturnValue(buffer);
            return;
        }
        buffer.close();
    }

    @Inject(method = "close", at = @At("HEAD"))
    private void asvo$onDeviceClosing(CallbackInfo ci) {
        AsvoUmaStats.logSummaryAndReset();
        AsvoTbdrStats.logSummaryAndReset();
        AsvoPipelineCacheRegistry.onDeviceClosing(this.vkDevice);
    }
}
