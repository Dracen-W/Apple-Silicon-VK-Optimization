package io.github.dracenw.asvo.shader;

import io.github.dracenw.asvo.AsvoMod;

import java.util.concurrent.atomic.LongAdder;

/**
 * Lock-free counters tracking fragment SPIR-V RelaxedPrecision (FP16) optimization passes.
 */
public final class AsvoShaderStats {
    private static final LongAdder INSPECTED_MODULES = new LongAdder();
    private static final LongAdder OPTIMIZED_FRAGMENT_MODULES = new LongAdder();
    private static final LongAdder DECORATED_INSTRUCTIONS = new LongAdder();
    private static final LongAdder TAINTED_PROTECTED_IDS = new LongAdder();
    private static final LongAdder SKIPPED_MODULES = new LongAdder();

    private AsvoShaderStats() {}

    public static void recordOptimized(int decoratedCount, int taintedCount) {
        INSPECTED_MODULES.increment();
        OPTIMIZED_FRAGMENT_MODULES.increment();
        DECORATED_INSTRUCTIONS.add(decoratedCount);
        TAINTED_PROTECTED_IDS.add(taintedCount);
    }

    public static void recordSkipped() {
        INSPECTED_MODULES.increment();
        SKIPPED_MODULES.increment();
    }

    public static void logSummaryAndReset() {
        long total = INSPECTED_MODULES.sumThenReset();
        long opt = OPTIMIZED_FRAGMENT_MODULES.sumThenReset();
        long dec = DECORATED_INSTRUCTIONS.sumThenReset();
        long tainted = TAINTED_PROTECTED_IDS.sumThenReset();
        long skipped = SKIPPED_MODULES.sumThenReset();
        if (total > 0) {
            AsvoMod.LOGGER.info(
                    "[ASVO] Shader FP16 summary: inspected={}, optimizedFragment={}, decoratedOps={}, protectedTaintedIds={}, skipped={}",
                    total, opt, dec, tainted, skipped);
        }
    }
}
