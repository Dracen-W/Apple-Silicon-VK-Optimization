package io.github.dracenw.asvo.mixin;

import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.backend.vulkan.VulkanDevice;
import com.mojang.renderpearl.backend.vulkan.VulkanGpuTexture;
import io.github.dracenw.asvo.config.AsvoConfig;
import io.github.dracenw.asvo.tbdr.AsvoTbdrStats;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = VulkanGpuTexture.class, remap = false)
public class VulkanGpuTextureMixin {
    @Inject(method = "<init>", at = @At("RETURN"))
    private void asvo$auditPureAttachmentUsage(
            VulkanDevice device,
            int usage,
            String label,
            GpuFormat format,
            int width,
            int height,
            int depthOrLayers,
            int mipLevels,
            CallbackInfo ci
    ) {
        if (!AsvoConfig.isActive() || !AsvoConfig.tbdrMemoryless) {
            return;
        }
        int nonAttachmentUses = GpuTexture.USAGE_TEXTURE_BINDING | GpuTexture.USAGE_COPY_SRC | GpuTexture.USAGE_COPY_DST;
        if ((usage & GpuTexture.USAGE_RENDER_ATTACHMENT) != 0 && (usage & nonAttachmentUses) == 0) {
            AsvoTbdrStats.recordPureAttachmentTexture();
        }
    }
}
