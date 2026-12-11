package lu.uni.serval.ikora.core.builder;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.nio.file.Path;
import java.nio.file.Files;
import com.fasterxml.jackson.databind.JsonNode;
import lu.uni.serval.ikora.core.BuildConfiguration;
import lu.uni.serval.ikora.core.parser.*;
import lu.uni.serval.ikora.core.analytics.resolver.*;
import lu.uni.serval.ikora.core.model.*;
import lu.uni.serval.ikora.core.libraries.builtin.keywords.*;
import lu.uni.serval.ikora.core.libraries.SignatureKeyword;
import lu.uni.serval.ikora.core.utils.Ast;

/** Discover metadata without treating every possible runtime import as already executed. */
public final class RuntimeLibraryImports {
    private final Map<List<Object>, Library> sites = new LinkedHashMap<>();
    private final Set<SourceFile> resourceSites = new LinkedHashSet<>();
    private final Map<Step, Boolean> importFreeBlocks = new ConcurrentHashMap<>();
    private final Map<TestCase, Boolean> importFreeTests = new ConcurrentHashMap<>();
    private record ImportProofKey(SourceFile suite, UserKeyword keyword) {}
    private record FixedImportEffects(VisibleImports imports, boolean fixedScalarEffects, KeywordCall scopedResource) {}
    public record ScalarImportEffect(KeywordCall scopedResource) {}
    private static final ScalarImportEffect NO_SCOPED_OPERAND = new ScalarImportEffect(null);
    private final Map<ImportProofKey, Optional<FixedImportEffects>> fixedImports = new ConcurrentHashMap<>();
    private final ImportPathResolver paths;
    private final Map<Path, ImportSite> pythonLibraries = new LinkedHashMap<>();
    private final Set<Path> computedResources = new LinkedHashSet<>();
    private boolean hasPythonImports;
    private boolean hasPythonState;
    private boolean hasComputedResourcePath;
    private boolean discoveringComputedPaths;
    private final Set<SuiteAnalysisContext.PreservationProof> importFreeInvocations = new HashSet<>();
    private int importCalls;

    public record VisibleImports(Set<Library> libraries, Set<SourceFile> resources,
                                 Map<LibraryInfo, Map<String, String>> pythonFields) {
        public VisibleImports(Set<Library> libraries, Set<SourceFile> resources) {
            this(libraries, resources, new IdentityHashMap<>());
        }
        public static final VisibleImports EMPTY = new VisibleImports(Set.of(), Set.of());
        public static final VisibleImports LIMITED = new VisibleImports(Set.of(), Set.of());

        private boolean addsImports() { return !libraries.isEmpty() || !resources.isEmpty(); }

        private void addImports(VisibleImports other) {
            libraries.addAll(other.libraries);
            resources.addAll(other.resources);
        }
    }

    public RuntimeLibraryImports(Project project, BuildConfiguration config, LibraryResources builtins) {
        paths = new ImportPathResolver(config);
        for(SourceFile file : project.getSourceFiles()) {
            Map<String, Boolean> shadowed = new HashMap<>();
            if(!file.getSource().isInMemory()) for(var candidate : paths.runtimeResourceFiles(file, () -> hasComputedResourcePath = true))
                project.getSourceFile(candidate.toURI()).ifPresent(resourceSites::add);
            Deque<SourceNode> pending = new ArrayDeque<>(); pending.add(file);
            while(!pending.isEmpty()) {
                SourceNode node = pending.removeFirst();
                if(node instanceof KeywordCall) {
                    KeywordCall call = (KeywordCall)node;
                    String owner = Ast.getParentByType(call, KeywordDefinition.class).map(KeywordDefinition::getName).orElse("");
                    discover(file, call.getDefinitionToken(), call.getArgumentList(), config, builtins, owner, 0, shadowed);
                }
                pending.addAll(node.getAstChildren());
            }
        }
    }

    private static List<Object> site(SourceFile file, Token token) {
        return Arrays.asList(file, token.getLine(), token.getStartOffset(), token.getEndOffset());
    }

    private void discover(SourceFile file, Token token, List<Argument> args, BuildConfiguration config,
                          LibraryResources builtins, String owner, int depth, Map<String, Boolean> shadowed) {
        if(depth > 32) return;
        String name = ValueResolver.getGenericVariableName(token.getText());
        boolean qualified = name.startsWith("builtin.");
        if(qualified) name = name.substring(8);
        if(name.equals("importlibrary")) {
            if(args.isEmpty()) return;
            if(!qualified && shadowed.computeIfAbsent(token.getText(), ignored -> !file.findUserKeyword("", token).isEmpty())) return;
            NodeList<Value> arguments = new NodeList<>();
            for(int i = 1; i < args.size(); i++) {
                Token original = args.get(i).getDefinitionToken();
                String text = lu.uni.serval.ikora.core.analytics.resolver.InvocationArguments.text(args.get(i).getDefinition());
                arguments.add(ValueParser.parseValue(original.replace(original.getStartOffset(), original.getEndOffset(), text)));
            }
            Token path = args.get(0).getDefinitionToken().copy();
            String computed = ImportPathResolver.computedImportArgument(args.get(0), file);
            if(computed != null) path = path.replace(path.getStartOffset(), path.getEndOffset(), computed);
            ImportSite library = new ImportSite(file, token.copy(), path, arguments, owner);
            library.computedPath = computed != null;
            ImportPathResolver.resolveLibraryImport(library, config);
            sites.putIfAbsent(site(file, token), library);
            return;
        }
        Keyword wrapper = builtins.findKeyword(Library.BUILTIN, Token.fromString(name)).orElse(null);
        if(!(wrapper instanceof RunKeywordIf) && !unconditionalWrapper(wrapper)
                && !(wrapper instanceof RunKeywordUnless) && !(wrapper instanceof RunKeywordAndReturnIf)) return;
        if(!qualified && shadowed.computeIfAbsent(token.getText(), ignored -> !file.findUserKeyword("", token).isEmpty())) return;
        if(wrapper instanceof RunKeywordIf) {
            int start = 1;
            while(start < args.size()) {
                int end = start + 1;
                while(end < args.size() && !Set.of("ELSE", "ELSE IF").contains(args.get(end).getName())) end++;
                discover(file, args.get(start).getDefinitionToken(), args.subList(start + 1, end), config, builtins, owner, depth + 1, shadowed);
                if(end == args.size()) break;
                start = end + (args.get(end).getName().equals("ELSE IF") ? 2 : 1);
            }
            return;
        }
        if(wrapper instanceof RunKeywords) {
            for(List<Argument> segment : lu.uni.serval.ikora.core.analytics.resolver.InvocationArguments.splitRunKeywords(args))
                if(!segment.isEmpty()) discover(file,segment.get(0).getDefinitionToken(),segment.subList(1,segment.size()),config,builtins,owner,depth+1,shadowed);
        } else for(int i = 0; i < wrapper.getArgumentTypes().size() && i < args.size(); i++)
            if(wrapper.getArgumentTypes().get(i) instanceof lu.uni.serval.ikora.core.types.KeywordType) {
                discover(file, args.get(i).getDefinitionToken(), args.subList(i + 1, args.size()), config, builtins, owner, depth + 1, shadowed);
                return;
            }
    }

    public static boolean unconditionalWrapper(Keyword keyword) {
        return keyword instanceof RunKeyword || keyword instanceof RunKeywords || keyword instanceof RunKeywordAndReturn
                || keyword instanceof RunKeywordAndReturnStatus || keyword instanceof RunKeywordAndIgnoreError
                || keyword instanceof RunKeywordAndContinueOnFailure
                || keyword instanceof RunKeywordAndExpectError
                || keyword instanceof WaitUntilKeywordSucceeds;
    }

    public Collection<Library> libraries() {
        List<Library> libraries = new ArrayList<>();
        for(Library library : sites.values()) {
            ImportSite site = (ImportSite) library;
            if(site.computedPaths.isEmpty()) libraries.add(site);
            else libraries.addAll(site.computedPaths.values());
        }
        libraries.addAll(pythonLibraries.values());
        return libraries;
    }
    boolean needsContextualDiscovery() {
        return hasComputedResourcePath || hasPythonImports || sites.values().stream().anyMatch(library -> library.getResolvedName() == null);
    }

    void registerPythonImports(LibraryInfo metadata) {
        for(var keyword : metadata.getKeywords()) {
            if(keyword instanceof SignatureKeyword signature && signature.getRuntimeLibraryImport() != null) {
                hasPythonImports = true;
                hasPythonState |= signature.getRuntimeLibraryImport().path("kind").asText().equals("set_field");
            }
        }
    }

    Set<Path> computedResources() { return Collections.unmodifiableSet(computedResources); }

    void registerComputedResources(Project project) {
        for(Path path : computedResources) project.getSourceFile(path.toUri()).ifPresent(resourceSites::add);
    }

    void discoverComputedPaths(Project project) {
        discoveringComputedPaths = true;
        try {
            for(TestCase test : project.getTestCases()) try(var context = SuiteAnalysisContext.forTest(test);
                var progress = SuiteAnalysisContext.progress(SuiteAnalysisContext.snapshot(), "import_discovery")) {
                importFreeInvocations.clear();
                importCalls = 0;
                var result = new VisibleImports(new LinkedHashSet<>(), new LinkedHashSet<>());
                Set<UserKeyword> active = new HashSet<>();
                Settings settings = test.getSourceFile().getSettings();
                effects(settings.getSuiteSetup(), result, active);
                effects(test.getSetup().orElse(settings.getTestSetup()), result, active);
                effectsOfSteps(test.getSteps(), result, active);
                effects(test.getTearDown().orElse(settings.getTestTeardown()), result, active);
                progress.completed();
            }
        } finally {
            discoveringComputedPaths = false;
            importFreeInvocations.clear();
            fixedImports.clear();
        }
    }
    public boolean isEmpty() { return sites.isEmpty() && resourceSites.isEmpty() && pythonLibraries.isEmpty(); }
    public Collection<SourceFile> resources() { return Collections.unmodifiableSet(resourceSites); }
    public static String owner(Library library) { return library instanceof ImportSite ? ((ImportSite)library).owner : null; }

    public VisibleImports before(KeywordCall call) {
        if(SuiteAnalysisContext.current() == null || SuiteAnalysisContext.analysisBudgetExhausted()) return VisibleImports.EMPTY;
        return SuiteAnalysisContext.runtimeImports(call, () -> {
            VisibleImports result = new VisibleImports(new LinkedHashSet<>(), new LinkedHashSet<>());
            collectBefore(call, SuiteAnalysisContext.snapshot(), result, new HashSet<>());
            return new VisibleImports(Set.copyOf(result.libraries), Set.copyOf(result.resources));
        });
    }

    private void collectBefore(KeywordCall target, SuiteAnalysisContext.Snapshot frame, VisibleImports result, Set<UserKeyword> active) {
        try(var context = SuiteAnalysisContext.restore(frame)) {
            if(frame.getParent() != null) {
                if(hasPythonState || discoveringComputedPaths)
                    collectBefore(frame.getInvocation(), frame.getParent(), result, active);
                else result.addImports(SuiteAnalysisContext.runtimeImportEntry(frame, () -> {
                    var inherited = new VisibleImports(new LinkedHashSet<>(), new LinkedHashSet<>());
                    collectBefore(frame.getInvocation(), frame.getParent(), inherited, active);
                    return new VisibleImports(Set.copyOf(inherited.libraries), Set.copyOf(inherited.resources));
                }));
            }
            KeywordDefinition owner = Ast.getParentByType(target, KeywordDefinition.class).orElse(frame.getOwner());
            if(owner instanceof TestCase) {
                SourceFile suite = SuiteAnalysisContext.current();
                TestProcessing suiteSetup = suite.getSettings().getSuiteSetup();
                if(contains(suiteSetup, target)) return;
                effects(suiteSetup, result, active);
                TestProcessing setup = ((TestCase)owner).getSetup().orElse(suite.getSettings().getTestSetup());
                if(contains(setup, target)) return;
                effects(setup, result, active);
            } else if(owner instanceof UserKeyword) {
                TestProcessing setup = ((UserKeyword)owner).getSetup().orElse(null);
                if(contains(setup, target)) return;
                effects(setup, result, active);
            }
            if(owner != null) collectStepsBefore(owner.getSteps(), target, result, active);
        }
    }

    private void collectStepsBefore(List<Step> steps, KeywordCall target, VisibleImports result, Set<UserKeyword> active) {
        for(Step step : steps) {
            if(SuiteAnalysisContext.analysisBudgetExhausted()) return;
            if(contains(step, target)) {
                if(step instanceof ControlBlock block) {
                    if(block.getKind() == ControlBlock.Kind.IF || block.getKind() == ControlBlock.Kind.TRY) {
                        ControlBlock arm = block.getSteps().stream().filter(RuntimeLibraryImports::separateArm)
                                .filter(child -> contains(child, target)).map(ControlBlock.class::cast).findFirst().orElse(null);
                        List<Step> body = primaryBody(block);
                        if(block.getKind() == ControlBlock.Kind.TRY && arm != null) {
                            if(arm.getKind() == ControlBlock.Kind.ELSE) effectsOfSteps(body, result, active);
                            else result.pythonFields.clear();
                        }
                        // Reaching the target establishes which arm runs, even when its condition is unknown.
                        collectStepsBefore(arm == null ? body : arm.getSteps(), target, result, active);
                    } else if(block.getKind() == ControlBlock.Kind.GROUP || block.getKind() == ControlBlock.Kind.FOR
                            || block.getKind() == ControlBlock.Kind.WHILE) {
                        if(block.getKind() != ControlBlock.Kind.GROUP) result.pythonFields.clear();
                        collectStepsBefore(block.getSteps(), target, result, active);
                    }
                } else step.getKeywordCall().ifPresent(call -> collectNestedBefore(call, target, result, active));
                return;
            }
            if(isExit(step)) return;
            // A completed block with no possible import needs no control-flow replay here.
            if(!hasPythonState && step instanceof ControlBlock && resourceSites.isEmpty()
                    && importFreeBlocks.computeIfAbsent(step, RuntimeLibraryImports::hasNoPossibleImport)) continue;
            if(hasPythonState) {
                if(effects(step, result, active) != Exit.NEXT) result.pythonFields.clear();
                continue;
            }
            VisibleImports completed = SuiteAnalysisContext.runtimeImportEffects(step, () -> {
                VisibleImports imported = new VisibleImports(new LinkedHashSet<>(), new LinkedHashSet<>());
                effects(step, imported, active);
                if(imported.libraries.isEmpty() && imported.resources.isEmpty()) return VisibleImports.EMPTY;
                return new VisibleImports(Set.copyOf(imported.libraries), Set.copyOf(imported.resources));
            });
            result.libraries.addAll(completed.libraries);
            result.resources.addAll(completed.resources);
        }
    }

    public boolean provenImportFreeTest() {
        if(hasPythonState || discoveringComputedPaths) return false;
        var frame = SuiteAnalysisContext.snapshot();
        if(frame == null) return false;
        while(frame.getParent() != null) frame = frame.getParent();
        if(!(frame.getOwner() instanceof TestCase test) || !test.getProject().hasCompleteKeywordLinks()
                || test.getProject().hasSuiteInitializers()) return false;
        return importFreeTests.computeIfAbsent(test, RuntimeLibraryImports::hasNoPossibleImport);
    }

    private static boolean hasNoPossibleImport(SourceNode entry) {
        // Use static links from all importing suites. Without runtime resources only a user
        // keyword, an import, or a nested/dynamic invocation can add Robot import effects.
        try(var context = SuiteAnalysisContext.restore(null)) {
            Deque<SourceNode> pending = new ArrayDeque<>();
            Set<SourceNode> seen = Collections.newSetFromMap(new IdentityHashMap<>());
            pending.add(entry);
            if(entry instanceof TestCase test) {
                var settings = test.getSourceFile().getSettings();
                for(var fixture : Arrays.asList(settings.getSuiteSetup(),
                        test.getSetup().orElse(settings.getTestSetup()), test.getTearDown().orElse(settings.getTestTeardown())))
                    if(fixture != null) pending.add(fixture);
            }
            while(!pending.isEmpty()) {
                SourceNode node = pending.removeFirst();
                if(!seen.add(node)) continue;
                if(seen.size() > 2048) return false;
                if(node instanceof KeywordCall call) {
                    if(ValueResolver.hasVariable(call.getDefinitionToken())) return false;
                    var targets = call.getAllPotentialKeywords(Link.Import.STATIC);
                    if(targets.isEmpty() || targets.stream().anyMatch(target -> target instanceof ImportLibrary || target instanceof ImportResource
                            || target instanceof SignatureKeyword signature && signature.getRuntimeLibraryImport() != null)) return false;
                    for(Keyword target : targets) if(target instanceof UserKeyword user) {
                        pending.add(user);
                        user.getSetup().ifPresent(pending::add);
                        user.getTearDown().ifPresent(pending::add);
                    }
                }
                pending.addAll(node.getAstChildren());
            }
            return true;
        }
    }

    private void collectNestedBefore(KeywordCall call, KeywordCall target, VisibleImports result, Set<UserKeyword> active) {
        if(call == target) return;
        boolean sequential = call.getKeyword().orElse(null) instanceof RunKeywords;
        for(Argument argument : call.getArgumentList()) if(argument.getDefinition() instanceof KeywordCall nested) {
            if(contains(nested, target)) {
                collectNestedBefore(nested, target, result, active);
                return;
            }
            if(sequential) effects(nested, result, active);
        }
    }

    private static boolean separateArm(Step step) {
        if(!(step instanceof ControlBlock block)) return false;
        return switch(block.getKind()) {
            case ELSE_IF, ELSE, EXCEPT, FINALLY -> true;
            default -> false;
        };
    }

    private static List<Step> primaryBody(ControlBlock block) {
        return block.getSteps().stream().takeWhile(child -> !separateArm(child)).toList();
    }

    private enum Exit {
        NEXT, RETURN, FAILURE, STOP, BREAK, CONTINUE, UNKNOWN
    }

    private Exit effects(SourceNode node, VisibleImports result, Set<UserKeyword> active) {
        if(SuiteAnalysisContext.analysisBudgetExhausted()) return Exit.UNKNOWN;
        if(node instanceof TestProcessing fixture) return effects(fixture.getCall().orElse(null), result, active);
        if(node instanceof ControlBlock block) return blockEffects(block, result, active);
        KeywordCall call = node instanceof Step step ? step.getKeywordCall().orElse(null) : null;
        if(call == null) return Exit.NEXT;
        Keyword keyword = call.getKeyword().orElse(null);
        if(keyword instanceof SignatureKeyword signature && signature.getRuntimeLibraryImport() != null) {
            if(discoveringComputedPaths) importCalls++;
            applyPythonImport(call, signature, result);
        } else if(keyword instanceof ImportLibrary) {
            if(discoveringComputedPaths) importCalls++;
            ImportSite library = (ImportSite) sites.get(site(call.getSourceFile(), call.getDefinitionToken()));
            if(library != null && library.getResolvedName() == null && !call.getArgumentList().isEmpty()) {
                String path = paths.runtimeLibraryPath(expandImportArgument(call), call.getSourceFile());
                if(path != null && discoveringComputedPaths && library.computedPaths.size() < 16)
                    library.computedPaths.computeIfAbsent(path, library::withPath);
                library = path == null ? null : library.computedPaths.get(path);
            }
            if(library != null && library.computedPath && !call.getArgumentList().isEmpty()) {
                String path = paths.runtimeLibraryPath(expandImportArgument(call), call.getSourceFile());
                if(!Objects.equals(library.getResolvedName(), path)) return Exit.NEXT;
            }
            if(library != null && library.getResolvedName() != null) {
                if(!library.hasContextualAlias()) result.libraries.add(library);
                else {
                    String alias = StaticScalarValues.expandImport(call, library.getDeclaredAlias());
                    if(alias != null && !alias.isBlank()) result.libraries.add(library.withAlias(alias));
                }
            }
        } else if(keyword instanceof ImportResource && !call.getArgumentList().isEmpty()) {
            applyResourceImport(call, expandImportArgument(call), result);
        } else if(keyword instanceof UserKeyword user && active.size() < 32 && active.add(user)) {
            if(!hasPythonState && StaticScalarValues.staticHelperEffect(user, SuiteAnalysisContext.current())
                    == Project.StaticEffect.READ_ONLY) {
                active.remove(user);
                return SuiteAnalysisContext.applyEffectSummary(user, call, AnalysisBudgetTrace.Phase.RUNTIME_IMPORTS)
                        ? Exit.NEXT : Exit.UNKNOWN;
            }
            var fixed = fixedImports(user, SuiteAnalysisContext.current(), new HashSet<>());
            if(fixed != null && (fixed.scopedResource == null || call.getArgumentList().isEmpty())) {
                active.remove(user);
                result.addImports(fixed.imports);
                if(discoveringComputedPaths && fixed.imports.addsImports()) importCalls++;
                if(fixed.scopedResource != null) try(var context = SuiteAnalysisContext.forCall(call, user)) {
                    var imported = fixed.scopedResource;
                    applyResourceImport(imported, StaticScalarValues.expandScopedImport(
                            resourceOperand(imported), imported.getSourceFile()), result);
                }
                return Exit.NEXT;
            }
            if(!SuiteAnalysisContext.chargeAnalysis(16, call, AnalysisBudgetTrace.Phase.RUNTIME_IMPORTS)) {
                active.remove(user);
                return Exit.UNKNOWN;
            }
            try(var context = SuiteAnalysisContext.forCall(call, user)) {
                var frame = SuiteAnalysisContext.snapshot();
                if(!hasPythonState && frame != null && frame.countedLoopSummary() != null) return Exit.NEXT;
                var proof = discoveringComputedPaths && !hasPythonImports && frame != null
                        ? frame.preservationProof(active) : null;
                if(proof != null && importFreeInvocations.contains(proof)) return Exit.NEXT;
                int callsBefore = importCalls;
                Exit outcome = effects(user.getSetup().orElse(null), result, active);
                if(outcome == Exit.NEXT) outcome = effectsOfSteps(user.getSteps(), result, active);
                Exit cleanup = effects(user.getTearDown().orElse(null), result, active);
                if(cleanup == Exit.FAILURE || cleanup == Exit.STOP) return cleanup;
                if(outcome == Exit.FAILURE || outcome == Exit.STOP) return outcome;
                if(proof != null && importCalls == callsBefore && frame.canReusePreservationProof()
                        && !SuiteAnalysisContext.analysisBudgetExhausted() && importFreeInvocations.size() < 4096)
                    importFreeInvocations.add(proof);
            } finally { active.remove(user); }
        } else if(keyword instanceof RunKeywordIf || keyword instanceof RunKeywordUnless) {
            var selected = StaticScalarValues.knownConditionalWrapperCalls(call, keyword instanceof RunKeywordUnless);
            if(selected.isEmpty()) return unknownTransfer(call, true, result);
            return effectsOfSteps(selected.get(), result, active);
        } else if(keyword instanceof ReturnFromKeywordIf || keyword instanceof RunKeywordAndReturnIf
                || keyword instanceof ExitForLoopIf || keyword instanceof ContinueForLoopIf) {
            Boolean selected = StaticScalarValues.knownFirstCondition(call);
            if(selected == null) return Exit.UNKNOWN;
            if(!selected) return Exit.NEXT;
            if(keyword instanceof ExitForLoopIf) return Exit.BREAK;
            if(keyword instanceof ContinueForLoopIf) return Exit.CONTINUE;
            Exit nested = nestedEffects(call, result, active);
            return nested == Exit.NEXT ? Exit.RETURN : nested;
        } else if(unconditionalWrapper(keyword)) {
            Exit nested = nestedEffects(call, result, active);
            if(keyword instanceof RunKeywordAndExpectError)
                return expectedFailure(call, nested);
            if(nested == Exit.FAILURE && (keyword instanceof RunKeywordAndIgnoreError
                    || keyword instanceof RunKeywordAndReturnStatus || keyword instanceof RunKeywordAndContinueOnFailure))
                return Exit.NEXT;
            return nested == Exit.NEXT && keyword instanceof RunKeywordAndReturn ? Exit.RETURN : nested;
        } else if(keyword instanceof ReturnFromKeyword) {
            return Exit.RETURN;
        } else if(keyword instanceof ExitForLoop) {
            return Exit.BREAK;
        } else if(keyword instanceof ContinueForLoop) {
            return Exit.CONTINUE;
        } else if(keyword instanceof Fail) {
            return Exit.FAILURE;
        } else if(keyword instanceof FatalError || keyword instanceof BuiltInCompatibilityKeywords.Skip) {
            return Exit.STOP;
        } else if(keyword instanceof SignatureKeyword signature && signature.getLiteralReturn() == null
                && signature.getImportLiteralReturn() == null) {
            result.pythonFields.remove(signature.getLibrary());
        } else if(keyword == null || keyword instanceof CallMethod) {
            result.pythonFields.clear();
        }
        return Exit.NEXT;
    }

    // Compose fixed imports before constructing invocation frames. Repeated
    // calls contribute the same imports once, in first-import order.
    public ScalarImportEffect fixedScalarImportEffect(UserKeyword user) {
        if(isEmpty() && !hasComputedResourcePath) return null;
        var fixed = fixedImports(user, SuiteAnalysisContext.current(), new HashSet<>());
        if(fixed == null || !fixed.fixedScalarEffects) return null;
        if(fixed.scopedResource != null) return new ScalarImportEffect(fixed.scopedResource);
        return fixed.imports.addsImports() ? NO_SCOPED_OPERAND : null;
    }

    private FixedImportEffects fixedImports(UserKeyword user, SourceFile suite, Set<UserKeyword> active) {
        var key = new ImportProofKey(suite, user);
        var known = fixedImports.get(key);
        if(known != null) return known.orElse(null);
        if(active.size() >= 32 || !active.add(user)) return null;
        var imports = new VisibleImports(new LinkedHashSet<>(), new LinkedHashSet<>());
        Set<KeywordCall> scoped = new LinkedHashSet<>();
        boolean fixed;
        try {
            fixed = user.getSetup().isEmpty() && user.getTearDown().isEmpty()
                    && user.getSteps().stream().allMatch(step -> collectFixedImports(step, suite, active, imports, scoped));
        } finally {
            active.remove(user);
        }
        boolean scalar = fixed && user.getArguments().isEmpty()
                && user.getSteps().stream().allMatch(step -> hasFixedScalarEffects(step, suite, active));
        if(!scoped.isEmpty() && (!scalar || imports.addsImports())) fixed = false;
        FixedImportEffects result = !fixed ? null : new FixedImportEffects(imports.addsImports()
                ? new VisibleImports(Collections.unmodifiableSet(imports.libraries), Collections.unmodifiableSet(imports.resources))
                : VisibleImports.EMPTY, scalar, scoped.stream().findFirst().orElse(null));
        fixedImports.putIfAbsent(key, Optional.ofNullable(result));
        return result;
    }

    private boolean hasFixedScalarEffects(Step step, SourceFile suite, Set<UserKeyword> active) {
        if(!(step instanceof KeywordCall call)) return false;
        Keyword target = call.resolveStableCandidate(suite, call.getName()).orElse(null);
        if(target instanceof ImportResource) return fixedPathOperand(call) != null || scopedPathOperand(call);
        if(target instanceof ImportLibrary) return fixedPathOperand(call) != null;
        if(target instanceof RunKeyword && call.getArgumentList().size() == 1
                && call.getArgumentList().get(0).getDefinition() instanceof KeywordCall nested)
            return hasFixedScalarEffects(nested, suite, active);
        if(!call.getArgumentList().isEmpty()) return false;
        if(target instanceof NoOperation) return true;
        if(!(target instanceof UserKeyword child)) return false;
        var result = fixedImports(child, suite, active);
        return result != null && result.fixedScalarEffects;
    }

    private boolean collectFixedImports(Step step, SourceFile suite, Set<UserKeyword> active,
                                        VisibleImports imports, Set<KeywordCall> scoped) {
        if(step instanceof ControlBlock block) {
            if(block.getKind() == ControlBlock.Kind.VAR) return true;
            if(block.getKind() == ControlBlock.Kind.GROUP)
                return block.getSteps().stream().allMatch(child -> collectFixedImports(child, suite, active, imports, scoped));
            if(hasPythonState) return false;
            var conditional = new VisibleImports(new LinkedHashSet<>(), new LinkedHashSet<>());
            Set<KeywordCall> conditionalScoped = new LinkedHashSet<>();
            return switch(block.getKind()) {
                case IF, ELSE_IF, ELSE, FOR, WHILE ->
                        block.getSteps().stream().allMatch(child -> collectFixedImports(child, suite, active, conditional, conditionalScoped))
                                && !conditional.addsImports() && conditionalScoped.isEmpty();
                default -> false;
            };
        }
        KeywordCall call = step.getKeywordCall().orElse(null);
        if(call == null) return false;
        Keyword target = call.resolveStableCandidate(suite, call.getName()).orElse(null);
        if(target instanceof UserKeyword child) {
            var imported = fixedImports(child, suite, active);
            if(imported == null) return false;
            imports.addImports(imported.imports);
            if(imported.scopedResource != null) scoped.add(imported.scopedResource);
            return scoped.size() <= 1;
        }
        if(target instanceof ImportResource) {
            var path = fixedPathOperand(call);
            if(path == null) {
                if(!scopedPathOperand(call)) return false;
                scoped.add(call);
                return scoped.size() <= 1;
            }
            var file = paths.runtimeResourcePath(path, call.getSourceFile());
            var resource = file == null ? null : call.getProject().getSourceFile(file.toURI()).orElse(null);
            if(!resourceSites.contains(resource)) return false;
            imports.resources.add(resource);
            return true;
        }
        if(target instanceof ImportLibrary) {
            var library = (ImportSite) sites.get(site(call.getSourceFile(), call.getDefinitionToken()));
            if(library == null || library.getResolvedName() == null || library.computedPath || library.hasContextualAlias())
                return false;
            imports.libraries.add(library);
            return true;
        }
        if(unconditionalWrapper(target) && !(target instanceof RunKeywordAndExpectError || target instanceof RunKeywordAndReturn))
            return call.getArgumentList().stream().filter(argument -> argument.getDefinition() instanceof KeywordCall)
                    .allMatch(argument -> collectFixedImports((KeywordCall)argument.getDefinition(), suite, active, imports, scoped));
        return target instanceof NoOperation || target instanceof SetVariable || target instanceof Evaluate
                || target instanceof Log || target instanceof LogToConsole || target instanceof Comment
                || target instanceof ShouldBeEqual || target instanceof ShouldContain || target instanceof GetLength
                || target instanceof GetTime || target instanceof Sleep || target instanceof ConvertToInteger
                || target instanceof Catenate || target instanceof CreateList || target instanceof CreateDictionary
                || !hasPythonState && target instanceof SignatureKeyword signature && signature.getRuntimeLibraryImport() == null;
    }

    private static String fixedPathOperand(KeywordCall call) {
        if(call.getArgumentList().size() != 1) return null;
        String path = resourceOperand(call);
        var source = call.getSourceFile();
        if(path.indexOf('\\') >= 0) return null;
        // Robot substitutes CURDIR in the source before execution.
        String prefix = "${CURDIR}/";
        if(path.startsWith(prefix) && !source.getSource().isInMemory())
            path = source.getSource().asFile().getAbsoluteFile().getParent() + "/" + path.substring(prefix.length());
        return ValueResolver.hasVariable(Token.fromString(path)) || path.contains("%{") ? null : path;
    }

    private static final java.util.regex.Pattern SCOPED_PATH = java.util.regex.Pattern.compile(
            "\\$\\{[A-Za-z_][\\w -]*}(?:\\[(?:[\\w .-]+|\\$\\{[A-Za-z_][\\w -]*})]){0,3}");

    private static boolean scopedPathOperand(KeywordCall call) {
        return call.getArgumentList().size() == 1 && SCOPED_PATH.matcher(resourceOperand(call)).matches();
    }

    private static String resourceOperand(KeywordCall call) {
        return InvocationArguments.text(call.getArgumentList().get(0).getDefinition());
    }

    private void applyResourceImport(KeywordCall call, String path, VisibleImports result) {
        if(discoveringComputedPaths) importCalls++;
        var file = paths.runtimeResourcePath(path, call.getSourceFile());
        if(file == null) return;
        var resource = call.getProject().getSourceFile(file.toURI());
        if(discoveringComputedPaths && resource.filter(resourceSites::contains).isEmpty())
            addComputedResource(call.getProject(), file.toPath());
        resource.ifPresent(result.resources::add);
    }

    private static Exit expectedFailure(KeywordCall call, Exit nested) {
        var args = call.getArgumentList();
        if(args.size() < 2 || !(args.get(1).getDefinition() instanceof KeywordCall child)) return nested;
        if(nested == Exit.NEXT && child.getKeyword().orElse(null) instanceof NoOperation) return Exit.FAILURE;
        if(nested != Exit.FAILURE) return nested;
        String expected = expandArgument(call, args.get(0));
        String actual = failMessage(child);
        if(expected == null || actual == null) return Exit.UNKNOWN;
        if(expected.startsWith("EQUALS:")) return actual.equals(expected.substring(7).stripLeading()) ? Exit.NEXT : Exit.FAILURE;
        if(expected.startsWith("STARTS:")) return actual.startsWith(expected.substring(7).stripLeading()) ? Exit.NEXT : Exit.FAILURE;
        if(expected.startsWith("REGEXP:") || expected.contains("[")) return Exit.UNKNOWN;
        String glob = expected.startsWith("GLOB:") ? expected.substring(5).stripLeading() : expected;
        return org.apache.commons.io.FilenameUtils.wildcardMatch(actual, glob) ? Exit.NEXT : Exit.FAILURE;
    }

    private static String failMessage(KeywordCall call) {
        return call.getKeyword().orElse(null) instanceof Fail && !call.getArgumentList().isEmpty()
                ? expandArgument(call, call.getArgumentList().get(0)) : null;
    }

    private static String expandArgument(KeywordCall call, Argument argument) {
        return CallResolver.expandInvocationValue(call, InvocationArguments.text(argument.getDefinition()));
    }

    private static String expandImportArgument(KeywordCall call) {
        return StaticScalarValues.expandImport(call, InvocationArguments.text(call.getArgumentList().get(0).getDefinition()));
    }

    private void applyPythonImport(KeywordCall call, SignatureKeyword signature, VisibleImports result) {
        JsonNode effect = signature.getRuntimeLibraryImport();
        var project = call.getProject();
        if(project.getRootFolder().isInMemory()) return;
        Path root = project.getRootFolder().asFile().toPath().toAbsolutePath().normalize();
        try {
            Path origin = Path.of(effect.path("origin").asText()).normalize();
            if(!origin.startsWith(root)) return;
            List<String> parameters = new ArrayList<>();
            effect.path("parameters").forEach(value -> parameters.add(value.asText()));
            Set<String> namedOnly = new HashSet<>();
            effect.path("namedOnly").forEach(value -> namedOnly.add(value.asText()));
            Map<String, String> fields = result.pythonFields.getOrDefault(signature.getLibrary(), Map.of());
            String kind = effect.path("kind").asText();
            String field = effect.path("field").asText();
            Map<String, String> inputs = InvocationArguments.bindPythonImport(call, parameters, namedOnly);
            String target = inputs == null ? null : pythonImportArgument(effect, inputs, parameters, fields);
            if(kind.equals("set_field")) {
                var values = result.pythonFields.computeIfAbsent(signature.getLibrary(), ignored -> new HashMap<>());
                if(target == null) values.remove(field);
                else values.put(field, target);
                return;
            }
            if(target == null) return;
            JsonNode condition = effect.path("condition");
            if(condition.isArray()) {
                String value = importPath(condition.path(1), inputs, fields);
                String suffix = importPath(condition.path(2), inputs, fields);
                if(!condition.path(0).asText().equals("endswith") || value == null || suffix == null || !value.endsWith(suffix)) return;
            }
            Path path = Path.of(target).normalize();
            if(!path.isAbsolute()) return;
            if(!path.startsWith(root)) return;
            if(kind.equals("import_resource")) {
                if(target.toLowerCase(Locale.ROOT).endsWith(".resource")) addComputedResource(project, path);
                if(computedResources.contains(path)) project.getSourceFile(path.toUri()).ifPresent(result.resources::add);
                return;
            }
            if(!kind.equals("import_library")) return;
            if(discoveringComputedPaths && pythonLibraries.size() < 64 && target.toLowerCase(Locale.ROOT).endsWith(".py")
                    && Files.isRegularFile(path) && path.toRealPath().startsWith(root.toRealPath())) {
                pythonLibraries.computeIfAbsent(path, key -> new ImportSite(call.getSourceFile(), call.getDefinitionToken(),
                        Token.fromString(key.toString()), new NodeList<>(), ""));
            }
            ImportSite library = pythonLibraries.get(path);
            if(library != null) result.libraries.add(library);
        } catch(java.io.IOException | java.nio.file.InvalidPathException ignored) {
            // An unknown or inaccessible path does not establish an import.
            if(effect.path("kind").asText().equals("set_field")) result.pythonFields.remove(signature.getLibrary());
        }
    }

    private void addComputedResource(Project project, Path path) {
        if(!discoveringComputedPaths || computedResources.size() >= 64 || computedResources.contains(path)
                || project.getRootFolder().isInMemory()) return;
        String name = path.getFileName().toString().toLowerCase(Locale.ROOT);
        if(!name.endsWith(".resource") && !name.endsWith(".robot")) return;
        try {
            Path root = project.getRootFolder().asFile().toPath().toRealPath();
            if(Files.isRegularFile(path) && path.toRealPath().startsWith(root)) computedResources.add(path);
        } catch(java.io.IOException ignored) {
            // Unavailable paths do not establish an import.
        }
    }

    private static String pythonImportArgument(JsonNode effect, Map<String, String> inputs, List<String> parameters,
                                               Map<String, String> fields) throws java.io.IOException {
        for(String parameter : parameters) {
            if(inputs.containsKey(parameter)) continue;
            String value = importPath(effect.path("defaults").path(parameter), inputs, fields);
            if(value == null) return null;
            inputs.put(parameter, value);
        }
        return importPath(effect.path("path"), inputs, fields);
    }

    private static String importPath(JsonNode expression, Map<String, String> inputs, Map<String, String> fields) throws java.io.IOException {
        if(!expression.isArray()) return null;
        String operation = expression.path(0).asText();
        if(operation.equals("text")) return expression.path(1).asText();
        if(operation.equals("arg")) return inputs.get(expression.path(1).asText());
        if(operation.equals("field")) return fields.get(expression.path(1).asText());
        String base = importPath(expression.path(1), inputs, fields);
        if(base == null) return null;
        if(operation.equals("absolute")) return Path.of(base).isAbsolute() ? Path.of(base).toRealPath().toString() : null;
        if(operation.equals("normalize")) return Path.of(base).normalize().toString();
        String component = importPath(expression.path(2), inputs, fields);
        if(component == null) return null;
        return operation.equals("join") ? Path.of(base).resolve(component).toString()
                : operation.equals("concat") ? base + component : null;
    }

    private Exit handledTryEffects(ControlBlock block, List<Step> body, VisibleImports result, Set<UserKeyword> active) {
        KeywordCall failure = null;
        for(Step step : body) {
            KeywordCall call = step.getKeywordCall().orElse(null);
            Keyword keyword = call == null ? null : call.getKeyword().orElse(null);
            if(keyword instanceof NoOperation) continue;
            if(keyword instanceof Fail) failure = call;
            break;
        }
        if(failure == null) return unknownTransfer(block, false, result);
        String message = failMessage(failure);
        for(Step child : block.getSteps()) if(child instanceof ControlBlock arm && arm.getKind() == ControlBlock.Kind.EXCEPT) {
            if(arm.getArgumentList().isEmpty()) return effectsOfSteps(arm.getSteps(), result, active);
            if(message == null) return Exit.UNKNOWN;
            List<String> patterns = new ArrayList<>();
            for(Argument argument : arm.getArgumentList()) {
                String pattern = InvocationArguments.text(argument.getDefinition());
                if(pattern.startsWith("type=") || ValueResolver.hasVariable(Token.fromString(pattern))) return Exit.UNKNOWN;
                patterns.add(pattern);
            }
            if(patterns.contains(message)) return effectsOfSteps(arm.getSteps(), result, active);
        }
        return Exit.FAILURE;
    }

    private Exit blockEffects(ControlBlock block, VisibleImports result, Set<UserKeyword> active) {
        switch(block.getKind()) {
            case RETURN: return Exit.RETURN;
            case BREAK: return Exit.BREAK;
            case CONTINUE: return Exit.CONTINUE;
            case GROUP: return effectsOfSteps(block.getSteps(), result, active);
            case IF: {
                var body = StaticScalarValues.knownIfBranch(block);
                return body.isPresent() ? effectsOfSteps(body.get(), result, active) : unknownTransfer(block, true, result);
            }
            case TRY: {
                boolean handled = block.getSteps().stream().anyMatch(child -> child instanceof ControlBlock arm
                        && arm.getKind() == ControlBlock.Kind.EXCEPT);
                List<Step> body = primaryBody(block);
                boolean success = !handled || StaticScalarValues.knownTrySuccess(body);
                Exit outcome = success ? effectsOfSteps(body, result, active) : handledTryEffects(block, body, result, active);
                if(success && outcome == Exit.NEXT) {
                    for(Step child : block.getSteps()) if(child instanceof ControlBlock arm && arm.getKind() == ControlBlock.Kind.ELSE)
                        outcome = effectsOfSteps(arm.getSteps(), result, active);
                }
                // Cleanup is reached even when the body returns or fails.
                for(Step child : block.getSteps()) if(child instanceof ControlBlock arm
                        && arm.getKind() == ControlBlock.Kind.FINALLY) {
                    Exit cleanup = effectsOfSteps(arm.getSteps(), result, active);
                    if(cleanup != Exit.NEXT) return cleanup;
                }
                return outcome;
            }
            case FOR: {
                var iterations = StaticScalarValues.knownLoopIterations(block);
                if(iterations.isEmpty()) return unknownTransfer(block, false, result);
                return effectsOfIterations(block, iterations.get(), result, active);
            }
            case WHILE: {
                Boolean entered = StaticScalarValues.knownWhileCondition(block);
                if(Boolean.FALSE.equals(entered)) return Exit.NEXT;
                if(Boolean.TRUE.equals(entered)) {
                    var iterations = StaticScalarValues.whileIterations(block);
                    if(iterations.isPresent()) return effectsOfIterations(block, iterations.get(), result, active);
                    Exit iteration = effectsOfSteps(block.getSteps(), result, active);
                    if(iteration == Exit.BREAK) return Exit.NEXT;
                    if(iteration != Exit.NEXT && iteration != Exit.CONTINUE) return iteration;
                }
                return unknownTransfer(block, false, result);
            }
            default: return Exit.NEXT;
        }
    }

    private Exit effectsOfIterations(ControlBlock block, List<SuiteAnalysisContext.Snapshot> iterations,
                                     VisibleImports result, Set<UserKeyword> active) {
        for(var frame : iterations) try(var context = SuiteAnalysisContext.restore(frame)) {
            Exit iteration = effectsOfSteps(block.getSteps(), result, active);
            if(iteration == Exit.BREAK) return Exit.NEXT;
            if(iteration != Exit.NEXT && iteration != Exit.CONTINUE) return iteration;
        }
        return Exit.NEXT;
    }

    private Exit nestedEffects(KeywordCall call, VisibleImports result, Set<UserKeyword> active) {
        for(Argument argument : call.getArgumentList()) if(argument.getDefinition() instanceof KeywordCall nested) {
            Exit exit = effects(nested, result, active);
            if(exit != Exit.NEXT) return exit;
        }
        return Exit.NEXT;
    }

    private Exit effectsOfSteps(List<? extends Step> steps, VisibleImports result, Set<UserKeyword> active) {
        for(Step step : steps) {
            Exit exit = effects(step, result, active);
            if(exit != Exit.NEXT) return exit;
        }
        return Exit.NEXT;
    }

    private static boolean isExit(Step step) {
        return step instanceof ControlBlock block
                && (block.getKind() == ControlBlock.Kind.RETURN || block.getKind() == ControlBlock.Kind.BREAK
                    || block.getKind() == ControlBlock.Kind.CONTINUE);
    }

    private static Exit unknownTransfer(Step step, boolean includeLoopTransfers, VisibleImports result) {
        result.pythonFields.clear();
        Deque<SourceNode> pending = new ArrayDeque<>();
        pending.add(step);
        while(!pending.isEmpty()) {
            SourceNode node = pending.removeFirst();
            if(node instanceof ControlBlock block && (block.getKind() == ControlBlock.Kind.RETURN
                    || includeLoopTransfers && isExit(block))) return Exit.UNKNOWN;
            if(node instanceof KeywordCall call) {
                Keyword keyword = call.getKeyword().orElse(null);
                if(keyword instanceof ReturnFromKeyword || keyword instanceof ReturnFromKeywordIf
                        || keyword instanceof RunKeywordAndReturn || keyword instanceof RunKeywordAndReturnIf
                        || includeLoopTransfers && (keyword instanceof ExitForLoop || keyword instanceof ExitForLoopIf
                        || keyword instanceof ContinueForLoop || keyword instanceof ContinueForLoopIf
                        || keyword instanceof Fail || keyword instanceof FatalError || keyword instanceof BuiltInCompatibilityKeywords.Skip))
                    return Exit.UNKNOWN;
            }
            pending.addAll(node.getAstChildren());
        }
        return Exit.NEXT;
    }

    private static boolean contains(SourceNode node, SourceNode target) {
        if(node == null) return false;
        Deque<SourceNode> pending = new ArrayDeque<>(); pending.add(node);
        while(!pending.isEmpty()) { SourceNode next = pending.removeFirst(); if(next == target) return true; pending.addAll(next.getAstChildren()); }
        return false;
    }

    /** Metadata view only: never inserted into the source AST or static import table. */
    private static final class ImportSite extends Library {
        private final SourceFile source;
        private final String owner;
        private final Map<String, Library> aliases = new ConcurrentHashMap<>();
        private final Map<String, ImportSite> computedPaths = new LinkedHashMap<>();
        private Library metadata;
        private boolean computedPath;
        ImportSite(SourceFile source, Token label, Token name, NodeList<Value> arguments, String owner) {
            super(label, name, arguments); this.source = source; this.owner = owner;
        }
        @Override public SourceFile getSourceFile() { return source; }
        @Override public Source getSource() { return source.getSource(); }
        @Override public Project getProject() { return source.getProject(); }
        @Override public boolean hasContextualAlias() {
            return getDeclaredAlias() != null && ValueResolver.hasVariable(Token.fromString(getDeclaredAlias()));
        }
        @Override public Library metadataImport() { return metadata == null ? this : metadata; }
        ImportSite withPath(String path) {
            ImportSite view = new ImportSite(source, getLabel(), getDefinitionToken(), getArguments(), owner);
            view.setResolvedName(path);
            return view;
        }
        Library withAlias(String alias) {
            return aliases.computeIfAbsent(alias, name -> {
                ImportSite view = new ImportSite(source, getLabel(), getDefinitionToken(), getArguments(), owner);
                view.metadata = this;
                view.setResolvedName(getResolvedName());
                view.setResolvedAlias(name);
                return view;
            });
        }
    }
}
