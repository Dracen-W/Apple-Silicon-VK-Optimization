package io.github.dracenw.asvo.mixin;

import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;
import org.spongepowered.asm.service.MixinService;

import java.io.InputStream;
import java.util.List;
import java.util.Set;

/** Conditionally enables optional third-party mod mixins (e.g., Iris) only when present at runtime. */
public class AsvoMixinPlugin implements IMixinConfigPlugin {
    private static final String IRIS_MIXIN = "io.github.dracenw.asvo.mixin.IrisVulkanGraphicsPipelineMixin";
    private static final String IRIS_PIPELINE_RESOURCE = "net/irisshaders/iris/vulkan/VulkanGraphicsPipeline.class";

    private boolean irisPresent;

    @Override
    public void onLoad(String mixinPackage) {
        boolean found = false;
        try (InputStream in = MixinService.getService().getResourceAsStream(IRIS_PIPELINE_RESOURCE)) {
            found = in != null;
        } catch (Throwable ignored) {
        }
        if (!found) {
            ClassLoader cl = AsvoMixinPlugin.class.getClassLoader();
            found = cl != null && cl.getResource(IRIS_PIPELINE_RESOURCE) != null;
        }
        this.irisPresent = found;
    }

    @Override
    public String getRefMapperConfig() {
        return null;
    }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        if (IRIS_MIXIN.equals(mixinClassName)) {
            return irisPresent;
        }
        return true;
    }

    @Override
    public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {}

    @Override
    public List<String> getMixins() {
        return null;
    }

    @Override
    public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {}

    @Override
    public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {}
}
