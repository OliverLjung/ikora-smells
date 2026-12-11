/*
 *
 *     Copyright © 2019 - 2022 University of Luxembourg
 *
 *     Licensed under the Apache License, Version 2.0 (the "License")
 *     you may not use this file except in compliance with the License.
 *     You may obtain a copy of the License at
 *
 *         http://www.apache.org/licenses/LICENSE-2.0
 *
 *     Unless required by applicable law or agreed to in writing, software
 *     distributed under the License is distributed on an "AS IS" BASIS,
 *     WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 *     See the License for the specific language governing permissions and
 *     limitations under the License.
 */
package lu.uni.serval.ikora.core.analytics.resolver;

import lu.uni.serval.ikora.core.analytics.KeywordStatistics;
import lu.uni.serval.ikora.core.model.*;
import lu.uni.serval.ikora.core.utils.Ast;
import lu.uni.serval.ikora.core.utils.Finder;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import lu.uni.serval.ikora.core.builder.RuntimeLibraryImports;

public class StaticScope implements ScopeManager {
    private final SourceNodeTable<Variable> global;
    private final Map<TestCase, SourceNodeTable<Variable>> test;
    private final Map<String, SourceNodeTable<Variable>> suite;

    private final LibraryResources libraryResources;
    private final Map<KeywordDefinition, ResourcesTable> dynamicLibrary;

    private final List<SourceFile> sourceFiles;

    public StaticScope(LibraryResources libraryResources){
        this(libraryResources, Collections.emptyList(), null);
    }

    public StaticScope(LibraryResources libraryResources, List<SourceFile> sourceFiles, RuntimeLibraryImports runtimeImports){
        this.sourceFiles = sourceFiles;
        this.runtimeImports = runtimeImports;
        this.libraryResources = libraryResources;
        global = new SourceNodeTable<>();
        suite = new HashMap<>();
        test = new HashMap<>();
        dynamicLibrary = new HashMap<>();
    }

    public Set<Keyword> findKeywords(KeywordCall call){
        return Finder.findKeywords(this.libraryResources, call);
    }

    public Optional<LibraryVariable> findLibraryVariable(Variable variable) {
        return Finder.findLibraryVariable(this.libraryResources, variable.getDefinitionToken());
    }

    public Set<Node> findInScope(Set<TestCase> testCases, Set<String> suites, Token name){
        Set<Node> variablesFound = new HashSet<>();

        for(TestCase testCase: testCases){
            variablesFound.addAll(findTestVariable(testCase, name));
        }

        for(String suiteName: suites){
            variablesFound.addAll(findSuiteVariable(suiteName, name));
        }

        variablesFound.addAll(findGlobalVariable(name));

        return variablesFound;
    }

    @Override
    public void addToGlobalScope(Variable variable) {
        global.add(variable);
    }

    @Override
    public void addToSuiteScope(String suite, Variable variable) {
        this.suite.putIfAbsent(suite, new SourceNodeTable<>());
        this.suite.get(suite).add(variable);
    }

    @Override
    public void addToTestScope(TestCase testCase, Variable variable) {
        test.putIfAbsent(testCase, new SourceNodeTable<>());
        test.get(testCase).add(variable);
    }

    @Override
    public void addLibraryToScope(KeywordDefinition keyword, List<Argument> argumentList) {
        if(keyword == null){
            return;
        }

        if(argumentList.isEmpty()){
            return;
        }

        if(keyword.getSourceFile().getSource().isInMemory()){
            return;
        }

        dynamicLibrary.putIfAbsent(keyword, new ResourcesTable());

        final Token name = argumentList.get(0).getDefinitionToken();

        final Resources resources = new Resources(Token.empty(), name, DynamicImports.getImportArguments(argumentList));
        dynamicLibrary.get(keyword).add(resources);
    }

    public ResourcesTable getDynamicResources(Node node) {
        final Set<KeywordDefinition> dependencies = KeywordStatistics.getDependencies(node);

        ResourcesTable resourcesTable = new ResourcesTable();

        for(KeywordDefinition dependency: dependencies){
            for(Resources resources: dynamicLibrary.get(dependency)){
                if(resources != null) {
                    resourcesTable.add(resources);
                }
            }
        }

        return resourcesTable;
    }

    private Set<Variable> findTestVariable(TestCase testCase, Token name) {
        if(!test.containsKey(testCase)){
            return Collections.emptySet();
        }

        return test.get(testCase).findNode(name);
    }

    private Set<Variable> findSuiteVariable(String suite, Token name) {
        if(!this.suite.containsKey(suite)){
            return Collections.emptySet();
        }

        return this.suite.get(suite).findNode(name);
    }

    private Set<Variable> findGlobalVariable(Token name) {
        return global.findNode(name);
    }

    private final Map<SourceFile, Set<Library>> visibleLibraries = new HashMap<>();
    private final Map<SourceFile, Set<SourceFile>> importingSuites = new HashMap<>();
    private final Map<SourceFile, Set<Library>> ownLibraries = new ConcurrentHashMap<>();
    private final Map<List<Object>, Set<UserKeyword>> userLookups = new ConcurrentHashMap<>();
    private final Map<List<Object>, Map<SourceFile, Keyword>> suiteTargets = new HashMap<>();
    private final Map<List<Object>, Set<VariableAssignment>> variableLookups = new ConcurrentHashMap<>();
    private record UserKeywordIndex(Map<String, List<UserKeyword>> literal, List<UserKeyword> special) {}
    private final Map<SourceFile, UserKeywordIndex> userKeywordIndexes = new ConcurrentHashMap<>();
    private final Map<SourceFile, List<SourceFile>> userKeywordClosures = new ConcurrentHashMap<>();
    private final Map<List<Object>, Optional<Keyword>> analysisLookups = new ConcurrentHashMap<>();
    private boolean importingSuitesInitialized;
    private final RuntimeLibraryImports runtimeImports;
    private final Map<String, Boolean> runtimeNames = new ConcurrentHashMap<>();
    private List<KeywordCall> pendingMissingCalls;

    public void deferMissingCallDiagnostics() { pendingMissingCalls = new ArrayList<>(); }

    public void addRuntimeSourceFiles(Collection<SourceFile> files) {
        sourceFiles.addAll(files);
        userKeywordIndexes.clear();
        userKeywordClosures.clear();
        userLookups.clear();
        analysisLookups.clear();
        runtimeNames.clear();
    }

    public void reportMissingCall(KeywordCall call, lu.uni.serval.ikora.core.error.ErrorManager errors) {
        if(pendingMissingCalls != null) pendingMissingCalls.add(call);
        else errors.registerSymbolError(call.getSource(), lu.uni.serval.ikora.core.error.ErrorMessages.FOUND_NO_MATCH
                + ": " + call.getDefinitionToken().getText(), Range.fromTokens(call.getTokens()));
    }

    public void finishMissingCallDiagnostics(lu.uni.serval.ikora.core.error.ErrorManager errors) {
        runtimeNames.clear();
        var pending = pendingMissingCalls;
        pendingMissingCalls = null;
        Map<TestCase, List<KeywordCall>> contextual = new LinkedHashMap<>();
        for(KeywordCall call : pending) {
            Token name = call.getDefinitionToken();
            if(hasRuntimeLibraryCandidate(name)) continue;
            SourceFile source = call.getSourceFile();
            if(ValueResolver.hasVariable(name) || hasExactKeywordCandidates(source, source, Gherkin.getCleanName(name))) {
                var test = Ast.getParentByType(call, TestCase.class);
                if(test.isPresent()) {
                    contextual.computeIfAbsent(test.get(), ignored -> new ArrayList<>()).add(call);
                    continue;
                }
            }
            reportMissingCall(call, errors);
        }
        for(var entry : contextual.entrySet()) try(var context = SuiteAnalysisContext.forTest(entry.getKey())) {
            for(KeywordCall call : entry.getValue())
                if(call.getKeyword().isEmpty()) reportMissingCall(call, errors);
        }
    }

    public boolean hasRuntimeLibraryCandidate(Token fullName) {
        if(runtimeImports == null || runtimeImports.isEmpty()) return false;
        return runtimeNames.computeIfAbsent(fullName.getText(), ignored -> {
            var split = fullName.splitLibrary();
            if(!runtimeUsers(runtimeImports.resources(), fullName).isEmpty()) return true;
            Set<Library> potential = new HashSet<>(runtimeImports.libraries());
            for(SourceFile resource : runtimeImports.resources()) potential.addAll(ownLibraries(resource));
            return !runtimeCandidates(potential, fullName, "").isEmpty()
                    || !runtimeCandidates(potential, split.getRight(), split.getLeft().getText()).isEmpty()
                    || !split.getLeft().getText().isEmpty() && potential.stream().anyMatch(library ->
                            library.hasContextualAlias() && libraryResources.findKeyword(library, split.getRight()).isPresent());
        });
    }

    public Optional<Keyword> findKeywordForAnalysis(KeywordCall call, Token fullName) {
        Token raw=fullName,original=call.getOriginalKeywordToken();
        boolean prefixed=original!=null && !original.getText().equals(call.getDefinitionToken().getText());
        if(prefixed) {
            String expanded=CallResolver.expandInvocationValue(call,original.getText());
            if(expanded!=null) raw=Token.fromString(expanded);
        }
        Token clean=prefixed?fullName:Gherkin.getCleanName(raw);
        Optional<Keyword> stripped=findCallExactly(call,clean);
        if(stripped.isPresent() || clean.getText().equals(raw.getText()) || SuiteAnalysisContext.runtimeImportLookupLimited(call)
                || hasCallCandidates(call,clean)) return stripped;
        return findCallExactly(call,raw);
    }

    Optional<Keyword> findStableKeyword(KeywordCall call, SourceFile suite, String name) {
        Token token = Token.fromString(name);
        Token original = call.getOriginalKeywordToken();
        if(suite == null || ValueResolver.hasVariable(token) || name.contains("\\")
                || original != null && !original.getText().equals(call.getDefinitionToken().getText())
                || !name.equals(Gherkin.getCleanName(token).getText())) return Optional.empty();
        SourceFile source = call.getSourceFile();
        return fixedKeyword(source, suite, token)
                .filter(keyword -> keyword instanceof UserKeyword || !hasRuntimeLibraryCandidate(token));
    }

    private Optional<Keyword> fixedKeyword(SourceFile source, SourceFile suite, Token name) {
        return analysisLookups.computeIfAbsent(Arrays.asList(source, suite, name.getText(),"exact"),
                ignored -> lookupKeywordForAnalysis(source, suite, name));
    }

    private Optional<Keyword> findCallExactly(KeywordCall call,Token fullName) {
        SourceFile source=call.getSourceFile(),suite=SuiteAnalysisContext.current();
        Optional<Keyword> fixed=fixedKeyword(source,suite,fullName);
        if(fixed.isEmpty() && fullName.splitLibrary().getLeft().getText().isEmpty()) {
            Set<UserKeyword> users = findUserKeywords(suite == null ? source : suite, "", fullName);
            Set<Library> libraries = new HashSet<>(ownLibraries(source));
            if(suite != null) libraries.addAll(ownLibraries(suite));
            if(users.size() > 1 || users.isEmpty() && runtimeCandidates(libraries, fullName, "").size() > 1) {
                for(String namespace : StaticScalarValues.librarySearchOrder(call)) {
                    if(users.isEmpty()) {
                        var selected = findLibraryKeyword(libraries, fullName, namespace);
                        if(selected.isPresent()) return selected;
                    } else {
                        var selected = bestUserKeyword(users.stream().filter(user -> user.getSourceFile().matches(namespace))
                                .collect(java.util.stream.Collectors.toSet()));
                        if(selected.isPresent()) return selected;
                    }
                }
            }
        }
        if(fixed.filter(UserKeyword.class::isInstance).isPresent() || !hasRuntimeLibraryCandidate(fullName)) return fixed;
        var split=fullName.splitLibrary();
        if(!findUserKeywords(source,"",fullName).isEmpty() || !findUserKeywords(source,split.getLeft().getText(),split.getRight()).isEmpty()
                || suite!=null && (!findUserKeywords(suite,"",fullName).isEmpty() || !findUserKeywords(suite,split.getLeft().getText(),split.getRight()).isEmpty())) return fixed;
        if(runtimeImports.provenImportFreeTest() || fixed.isPresent() && runtimeAgreesWithFixed(fullName, fixed.get())) return fixed;
        var visible = runtimeImports.before(call);
        if(SuiteAnalysisContext.analysisBudgetExhausted()) {
            SuiteAnalysisContext.markRuntimeImportLookupLimited(call);
            return Optional.empty();
        }
        Set<UserKeyword> users = runtimeUsers(visible.resources(), fullName);
        if(!users.isEmpty()) return bestUserKeyword(users);
        Set<Library> available=new HashSet<>(ownLibraries(source));if(suite!=null) available.addAll(ownLibraries(suite));
        available.addAll(visible.libraries());
        for(SourceFile resource : visible.resources()) available.addAll(ownLibraries(resource));
        Optional<Keyword> target=findLibraryKeyword(available,fullName,"");
        return target.isPresent()?target:findLibraryKeyword(available,split.getRight(),split.getLeft().getText());
    }

    private boolean runtimeAgreesWithFixed(Token name, Keyword fixed) {
        if(!runtimeUsers(runtimeImports.resources(), name).isEmpty()) return false;
        var potential = new HashSet<>(runtimeImports.libraries());
        for(var resource : runtimeImports.resources()) potential.addAll(ownLibraries(resource));
        var split = name.splitLibrary();
        if(!split.getLeft().getText().isEmpty() && potential.stream().anyMatch(Library::hasContextualAlias)) return false;
        return runtimeCandidates(potential, name, "").stream().allMatch(fixed::equals)
                && runtimeCandidates(potential, split.getRight(), split.getLeft().getText()).stream().allMatch(fixed::equals);
    }

    private boolean hasCallCandidates(KeywordCall call,Token name) {
        if(hasExactKeywordCandidates(call.getSourceFile(),SuiteAnalysisContext.current(),name)) return true;
        if(!hasRuntimeLibraryCandidate(name)) return false;
        var split=name.splitLibrary();
        var visible = runtimeImports.before(call);
        if(!runtimeUsers(visible.resources(), name).isEmpty()) return true;
        Set<Library> available = new HashSet<>(visible.libraries());
        for(SourceFile resource : visible.resources()) available.addAll(ownLibraries(resource));
        return !runtimeCandidates(available,name,"").isEmpty() || !runtimeCandidates(available,split.getRight(),split.getLeft().getText()).isEmpty();
    }

    private Set<UserKeyword> runtimeUsers(Collection<SourceFile> resources, Token name) {
        Set<UserKeyword> candidates = new HashSet<>();
        for(SourceFile resource : resources) candidates.addAll(findUserKeywords(resource, "", name));
        if(candidates.isEmpty()) {
            var split = name.splitLibrary();
            if(!split.getLeft().getText().isEmpty()) for(SourceFile resource : resources)
                candidates.addAll(findUserKeywords(resource, split.getLeft().getText(), split.getRight()));
        }
        return candidates;
    }

    private Set<Keyword> runtimeCandidates(Collection<Library> libraries, Token name, String namespace) {
        Set<Keyword> candidates = new HashSet<>();
        if(namespace.equalsIgnoreCase(Library.BUILTIN)) return candidates;
        Set<String> imports = new HashSet<>();
        for(Library library : libraries) {
            if(library.getResolvedName() == null) continue;
            if(namespace.isEmpty() && (library.getResolvedName().equalsIgnoreCase("BuiltIn")
                    || library.getResolvedName().equalsIgnoreCase("robot.libraries.BuiltIn"))) continue;
            if(!namespace.isEmpty() && !matchesNamespace(library, namespace)) continue;
            String identity = library.getResolvedName() + "#" + library.getImportAlias();
            for(int i = 0; i < library.getArguments().size(); i++) identity += "#" + library.getArgumentText(i);
            if(imports.add(identity)) libraryResources.findKeyword(library, name).ifPresent(candidates::add);
        }
        return candidates;
    }

    public Optional<Keyword> findLibraryKeyword(Set<Library> libraries, Token name) {
        Set<Keyword> candidates = runtimeCandidates(libraries, name, "");
        if(candidates.size() == 2) {
            Set<Keyword> standard = new HashSet<>(), custom = new HashSet<>();
            for(Library library : libraries) libraryResources.findKeyword(library, name).filter(candidates::contains)
                    .ifPresent(keyword -> (isStandardLibrary(library) ? standard : custom).add(keyword));
            if(standard.size() == 1 && custom.size() == 1) return Optional.of(custom.iterator().next());
        }
        if(candidates.size() > 1) return Optional.empty();
        return candidates.isEmpty() ? libraryResources.findKeyword("", name) : Optional.of(candidates.iterator().next());
    }

    public Set<Library> getVisibleLibraries(SourceFile source){
        if(visibleLibraries.isEmpty()){
            Map<SourceFile, Set<SourceFile>> importers = new HashMap<>();
            for(SourceFile file: sourceFiles) for(Resources resource: file.getSettings().getResources())
                resource.getTarget().ifPresent(target -> importers.computeIfAbsent(target, k -> new HashSet<>()).add(file));
            for(SourceFile file: sourceFiles) ownLibraries(file);
            for(SourceFile file: sourceFiles){
                Set<Library> libraries = new HashSet<>();
                Set<SourceFile> visited = new HashSet<>();
                Deque<SourceFile> pending = new ArrayDeque<>();
                pending.add(file);
                while(!pending.isEmpty()){
                    SourceFile current = pending.removeFirst();
                    if(!visited.add(current)) continue;
                    libraries.addAll(ownLibraries.getOrDefault(current, Collections.emptySet()));
                    pending.addAll(importers.getOrDefault(current, Collections.emptySet()));
                }
                visibleLibraries.put(file, libraries);
            }
        }
        return visibleLibraries.containsKey(source) ? visibleLibraries.get(source) : ownLibraries(source);
    }

    private Set<Library> ownLibraries(SourceFile source) {
        return ownLibraries.computeIfAbsent(source, file -> Collections.unmodifiableSet(new HashSet<>(file.getAllLibraries())));
    }

    public Set<UserKeyword> findUserKeywords(SourceFile source, String library, Token name) {
        return userLookups.computeIfAbsent(Arrays.asList(source, library, name.getText()),
                ignored -> findIndexedUserKeywords(source, library, name));
    }

    private Set<UserKeyword> findIndexedUserKeywords(SourceFile source, String library, Token name) {
        String text = name.getText();
        if(!plainKeyword(text)) return Set.copyOf(source.findUserKeyword(library, name));
        String normalized = ValueResolver.getGenericVariableName(text);
        boolean unqualified = library == null || library.isEmpty();
        Set<UserKeyword> result = new HashSet<>();
        for(var file : userKeywordClosures.computeIfAbsent(source, StaticScope::keywordClosure)) {
            if(!unqualified && !file.matches(library)) continue;
            var index = userKeywordIndexes.computeIfAbsent(file, StaticScope::indexUserKeywords);
            result.addAll(index.literal.getOrDefault(normalized, List.of()));
            for(UserKeyword keyword : index.special) if(keyword.matches(name)) result.add(keyword);
            if(file == source && unqualified && !result.isEmpty()) break;
        }
        return Set.copyOf(result);
    }

    private static UserKeywordIndex indexUserKeywords(SourceFile file) {
        Map<String, List<UserKeyword>> literal = new HashMap<>();
        List<UserKeyword> special = new ArrayList<>();
        for(UserKeyword keyword : file.getUserKeywords()) {
            String name = keyword.getDefinitionToken().getText();
            if(plainKeyword(name))
                literal.computeIfAbsent(ValueResolver.getGenericVariableName(name), ignored -> new ArrayList<>()).add(keyword);
            else special.add(keyword);
        }
        return new UserKeywordIndex(literal, special);
    }

    private static boolean plainKeyword(String name) {
        return name.indexOf('{') < 0 && name.indexOf('\\') < 0;
    }

    private static List<SourceFile> keywordClosure(SourceFile source) {
        var files = new LinkedHashSet<SourceFile>();
        Deque<SourceFile> pending = new ArrayDeque<>();
        files.add(source);
        pending.add(source);
        while(!pending.isEmpty()) {
            for(Resources resource : pending.removeFirst().getSettings().getResources())
                if(resource.isValid()) resource.getTarget().ifPresent(file -> {
                    if(files.add(file)) pending.addLast(file);
                });
        }
        return List.copyOf(files);
    }

    public Set<VariableAssignment> findVariables(SourceFile source, Token name) {
        return variableLookups.computeIfAbsent(Arrays.asList(source, name.getText()),
                key -> Collections.unmodifiableSet(new HashSet<>(source.findVariable(name))));
    }

    private void initializeImportingSuites() {
        if(!importingSuitesInitialized) {
            for(SourceFile suite : sourceFiles) {
                if(suite.getTestCases().isEmpty()) continue;
                Set<SourceFile> visited = new HashSet<>();
                Deque<SourceFile> pending = new ArrayDeque<>();
                pending.add(suite);
                while(!pending.isEmpty()) {
                    SourceFile current = pending.removeFirst();
                    if(!visited.add(current)) continue;
                    importingSuites.computeIfAbsent(current, key -> new HashSet<>()).add(suite);
                    for(Resources resource : current.getSettings().getResources())
                        resource.getTarget().ifPresent(pending::add);
                }
            }
            importingSuitesInitialized = true;
        }
    }

    public Set<UserKeyword> findUserKeywordsInImportingSuites(SourceFile source, String library, Token name) {
        initializeImportingSuites();
        Set<UserKeyword> common = null;
        for(SourceFile suite : importingSuites.getOrDefault(source, Collections.emptySet())) {
            Set<UserKeyword> candidates = findUserKeywords(suite, library, name);
            // One shared AST cannot represent different runtime targets per suite.
            // Only retain a definition agreed on by every importing suite.
            if(candidates.size() != 1) return Collections.emptySet();
            if(common == null) common = new HashSet<>(candidates);
            else common.retainAll(candidates);
            if(common.isEmpty()) return common;
        }
        return common == null ? Collections.emptySet() : common;
    }

    public void bindSuiteKeywordTargets(KeywordCall call, Token fullName) {
        SourceFile source = call.getSourceFile();
        List<Object> key = Arrays.asList(source, fullName.getText());
        Map<SourceFile, Keyword> targets = suiteTargets.get(key);
        if(targets == null) {
            targets = collectSuiteKeywordTargets(source, fullName);
            suiteTargets.put(key, targets);
        }
        if(!targets.isEmpty()) {
            call.setSuiteKeywords(targets);
            for(Keyword target : new HashSet<>(targets.values()))
                if(target != null) call.linkKeyword(target, Link.Import.STATIC);
        }
    }

    private Map<SourceFile, Keyword> collectSuiteKeywordTargets(SourceFile source, Token fullName) {
        if(!findUserKeywords(source, "", fullName).isEmpty()) return Collections.emptyMap();
        var split = fullName.splitLibrary();
        String library = split.getLeft().getText();
        Token name = split.getRight();
        if(!findUserKeywords(source, library, name).isEmpty()) return Collections.emptyMap();
        initializeImportingSuites();
        Map<SourceFile, Keyword> targets = new HashMap<>();
        Map<SourceFile, Set<UserKeyword>> users = new HashMap<>();
        boolean hasUserTarget = false;
        for(SourceFile suite : importingSuites.getOrDefault(source, Collections.emptySet())) {
            Set<UserKeyword> candidates = findUserKeywords(suite, "", fullName);
            if(candidates.isEmpty()) candidates = findUserKeywords(suite, library, name);
            hasUserTarget |= !candidates.isEmpty();
            users.put(suite, candidates);
        }
        if(!hasUserTarget) return Collections.emptyMap();
        for(var entry : users.entrySet()) {
            SourceFile suite = entry.getKey();
            Set<UserKeyword> candidates = entry.getValue();
            Keyword target = null;
            if(candidates.size() == 1) target = candidates.iterator().next();
            else if(candidates.isEmpty()) {
                Optional<Keyword> builtin = findLibraryKeyword(ownLibraries(suite), fullName, "");
                if(builtin.isEmpty()) builtin = findLibraryKeyword(ownLibraries(suite), name, library);
                target = builtin.orElse(null);
            }
            targets.put(suite, target);
        }
        return Collections.unmodifiableMap(targets);
    }

    public Optional<Keyword> findKeywordForAnalysis(SourceFile source, SourceFile suite, Token fullName) {
        return analysisLookups.computeIfAbsent(Arrays.asList(source, suite, fullName.getText()),
                ignored -> {
                    Token clean=Gherkin.getCleanName(fullName);
                    Optional<Keyword> stripped=lookupKeywordForAnalysis(source,suite,clean);
                    return stripped.isPresent() || clean.getText().equals(fullName.getText()) || hasExactKeywordCandidates(source,suite,clean) ? stripped : lookupKeywordForAnalysis(source,suite,fullName);
                });
    }

    private boolean hasExactKeywordCandidates(SourceFile source,SourceFile suite,Token name) {
        var split=name.splitLibrary();
        if(!findUserKeywords(source,"",name).isEmpty() || !findUserKeywords(source,split.getLeft().getText(),split.getRight()).isEmpty()) return true;
        if(suite!=null && (!findUserKeywords(suite,"",name).isEmpty() || !findUserKeywords(suite,split.getLeft().getText(),split.getRight()).isEmpty())) return true;
        Set<Library> libraries=new HashSet<>(ownLibraries(source));if(suite!=null) libraries.addAll(ownLibraries(suite));
        return !runtimeCandidates(libraries,name,"").isEmpty() || !runtimeCandidates(libraries,split.getRight(),split.getLeft().getText()).isEmpty();
    }

    private Optional<Keyword> lookupKeywordForAnalysis(SourceFile source, SourceFile suite, Token fullName) {
        var split = fullName.splitLibrary();
        for(int pass = 0; pass < 2; pass++) {
            String library = pass == 0 ? "" : split.getLeft().getText();
            Token name = pass == 0 ? fullName : split.getRight();
            if(suite != null && (library.isEmpty() || suite.matches(library))) {
                Set<UserKeyword> local = new HashSet<>();
                for(UserKeyword keyword : findUserKeywords(suite, "", name))
                    if(keyword.getSourceFile() == suite) local.add(keyword);
                if(!local.isEmpty()) return bestUserKeyword(local);
            }
            if(suite != null && source != suite && (library.isEmpty() || source.matches(library))) {
                // Reaching a resource keyword also supplies its own definitions, even
                // when the suite gained that resource through Import Resource.
                Set<UserKeyword> local = new HashSet<>();
                for(UserKeyword keyword : findUserKeywords(source, "", name))
                    if(keyword.getSourceFile() == source) local.add(keyword);
                if(!local.isEmpty()) return bestUserKeyword(local);
            }
            Set<UserKeyword> candidates = findUserKeywords(suite == null ? source : suite, library, name);
            if(!candidates.isEmpty()) {
                if(library.isEmpty() && candidates.size() > 1) {
                    Set<UserKeyword> preferred = new HashSet<>();
                    for(UserKeyword candidate : candidates)
                        if(candidate.getSourceFile() == source) preferred.add(candidate);
                    if(preferred.isEmpty()) for(UserKeyword candidate : candidates)
                        if(candidate.getTags().stream().noneMatch(tag -> tag.getName().equalsIgnoreCase("robot:private")))
                            preferred.add(candidate);
                    if(!preferred.isEmpty()) candidates = preferred;
                }
                return bestUserKeyword(candidates);
            }
            Set<Library> libraries = new HashSet<>(ownLibraries(source));
            if(suite != null) libraries.addAll(ownLibraries(suite));
            Optional<Keyword> keyword = findLibraryKeyword(libraries, name, library);
            if(keyword.isPresent()) return keyword;
        }
        return Optional.empty();
    }

    private static Optional<Keyword> bestUserKeyword(Set<UserKeyword> candidates) {
        if(candidates.size() == 1) return Optional.of(candidates.iterator().next());
        List<UserKeyword> exact = candidates.stream().filter(k -> !ValueResolver.hasVariable(k.getDefinitionToken())).toList();
        return exact.size() == 1 ? Optional.of(exact.get(0)) : Optional.empty();
    }

    public Optional<Keyword> findLibraryKeyword(Set<Library> libraries, Token name, String namespace){
        if(namespace.isEmpty()) return findLibraryKeyword(libraries, name);
        if(namespace.equalsIgnoreCase(Library.BUILTIN)) return libraryResources.findKeyword(Library.BUILTIN, name);
        Set<Keyword> candidates = runtimeCandidates(libraries, name, namespace);
        return candidates.size() == 1 ? Optional.of(candidates.iterator().next()) : Optional.empty();
    }

    private static boolean matchesNamespace(Library library, String namespace) {
        if(library.getResolvedName() == null) return false;
        String identifier = library.getResolvedName().replace('\\', '/');
        boolean file = identifier.toLowerCase(Locale.ROOT).endsWith(".py") || identifier.contains("/");
        identifier = identifier.substring(identifier.lastIndexOf('/') + 1).replaceFirst("(?i)\\.py$", "");
        if(library.getImportAlias() != null) identifier = library.getImportAlias();
        String normalized = lu.uni.serval.ikora.core.analytics.resolver.ValueResolver.getGenericVariableName(namespace);
        if(lu.uni.serval.ikora.core.analytics.resolver.ValueResolver.getGenericVariableName(identifier).equals(normalized)) return true;
        return library.getImportAlias() == null && !file && identifier.contains(".")
                && lu.uni.serval.ikora.core.analytics.resolver.ValueResolver.getGenericVariableName(identifier.substring(identifier.lastIndexOf('.') + 1)).equals(normalized);
    }

    private static boolean isStandardLibrary(Library library) {
        String identifier = library.getResolvedName();
        if(identifier == null) return false;
        identifier = identifier.replace('\\', '/');
        identifier = identifier.substring(identifier.lastIndexOf('/') + 1).replaceFirst("(?i)\\.py$", "");
        identifier = identifier.substring(identifier.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
        // Robot's stdlib conflict rule excludes Remote. This is framework semantics,
        // not a dependency-installation inventory.
        return Set.of("builtin", "collections", "datetime", "dialogs", "operatingsystem", "process", "screenshot",
                "string", "telnet", "xml").contains(identifier);
    }

}
