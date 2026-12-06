package io.github.dracenw.asvo.uma;

import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.KHRSynchronization2;
import org.lwjgl.vulkan.VkCommandBuffer;
import org.lwjgl.vulkan.VkDependencyInfo;
import org.lwjgl.vulkan.VkMemoryBarrier2;

/**
 * Coordinates thread-local UMA direct-init allocations and narrow transfer-to-consumer barriers.
 */
public final class AsvoUmaContext {
    private static final ThreadLocal<Boolean> DIRECT_INIT_MODE = ThreadLocal.withInitial(() -> Boolean.FALSE);
    private static final ThreadLocal<Boolean> DIRECT_INIT_SUCCEEDED = ThreadLocal.withInitial(() -> Boolean.FALSE);

    private AsvoUmaContext() {}

    public static void enterDirectInit() {
        DIRECT_INIT_SUCCEEDED.set(Boolean.FALSE);
        DIRECT_INIT_MODE.set(Boolean.TRUE);
    }

    public static void exitDirectInit() {
        DIRECT_INIT_MODE.set(Boolean.FALSE);
        DIRECT_INIT_SUCCEEDED.set(Boolean.FALSE);
    }

    public static boolean isDirectInitMode() {
        return DIRECT_INIT_MODE.get();
    }

    public static void markDirectInitSucceeded() {
        DIRECT_INIT_SUCCEEDED.set(Boolean.TRUE);
    }

    public static boolean consumeDirectInitSucceeded() {
        boolean succeeded = DIRECT_INIT_SUCCEEDED.get();
        DIRECT_INIT_SUCCEEDED.set(Boolean.FALSE);
        return succeeded;
    }

    /**
     * Replaces RenderPearl's global {@code ALL_COMMANDS -> ALL_COMMANDS} barrier after buffer transfers
     * with a narrow {@code TRANSFER_WRITE -> (GRAPHICS | COMPUTE | TRANSFER) MEMORY_READ} dependency.
     */
    public static void recordNarrowTransferBarrier(VkCommandBuffer commandBuffer, MemoryStack stack) {
        VkMemoryBarrier2.Buffer barrier = VkMemoryBarrier2.calloc(1, stack)
                .sType$Default()
                .srcStageMask(KHRSynchronization2.VK_PIPELINE_STAGE_2_TRANSFER_BIT_KHR)
                .srcAccessMask(KHRSynchronization2.VK_ACCESS_2_TRANSFER_WRITE_BIT_KHR)
                .dstStageMask(KHRSynchronization2.VK_PIPELINE_STAGE_2_ALL_GRAPHICS_BIT_KHR
                        | KHRSynchronization2.VK_PIPELINE_STAGE_2_COMPUTE_SHADER_BIT_KHR
                        | KHRSynchronization2.VK_PIPELINE_STAGE_2_TRANSFER_BIT_KHR)
                .dstAccessMask(KHRSynchronization2.VK_ACCESS_2_MEMORY_READ_BIT_KHR
                        | KHRSynchronization2.VK_ACCESS_2_TRANSFER_WRITE_BIT_KHR);
        VkDependencyInfo dep = VkDependencyInfo.calloc(stack)
                .sType$Default()
                .pMemoryBarriers(barrier);
        KHRSynchronization2.vkCmdPipelineBarrier2KHR(commandBuffer, dep);
    }
}
