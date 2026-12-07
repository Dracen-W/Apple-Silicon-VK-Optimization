package io.github.dracenw.asvo.mixin;

import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.commands.RenderPassDescriptor;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.mojang.renderpearl.backend.api.RenderPassBackend;
import com.mojang.renderpearl.backend.vulkan.VulkanCommandEncoder;
import com.mojang.renderpearl.backend.vulkan.VulkanDebug;
import com.mojang.renderpearl.backend.vulkan.VulkanDevice;
import com.mojang.renderpearl.backend.vulkan.VulkanGpuBuffer;
import com.mojang.renderpearl.backend.vulkan.VulkanGpuTexture;
import com.mojang.renderpearl.backend.vulkan.VulkanGpuTextureView;
import com.mojang.renderpearl.backend.vulkan.VulkanRenderPass;
import com.mojang.renderpearl.backend.vulkan.checkpoints.CheckpointExtension;
import io.github.dracenw.asvo.config.AsvoConfig;
import io.github.dracenw.asvo.tbdr.AsvoRenderPassStitcher;
import io.github.dracenw.asvo.tbdr.AsvoTbdrContext;
import io.github.dracenw.asvo.tbdr.AsvoTbdrStats;
import io.github.dracenw.asvo.uma.AsvoUmaContext;
import io.github.dracenw.asvo.uma.AsvoUmaStats;
import io.github.dracenw.asvo.upscale.AsvoMetalFxEncoder;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.function.Supplier;
import org.joml.Vector4fc;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.KHRDynamicRendering;
import org.lwjgl.vulkan.VK10;
import org.lwjgl.vulkan.VkCommandBuffer;
import org.lwjgl.vulkan.VkRect2D;
import org.lwjgl.vulkan.VkRenderingAttachmentInfo;
import org.lwjgl.vulkan.VkRenderingInfo;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = VulkanCommandEncoder.class, remap = false)
public abstract class VulkanCommandEncoderMixin implements AsvoMetalFxEncoder, AsvoRenderPassStitcher {
    private static final long ASVO_KK_MFX_SPATIAL_LAYOUT = 0x4153564F4D465853L;
    private static final int ASVO_KK_MFX_SPATIAL_MAGIC = 0x5358464D;
    private static final int ASVO_KK_MFX_SPATIAL_INFO_BYTES = 48;

    @Shadow
    @Final
    private VulkanDevice device;

    @Shadow
    @Final
    private CheckpointExtension.CheckpointStorage checkpointStorage;

    @Shadow
    private VkCommandBuffer currentCommandBuffer;

    @Shadow
    private VulkanRenderPass currentRenderPass;

    @Shadow
    protected abstract VkCommandBuffer commandBuffer();

    @Unique
    private boolean asvo$pendingWriteBarrier;

    @Unique
    private final long[] asvo$pendingWriteBuffers = new long[8];

    @Unique
    private int asvo$pendingWriteCount;

    @Unique
    private long asvo$currentWriteBuffer;

    @Unique
    private boolean asvo$stitchedPassOpen;

    @Unique
    private boolean asvo$skipBeginRendering;

    @Unique
    private boolean asvo$activePassStitched;

    @Unique
    private GpuTextureView[] asvo$openColorViews;

    @Unique
    private GpuTextureView asvo$openDepthView;

    @Unique
    private int asvo$openWidth;

    @Unique
    private int asvo$openHeight;

    @Unique
    private int asvo$openAreaX;

    @Unique
    private int asvo$openAreaY;

    @Unique
    private int asvo$openAreaW;

    @Unique
    private int asvo$openAreaH;

    @Unique
    private Supplier<String> asvo$openPassLabel;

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
        this.asvo$flushOpenRenderPass();
        this.asvo$flushPendingWriteBarrier();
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
            AsvoUmaContext.recordComputeToGraphicsBarrier(cb, stack);
        }
        return true;
    }

    @Unique
    private boolean asvo$hasPendingBuffer(long vkBuf) {
        for (int i = 0; i < this.asvo$pendingWriteCount; i++) {
            if (this.asvo$pendingWriteBuffers[i] == vkBuf) {
                return true;
            }
        }
        return false;
    }

    @Unique
    private void asvo$flushOpenRenderPass() {
        if (!this.asvo$stitchedPassOpen) {
            return;
        }
        this.asvo$stitchedPassOpen = false;
        this.asvo$activePassStitched = false;
        this.asvo$openColorViews = null;
        this.asvo$openDepthView = null;
        VkCommandBuffer cb = this.currentCommandBuffer;
        if (cb == null) {
            return;
        }
        KHRDynamicRendering.vkCmdEndRenderingKHR(cb);
        this.device.instance().debug().endDebugGroup(cb);
        this.checkpointStorage.recordCheckpoint(
                cb, CheckpointExtension.CheckpointType.END_RENDER_PASS, this.asvo$openPassLabel);
        try (MemoryStack stack = MemoryStack.stackPush()) {
            AsvoTbdrContext.recordRenderPassEndBarrier(cb, stack);
            AsvoTbdrStats.recordRenderPassBarrier();
        }
    }

    @Override
    public void asvo$checkSampledTextureAliasing(GpuTexture texture) {
        if (!this.asvo$activePassStitched || texture == null || this.currentCommandBuffer == null) {
            return;
        }
        if (!this.asvo$isAliasingTexture(texture)) {
            return;
        }
        this.asvo$activePassStitched = false;
        VkCommandBuffer cb = this.currentCommandBuffer;
        KHRDynamicRendering.vkCmdEndRenderingKHR(cb);
        try (MemoryStack stack = MemoryStack.stackPush()) {
            AsvoTbdrContext.recordRenderPassEndBarrier(cb, stack);
            AsvoTbdrStats.recordRenderPassBarrier();
            AsvoTbdrStats.recordStitchAliasingBreak();

            int colorCount = this.asvo$openColorViews != null ? this.asvo$openColorViews.length : 0;
            VkRenderingAttachmentInfo.Buffer colorBuf = VkRenderingAttachmentInfo.calloc(colorCount, stack);
            for (int i = 0; i < colorCount; i++) {
                VkRenderingAttachmentInfo info = colorBuf.get(i).sType$Default();
                if (this.asvo$openColorViews[i] instanceof VulkanGpuTextureView vkView && !vkView.isClosed()) {
                    info.imageView(vkView.vkImageView())
                            .imageLayout(VK10.VK_IMAGE_LAYOUT_GENERAL)
                            .storeOp(VK10.VK_ATTACHMENT_STORE_OP_STORE)
                            .loadOp(VK10.VK_ATTACHMENT_LOAD_OP_LOAD);
                } else {
                    info.imageView(VK10.VK_NULL_HANDLE)
                            .imageLayout(VK10.VK_IMAGE_LAYOUT_UNDEFINED)
                            .storeOp(VK10.VK_ATTACHMENT_STORE_OP_DONT_CARE)
                            .loadOp(VK10.VK_ATTACHMENT_LOAD_OP_DONT_CARE);
                }
            }
            VkRenderingAttachmentInfo depthInfo = null;
            GpuFormat depthFmt = null;
            if (this.asvo$openDepthView instanceof VulkanGpuTextureView vkDepth && !vkDepth.isClosed()) {
                depthFmt = vkDepth.texture().getFormat();
                depthInfo = VkRenderingAttachmentInfo.calloc(stack)
                        .sType$Default()
                        .imageView(vkDepth.vkImageView())
                        .imageLayout(VK10.VK_IMAGE_LAYOUT_GENERAL)
                        .storeOp(VK10.VK_ATTACHMENT_STORE_OP_STORE)
                        .loadOp(VK10.VK_ATTACHMENT_LOAD_OP_LOAD);
            }
            VkRect2D renderArea = VkRect2D.calloc(stack);
            renderArea.offset().set(this.asvo$openAreaX, this.asvo$openAreaY);
            renderArea.extent().set(this.asvo$openAreaW, this.asvo$openAreaH);
            VkRenderingInfo renderingInfo = VkRenderingInfo.calloc(stack)
                    .sType$Default()
                    .renderArea(renderArea)
                    .layerCount(1)
                    .viewMask(0)
                    .pColorAttachments(colorBuf);
            if (depthInfo != null && depthFmt != null) {
                if (depthFmt.hasDepthAspect()) {
                    renderingInfo.pDepthAttachment(depthInfo);
                }
                if (depthFmt.hasStencilAspect()) {
                    renderingInfo.pStencilAttachment(depthInfo);
                }
            }
            KHRDynamicRendering.vkCmdBeginRenderingKHR(cb, renderingInfo);
        }
    }

    @Unique
    private boolean asvo$isAliasingTexture(GpuTexture texture) {
        if (this.asvo$openColorViews != null) {
            for (GpuTextureView view : this.asvo$openColorViews) {
                if (view != null && view.texture() == texture) {
                    return true;
                }
            }
        }
        return this.asvo$openDepthView != null && this.asvo$openDepthView.texture() == texture;
    }

    @Unique
    private void asvo$flushPendingWriteBarrier() {
        if (!this.asvo$pendingWriteBarrier) {
            return;
        }
        this.asvo$pendingWriteBarrier = false;
        this.asvo$pendingWriteCount = 0;
        VkCommandBuffer cb = this.currentCommandBuffer;
        if (cb == null) {
            return;
        }
        try (MemoryStack stack = MemoryStack.stackPush()) {
            AsvoUmaContext.recordNarrowTransferBarrier(cb, stack);
            AsvoUmaStats.recordNarrowedBarrier();
        }
    }

    @Inject(method = "writeToBuffer", at = @At("HEAD"))
    private void asvo$prepareWriteToBuffer(GpuBufferSlice dst, ByteBuffer data, CallbackInfo ci) {
        this.asvo$flushOpenRenderPass();
        long vkBuf = (dst != null && dst.buffer() instanceof VulkanGpuBuffer b) ? b.vkBuffer() : 0L;
        this.asvo$currentWriteBuffer = vkBuf;
        if (!AsvoConfig.isActive() || !AsvoConfig.umaZeroCopy || !this.asvo$pendingWriteBarrier) {
            return;
        }
        if (vkBuf == 0L || this.asvo$pendingWriteCount >= this.asvo$pendingWriteBuffers.length || this.asvo$hasPendingBuffer(vkBuf)) {
            this.asvo$flushPendingWriteBarrier();
        }
    }

    @Inject(method = "createRenderPass", at = @At("HEAD"))
    private void asvo$tryStitchOrFlushRenderPass(
            RenderPassDescriptor desc, CallbackInfoReturnable<RenderPassBackend> cir) {
        this.asvo$flushPendingWriteBarrier();
        this.asvo$skipBeginRendering = false;
        if (!this.asvo$stitchedPassOpen) {
            return;
        }
        if (AsvoConfig.isActive()
                && AsvoConfig.tbdrMemoryless
                && AsvoConfig.renderPassStitch
                && this.currentCommandBuffer != null
                && this.asvo$canStitch(desc)) {
            this.asvo$stitchedPassOpen = false;
            this.asvo$skipBeginRendering = true;
            this.asvo$activePassStitched = true;
            AsvoTbdrStats.recordStitchedRenderPass();
            return;
        }
        this.asvo$flushOpenRenderPass();
    }

    @Redirect(
            method = "createRenderPass",
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/mojang/renderpearl/backend/vulkan/VulkanDebug;beginDebugGroup(Lorg/lwjgl/vulkan/VkCommandBuffer;Ljava/util/function/Supplier;)V"
            )
    )
    private void asvo$skipStitchedBeginDebugGroup(
            VulkanDebug debug, VkCommandBuffer cb, Supplier<String> label) {
        if (!this.asvo$skipBeginRendering) {
            debug.beginDebugGroup(cb, label);
        }
    }

    @Redirect(
            method = "createRenderPass",
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/mojang/renderpearl/backend/vulkan/checkpoints/CheckpointExtension$CheckpointStorage;recordCheckpoint(Lorg/lwjgl/vulkan/VkCommandBuffer;Lcom/mojang/renderpearl/backend/vulkan/checkpoints/CheckpointExtension$CheckpointType;Ljava/util/function/Supplier;)V"
            )
    )
    private void asvo$skipStitchedBeginCheckpoint(
            CheckpointExtension.CheckpointStorage storage,
            VkCommandBuffer cb,
            CheckpointExtension.CheckpointType type,
            Supplier<String> label) {
        if (!this.asvo$skipBeginRendering) {
            storage.recordCheckpoint(cb, type, label);
        }
    }

    @Redirect(
            method = "createRenderPass",
            at = @At(
                    value = "INVOKE",
                    target = "Lorg/lwjgl/vulkan/KHRDynamicRendering;vkCmdBeginRenderingKHR(Lorg/lwjgl/vulkan/VkCommandBuffer;Lorg/lwjgl/vulkan/VkRenderingInfo;)V"
            )
    )
    private void asvo$skipStitchedBeginRendering(VkCommandBuffer cb, VkRenderingInfo info) {
        if (!this.asvo$skipBeginRendering) {
            KHRDynamicRendering.vkCmdBeginRenderingKHR(cb, info);
        }
    }

    @Inject(method = "createRenderPass", at = @At("RETURN"))
    private void asvo$recordOpenedRenderPass(
            RenderPassDescriptor desc, CallbackInfoReturnable<RenderPassBackend> cir) {
        if (this.asvo$skipBeginRendering) {
            this.asvo$skipBeginRendering = false;
            return;
        }
        this.asvo$stitchedPassOpen = false;
        this.asvo$activePassStitched = false;
        if (desc == null) {
            this.asvo$openColorViews = null;
            this.asvo$openDepthView = null;
            return;
        }
        List<RenderPassDescriptor.Attachment<Optional<Vector4fc>>> colors = desc.colorAttachments();
        GpuTextureView[] views = new GpuTextureView[colors.size()];
        int w = 0;
        int h = 0;
        for (int i = 0; i < colors.size(); i++) {
            RenderPassDescriptor.Attachment<Optional<Vector4fc>> att = colors.get(i);
            if (att != null && att.textureView() != null) {
                views[i] = att.textureView();
                w = views[i].getWidth(0);
                h = views[i].getHeight(0);
            }
        }
        RenderPassDescriptor.Attachment<OptionalDouble> depth = desc.depthAttachment();
        GpuTextureView depthView = depth != null ? depth.textureView() : null;
        if (w == 0 && depthView != null) {
            w = depthView.getWidth(0);
            h = depthView.getHeight(0);
        }
        RenderPass.RenderArea area = desc.renderArea();
        this.asvo$openColorViews = views;
        this.asvo$openDepthView = depthView;
        this.asvo$openWidth = w;
        this.asvo$openHeight = h;
        this.asvo$openAreaX = area != null ? area.x() : 0;
        this.asvo$openAreaY = area != null ? area.y() : 0;
        this.asvo$openAreaW = area != null ? area.width() : w;
        this.asvo$openAreaH = area != null ? area.height() : h;
        this.asvo$openPassLabel = desc.label();
    }

    @Inject(method = "submitRenderPass", at = @At("HEAD"), cancellable = true)
    private void asvo$deferRenderPassEnd(CallbackInfo ci) {
        if (AsvoConfig.isActive()
                && AsvoConfig.tbdrMemoryless
                && AsvoConfig.renderPassStitch
                && this.currentRenderPass != null
                && this.asvo$openColorViews != null) {
            this.currentRenderPass = null;
            this.asvo$stitchedPassOpen = true;
            this.asvo$activePassStitched = false;
            ci.cancel();
            return;
        }
        this.asvo$stitchedPassOpen = false;
        this.asvo$activePassStitched = false;
        this.asvo$openColorViews = null;
        this.asvo$openDepthView = null;
    }

    @Unique
    private boolean asvo$canStitch(RenderPassDescriptor desc) {
        if (desc == null || this.asvo$openColorViews == null || this.asvo$openWidth <= 0 || this.asvo$openHeight <= 0) {
            return false;
        }
        List<RenderPassDescriptor.Attachment<Optional<Vector4fc>>> colors = desc.colorAttachments();
        if (colors == null || colors.size() != this.asvo$openColorViews.length) {
            return false;
        }
        for (int i = 0; i < colors.size(); i++) {
            RenderPassDescriptor.Attachment<Optional<Vector4fc>> att = colors.get(i);
            GpuTextureView expected = this.asvo$openColorViews[i];
            if (att == null) {
                if (expected != null) return false;
            } else {
                if (att.clearValue() != null && att.clearValue().isPresent()) return false;
                if (att.textureView() != expected) return false;
                if (expected != null && expected.isClosed()) return false;
            }
        }
        RenderPassDescriptor.Attachment<OptionalDouble> depth = desc.depthAttachment();
        if (depth == null) {
            if (this.asvo$openDepthView != null) return false;
        } else {
            if (depth.clearValue() != null && depth.clearValue().isPresent()) return false;
            if (depth.textureView() != this.asvo$openDepthView) return false;
            if (this.asvo$openDepthView != null && this.asvo$openDepthView.isClosed()) return false;
        }
        RenderPass.RenderArea area = desc.renderArea();
        int ax = area != null ? area.x() : 0;
        int ay = area != null ? area.y() : 0;
        int aw = area != null ? area.width() : this.asvo$openWidth;
        int ah = area != null ? area.height() : this.asvo$openHeight;
        return ax == this.asvo$openAreaX
                && ay == this.asvo$openAreaY
                && aw == this.asvo$openAreaW
                && ah == this.asvo$openAreaH;
    }

    @Inject(
            method = {
                    "copyToBuffer",
                    "writeToTexture",
                    "copyBufferToTexture",
                    "copyTextureToBuffer(Lcom/mojang/renderpearl/api/textures/GpuTexture;Lcom/mojang/renderpearl/api/buffers/GpuBuffer;JLjava/lang/Runnable;IIIII)V",
                    "copyTextureToTexture",
                    "clearColorTexture",
                    "clearColorAndDepthTextures(Lcom/mojang/renderpearl/api/textures/GpuTexture;Lorg/joml/Vector4fc;Lcom/mojang/renderpearl/api/textures/GpuTexture;D)V",
                    "clearDepthTexture",
                    "waitSemaphore",
                    "signalSemaphore",
                    "writeTimestamp",
                    "execute",
                    "endCommandBuffer"
            },
            at = @At("HEAD")
    )
    private void asvo$flushBeforeCommand(CallbackInfo ci) {
        this.asvo$flushOpenRenderPass();
        this.asvo$flushPendingWriteBarrier();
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
            if (this.asvo$pendingWriteBarrier) {
                AsvoUmaStats.recordCoalescedWriteBarrier();
            }
            this.asvo$pendingWriteBarrier = true;
            if (this.asvo$currentWriteBuffer != 0L && this.asvo$pendingWriteCount < this.asvo$pendingWriteBuffers.length) {
                this.asvo$pendingWriteBuffers[this.asvo$pendingWriteCount++] = this.asvo$currentWriteBuffer;
            }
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
                    "copyTextureToTexture"
            },
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/mojang/renderpearl/backend/vulkan/VulkanCommandEncoder;memoryBarrier(Lorg/lwjgl/system/MemoryStack;)V"
            )
    )
    private void asvo$narrowTransferBarrier(VulkanCommandEncoder instance, MemoryStack stack) {
        if (AsvoConfig.isActive() && AsvoConfig.tbdrMemoryless) {
            AsvoUmaContext.recordNarrowTransferBarrier(this.commandBuffer(), stack);
            AsvoTbdrStats.recordTransferClearBarrier();
            return;
        }
        this.memoryBarrier(stack);
    }

    @Redirect(
            method = {
                    "clearColorTexture",
                    "clearColorAndDepthTextures(Lcom/mojang/renderpearl/api/textures/GpuTexture;Lorg/joml/Vector4fc;Lcom/mojang/renderpearl/api/textures/GpuTexture;D)V",
                    "clearDepthTexture"
            },
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/mojang/renderpearl/backend/vulkan/VulkanCommandEncoder;memoryBarrier(Lorg/lwjgl/system/MemoryStack;)V"
            )
    )
    private void asvo$narrowClearBarrier(VulkanCommandEncoder instance, MemoryStack stack) {
        if (AsvoConfig.isActive() && AsvoConfig.tbdrMemoryless) {
            AsvoUmaContext.recordNarrowClearBarrier(this.commandBuffer(), stack);
            AsvoTbdrStats.recordTransferClearBarrier();
            return;
        }
        this.memoryBarrier(stack);
    }
}
