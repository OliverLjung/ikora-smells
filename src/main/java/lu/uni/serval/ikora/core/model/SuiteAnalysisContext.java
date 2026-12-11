package lu.uni.serval.ikora.core.model;

import java.util.*;
import lu.uni.serval.ikora.core.builder.RuntimeLibraryImports.VisibleImports;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.LongAdder;
import java.util.function.Supplier;
import lu.uni.serval.ikora.core.analytics.resolver.InvocationArguments;
import lu.uni.serval.ikora.core.analytics.resolver.StaticScalarValues;
import lu.uni.serval.ikora.core.utils.Ast;

/** Binds graph traversal to a suite and invocation without mutating shared links. */
public final class SuiteAnalysisContext implements AutoCloseable {
    public static final int MAX_INVOCATION_DEPTH = 128;
    private static final int DEFAULT_ANALYSIS_WORK = 100_000;
    private static final int PRESERVATION_PROOF_LIMIT = 4096;
    private static final ThreadLocal<Snapshot> active = new ThreadLocal<>();
    private static final ThreadLocal<Set<KeywordCall>> resolving = ThreadLocal.withInitial(HashSet::new);
    private static final ThreadLocal<Set<Step>> resolvingLoops = ThreadLocal.withInitial(HashSet::new);
    private final Snapshot previous;

    private SuiteAnalysisContext(Snapshot frame) {
        previous = active.get();
        active.set(frame);
    }

    public static SuiteAnalysisContext forTest(TestCase test) {
        return new SuiteAnalysisContext(snapshotForTest(test));
    }

    public static SuiteAnalysisContext forTestWithBudgetTrace(TestCase test) {
        Snapshot root = snapshotForTest(test);
        root.budgetTrace = new AnalysisBudgetTrace(root.workLimit);
        return new SuiteAnalysisContext(root);
    }

    public static SuiteAnalysisContext forSizeAnalysis(TestCase test) {
        return forTestWithBudgetTrace(test);
    }

    public static Snapshot snapshotForTest(TestCase test) {
        return new Snapshot(test.getSourceFile(), test, Map.of(), 0, false, null, null, null, analysisWorkLimit());
    }

    public static SourceFile current() {
        return active.get() == null ? null : active.get().suite;
    }

    public static Snapshot snapshot() { return active.get(); }

    public static SuiteAnalysisContext restore(Snapshot frame) { return new SuiteAnalysisContext(frame); }

    public static AnalysisProgress progress(Snapshot frame, String pass) {
        Snapshot root = frame.testRoot;
        var progress = new AnalysisProgress(pass, root.owner.getName(), root.workLimit,
                root.remainingWork::get, root.memoizedPairs::sum);
        root.progress = progress;
        return progress;
    }

    public static boolean chargeAnalysis(int work, Step step, AnalysisBudgetTrace.Phase phase) {
        Snapshot frame = active.get();
        if(frame == null) return true;
        Snapshot root = frame.testRoot;
        long previous = root.remainingWork.getAndUpdate(left -> Math.max(0, left - work));
        if(root.progress != null && previous > 0 && work > 0)
            root.progress.charge(phase, Math.min(previous, work));
        if(root.budgetTrace != null && previous > 0 && work > 0)
            root.budgetTrace.record(frame, step, phase, previous, work);
        return previous >= work;
    }

    public static String exhaustedBudgetChain() {
        Snapshot frame = active.get();
        if(frame == null || frame.testRoot.budgetTrace == null) return null;
        return frame.testRoot.budgetTrace.exhaustedChain();
    }

    public static boolean analysisBudgetExhausted() {
        Snapshot frame = active.get();
        return frame != null && frame.testRoot.remainingWork.get() == 0;
    }

    public static long workAllowance() {
        return active.get().testRoot.remainingWork.get();
    }

    public static void applyReusedWork(long remaining, long saved, String trace) {
        Snapshot root = active.get().testRoot;
        root.remainingWork.set(remaining);
        root.reusedWork += saved;
        root.reuseHits++;
        if(trace != null) root.budgetTrace.reuseExhaustion(trace);
    }

    public static void recordSkippedReuse(String reason) {
        Snapshot frame = active.get();
        if(frame != null && frame.testRoot.budgetTrace != null)
            frame.testRoot.skippedReuse.merge(reason, 1, Integer::sum);
    }

    public static boolean applyEffectSummary(UserKeyword user, KeywordCall call, AnalysisBudgetTrace.Phase phase) {
        Snapshot frame = active.get();
        if(frame == null) return true;
        if(frame.testRoot.appliedEffects.contains(user)) {
            frame.testRoot.effectSummaryHits++;
            return true;
        }
        if(!chargeAnalysis(1, call, phase)) return false;
        frame.testRoot.appliedEffects.add(user);
        return true;
    }

    public static long chargedAnalysisWork() {
        Snapshot root = active.get().testRoot;
        return root.budgetTrace == null ? root.workLimit - root.remainingWork.get() : root.budgetTrace.chargedWork();
    }

    public static Map<String, Object> analysisWorkSummary() {
        Snapshot root = active.get().testRoot;
        boolean exhausted = root.remainingWork.get() == 0;
        var trace = root.budgetTrace;
        Map<String, Object> work = new LinkedHashMap<>();
        work.put("requested", root.workLimit);
        work.put("effective", root.workLimit);
        work.put("initial", root.workLimit);
        work.put("spent", chargedAnalysisWork());
        work.put("reused_work", root.reusedWork + root.effectSummaryHits);
        work.put("helper_reused_work", root.reusedWork);
        work.put("cache_hits", root.reuseHits + root.effectSummaryHits + root.replayCacheHits.sum());
        work.put("replay_cache_hits", root.replayCacheHits.sum());
        work.put("effect_summary_hits", root.effectSummaryHits);
        work.put("effect_summaries", root.appliedEffects.size());
        work.put("skipped_reuse", Map.copyOf(root.skippedReuse));
        work.put("stop_reason", exhausted ? "work_limit" : "completed");
        work.put("exhausted", exhausted);
        if(trace != null) trace.addWorkDetails(work);
        return work;
    }

    public static StaticScalarValues.Result cachedScalarValues(KeywordCall call) {
        Snapshot frame = active.get();
        return frame == null ? null : frame.scalars.get(call);
    }

    public static boolean runtimeImportLookupLimited(KeywordCall call) {
        Snapshot frame = active.get();
        return frame != null && frame.imports.get(call) == VisibleImports.LIMITED;
    }

    public static void markRuntimeImportLookupLimited(KeywordCall call) {
        Snapshot frame = active.get();
        if(frame != null) frame.imports.put(call, VisibleImports.LIMITED);
    }

    private static long analysisWorkLimit() {
        String value = System.getProperty("ikora.analysis.workBudget", System.getenv("IKORA_ANALYSIS_WORK_BUDGET"));
        if(value != null) {
            try {
                long budget = Long.parseLong(value.strip().replace("_", ""));
                if(budget > 0) return budget;
            } catch(NumberFormatException ignored) { }
        }
        return DEFAULT_ANALYSIS_WORK;
    }

    public static void markLoopLimit(Step loop) {
        Snapshot frame = active.get();
        if(frame != null) frame.limitedLoops.add(loop);
    }

    public static void markEmbeddedMatchLimit(String name) {
        Snapshot frame = active.get();
        if(frame != null) frame.testRoot.limitedEmbeddedNames.add(name);
    }

    public static boolean embeddedMatchLimited(String name) {
        Snapshot frame = active.get();
        return frame != null && name != null && frame.testRoot.limitedEmbeddedNames.contains(name);
    }

    public static boolean isWithinLimitedLoop(SourceNode node) {
        for(Snapshot frame = active.get(); frame != null; frame = frame.parent) {
            for(SourceNode enclosing = node; enclosing != null; enclosing = enclosing.getAstParent())
                if(frame.limitedLoops.contains(enclosing)) return true;
            node = frame.invocation;
        }
        return false;
    }

    public static SuiteAnalysisContext forCall(KeywordCall call, Keyword keyword) {
        Snapshot caller = active.get();
        if(caller == null || !(keyword instanceof UserKeyword)) return new SuiteAnalysisContext(caller);
        List<Object> key = Arrays.asList(call, keyword);
        Snapshot cached = caller.children.get(key);
        if(cached != null) return new SuiteAnalysisContext(cached);
        if(analysisBudgetExhausted() || caller != caller.testRoot
                && !chargeAnalysis(1, call, AnalysisBudgetTrace.Phase.CONTEXT_EXPANSION)) {
            var limited = new Snapshot(caller.suite, (UserKeyword) keyword, Map.of(), caller.depth + 1,
                    true, caller, call, caller.testRoot);
            limited.filesMayHaveChanged = true;
            limited.loopMultiplier = caller.loopMultiplier;
            return new SuiteAnalysisContext(limited);
        }
        Map<String, List<String>> origins = new HashMap<>();
        Map<String, Object> bindings = caller.depth < MAX_INVOCATION_DEPTH
                ? InvocationArguments.bindValues(call, (UserKeyword) keyword, origins) : Collections.emptyMap();
        Snapshot frame = new Snapshot(caller.suite, (UserKeyword) keyword, bindings, caller.depth + 1,
                StaticScalarValues.globalsUnknownBefore(call), caller, call, caller.testRoot);
        if(!analysisBudgetExhausted()) {
            frame.scopedValues = StaticScalarValues.scopedValuesBefore(call);
            frame.changedCollections = StaticScalarValues.changedCollectionsBefore(call);
        }
        frame.filesMayHaveChanged = analysisBudgetExhausted() || StaticScalarValues.filesMayHaveChangedBefore(call);
        frame.bindingOrigins = Map.copyOf(origins);
        frame.loopMultiplier = caller.loopMultiplier;
        if(analysisBudgetExhausted()) return new SuiteAnalysisContext(frame);
        Snapshot previous = caller.children.putIfAbsent(key, frame);
        return new SuiteAnalysisContext(previous == null ? frame : previous);
    }

    public static boolean globalsAreUnknown() { return active.get() != null && active.get().unknownGlobals; }

    public static boolean filesMayHaveChanged() { return active.get() != null && active.get().filesMayHaveChanged; }

    public static Map<String, Object> scopedValues() {
        return active.get() == null ? Map.of() : active.get().scopedValues;
    }

    public static Set<Object> changedCollections() {
        return active.get() == null ? Set.of() : active.get().changedCollections;
    }

    public static Snapshot forIteration(Step loop, StaticScalarValues.Result entry, int iterations) {
        Snapshot caller = active.get();
        // The loop evaluator charges for the rows that create these snapshots.
        return iterationFrame(caller, loop, entry, iterations);
    }

    private static Snapshot iterationFrame(Snapshot caller, Step loop, StaticScalarValues.Result entry, int iterations) {
        Snapshot frame = new Snapshot(caller.suite, caller.owner, caller.bindings, caller.depth,
                caller.unknownGlobals, caller.parent, caller.invocation, caller.testRoot);
        frame.loop = loop;
        frame.iterationOwner = caller;
        frame.loopEntry = entry;
        frame.scopedValues = caller.scopedValues;
        frame.changedCollections = caller.changedCollections;
        frame.filesMayHaveChanged = caller.filesMayHaveChanged;
        frame.bindingOrigins = caller.bindingOrigins;
        frame.loopMultiplier = caller.loopMultiplier * iterations;
        return frame;
    }

    static SuiteAnalysisContext forObservedBindings(KeywordCall invocation, UserKeyword owner, String parameter, long input, Map<String, Object> scope) {
        Snapshot caller = active.get();
        var frame = new Snapshot(caller.suite, owner, parameter == null ? Map.of() : Map.of(parameter, input), caller.depth + 1,
                false, caller, invocation, caller.testRoot);
        frame.scopedValues = scope;
        frame.filesMayHaveChanged = caller.filesMayHaveChanged;
        return new SuiteAnalysisContext(frame);
    }

    static SuiteAnalysisContext forObservedIteration(ControlBlock loop, String iterator, long row, Map<String, Object> scope) {
        Snapshot owner = active.get();
        var iteration = iterationFrame(owner, loop, StaticScalarValues.observedLoopEntry(owner.bindings, scope, iterator, row), 1);
        iteration.scopedValues = scope;
        return restore(iteration);
    }

    public static StaticScalarValues.Result scalarValues(KeywordCall call, Supplier<StaticScalarValues.Result> lookup) {
        Snapshot frame = active.get();
        if(frame == null) return lookup.get();
        StaticScalarValues.Result cached = frame.scalars.get(call);
        if(cached != null) return cached;
        StaticScalarValues.Result value = lookup.get();
        StaticScalarValues.Result previous = frame.scalars.putIfAbsent(call, value);
        StaticScalarValues.Result result = previous == null ? value : previous;
        SourceNode container = frame.loop == null ? frame.owner : frame.loop;
        for(SourceNode node = call; node != null && node != container; node = node.getAstParent()) {
            // An assignment's call can request a snapshot while replaying its
            // own return value. Only publish entry states for statements here.
            if(node instanceof KeywordCall step && node.getAstParent() == container) {
                if(frame.stepScalars.putIfAbsent(step, result) == null) frame.testRoot.memoizedPairs.increment();
                break;
            }
        }
        return result;
    }

    public static List<Snapshot> cachedWhileFrames(ControlBlock block) {
        Snapshot frame = active.get();
        return frame == null ? null : frame.loopFrames.get(new LoopQuery(block, false));
    }

    private record LoopQuery(Step step, boolean knownOnly) {}

    public static Optional<List<Snapshot>> loopFrames(Step step, boolean knownOnly, Supplier<Optional<List<Snapshot>>> lookup) {
        Snapshot frame = active.get();
        if(frame == null) return lookup.get();
        var key = new LoopQuery(step, knownOnly);
        List<Snapshot> cached = frame.loopFrames.get(key);
        if(cached != null) return Optional.of(cached);
        if(analysisBudgetExhausted()) return Optional.empty();
        ImportLookups imports = resolvingImports.get();
        Set<Step> pending = resolvingLoops.get();
        if(!pending.add(step)) {
            if(imports != null) imports.cycles++;
            return Optional.empty();
        }
        try {
            int cycles = imports == null ? 0 : imports.cycles;
            var value = lookup.get();
            if(value.isEmpty() || analysisBudgetExhausted() || imports != null && imports.cycles != cycles) return value;
            List<Snapshot> previous = frame.loopFrames.putIfAbsent(key, List.copyOf(value.get()));
            return previous == null ? value : Optional.of(previous);
        } finally {
            pending.remove(step);
            if(pending.isEmpty()) resolvingLoops.remove();
        }
    }

    public static StaticScalarValues.Result cachedStepValues(Step step) {
        Snapshot frame = active.get();
        if(frame == null) return null;
        StaticScalarValues.Result value = frame.stepScalars.get(step);
        if(value != null) frame.testRoot.replayCacheHits.increment();
        return value;
    }

    public static void rememberStepValues(Step step, Supplier<StaticScalarValues.Result> entry) {
        Snapshot frame = active.get();
        if(frame == null || step.getAstParent() != (frame.loop == null ? frame.owner : frame.loop)
                || frame.stepScalars.size() >= 64
                || analysisBudgetExhausted() || frame.stepScalars.containsKey(step)) return;
        // A runtime lookup that reenters the same import can observe an incomplete closure.
        // Do not publish that speculative entry for later independent queries.
        if(resolvingImports.get() == null && frame.stepScalars.putIfAbsent(step, entry.get()) == null)
            frame.testRoot.memoizedPairs.increment();
    }

    public static StaticScalarValues.Result suiteSetupValues(TestCase test) {
        Snapshot frame = active.get();
        return frame != null && frame.owner == test && frame.loop == null ? frame.suiteSetupValues : null;
    }

    public static boolean mayWriteScope(UserKeyword keyword, java.util.function.BooleanSupplier lookup) {
        Project project = keyword.getProject();
        if(project != null && project.hasCompleteStaticInputs()) return project.mayWriteScope(keyword, lookup);
        Snapshot frame = active.get();
        if(frame == null) return lookup.getAsBoolean();
        return frame.testRoot.scopedKeywords.computeIfAbsent(keyword, ignored -> lookup.getAsBoolean());
    }

    public static void rememberSuiteSetup(TestCase test, StaticScalarValues.Result values) {
        Snapshot frame = active.get();
        if(frame != null && frame.owner == test && frame.loop == null) frame.suiteSetupValues = values;
    }

    private record DeclarationKey(SourceFile file, String name) {}

    // A successful proof can be shared across equivalent calls while snapshots
    // keep their own parent and source locations for traversal and diagnostics.
    public record PreservationProof(KeywordCall call, KeywordDefinition owner, Map<String, Object> bindings,
                                    Map<String, Object> scopedValues, Set<UserKeyword> active, boolean filesMayHaveChanged,
                                    int depth, int loopMultiplier) {}
    private record ScopedEffectKey(PreservationProof proof, boolean reducedScope) {}

    private static boolean immutableProofValue(Object value) {
        return value == null || value instanceof String || value instanceof Boolean || value instanceof Long
                || value instanceof Integer || value instanceof Byte || value instanceof Short
                || value instanceof Double || value instanceof Float;
    }

    static StaticVariableLookup.Definition declaration(SourceFile file, String name,
                                                        Supplier<StaticVariableLookup.Definition> lookup) {
        Snapshot frame = active.get();
        if(frame == null) return lookup.get();
        return frame.testRoot.declarations.computeIfAbsent(new DeclarationKey(file, name),
                ignored -> Optional.ofNullable(lookup.get())).orElse(null);
    }

    public static Map<String, String> parametersFor(KeywordCall call) {
        return InvocationArguments.scalarBindings(valuesFor(call));
    }

    public static Map<String, Object> valuesFor(KeywordCall call) {
        return valuesFor((SourceNode) call);
    }

    public static Map<String, Object> valuesFor(SourceNode call) {
        Snapshot frame = active.get();
        return frame != null && Ast.getParentByType(call, KeywordDefinition.class).orElse(null) == frame.owner
                ? frame.bindings : Collections.emptyMap();
    }

    public static Map<String, String> parametersFor(UserKeyword owner) {
        return InvocationArguments.scalarBindings(valuesFor(owner));
    }

    public static Map<String, Object> valuesFor(UserKeyword owner) {
        Snapshot frame = active.get();
        return frame != null && frame.owner == owner ? frame.bindings : Collections.emptyMap();
    }

    public static Map<String, List<String>> bindingOrigins() {
        Snapshot frame = active.get();
        return frame == null ? Map.of() : frame.bindingOrigins;
    }

    private static final ThreadLocal<ImportLookups> resolvingImports = new ThreadLocal<>();

    private static final class ImportLookups {
        private final Set<KeywordCall> pending = new HashSet<>();
        private int cycles;
    }

    public static VisibleImports runtimeImports(KeywordCall call, Supplier<VisibleImports> lookup) {
        Snapshot frame = active.get();
        if(frame == null) return VisibleImports.EMPTY;
        // Even a cached lookup can depend on the caller's executed imports.
        blockPreservationProof(frame);
        VisibleImports found = frame.imports.get(call);
        if(found != null) return found;
        ImportLookups lookups = resolvingImports.get();
        if(lookups == null) {
            lookups = new ImportLookups();
            resolvingImports.set(lookups);
        }
        if(!lookups.pending.add(call)) {
            lookups.cycles++;
            return VisibleImports.EMPTY;
        }
        try {
            VisibleImports value = lookup.get();
            VisibleImports previous = frame.imports.putIfAbsent(call, value);
            return previous == null ? value : previous;
        } finally {
            lookups.pending.remove(call);
            if(lookups.pending.isEmpty()) resolvingImports.remove();
        }
    }

    public static VisibleImports runtimeImportEffects(Step step, Supplier<VisibleImports> lookup) {
        Snapshot frame = active.get();
        ImportLookups lookups = resolvingImports.get();
        if(frame == null || lookups == null) return lookup.get();
        VisibleImports cached = frame.importEffects.get(step);
        if(cached != null) return cached;
        int cycles = lookups.cycles;
        VisibleImports value = lookup.get();
        // Reentrant lookups can observe an incomplete prefix. Do not replay that result.
        if(lookups.cycles != cycles) return value;
        VisibleImports previous = frame.importEffects.putIfAbsent(step, value);
        return previous == null ? value : previous;
    }

    public static VisibleImports runtimeImportEntry(Snapshot frame, Supplier<VisibleImports> lookup) {
        ImportLookups lookups = resolvingImports.get();
        if(lookups == null) return lookup.get();
        VisibleImports cached = frame.importEntry;
        if(cached != null) {
            frame.testRoot.replayCacheHits.increment();
            return cached;
        }
        int cycles = lookups.cycles;
        VisibleImports result = lookup.get();
        if(cycles == lookups.cycles && !analysisBudgetExhausted()) frame.importEntry = result;
        return result;
    }

    public static Optional<Keyword> resolve(KeywordCall call, Supplier<Optional<Keyword>> lookup) {
        Snapshot frame = active.get();
        if(frame == null) return Optional.empty();
        Optional<Keyword> cached = frame.targets.get(call);
        if(cached != null) return cached;
        Set<KeywordCall> pending = resolving.get();
        if(!pending.add(call)) {
            blockPreservationProof(frame);
            ImportLookups lookups = resolvingImports.get();
            if(lookups != null) lookups.cycles++;
            return Optional.empty();
        }
        try {
            Optional<Keyword> target = lookup.get();
            frame.targets.put(call, target);
            return target;
        } finally {
            pending.remove(call);
            if(pending.isEmpty()) resolving.remove();
        }
    }

    private static void blockPreservationProof(Snapshot frame) {
        for(Snapshot owner = frame; owner != null; owner = owner.iterationOwner == null ? owner.parent : owner.iterationOwner)
            owner.preservationProofBlocked = true;
    }

    public static final class Snapshot {
        private final SourceFile suite;
        private final KeywordDefinition owner;
        private final Map<String, Object> bindings;
        private final int depth;
        private final boolean unknownGlobals;
        private final Snapshot parent;
        private final KeywordCall invocation;
        private Step loop;
        private Snapshot iterationOwner;
        private volatile boolean preservationProofBlocked;
        private Map<String, Object> scopedValues = Map.of();
        private Map<String, Object> observedScopedValues;
        private boolean checkedTerminalScope;
        private TerminalScopedWrites.Plan terminalScope;
        private Map<String, List<String>> bindingOrigins = Map.of();
        private Set<Object> changedCollections = Set.of();
        private boolean filesMayHaveChanged;
        private StaticScalarValues.Result loopEntry;
        private int loopMultiplier = 1;
        private final Snapshot testRoot;
        private final AtomicLong remainingWork;
        private final LongAdder memoizedPairs;
        private final LongAdder replayCacheHits;
        private AnalysisProgress progress;
        private final long workLimit;
        private long reusedWork;
        private long reuseHits;
        private long effectSummaryHits;
        private final Set<UserKeyword> appliedEffects;
        private final Map<String, Integer> skippedReuse;
        private AnalysisBudgetTrace budgetTrace;
        private Set<Step> limitedLoops = Collections.newSetFromMap(new IdentityHashMap<>(2));
        private final Set<String> limitedEmbeddedNames;
        private volatile StaticScalarValues.Result suiteSetupValues;
        private volatile Boolean preservedFilesEffect;
        private final Map<LoopQuery, List<Snapshot>> loopFrames = new ConcurrentHashMap<>();
        private final Map<DeclarationKey, Optional<StaticVariableLookup.Definition>> declarations;
        private final Map<UserKeyword, Boolean> scopedKeywords;
        private final Map<PreservationProof, Boolean> preservationProofs;
        private final Map<ScopedEffectKey, StaticScalarValues.ScopedEffect> scopedEffects;
        private final Map<KeywordCall, VisibleImports> imports = new ConcurrentHashMap<>();
        private volatile VisibleImports importEntry;
        private final Map<Step, VisibleImports> importEffects = new ConcurrentHashMap<>();
        private final Map<KeywordCall, Optional<Keyword>> targets = new ConcurrentHashMap<>();
        private final Map<KeywordCall, StaticScalarValues.Result> scalars = new ConcurrentHashMap<>();
        private final Map<Step, StaticScalarValues.Result> stepScalars = new ConcurrentHashMap<>();
        private final Map<List<Object>, Snapshot> children = new ConcurrentHashMap<>();

        private Snapshot(SourceFile suite, KeywordDefinition owner, Map<String, Object> bindings, int depth, boolean unknownGlobals,
                         Snapshot parent, KeywordCall invocation, Snapshot testRoot) {
            this(suite, owner, bindings, depth, unknownGlobals, parent, invocation, testRoot, 0);
        }

        private Snapshot(SourceFile suite, KeywordDefinition owner, Map<String, Object> bindings, int depth, boolean unknownGlobals,
                         Snapshot parent, KeywordCall invocation, Snapshot testRoot, long workLimit) {
            this.suite = suite;
            this.owner = owner;
            this.bindings = Collections.unmodifiableMap(new HashMap<>(bindings));
            this.depth = depth;
            this.unknownGlobals = unknownGlobals;
            this.parent = parent; this.invocation = invocation;
            this.testRoot = testRoot == null ? this : testRoot;
            this.workLimit = workLimit;
            this.remainingWork = testRoot == null ? new AtomicLong(workLimit) : null;
            this.memoizedPairs = testRoot == null ? new LongAdder() : null;
            this.replayCacheHits = testRoot == null ? new LongAdder() : null;
            this.appliedEffects = testRoot == null ? new HashSet<>() : null;
            this.skippedReuse = testRoot == null ? new HashMap<>() : null;
            this.limitedEmbeddedNames = testRoot == null ? ConcurrentHashMap.newKeySet() : null;
            this.declarations = testRoot == null ? new ConcurrentHashMap<>() : null;
            this.scopedKeywords = testRoot == null ? new ConcurrentHashMap<>() : null;
            this.scopedEffects = testRoot == null ? new ConcurrentHashMap<>() : null;
            this.preservationProofs = testRoot == null ? new ConcurrentHashMap<>() : null;
        }
        public Snapshot getParent() { return parent; }
        public KeywordCall getInvocation() { return invocation; }
        public KeywordDefinition getOwner() { return owner; }

        public List<Object> visitKey(SourceNode node) {
            var observedBindings = loop == null && terminalScopePlan() != null ? Map.of() : bindings;
            return Arrays.asList(node, suite, owner, observedBindings, unknownGlobals, filesMayHaveChanged,
                    observedScopedValues(), changedCollections, loop == null ? null : this);
        }

        private TerminalScopedWrites.Plan terminalScopePlan() {
            if(!checkedTerminalScope) {
                checkedTerminalScope = true;
                if(owner instanceof UserKeyword user && !unknownGlobals && changedCollections.isEmpty()
                        && bindings.size() == user.getArguments().size()
                        && bindings.values().stream().allMatch(value -> value instanceof Long || value instanceof Integer))
                    terminalScope = suite.getProject().terminalScopePlan(user);
            }
            return terminalScope;
        }

        public Project.TerminalLoop terminalScopedLoop(Step block) {
            var plan = terminalScopePlan();
            return plan == null ? null : plan.loops().get(block);
        }

        public void rememberLoopFrames(Map<Step, List<Snapshot>> completedLoops) {
            if(completedLoops == null || analysisBudgetExhausted() || !canReusePreservationProof()) return;
            completedLoops.forEach((step, frames) -> loopFrames.putIfAbsent(new LoopQuery(step, false), List.copyOf(frames)));
        }

        public boolean hasDirectScalarScope() {
            return !unknownGlobals && changedCollections.isEmpty() && suite.getProject().observedScope().isPresent();
        }

        public CountedLoopSummary countedLoopSummary() {
            if(!(owner instanceof UserKeyword user) || bindings.size() != 1 || !canReusePreservationProof()
                    || unknownGlobals || !changedCollections.isEmpty()) return null;
            return CountedLoopSummary.bind(suite.getProject().countedLoopPlan(user), bindings, scopedValues);
        }

        private Map<String, Object> observedScopedValues() {
            if(scopedValues.isEmpty() || !(owner instanceof UserKeyword)) return scopedValues;
            if(observedScopedValues == null) {
                observedScopedValues = suite.getProject().observedScope().map(names -> {
                    Map<String, Object> live = new HashMap<>(scopedValues);
                    live.keySet().retainAll(names);
                    return Map.copyOf(live);
                }).orElse(scopedValues);
            }
            return observedScopedValues;
        }
        public boolean observesScopedName(String name) {
            return suite.getProject().observedScope().map(names -> names.contains(name)).orElse(true);
        }
        public Boolean preservedFilesEffect() { return preservedFilesEffect; }
        public void rememberPreservedVariables(boolean filesMayHaveChanged) { preservedFilesEffect = filesMayHaveChanged; }
        public boolean canReusePreservationProof() {
            return !preservationProofBlocked && suite.getProject().hasCompleteKeywordLinks();
        }
        public PreservationProof preservationProof(Set<UserKeyword> active) {
            return preservationProof(active, false);
        }
        public PreservationProof scopedEffectProof(Set<UserKeyword> active) {
            return preservationProof(active, true);
        }
        private PreservationProof preservationProof(Set<UserKeyword> active, boolean scopedEffect) {
            if(invocation == null || unknownGlobals || !changedCollections.isEmpty()
                    || !canReusePreservationProof()
                    || !bindings.values().stream().allMatch(SuiteAnalysisContext::immutableProofValue)
                    || !scopedValues.values().stream().allMatch(SuiteAnalysisContext::immutableProofValue)) return null;
            var scope = scopedEffect ? observedScopedValues() : scopedValues;
            return new PreservationProof(invocation, owner, bindings, scope, Set.copyOf(active),
                    filesMayHaveChanged, depth, loopMultiplier);
        }
        public Boolean preservedFilesEffect(PreservationProof proof) {
            return proof == null ? null : testRoot.preservationProofs.get(proof);
        }
        public void rememberPreservedVariables(PreservationProof proof, boolean filesMayHaveChanged) {
            rememberPreservedVariables(filesMayHaveChanged);
            if(proof != null && canReusePreservationProof() && testRoot.preservationProofs.size() < PRESERVATION_PROOF_LIMIT)
                testRoot.preservationProofs.putIfAbsent(proof, filesMayHaveChanged);
        }
        public boolean matchesScopedEntry(Map<String, Object> values, boolean unknown, boolean filesChanged) {
            return unknownGlobals == unknown && filesMayHaveChanged == filesChanged && scopedValues.equals(values);
        }
        public StaticScalarValues.ScopedEffect scopedEffect(PreservationProof proof, boolean reducedScope) {
            return proof == null ? null : testRoot.scopedEffects.get(new ScopedEffectKey(proof, reducedScope));
        }
        public void rememberScopedEffect(PreservationProof proof, boolean reducedScope, StaticScalarValues.ScopedEffect effect) {
            if(proof != null && canReusePreservationProof() && testRoot.scopedEffects.size() < PRESERVATION_PROOF_LIMIT)
                testRoot.scopedEffects.putIfAbsent(new ScopedEffectKey(proof, reducedScope), effect);
        }
        public Step getLoop() { return loop; }
        /** Stable value inputs for an initial helper or test setup. */
        public SizeReuseInputs sizeReuseKey() {
            if(depth != 1 || !(owner instanceof UserKeyword) || !(parent.owner instanceof TestCase test)
                    || test.getTemplate().isPresent() || suite.getSettings().getTestTemplate() != null
                    || suite.getSettings().getSuiteSetup() != null
                    || suite.getProject().hasSuiteInitializers() || !test.getPrecedingGlobals().isEmpty()
                    || !canReusePreservationProof() || unknownGlobals || filesMayHaveChanged
                    || !scopedValues.isEmpty() || !changedCollections.isEmpty()) return null;
            var setup = test.getSetup().orElse(suite.getSettings().getTestSetup());
            if(setup != null ? setup.getCall().orElse(null) != invocation
                    : test.getSteps().isEmpty() || test.getSteps().get(0) != invocation) return null;
            Map<String, Object> input = new HashMap<>();
            for(var binding : bindings.entrySet()) {
                Object value = binding.getValue();
                if(value instanceof List<?> list && list.stream().allMatch(SuiteAnalysisContext::immutableProofValue))
                    value = new ArrayList<>(list);
                else if(!immutableProofValue(value)) return null;
                input.put(binding.getKey(), value);
            }
            return new SizeReuseInputs(suite, (UserKeyword) owner, input, bindingOrigins);
        }

        public StaticScalarValues.Result getLoopEntry() { return loopEntry; }
        public int getLoopMultiplier() { return loopMultiplier; }
        public boolean isDepthLimited() { return depth > MAX_INVOCATION_DEPTH; }
    }

    public record SizeReuseInputs(SourceFile suite, UserKeyword keyword, Map<String, Object> bindings,
                                  Map<String, List<String>> origins) {}

    @Override
    public void close() {
        if(previous == null) active.remove();
        else active.set(previous);
    }
}
