package io.github.dracenw.asvo.tbdr;

import io.github.dracenw.asvo.AsvoMod;

import java.util.concurrent.atomic.LongAdder;

/**
 * Lock-free counters for TBDR renderpass/transfer barrier narrowing and transient attachment audits.
 */
public final class AsvoTbdrStats {
    private static final LongAdder NARROWED_RENDERPASS_BARRIERS = new LongAdder();
    private static final LongAdder NARROWED_TRANSFER_CLEAR_BARRIERS = new LongAdder();
    private static final LongAdder PURE_ATTACHMENT_TEXTURES = new LongAdder();

    private AsvoTbdrStats() {}

    public static void recordRenderPassBarrier() {
        NARROWED_RENDERPASS_BARRIERS.increment();
    }

    public static void recordTransferClearBarrier() {
        NARROWED_TRANSFER_CLEAR_BARRIERS.increment();
    }

    public static void recordPureAttachmentTexture() {
        PURE_ATTACHMENT_TEXTURES.increment();
    }

    public static void logSummaryAndReset() {
        long pass = NARROWED_RENDERPASS_BARRIERS.sumThenReset();
        long xfer = NARROWED_TRANSFER_CLEAR_BARRIERS.sumThenReset();
        long pureTex = PURE_ATTACHMENT_TEXTURES.sumThenReset();
        if (pass > 0 || xfer > 0 || pureTex > 0) {
            AsvoMod.LOGGER.info(
                    "[ASVO] TBDR summary: narrowedRenderPassBarriers={}, narrowedTransferClearBarriers={}, pureAttachmentTextures={}",
                    pass, xfer, pureTex);
        }
    }
}
