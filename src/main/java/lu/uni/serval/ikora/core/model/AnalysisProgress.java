package lu.uni.serval.ikora.core.model;
/* SPDX-License-Identifier: Apache-2.0 */

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.LongAdder;
import java.util.function.LongSupplier;

/** Observes analysis from a daemon. The reporting interval never controls execution. */
public final class AnalysisProgress implements AutoCloseable {
    private static final class Scheduler {
        private static final ScheduledThreadPoolExecutor EXECUTOR =
                new ScheduledThreadPoolExecutor(1, task -> {
                    Thread thread = new Thread(task, "ikora-analysis-progress");
                    thread.setDaemon(true);
                    return thread;
                });
        static { EXECUTOR.setRemoveOnCancelPolicy(true); }
    }

    private static final AnalysisBudgetTrace.Phase[] PHASES = AnalysisBudgetTrace.Phase.values();
    private final String pass;
    private final String test;
    private final long limit;
    private final LongSupplier allowance;
    private final LongSupplier pairs;
    private final long start = System.nanoTime();
    private final LongAdder[] work = new LongAdder[PHASES.length];
    private final ScheduledFuture<?> timer;
    private volatile AnalysisBudgetTrace.Phase lastPhase;
    private boolean completed;
    private boolean closed;

    AnalysisProgress(String pass, String test, long limit, LongSupplier allowance, LongSupplier pairs) {
        this.pass = pass;
        this.test = test.replace('\r', ' ').replace('\n', ' ');
        this.limit = limit;
        this.allowance = allowance;
        this.pairs = pairs;
        for(int i = 0; i < work.length; i++) work[i] = new LongAdder();
        long seconds = Long.getLong("ikora.analysis.progressSeconds", 10L);
        timer = seconds <= 0 ? null
                : Scheduler.EXECUTOR.scheduleAtFixedRate(() -> emit(false), seconds, seconds, TimeUnit.SECONDS);
    }

    void charge(AnalysisBudgetTrace.Phase phase, long amount) {
        if(timer == null) return;
        work[phase.ordinal()].add(amount);
        if(lastPhase != phase) lastPhase = phase;
    }

    private synchronized void emit(boolean end) {
        if(closed || timer == null) return;
        var breakdown = new LinkedHashMap<String, Long>();
        long spent = 0;
        for(var phase : PHASES) {
            long units = work[phase.ordinal()].sum();
            spent += units;
            if(units > 0) breakdown.put(label(phase), units);
        }
        long remaining = allowance.getAsLong();
        String stop = remaining == 0 ? "work_limit" : !end ? "running"
                : completed ? "completed" : "aborted";
        System.err.printf("Ikora analysis %s pass=%s elapsedMs=%d spent=%d requested=%d effective=%d initial=%d "
                        + "remaining=%d stopReason=%s workPhase=%s memoizedStatementStates=%d "
                        + "maxInvocationDepth=%d workByPhase=%s test=%s%n",
                end ? "end" : "progress", pass, TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start),
                spent, limit, limit, limit, remaining, stop, label(lastPhase), pairs.getAsLong(),
                SuiteAnalysisContext.MAX_INVOCATION_DEPTH, breakdown, test);
    }

    private static String label(AnalysisBudgetTrace.Phase phase) {
        return phase == null ? "traversal" : phase.name().toLowerCase(Locale.ROOT);
    }

    public void completed() { completed = true; }

    @Override public synchronized void close() {
        if(timer != null) timer.cancel(false);
        emit(true);
        closed = true;
    }
}
