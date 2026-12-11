package lu.uni.serval.ikora.core.analytics;

/*-
 * #%L
 * Ikora Core
 * %%
 * Copyright (C) 2019 - 2021 University of Luxembourg
 * %%
 * Licensed under the Apache License, Version 2.0 (the "License")
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 * 
 *      http://www.apache.org/licenses/LICENSE-2.0
 * 
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 * #L%
 */

import lu.uni.serval.ikora.core.model.*;
import lu.uni.serval.ikora.core.analytics.resolver.CallResolver;
import lu.uni.serval.ikora.core.analytics.resolver.InvocationArguments;
import lu.uni.serval.ikora.core.analytics.resolver.StaticScalarValues;
import lu.uni.serval.ikora.core.analytics.resolver.ValueResolver;
import lu.uni.serval.ikora.core.libraries.LibraryKeyword;
import lu.uni.serval.ikora.core.libraries.SignatureKeyword;
import lu.uni.serval.ikora.core.libraries.builtin.keywords.Catenate;
import lu.uni.serval.ikora.core.libraries.builtin.keywords.CreateDictionary;
import lu.uni.serval.ikora.core.libraries.builtin.keywords.CreateList;
import lu.uni.serval.ikora.core.libraries.builtin.keywords.Evaluate;
import lu.uni.serval.ikora.core.libraries.builtin.keywords.Log;
import lu.uni.serval.ikora.core.libraries.builtin.keywords.NoOperation;
import lu.uni.serval.ikora.core.libraries.builtin.keywords.RunKeyword;
import lu.uni.serval.ikora.core.libraries.builtin.keywords.RunKeywordAndReturnStatus;
import lu.uni.serval.ikora.core.libraries.builtin.keywords.SetVariable;
import lu.uni.serval.ikora.core.libraries.builtin.keywords.SetSuiteVariable;
import lu.uni.serval.ikora.core.libraries.builtin.keywords.SetTestVariable;
import lu.uni.serval.ikora.core.libraries.builtin.keywords.RunKeywordIf;
import lu.uni.serval.ikora.core.libraries.builtin.keywords.RunKeywordUnless;

import java.io.IOException;
import java.nio.file.Path;
import java.util.*;
import java.util.function.BiConsumer;
import java.util.regex.Pattern;

/**
 * Counts distinct source lines in a resolved test and reachable Robot user keywords.
 * LOC includes blanks/comments within source ranges; SLOC uses Line.isCode().
 * Effective test fixtures are included, but suite fixtures and Python/library bodies
 * are excluded. Template declarations contribute source lines, not executable calls.
 * Create one calculator per build to reuse source-line masks without a static cache.
 */
public final class TestSizeCalculator {
    private final Map<SourceFile, BitSet> codeLines = new HashMap<>();
    private final Map<SourceFile, String> paths = new HashMap<>();
    private final Map<List<Object>, CachedHelper> sharedHelpers = new LinkedHashMap<>(16, 0.75f, true);
    private final SizeTraversalInputs traversalInputs = new SizeTraversalInputs();
    private final Map<List<SourceNode>, Optional<List<SelectedCall>>> fixedLibraryBodies = new HashMap<>();
    private static final Pattern SIMPLE_INPUT = Pattern.compile("[\\w-]+");

    private record SelectedCall(KeywordCall call, Keyword keyword) {}

    private record HelperSummary(Map<String, BitSet> lines, Map<List<Object>, UnresolvedCall> unresolved,
                                 Set<SelectedCall> selected) {}

    private record CachedHelper(HelperSummary summary, long remaining,
                                long savedWork, KeywordCall invocation, String trace) {}

    private static final class HelperRecording {
        boolean reusable = true;
        boolean allowPartial = true;
        final Set<SelectedCall> selected = new LinkedHashSet<>();
        final Set<SourceNode> checkedNodes = Collections.newSetFromMap(new IdentityHashMap<>());

        void checkTarget(KeywordCall call, Keyword target) {
            if(!reusable || summarySafeTarget(target)) return;
            allowPartial = false;
            reusable = summarySafeCompletedTarget(call, target);
        }
    }

    public Result calculate(TestCase test) {
        return calculate(test, null, false);
    }

    /** Observe the selected definitions in the same invocation contexts used for size collection. */
    public Result calculate(TestCase test, BiConsumer<KeywordCall, Keyword> resolved) {
        return resolved == null ? calculate(test) : calculate(test, resolved, true);
    }

    private Result calculate(TestCase test, BiConsumer<KeywordCall, Keyword> resolved, boolean observeInputs) {
        Objects.requireNonNull(test, "test");
        try(SuiteAnalysisContext context = SuiteAnalysisContext.forSizeAnalysis(test);
            var progress = SuiteAnalysisContext.progress(SuiteAnalysisContext.snapshot(), "size")) {
            Result result = calculateInContext(test, resolved, observeInputs);
            progress.completed();
            return result;
        }
    }

    /** Count distinct library call sites and retain each selected UNKNOWN target at those sites. */
    public ClassificationCoverage calculateWithClassificationCoverage(TestCase test) {
        Set<CallSite> resolvedSites = new HashSet<>();
        Map<String, Set<CallSite>> librarySites = new TreeMap<>();
        Set<UnclassifiedCall> unclassified = new LinkedHashSet<>();
        Result size = calculate(test, (call, keyword) -> {
            if(!(keyword instanceof LibraryKeyword libraryKeyword)) return;
            var start = call.getRange().getStart();
            var site = new CallSite(call.getSource().getAbsolutePath(), start.getLine(), start.getLineOffset());
            var library = libraryKeyword.getLibraryName();
            resolvedSites.add(site);
            librarySites.computeIfAbsent(library, ignored -> new HashSet<>()).add(site);
            if(keyword.getType() == Keyword.Type.UNKNOWN)
                unclassified.add(new UnclassifiedCall(site, library, libraryKeyword.getName()));
        }, false);
        Map<String, Integer> counts = new LinkedHashMap<>();
        librarySites.forEach((library, sites) -> counts.put(library, sites.size()));
        return new ClassificationCoverage(size, resolvedSites.size(), Collections.unmodifiableMap(counts), List.copyOf(unclassified));
    }

    public record CallSite(String source, int line, int column) {}
    public record UnclassifiedCall(CallSite site, String library, String keyword) {}
    public record ClassificationCoverage(Result size, int resolvedSites, Map<String, Integer> resolvedSitesByLibrary,
                                         List<UnclassifiedCall> unclassifiedCalls) {}

    private Result calculateInContext(TestCase test, BiConsumer<KeywordCall, Keyword> resolved, boolean observeInputs) {
        Map<String, BitSet> own = new HashMap<>();
        Map<String, BitSet> inclusive = new HashMap<>();
        include(test, own);
        own.forEach((path, lines) -> inclusive.put(path, (BitSet) lines.clone()));
        Deque<Visit> pending = new ArrayDeque<>();
        pending.add(new Visit(test, SuiteAnalysisContext.snapshot()));
        Settings settings = test.getSourceFile().getSettings();
        addFixture(test.getSetup().orElse(settings.getTestSetup()), inclusive, pending);
        addFixture(test.getTearDown().orElse(settings.getTestTeardown()), inclusive, pending);
        addFixture(test.getTemplate().orElse(settings.getTestTemplate()), inclusive, pending);

        Map<List<Object>, UnresolvedCall> unresolved = new LinkedHashMap<>();
        collect(pending, inclusive, unresolved, resolved, observeInputs, null);
        return new Result(count(own), countCode(own), count(inclusive), countCode(inclusive),
                new ArrayList<>(unresolved.values()));
    }

    private void collect(Deque<Visit> pending, Map<String, BitSet> inclusive, Map<List<Object>, UnresolvedCall> unresolved,
                         BiConsumer<KeywordCall, Keyword> resolved, boolean observeInputs, HelperRecording recording) {
        Set<List<Object>> visited = new HashSet<>();
        Map<SourceNode, ExitScan> exitScans = new IdentityHashMap<>();
        Map<List<Object>, Set<Step>> contextualExits = new HashMap<>();
        Set<SourceNode> observedBodies = Collections.newSetFromMap(new IdentityHashMap<>());
        while(!pending.isEmpty()) {
            Visit visit = pending.removeLast();
            SourceNode node = visit.node;
            if(!visited.add(visit.frame.visitKey(node))) continue;
            try(SuiteAnalysisContext context = SuiteAnalysisContext.restore(visit.frame)) {
                if(visit.prefix > 0) {
                    var key = visit.frame.sizeReuseKey();
                    if(key == null || SuiteAnalysisContext.analysisBudgetExhausted())
                        addPrefix(pending, visit);
                    else reuseHelper(List.of(key, visit.prefix), List.of(key.suite(), key.keyword(), visit.prefix),
                            visit, inclusive, unresolved, resolved);
                    continue;
                }
                if(recording != null && recording.reusable && recording.checkedNodes.add(node)) {
                    if(!summarySafeNode(node)) recording.reusable = false;
                    if(node instanceof ControlBlock block && block.getKind() != ControlBlock.Kind.FOR)
                        recording.allowPartial = false;
                }
                if(node instanceof TestProcessing && ((TestProcessing) node).getPhase() == TestProcessing.Phase.TEMPLATE) continue;
                if(node instanceof Step step) {
                    SourceNode parent = step.getAstParent();
                    ExitScan exits = exitScans.computeIfAbsent(parent, scope -> findStepsAfterExit(scope, false));
                    if(exits.unreachable().contains(step) || exits.conditional()
                            && contextualExits.computeIfAbsent(visit.frame.visitKey(parent),
                                    key -> findStepsAfterExit(parent, true).unreachable()).contains(step)) continue;
                }
                if(node instanceof ControlBlock block && block.getKind() == ControlBlock.Kind.IF) {
                    var selected = StaticScalarValues.knownIfBranch(block);
                    if(selected.isPresent()) {
                        for(Step body : selected.get()) pending.addLast(new Visit(body, visit.frame));
                        continue;
                    }
                }
                if(node instanceof ControlBlock block && block.getKind() == ControlBlock.Kind.TRY) {
                    var selected = StaticScalarValues.knownTrySteps(block);
                    if(selected.isPresent()) {
                        for(Step arm : selected.get()) pending.addLast(new Visit(arm, visit.frame));
                        continue;
                    }
                }
                if(node instanceof ControlBlock block && block.getKind() == ControlBlock.Kind.WHILE) {
                    var iterations = StaticScalarValues.whileIterations(block);
                    if(iterations.isPresent()) {
                        for(var iteration : iterations.get())
                            for(Step body : block.getSteps()) pending.addLast(new Visit(body, iteration));
                        continue;
                    }
                }
                if(node instanceof Step step && (step instanceof ForLoop
                        || step instanceof ControlBlock block && block.getKind() == ControlBlock.Kind.FOR)) {
                    if(!observeInputs && !SuiteAnalysisContext.analysisBudgetExhausted()
                            && step instanceof ControlBlock fixed && SizeTraversalInputs.hasLiteralRows(fixed)
                            && observeFixedLibraryBody(step, step.getSteps(), step, observedBodies, resolved)) continue;
                    var iterations = StaticScalarValues.loopIterations(step);
                    if(iterations.isPresent()) {
                        for(var iteration : iterations.get())
                            for(Step body : step.getSteps()) pending.addLast(new Visit(body, iteration));
                        continue;
                    }
                }
                if(node instanceof UserKeyword user) {
                    if(!observeInputs && !SuiteAnalysisContext.analysisBudgetExhausted()
                            && (recording == null || visit.frame.getParent() != null
                                    && visit.frame.getParent().getOwner() instanceof TestCase)
                            && user.getSteps().stream().anyMatch(TestSizeCalculator::worthSummarizing)
                            && summarySafeNode(node)) {
                        var key = visit.frame.sizeReuseKey();
                        if(key != null) {
                            int prefix = independentPrefix(key);
                            if(recording == null) {
                                reuseHelper(List.of(key), prefix == user.getSteps().size() ? List.of(key.suite(), user) : null,
                                        visit, inclusive, unresolved, resolved);
                                continue;
                            }
                            if(prefix > 0 && prefix < user.getSteps().size()) {
                                include(node, inclusive);
                                recording.allowPartial = false;
                                for(SourceNode child : user.getAstChildren()) {
                                    if(child == user.getSteps()) {
                                        // The suffix observes the live state, including all effects of the prefix.
                                        pending.addLast(new Visit(child, visit.frame, prefix));
                                        for(Step step : user.getSteps().subList(prefix, user.getSteps().size()))
                                            pending.addLast(new Visit(step, visit.frame));
                                    } else pending.addLast(new Visit(child, visit.frame));
                                }
                                continue;
                            }
                        }
                        if(key == null && recording == null) SuiteAnalysisContext.recordSkippedReuse("invocation_state");
                    }
                    include(node, inclusive);
                    var summary = visit.frame.countedLoopSummary();
                    if(summary != null && visit.frame.getInvocation() != null && SuiteAnalysisContext.chargeAnalysis(summary.work(),
                            visit.frame.getInvocation(), lu.uni.serval.ikora.core.model.AnalysisBudgetTrace.Phase.LOOP_SUMMARY)) {
                        if(recording != null) recording.reusable = false;
                        summary.visit(included -> include(included, inclusive), resolved, observeInputs);
                        continue;
                    }
                }
                if(node instanceof KeywordCall) {
                    KeywordCall call = (KeywordCall) node;
                    Optional<Keyword> keyword = call.getKeyword();
                    String recovered = null;
                    if(keyword.isEmpty() && SuiteAnalysisContext.analysisBudgetExhausted()
                            && ValueResolver.hasVariable(call.getDefinitionToken())) {
                        recovered = CallResolver.expandInvocationValue(call, call.getDefinitionToken().getText());
                        if(recovered != null) keyword = call.resolveDynamicCandidate(recovered);
                    }
                    if(resolved != null && keyword.isPresent()) resolved.accept(call, keyword.get());
                    if(!keyword.isPresent()) {
                        Range range = call.getRange();
                        String source = call.getSource().getAbsolutePath();
                        int line = range.getStart().getLine();
                        int column = range.getStart().getLineOffset();
                        String attempted = recovered != null ? recovered
                                : CallResolver.expandInvocationValue(call, call.getDefinitionToken().getText());
                        if(attempted == null && !ValueResolver.hasVariable(call.getDefinitionToken())) attempted = call.getName();
                        // A literal suffix can recover the name after a resolver exhausted its budget.
                        var choices = attempted == null ? StaticScalarValues.keywordChoices(call) : null;
                        if(choices == null) {
                            unresolved.computeIfAbsent(Arrays.asList(source, line, column),
                                    key -> new UnresolvedCall(source, line, column, call.getName())).addAttempt(attempted,
                                            attempted == null && visit.frame.isDepthLimited()
                                                    || SuiteAnalysisContext.embeddedMatchLimited(attempted),
                                            SuiteAnalysisContext.runtimeImportLookupLimited(call));
                            if(attempted == null && !SuiteAnalysisContext.runtimeImportLookupLimited(call)) {
                                var record = unresolved.get(Arrays.asList(source, line, column));
                                var origins = StaticScalarValues.dynamicOrigins(call);
                                record.addOrigins(origins);
                                if(SuiteAnalysisContext.analysisBudgetExhausted()
                                        && ("environment_value".equals(origins.get(0)) || "library_return".equals(origins.get(0))))
                                    record.originProducer = StaticScalarValues.immediateScalarProducer(call);
                            }
                        } else for(String choice : choices.names()) {
                            if(choices.dataDriven()) unresolved.computeIfAbsent(Arrays.asList(source, line, column),
                                    key -> new UnresolvedCall(source, line, column, call.getName())).addCandidate(choice);
                            Optional<Keyword> target = call.resolveDynamicCandidate(choice);
                            if(resolved != null && target.isPresent()) resolved.accept(call, target.get());
                            if(target.isEmpty()) unresolved.computeIfAbsent(Arrays.asList(source, line, column),
                                    key -> new UnresolvedCall(source, line, column, call.getName()))
                                    .addAttempt(choice, SuiteAnalysisContext.embeddedMatchLimited(choice),
                                            SuiteAnalysisContext.runtimeImportLookupLimited(call));
                            else if(target.get() instanceof UserKeyword user) {
                                try(SuiteAnalysisContext invocation = SuiteAnalysisContext.forCall(call, user)) {
                                    pending.addLast(new Visit(user, SuiteAnalysisContext.snapshot()));
                                }
                            }
                        }
                    } else if(keyword.get() instanceof UserKeyword target) {
                        if(!observeInputs && !SuiteAnalysisContext.analysisBudgetExhausted()
                                && call.getArgumentList().isEmpty() && target.getArguments().isEmpty()
                                && target.getSetup().isEmpty() && target.getTearDown().isEmpty()
                                && observeFixedLibraryBody(target, target.getSteps(), call, observedBodies, resolved)) {
                            include(target, inclusive);
                        } else try(SuiteAnalysisContext invocation = SuiteAnalysisContext.forCall(call, target)) {
                            pending.addLast(new Visit(target, SuiteAnalysisContext.snapshot()));
                        }
                    }
                    if(keyword.orElse(null) instanceof RunKeywordIf || keyword.orElse(null) instanceof RunKeywordUnless) {
                        var selected = StaticScalarValues.knownConditionalWrapperCalls(call, keyword.get() instanceof RunKeywordUnless);
                        if(selected.isPresent()) {
                            for(SourceNode child : node.getAstChildren()) {
                                // Keep diagnostics for missing targets even under a skipped wrapper.
                                if(child instanceof Argument argument && argument.getDefinition() instanceof KeywordCall nested
                                        && !selected.get().contains(nested) && nested.getKeyword().orElse(null) instanceof UserKeyword)
                                    continue;
                                pending.addLast(new Visit(child, visit.frame));
                            }
                            continue;
                        }
                    }
                }
                for(SourceNode child : node.getAstChildren()) pending.addLast(new Visit(child, visit.frame));
            } catch(RuntimeException | StackOverflowError error) {
                if(!(node instanceof KeywordCall call)) throw error;
                var location = call.getRange().getStart();
                String source = call.getSource().getAbsolutePath();
                int line = location.getLine(), column = location.getLineOffset();
                var failure = unresolved.computeIfAbsent(Arrays.asList(source, line, column),
                        key -> new UnresolvedCall(source, line, column, call.getName()));
                var stack = new java.io.StringWriter();
                error.printStackTrace(new java.io.PrintWriter(stack));
                failure.analysisError = stack.toString();
            }
        }
    }

    private boolean observeFixedLibraryBody(SourceNode owner, List<Step> steps, Step site,
                                            Set<SourceNode> observed, BiConsumer<KeywordCall, Keyword> resolved) {
        if(observed.contains(owner)) return true;
        var suite = SuiteAnalysisContext.current();
        var body = fixedLibraryBodies.computeIfAbsent(List.of(suite, owner), ignored -> fixedLibraryBody(steps, suite));
        if(body.isEmpty() || SuiteAnalysisContext.workAllowance() < body.get().size()
                || !SuiteAnalysisContext.chargeAnalysis(body.get().size(), site,
                lu.uni.serval.ikora.core.model.AnalysisBudgetTrace.Phase.LOOP_SUMMARY)) return false;
        // This records static sites only. Any subsequent read still evaluates the actual preceding writes.
        observed.add(owner);
        if(resolved != null) body.get().forEach(selection -> resolved.accept(selection.call, selection.keyword));
        return true;
    }

    private static Optional<List<SelectedCall>> fixedLibraryBody(List<Step> steps, SourceFile suite) {
        if(steps.isEmpty()) return Optional.empty();
        List<SelectedCall> selected = new ArrayList<>();
        for(Step step : steps) {
            var call = step.getKeywordCall().orElse(null);
            if(call == null || ValueResolver.hasVariable(call.getDefinitionToken()) || !summarySafeNode(step)
                    || call.getArgumentList().stream().anyMatch(arg -> arg.getDefinition() instanceof KeywordCall))
                return Optional.empty();
            var target = call.resolveStableCandidate(suite, call.getDefinitionToken().getText()).orElse(null);
            if(!(target instanceof LibraryKeyword) || !selectionIndependentLeaf(call, target)
                    || target instanceof SignatureKeyword signature && signature.getRuntimeLibraryImport() != null)
                return Optional.empty();
            selected.add(new SelectedCall(call, target));
        }
        return selected.stream().anyMatch(call -> call.keyword instanceof LibraryKeyword keyword
                    && (keyword instanceof SignatureKeyword || isStandardReadOrCollection(keyword)))
                ? Optional.of(List.copyOf(selected)) : Optional.empty();
    }

    private void reuseHelper(List<Object> key, List<Object> projectedKey, Visit visit, Map<String, BitSet> inclusive,
                             Map<List<Object>, UnresolvedCall> unresolved, BiConsumer<KeywordCall, Keyword> resolved) {
        var allowance = SuiteAnalysisContext.workAllowance();
        var exhaustedKey = List.of((Object) key, allowance);
        var cached = projectedKey == null ? null : sharedHelpers.get(projectedKey);
        if(cached == null) cached = sharedHelpers.get(key);
        if(cached != null && cached.savedWork >= allowance) {
            SuiteAnalysisContext.recordSkippedReuse("insufficient_work");
            cached = null;
        }
        if(cached == null && SuiteAnalysisContext.chargedAnalysisWork() == 0) cached = sharedHelpers.get(exhaustedKey);
        HelperSummary summary;
        String reusedTrace = null;
        if(cached == null) {
            long before = SuiteAnalysisContext.chargedAnalysisWork();
            var pending = new ArrayDeque<Visit>();
            if(visit.prefix > 0) addPrefix(pending, visit);
            else pending.add(visit);
            var recording = new HelperRecording();
            summary = new HelperSummary(new HashMap<>(), new LinkedHashMap<>(), recording.selected);
            collect(pending, summary.lines, summary.unresolved, (call, keyword) -> {
                var selection = new SelectedCall(call, keyword);
                if(recording.selected.contains(selection)) return;
                if(recording.selected.size() < 512) {
                    recording.selected.add(selection);
                    recording.checkTarget(call, keyword);
                } else recording.reusable = false;
                if(resolved != null) resolved.accept(call, keyword);
            }, false, recording);
            long spent = SuiteAnalysisContext.chargedAnalysisWork() - before;
            boolean exhausted = SuiteAnalysisContext.analysisBudgetExhausted();
            String trace = exhausted ? SuiteAnalysisContext.exhaustedBudgetChain() : null;
            if(recording.reusable && spent > 0 && (!exhausted || recording.allowPartial && before == 0 && trace != null)
                    && visit.frame.canReusePreservationProof() && summary.unresolved.size() < 64
                    && summary.unresolved.values().stream().noneMatch(call -> call.analysisError != null
                            || call.runtimeImportLimited || call.limited))
                sharedHelpers.put(exhausted ? exhaustedKey : projectedKey != null && summary.unresolved.isEmpty() ? projectedKey : key,
                        new CachedHelper(summary, SuiteAnalysisContext.workAllowance(), spent, visit.frame.getInvocation(), trace));
            else SuiteAnalysisContext.recordSkippedReuse(exhausted ? "incomplete_helper" : "context_dependent_helper");
            if(sharedHelpers.size() > 128) sharedHelpers.remove(sharedHelpers.keySet().iterator().next());
        } else {
            summary = cached.summary;
            if(cached.trace != null)
                reusedTrace = rebaseInvocation(cached.trace, cached.invocation, visit.frame.getInvocation());
            if(cached.trace == null)
                SuiteAnalysisContext.chargeAnalysis(1, visit.frame.getInvocation(),
                        lu.uni.serval.ikora.core.model.AnalysisBudgetTrace.Phase.LOOP_SUMMARY);
            SuiteAnalysisContext.applyReusedWork(cached.trace == null ? SuiteAnalysisContext.workAllowance() : cached.remaining,
                    cached.savedWork, reusedTrace);
            if(resolved != null) summary.selected.forEach(selection -> resolved.accept(selection.call, selection.keyword));
        }
        summary.lines.forEach((source, lines) -> inclusive.computeIfAbsent(source, ignored -> new BitSet()).or(lines));
        String trace = reusedTrace;
        summary.unresolved.forEach((site, call) -> unresolved.computeIfAbsent(site,
                ignored -> new UnresolvedCall(call.source, call.line, call.column, call.keyword)).merge(call, trace));
    }

    private static String rebaseInvocation(String trace, KeywordCall previous, KeywordCall current) {
        try {
            var chain = AnalysisWorkJson.MAPPER.readTree(trace);
            var start = previous.getRange().getStart();
            for(var link : chain) if(link.path("reason").asText().equals("keyword_invocation")
                    && link.path("source").asText().equals(previous.getSource().getAbsolutePath())
                    && link.path("line").asInt() == start.getLine() && link.path("column").asInt() == start.getLineOffset()) {
                var location = (com.fasterxml.jackson.databind.node.ObjectNode) link;
                location.put("source", current.getSource().getAbsolutePath());
                location.put("line", current.getRange().getStart().getLine());
                location.put("column", current.getRange().getStart().getLineOffset());
            }
            return chain.toString();
        } catch(com.fasterxml.jackson.core.JsonProcessingException error) {
            throw new IllegalStateException("Invalid analysis budget trace", error);
        }
    }

    private static boolean forLoop(Step step) {
        return step instanceof ForLoop || step instanceof ControlBlock block && block.getKind() == ControlBlock.Kind.FOR;
    }

    private static boolean worthSummarizing(Step step) {
        return forLoop(step) || step.getKeywordCall().filter(call -> call.resolveStableCandidate(SuiteAnalysisContext.current(),
                call.getDefinitionToken().getText()).orElse(null) instanceof UserKeyword).isPresent();
    }

    private int independentPrefix(SuiteAnalysisContext.SizeReuseInputs key) {
        if(key.bindings().isEmpty() || !key.origins().isEmpty()
                || key.bindings().size() != key.keyword().getArguments().size()
                || !key.bindings().values().stream().allMatch(value -> value instanceof String text
                        && SIMPLE_INPUT.matcher(text).matches())) return 0;
        int prefix = traversalInputs.independentPrefix(key.suite(), key.keyword());
        return key.keyword().getSteps().stream().limit(prefix).anyMatch(TestSizeCalculator::worthSummarizing) ? prefix : 0;
    }

    private static void addPrefix(Deque<Visit> pending, Visit visit) {
        var user = (UserKeyword) visit.frame.getOwner();
        for(Step step : user.getSteps().subList(0, visit.prefix))
            pending.addLast(new Visit(step, visit.frame));
    }

    private static final Pattern TEST_CONTEXT = Pattern.compile(
            "(?:test|prevtest|keyword|suite)(?:name|tags|status|message|documentation|source|metadata)");
    private static final Pattern PYTHON_VARIABLE = Pattern.compile("\\$(\\w+)");

    private static boolean isTestContextVariable(String name) {
        return TEST_CONTEXT.matcher(ValueResolver.getGenericVariableName(name)).matches();
    }

    static boolean summarySafeNode(SourceNode node) {
        if(node instanceof UserKeyword user) return user.getSetup().isEmpty() && user.getTearDown().isEmpty();
        if(node instanceof ControlBlock block && block.getKind() != ControlBlock.Kind.FOR) {
            if(block.getKind() != ControlBlock.Kind.IF && block.getKind() != ControlBlock.Kind.ELSE_IF
                    && block.getKind() != ControlBlock.Kind.ELSE) return false;
            if(block.getArgumentList().stream().map(argument -> argument.getDefinitionToken().getText())
                    .anyMatch(expression -> !expression.matches("[\\w .$'\"{}=!<>+-]+"))) return false;
        }
        if(!(node instanceof Step step)) return true;
        return step.getTokens().asList().stream().allMatch(token -> {
            String text = token.getText();
            return !text.contains("%{") && !text.contains("${{") && !text.contains("\\")
                    && PYTHON_VARIABLE.matcher(text).results().noneMatch(ref -> isTestContextVariable(ref.group(1)))
                    && ValueResolver.findVariables(token).stream()
                            .allMatch(ref -> ref.getText().matches("[$@]\\{[\\w -]+}")
                                    && !isTestContextVariable(ref.getText().substring(2, ref.getText().length() - 1)));
        });
    }

    private static boolean summarySafeTarget(Keyword target) {
        return target instanceof UserKeyword || target instanceof NoOperation || target instanceof Catenate
                || target instanceof RunKeyword || target instanceof RunKeywordAndReturnStatus || target instanceof SetVariable;
    }

    private static final Set<String> COLLECTION_OPERATIONS = Set.of("appendtolist", "removevaluesfromlist",
            "settodictionary", "getdictionarykeys", "getdictionaryvalues", "getfromlist", "getfromdictionary");
    private static final Set<String> OS_READS = Set.of("getenvironmentvariable", "listdirectory");
    private static final Pattern SCALAR_CONVERSION = Pattern.compile("(?:len|str|bool)\\(\\$\\w+\\)|len\\(str\\(\\$\\w+\\)\\)");

    private static boolean summarySafeCompletedTarget(KeywordCall call, Keyword target) {
        // This cache stores traversal outputs. Variable and collection updates
        // are still evaluated separately when a subsequent call needs them.
        if(target instanceof CreateList || target instanceof CreateDictionary || target instanceof Log
                || target instanceof SetSuiteVariable || target instanceof SetTestVariable) return true;
        if(target instanceof Evaluate) return call.getArgumentList().size() == 1
                && SCALAR_CONVERSION.matcher(InvocationArguments.text(call.getArgumentList().get(0).getDefinition())).matches();
        if(target instanceof SignatureKeyword signature && signature.getRuntimeLibraryImport() == null
                && !ValueResolver.hasVariable(call.getDefinitionToken())
                && call.resolveStableCandidate(SuiteAnalysisContext.current(), call.getDefinitionToken().getText())
                        .filter(candidate -> candidate == target).isPresent()) return true;
        if(!(target instanceof LibraryKeyword keyword)) return false;
        return isStandardReadOrCollection(keyword);
    }

    static boolean selectionIndependentLeaf(KeywordCall call, Keyword target) {
        return target instanceof NoOperation || target instanceof SetVariable || target instanceof Catenate
                || target instanceof LibraryKeyword keyword && isStandardReadOrCollection(keyword)
                || (!(target instanceof SignatureKeyword) || call.getArgumentList().isEmpty())
                    && summarySafeCompletedTarget(call, target);
    }

    private static boolean isStandardReadOrCollection(LibraryKeyword keyword) {
        String owner = keyword.getLibraryName();
        String name = ValueResolver.getGenericVariableName(keyword.getName());
        return (owner.equalsIgnoreCase("Collections") || owner.equalsIgnoreCase("robot.libraries.Collections"))
                    && COLLECTION_OPERATIONS.contains(name)
                || (owner.equalsIgnoreCase("OperatingSystem") || owner.equalsIgnoreCase("robot.libraries.OperatingSystem"))
                    && OS_READS.contains(name);
    }

    private record ExitScan(Set<Step> unreachable, boolean conditional) {}

    private static ExitScan findStepsAfterExit(SourceNode parent, boolean contextual) {
        List<Step> siblings;
        if(parent instanceof KeywordDefinition definition) siblings = definition.getSteps();
        else if(parent instanceof Step block) siblings = block.getSteps();
        else return new ExitScan(Collections.emptySet(), false);

        Set<Step> unreachable = null;
        boolean exited = false;
        boolean conditional = false;
        for(Step sibling : siblings) {
            if(sibling instanceof ControlBlock block) {
                // Branches and cleanup have their own entry even if the previous body exited.
                switch(block.getKind()) {
                    case ELSE, ELSE_IF, EXCEPT, FINALLY -> exited = false;
                    default -> { }
                }
            }
            if(exited) {
                if(unreachable == null) unreachable = Collections.newSetFromMap(new IdentityHashMap<>());
                unreachable.add(sibling);
                continue;
            }
            if(sibling instanceof ControlBlock block) {
                exited = isNativeExit(block);
                if(block.getKind() == ControlBlock.Kind.IF && hasBranchExit(block)) {
                    conditional = true;
                    if(contextual) exited = exitsThroughSelectedBranch(block);
                }
            }
        }
        return new ExitScan(unreachable == null ? Collections.emptySet() : unreachable, conditional);
    }

    private static boolean isNativeExit(ControlBlock block) {
        return switch(block.getKind()) {
            case RETURN, CONTINUE, BREAK -> true;
            default -> false;
        };
    }

    private static boolean hasBranchExit(ControlBlock block) {
        return block.getSteps().stream().anyMatch(step -> step instanceof ControlBlock child && switch(child.getKind()) {
            case IF, ELSE_IF, ELSE -> hasBranchExit(child);
            default -> isNativeExit(child);
        });
    }

    private static boolean exitsThroughSelectedBranch(ControlBlock block) {
        if(isNativeExit(block)) return true;
        return block.getKind() == ControlBlock.Kind.IF && StaticScalarValues.knownIfBranch(block)
                .map(steps -> steps.stream().anyMatch(step -> step instanceof ControlBlock child
                        && exitsThroughSelectedBranch(child))).orElse(false);
    }

    private void addFixture(TestProcessing processing, Map<String, BitSet> lines, Deque<Visit> pending) {
        if(processing == null || !processing.getCall().isPresent()) return;
        include(processing, lines);
        if(processing.getPhase() != TestProcessing.Phase.TEMPLATE) pending.addLast(new Visit(processing.getCall().get(), SuiteAnalysisContext.snapshot()));
    }

    private static final class Visit {
        final SourceNode node;
        final SuiteAnalysisContext.Snapshot frame;
        final int prefix;
        Visit(SourceNode node, SuiteAnalysisContext.Snapshot frame) { this(node, frame, 0); }
        Visit(SourceNode node, SuiteAnalysisContext.Snapshot frame, int prefix) {
            this.node = node;
            this.frame = frame;
            this.prefix = prefix;
        }
    }

    private String path(SourceFile file) {
        return paths.computeIfAbsent(file, source -> {
            if(source.getSource().isInMemory()) return source.getSource().getAbsolutePath();
            Path absolute = Path.of(source.getSource().getAbsolutePath()).toAbsolutePath().normalize();
            try {
                return absolute.toRealPath().toString();
            } catch(IOException e) {
                return absolute.toString();
            }
        });
    }

    private BitSet code(SourceFile file) {
        return codeLines.computeIfAbsent(file, source -> {
            BitSet mask = new BitSet();
            for(int index = 0; index < source.getLines().size(); index++)
                if(source.getLines().get(index).isCode()) mask.set(index);
            return mask;
        });
    }

    private void include(SourceNode node, Map<String, BitSet> target) {
        SourceFile file = node.getSourceFile();
        if(file == null) throw new IllegalArgumentException("Missing source file while calculating test size");
        String source = path(file);
        code(file);
        Range range = node.getRange();
        int start = range.getStart().getLine();
        int end = range.getEnd().getLine();
        int lineCount = file.getLines().size();
        if(start < 1 || end < start || end > lineCount) {
            int[] positions = recoverPositions(node, source, lineCount);
            start = positions[0];
            end = positions[1];
        }
        if(start < 1 || end < start || end > file.getLines().size())
            throw new IllegalArgumentException("Invalid source range for " + source + ": " + start + ":" + end);
        // Token lines are one-based, and the final token's line is included.
        target.computeIfAbsent(source, key -> new BitSet()).set(start - 1, end);
    }

    private int[] recoverPositions(SourceNode node, String source, int lineCount) {
        int start = Integer.MAX_VALUE, end = -1;
        Deque<SourceNode> pending = new ArrayDeque<>();
        Set<SourceNode> visited = new HashSet<>();
        pending.add(node);
        while(!pending.isEmpty()) {
            SourceNode child = pending.removeLast();
            if(!visited.add(child)) continue;
            SourceFile file = child.getSourceFile();
            if(file != null && !path(file).equals(source)) continue;
            for(Token token: child.getTokens()) {
                if(token.getLine() > 0 && token.getLine() <= lineCount) {
                    start = Math.min(start, token.getLine());
                    end = Math.max(end, token.getLine());
                }
            }
            Token definition = child.getDefinitionToken();
            if(definition != null && definition.getLine() > 0 && definition.getLine() <= lineCount) {
                start = Math.min(start, definition.getLine());
                end = Math.max(end, definition.getLine());
            }
            pending.addAll(child.getAstChildren());
        }
        if(end < 0) throw new IllegalArgumentException("No source positions for " + node.getClass().getSimpleName() + " in " + source);
        return new int[]{start, end};
    }

    private static int count(Map<String, BitSet> lines) {
        return lines.values().stream().mapToInt(BitSet::cardinality).sum();
    }

    private int countCode(Map<String, BitSet> lines) {
        Map<String, BitSet> masks = new HashMap<>();
        codeLines.forEach((file, mask) -> masks.put(path(file), mask));
        int total = 0;
        for(Map.Entry<String, BitSet> entry: lines.entrySet()) {
            BitSet selected = (BitSet) entry.getValue().clone();
            selected.and(masks.get(entry.getKey()));
            total += selected.cardinality();
        }
        return total;
    }

    public static final class Result {
        private final int testLoc, testSloc, inclusiveLoc, inclusiveSloc;
        private final List<UnresolvedCall> unresolvedCalls;
        private final Map<String, Object> analysisWork;

        private Result(int testLoc, int testSloc, int inclusiveLoc, int inclusiveSloc, List<UnresolvedCall> unresolvedCalls) {
            this.testLoc = testLoc;
            this.testSloc = testSloc;
            this.inclusiveLoc = inclusiveLoc;
            this.inclusiveSloc = inclusiveSloc;
            this.unresolvedCalls = Collections.unmodifiableList(unresolvedCalls);
            this.analysisWork = SuiteAnalysisContext.analysisWorkSummary();
        }
        public int getTestLoc() { return testLoc; }
        public int getTestSloc() { return testSloc; }
        public int getInclusiveLoc() { return inclusiveLoc; }
        public int getInclusiveSloc() { return inclusiveSloc; }
        public int getUnresolvedCallCount() { return unresolvedCalls.size(); }
        public List<UnresolvedCall> getUnresolvedCalls() { return unresolvedCalls; }
        public String getAnalysisWorkJson() {
            return AnalysisWorkJson.MAPPER.valueToTree(List.of(analysisWork)).toString();
        }
    }

    private static final class AnalysisWorkJson {
        private static final com.fasterxml.jackson.databind.ObjectMapper MAPPER = new com.fasterxml.jackson.databind.ObjectMapper();
    }

    public static final class UnresolvedCall {
        private final String source, keyword;
        private final int line, column;
        private final Set<String> resolvedKeywords = new TreeSet<>();
        private boolean dynamic, limited, dataDriven, runtimeImportLimited;
        private List<String> dynamicOrigins;
        private String exhaustedBudgetChain;
        private KeywordCall originProducer;
        private String analysisError;

        private UnresolvedCall(String source, int line, int column, String keyword) {
            this.source = source;
            this.line = line;
            this.column = column;
            this.keyword = keyword;
        }
        public String getSource() { return source; }
        private void merge(UnresolvedCall call, String reusedTrace) {
            dynamic |= call.dynamic;
            limited |= call.limited;
            dataDriven |= call.dataDriven;
            runtimeImportLimited |= call.runtimeImportLimited;
            resolvedKeywords.addAll(call.resolvedKeywords);
            if(call.dynamicOrigins != null) addOrigins(call.dynamicOrigins);
            if(call.exhaustedBudgetChain != null)
                exhaustedBudgetChain = reusedTrace == null ? call.exhaustedBudgetChain : reusedTrace;
            if(call.originProducer != null) originProducer = call.originProducer;
            if(call.analysisError != null) analysisError = call.analysisError;
        }
        private void addAttempt(String name, boolean otherLimit, boolean importLimit) {
            if(name == null) dynamic = true;
            else resolvedKeywords.add(name);
            limited |= otherLimit || importLimit;
            if(importLimit) {
                runtimeImportLimited = true;
                addOrigins(List.of("budget_exhausted"));
            }
        }
        private void addCandidate(String name) {
            dataDriven = true;
            resolvedKeywords.add(name);
        }
        private void addOrigins(List<String> origins) {
            if(exhaustedBudgetChain == null)
                exhaustedBudgetChain = SuiteAnalysisContext.exhaustedBudgetChain();
            if(dynamicOrigins == null || dynamicOrigins.get(0).equals("budget_exhausted")) dynamicOrigins = origins;
            else if(!dynamicOrigins.equals(origins) && !origins.get(0).equals("budget_exhausted"))
                dynamicOrigins = List.of(dynamicOrigins.get(0).equals(origins.get(0)) ? origins.get(0) : "other");
        }
        public String getDynamicOrigin() {
            return runtimeImportLimited || dynamic && !limited && dynamicOrigins != null ? dynamicOrigins.get(0) : null;
        }
        public String getDynamicChain() {
            if(getDynamicOrigin() == null) return null;
            if(exhaustedBudgetChain != null && "budget_exhausted".equals(getDynamicOrigin())) return exhaustedBudgetChain;
            var origins = new ArrayList<String>();
            for(int i = 0; i < dynamicOrigins.size(); i++)
                origins.add(originJson(dynamicOrigins.get(i), i == 0 ? originProducer : null));
            String unknown = String.join(",", origins);
            return exhaustedBudgetChain == null ? "[" + unknown + "]" : "[" + unknown + "," + exhaustedBudgetChain.substring(1);
        }
        private static String originJson(String origin, KeywordCall producer) {
            String kind = switch(origin) {
                case "unsupported_evaluate", "partial_evaluate" -> "evaluate";
                case "undecidable_branch" -> "if";
                case "unknown_loop_iterable", "loop_limit" -> "for";
                case "library_return", "environment_value", "unmodelled_call", "partial_collection" -> "assignment";
                default -> "argument";
            };
            if(producer == null) return "{\"statementKind\":\"" + kind + "\",\"reason\":\"" + origin + "\"}";
            var location = producer.getRange().getStart();
            return AnalysisWorkJson.MAPPER.createObjectNode().put("statementKind", kind).put("reason", origin)
                    .put("source", producer.getSource().getAbsolutePath())
                    .put("line", location.getLine()).put("column", location.getLineOffset()).toString();
        }
        public String getResolutionReason() {
            if(analysisError != null) return "analysis_failed";
            return limited || dynamic && "budget_exhausted".equals(getDynamicOrigin()) ? "analysis_limit" : dynamic ? "dynamic_target"
                    : dataDriven ? "dynamic_data_driven" : "keyword_not_found";
        }
        public String getAnalysisError() { return analysisError; }
        public List<String> getResolvedKeywords() { return Collections.unmodifiableList(new ArrayList<>(resolvedKeywords)); }
        public int getLine() { return line; }
        public int getColumn() { return column; }
        public String getKeyword() { return keyword; }
    }
}
