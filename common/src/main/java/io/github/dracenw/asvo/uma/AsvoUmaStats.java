package io.github.dracenw.asvo.uma;

import io.github.dracenw.asvo.AsvoMod;

import java.util.concurrent.atomic.LongAdder;

/**
 * Lock-free counters tracking UMA zero-copy buffer initialization and narrowed transfer barriers.
 */
public final class AsvoUmaStats {
    private static final LongAdder DIRECT_INIT_BUFFERS = new LongAdder();
    private static final LongAdder DIRECT_INIT_BYTES = new LongAdder();
    private static final LongAdder NARROWED_WRITE_BARRIERS = new LongAdder();

    private AsvoUmaStats() {}

    public static void recordDirectInit(long bytes) {
        DIRECT_INIT_BUFFERS.increment();
        DIRECT_INIT_BYTES.add(bytes);
    }

    public static void recordNarrowedBarrier() {
        NARROWED_WRITE_BARRIERS.increment();
    }

    public static void logSummaryAndReset() {
        long bufs = DIRECT_INIT_BUFFERS.sumThenReset();
        long bytes = DIRECT_INIT_BYTES.sumThenReset();
        long barriers = NARROWED_WRITE_BARRIERS.sumThenReset();
        if (bufs > 0 || barriers > 0) {
            AsvoMod.LOGGER.info("[ASVO] UMA summary: zeroCopyBuffers={} ({} KB staged-eliminated), narrowedWriteBarriers={}",
                    bufs, bytes / 1024, barriers);
        }
    }
}
