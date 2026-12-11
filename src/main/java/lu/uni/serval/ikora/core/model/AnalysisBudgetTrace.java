package lu.uni.serval.ikora.core.model;

import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.PriorityQueue;

/** Bounded work history for a single size traversal. Records source locations without argument values. */
public final class AnalysisBudgetTrace {
    public enum Phase {
        LOOP_SUMMARY, LOOP_ROWS, LOOP_INVARIANCE, CONTROL_FLOW, STATE_UPDATE, UNKNOWN_EFFECTS, SCOPE_EFFECT_CHECK,
        RUNTIME_IMPORTS, CONTEXT_EXPANSION
    }

    private static final int RECENT_LIMIT = 8;
    private static final int CONTEXT_LIMIT = 12;
    private static final int TOP_CONSUMERS = 5;
    private static final Phase[] PHASES = Phase.values();
    private static final ObjectMapper JSON = new ObjectMapper();
    private final long limit;
    private final long[] totals = new long[PHASES.length];
    private final Charge[] recent = new Charge[RECENT_LIMIT];
    private final Map<Step, Consumer> consumers = new IdentityHashMap<>();
    private long count;
    private SuiteAnalysisContext.Snapshot exhaustedFrame;
    private String chain;

    private static final class Charge {
        Step step;
        Phase phase;
        long remaining;
        int work;
        boolean accepted;
    }

    private static final class Consumer {
        long work;
        long charges;
        final long[] byPhase = new long[PHASES.length];
    }

    AnalysisBudgetTrace(long limit) {
        this.limit = limit;
        for(int i = 0; i < recent.length; i++) recent[i] = new Charge();
    }

    void record(SuiteAnalysisContext.Snapshot frame, Step step, Phase phase, long remaining, int work) {
        long spent = Math.min(remaining, work);
        totals[phase.ordinal()] += spent;
        var consumer = consumers.computeIfAbsent(step, ignored -> new Consumer());
        consumer.charges++;
        consumer.work += spent;
        consumer.byPhase[phase.ordinal()] += spent;
        remember(step, phase, remaining, work, remaining >= work);
        if(work >= remaining) exhaustedFrame = frame;
    }

    private void remember(Step step, Phase phase, long remaining, int work, boolean accepted) {
        Charge charge = recent[(int)(count++ % recent.length)];
        charge.step = step;
        charge.phase = phase;
        charge.remaining = remaining;
        charge.work = work;
        charge.accepted = accepted;
    }

    long chargedWork() {
        long work = 0;
        for(long total : totals) work += total;
        return work;
    }

    void reuseExhaustion(String trace) {
        chain = trace;
    }

    private static Map<String, Long> byPhase(long[] totals) {
        Map<String, Long> work = new LinkedHashMap<>();
        for(Phase phase : PHASES) if(totals[phase.ordinal()] > 0) work.put(label(phase), totals[phase.ordinal()]);
        return work;
    }

    void addWorkDetails(Map<String, Object> result) {
        long total = chargedWork();
        result.put("workByPhase", byPhase(totals));
        result.put("distinctSites", consumers.size());
        result.put("maxSiteCharges", consumers.values().stream().mapToLong(consumer -> consumer.charges).max().orElse(0));
        var order = Comparator.<Map.Entry<Step, Consumer>>comparingLong(entry -> entry.getValue().work).reversed()
                .thenComparing(entry -> entry.getKey().getSource().getAbsolutePath())
                .thenComparingInt(entry -> entry.getKey().getRange().getStart().getLine())
                .thenComparingInt(entry -> entry.getKey().getRange().getStart().getLineOffset());
        var top = new PriorityQueue<Map.Entry<Step, Consumer>>(TOP_CONSUMERS, order.reversed());
        for(var entry : consumers.entrySet()) {
            if(top.size() < TOP_CONSUMERS) top.add(entry);
            else if(order.compare(entry, top.peek()) < 0) {
                top.remove();
                top.add(entry);
            }
        }
        result.put("topConsumers", top.stream().sorted(order).map(entry -> {
                    Map<String, Object> item = location(entry.getKey(), "budget_contributor");
                    item.put("workSpent", entry.getValue().work);
                    item.put("chargeCount", entry.getValue().charges);
                    item.put("share", (double) entry.getValue().work / total);
                    item.put("workByPhase", byPhase(entry.getValue().byPhase));
                    return item;
                }).toList());
    }

    String exhaustedChain() {
        if(chain != null) return chain;
        if(exhaustedFrame == null) return null;
        List<Map<String, Object>> entries = new ArrayList<>();
        Map<String, Object> limitEntry = new LinkedHashMap<>();
        limitEntry.put("statementKind", "argument");
        limitEntry.put("reason", "budget_exhausted");
        limitEntry.put("workLimit", limit);
        limitEntry.put("workSpent", chargedWork());
        limitEntry.put("stopReason", "work_limit");
        addWorkDetails(limitEntry);
        entries.add(limitEntry);

        List<Map<String, Object>> context = new ArrayList<>();
        Step site = recent[(int)((count - 1) % recent.length)].step;
        for(var frame = exhaustedFrame; frame != null && context.size() < CONTEXT_LIMIT; frame = frame.getParent()) {
            for(SourceNode parent = site == null ? null : site.getAstParent(); parent != null && context.size() < CONTEXT_LIMIT; parent = parent.getAstParent())
                if(parent instanceof ControlBlock || parent instanceof ForLoop)
                    context.add(location((Step)parent, "enclosing_block"));
            site = frame.getInvocation();
            if(site != null && context.size() < CONTEXT_LIMIT) context.add(location(site, "keyword_invocation"));
        }
        Collections.reverse(context);
        entries.addAll(context);
        if(limitEntry.get("topConsumers") instanceof List<?> top && !top.isEmpty()
                && top.get(0) instanceof Map<?, ?> first && ((Double) first.get("share")) >= 0.30) {
            var entry = new LinkedHashMap<String, Object>();
            first.forEach((key, value) -> entry.put((String) key, value));
            entry.put("reason", "largest_budget_consumer");
            entries.add(entry);
        }
        for(long i = Math.max(0, count - recent.length); i < count; i++) {
            Charge charge = recent[(int)(i % recent.length)];
            String reason = i == count - 1 ? "budget_depleted_here" : "analysis_work";
            int repeats = 1;
            while(i + 1 < count - 1) {
                Charge next = recent[(int)((i + 1) % recent.length)];
                if(next.step != charge.step || next.phase != charge.phase || next.work != charge.work
                        || next.accepted != charge.accepted) break;
                repeats++;
                i++;
            }
            Map<String, Object> entry = location(charge.step, reason);
            entry.put("phase", label(charge.phase));
            entry.put("remainingBefore", charge.remaining);
            entry.put("requestedWork", charge.work);
            entry.put("chargeAccepted", charge.accepted);
            if(repeats > 1) entry.put("count", repeats);
            entries.add(entry);
        }
        chain = JSON.valueToTree(entries).toString();
        return chain;
    }

    private static String label(Enum<?> value) { return value.name().toLowerCase(Locale.ROOT); }

    private static Map<String, Object> location(Step step, String reason) {
        Map<String, Object> entry = new LinkedHashMap<>();
        String kind = step instanceof ControlBlock block ? label(block.getKind())
                : step instanceof ForLoop ? "for" : step instanceof Assignment ? "assignment" : "call";
        entry.put("statementKind", kind);
        entry.put("reason", reason);
        entry.put("source", step.getSource().getAbsolutePath());
        var start = step.getRange().getStart();
        entry.put("line", start.getLine());
        entry.put("column", start.getLineOffset());
        return entry;
    }
}
