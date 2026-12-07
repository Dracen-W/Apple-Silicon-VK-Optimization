package io.github.dracenw.asvo.mixin;

import com.mojang.renderpearl.backend.vulkan.VulkanCommandEncoder;
import com.mojang.renderpearl.backend.vulkan.VulkanRenderPass;
import com.mojang.renderpearl.util.TextureViewAndSampler;
import io.github.dracenw.asvo.tbdr.AsvoRenderPassStitcher;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = VulkanRenderPass.class, remap = false)
public class VulkanRenderPassMixin {
    @Shadow
    @Final
    private VulkanCommandEncoder encoder;

    @Inject(method = "setUniform", at = @At("HEAD"))
    private void asvo$checkSampledAliasing(int index, Object value, CallbackInfo ci) {
        if (value instanceof TextureViewAndSampler tvs
                && tvs.view() != null
                && this.encoder instanceof AsvoRenderPassStitcher stitcher) {
            stitcher.asvo$checkSampledTextureAliasing(tvs.view().texture());
        }
    }
}
