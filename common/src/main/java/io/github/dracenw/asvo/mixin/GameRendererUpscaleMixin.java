package io.github.dracenw.asvo.mixin;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import io.github.dracenw.asvo.config.AsvoConfig;
import io.github.dracenw.asvo.upscale.AsvoDynamicResolution;
import io.github.dracenw.asvo.upscale.AsvoUpscaler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.TextureFilteringMethod;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.GlobalSettingsUniform;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.state.GameRenderState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = GameRenderer.class, remap = false)
public class GameRendererUpscaleMixin {
    @Shadow
    @Final
    @Mutable
    private RenderTarget mainRenderTarget;

    @Shadow
    @Final
    private Minecraft minecraft;

    @Shadow
    @Final
    private GameRenderState gameRenderState;

    @Shadow
    @Final
    private GlobalSettingsUniform globalSettingsUniform;

    @Unique
    private RenderTarget asvo$sceneTarget;

    @Unique
    private RenderTarget asvo$savedNativeTarget;

    @Unique
    private int asvo$lastLevelW = -1;

    @Unique
    private int asvo$lastLevelH = -1;

    @Redirect(
            method = "resize",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/LevelRenderer;resize(II)V"
            )
    )
    private void asvo$resizeLevelRendererScaled(LevelRenderer instance, int width, int height) {
        if (AsvoUpscaler.isScalingActive(width, height)) {
            int sw = AsvoUpscaler.scaledDim(width);
            int sh = AsvoUpscaler.scaledDim(height);
            this.asvo$lastLevelW = sw;
            this.asvo$lastLevelH = sh;
            instance.resize(sw, sh);
            return;
        }
        this.asvo$lastLevelW = width;
        this.asvo$lastLevelH = height;
        instance.resize(width, height);
    }

    @Inject(method = "render", at = @At("HEAD"))
    private void asvo$restoreTargetIfInterrupted(CallbackInfo ci) {
        if (this.asvo$savedNativeTarget != null) {
            this.mainRenderTarget = this.asvo$savedNativeTarget;
            this.asvo$savedNativeTarget = null;
        }
    }

    @Inject(
            method = "render",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/GameRenderer;renderLevel()V"
            )
    )
    private void asvo$beginScaledWorld(CallbackInfo ci) {
        if (AsvoConfig.isActive() && AsvoConfig.dynamicResolution) {
            AsvoDynamicResolution.onFrameBegin(System.nanoTime());
        }
        int nativeW = this.mainRenderTarget.width;
        int nativeH = this.mainRenderTarget.height;
        if (!AsvoUpscaler.isScalingActive(nativeW, nativeH)) {
            if (this.asvo$lastLevelW > 0 && nativeW > 0 && nativeH > 0
                    && (this.asvo$lastLevelW != nativeW || this.asvo$lastLevelH != nativeH)) {
                this.asvo$lastLevelW = nativeW;
                this.asvo$lastLevelH = nativeH;
                this.minecraft.levelRenderer.resize(nativeW, nativeH);
            }
            return;
        }
        int sw = AsvoUpscaler.scaledDim(nativeW);
        int sh = AsvoUpscaler.scaledDim(nativeH);
        if (this.asvo$sceneTarget == null) {
            this.asvo$sceneTarget = new TextureTarget(
                    "ASVO Scaled Scene", sw, sh, GpuFormat.RGBA8_UNORM, GpuFormat.D32_FLOAT);
        } else if (this.asvo$sceneTarget.width != sw || this.asvo$sceneTarget.height != sh) {
            this.asvo$sceneTarget.resize(sw, sh);
        }
        if (this.asvo$lastLevelW != sw || this.asvo$lastLevelH != sh) {
            this.asvo$lastLevelW = sw;
            this.asvo$lastLevelH = sh;
            this.minecraft.levelRenderer.resize(sw, sh);
        }
        RenderSystem.getDevice().createCommandEncoder().clearColorAndDepthTextures(
                this.asvo$sceneTarget.getColorTexture(),
                this.gameRenderState.guiRenderState.clearColorOverride,
                this.asvo$sceneTarget.getDepthTexture(),
                0.0);
        asvo$updateGlobals(sw, sh);
        this.asvo$savedNativeTarget = this.mainRenderTarget;
        this.mainRenderTarget = this.asvo$sceneTarget;
    }

    @Inject(
            method = "render",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/GameRenderer;applyPostEffects()V",
                    shift = At.Shift.AFTER
            )
    )
    private void asvo$endScaledWorldAndUpscale(CallbackInfo ci) {
        if (this.asvo$savedNativeTarget == null) {
            return;
        }
        RenderTarget nativeTarget = this.asvo$savedNativeTarget;
        this.mainRenderTarget = nativeTarget;
        this.asvo$savedNativeTarget = null;
        asvo$updateGlobals(nativeTarget.width, nativeTarget.height);
        AsvoUpscaler.upscaleToNative(this.asvo$sceneTarget, nativeTarget);
    }

    @Inject(method = "close", at = @At("HEAD"))
    private void asvo$destroySceneTarget(CallbackInfo ci) {
        if (this.asvo$savedNativeTarget != null) {
            this.mainRenderTarget = this.asvo$savedNativeTarget;
            this.asvo$savedNativeTarget = null;
        }
        if (this.asvo$sceneTarget != null) {
            this.asvo$sceneTarget.destroyBuffers();
            this.asvo$sceneTarget = null;
        }
    }

    @Unique
    private void asvo$updateGlobals(int width, int height) {
        boolean hasLevel = this.gameRenderState.shouldRenderLevel;
        this.globalSettingsUniform.update(
                width,
                height,
                this.gameRenderState.optionsRenderState.glintStrength,
                hasLevel ? this.gameRenderState.levelRenderState.gameTime : 0L,
                hasLevel ? this.gameRenderState.levelRenderState.worldPartialTicks : 0.0F,
                this.gameRenderState.optionsRenderState.menuBackgroundBlurriness,
                this.gameRenderState.levelRenderState.cameraRenderState.pos,
                this.gameRenderState.optionsRenderState.textureFiltering == TextureFilteringMethod.RGSS);
    }
}
