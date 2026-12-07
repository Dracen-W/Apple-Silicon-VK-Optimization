package io.github.dracenw.asvo.tbdr;

import com.mojang.renderpearl.api.textures.GpuTexture;

/**
 * Allows {@code VulkanRenderPassMixin} to notify {@code VulkanCommandEncoderMixin} when a stitched pass
 * binds an attachment texture as a sampled uniform, forcing a safe pass split before draw.
 */
public interface AsvoRenderPassStitcher {
    void asvo$checkSampledTextureAliasing(GpuTexture texture);
}
