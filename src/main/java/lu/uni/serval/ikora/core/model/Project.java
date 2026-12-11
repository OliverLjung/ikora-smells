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
package lu.uni.serval.ikora.core.model;

import java.io.File;
import java.net.URI;
import java.nio.file.Path;
import java.time.Instant;
import java.util.*;
import java.util.function.Function;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import lu.uni.serval.ikora.core.builder.RuntimeLibraryImports.ScalarImportEffect;

public class Project implements Comparable<Project> {
    private final List<Suite> suites;
    private final Map<String, SourceFile> files;
    private final Set<Project> dependencies;
    private final Source rootFolder;
    private final File executionDirectory;
    @FunctionalInterface
    public interface RuntimeVariableLoader {
        Map<String, Object> load(SourceFile source, Path path, List<Object> arguments);
    }
    private RuntimeVariableLoader runtimeVariables = (source, path, arguments) -> Map.of();

    private Instant date;
    private int loc;
    private boolean hasSuiteInitializers;
    private boolean keywordLinksComplete;
    private boolean staticInputsComplete;
    private record StaticDeclarationKey(SourceFile source, String name) {}
    private final Map<StaticDeclarationKey, Optional<StaticVariableLookup.Definition>> staticDeclarations =
            new java.util.concurrent.ConcurrentHashMap<>();
    private final Map<UserKeyword, Boolean> scopedKeywords = new java.util.concurrent.ConcurrentHashMap<>();
    private Function<UserKeyword, ScalarImportEffect> fixedImportEffects = user -> null;
    private volatile Optional<Set<String>> observedScope;
    private final Map<UserKeyword, Optional<TerminalScopedWrites.Plan>> terminalScopePlans = new java.util.concurrent.ConcurrentHashMap<>();
    private record CountedLoopKey(SourceFile suite, UserKeyword keyword) {}
    private final Map<CountedLoopKey, Optional<CountedLoopSummary.Plan>> countedLoopPlans = new java.util.concurrent.ConcurrentHashMap<>();
    private record EffectKey(SourceFile suite, UserKeyword keyword) {}
    private final Map<EffectKey, Optional<StaticEffect>> staticEffects = new java.util.concurrent.ConcurrentHashMap<>();
    private Map<String, String> importVariables = Map.of();

    public void setImportVariables(Map<String, String> variables) {
        Map<String, String> normalized = new HashMap<>();
        variables.forEach((name, value) -> normalized.put(StaticVariableLookup.normalize(name), value));
        importVariables = Map.copyOf(normalized);
    }

    public String getImportVariable(String name) { return importVariables.get(name); }

    private final Source identity;

    public Project(Source source){
        this(source, null);
    }

    public Project(Source source, File executionDirectory){
        identity = source;
        File input = source.asFile();
        rootFolder = input != null && input.isFile() ? new Source(input.getAbsoluteFile().getParentFile()) : source;
        this.executionDirectory = executionDirectory == null ? rootFolder.asFile() : executionDirectory;
        suites = new ArrayList<>();
        files = new HashMap<>();
        dependencies = new HashSet<>();
        loc = 0;
    }

    public void setDate(Instant date){
        this.date = date;
    }

    public String getName() {
        return identity.getName();
    }

    public Source getRootFolder() {
        return rootFolder;
    }

    public File getExecutionDirectory() {
        return executionDirectory;
    }

    private File pythonInterpreter;

    public void setPythonInterpreter(String executable) {
        File file = new File(executable);
        pythonInterpreter = file.isAbsolute() ? file : null;
    }

    public boolean isPythonInterpreter(String executable) {
        return executable != null && new File(executable).equals(pythonInterpreter);
    }

    public void setRuntimeVariableLoader(RuntimeVariableLoader loader) {
        runtimeVariables = loader;
    }

    public Map<String, Object> readRuntimeVariables(SourceFile source, Path path, List<Object> arguments) {
        return runtimeVariables.load(source, path, arguments);
    }

    public List<Suite> getSuites(){
        return suites;
    }

    public boolean hasSuiteInitializers() {
        return hasSuiteInitializers;
    }

    public boolean hasCompleteKeywordLinks() { return keywordLinksComplete; }
    public void finishKeywordLinking() { keywordLinksComplete = true; }
    public void setFixedImportEffects(Function<UserKeyword, ScalarImportEffect> lookup) { fixedImportEffects = lookup; }
    public ScalarImportEffect fixedImportEffects(UserKeyword user) { return fixedImportEffects.apply(user); }
    public void finishRuntimeKeywordLinking() {
        countedLoopPlans.clear();
        staticEffects.clear();
        staticInputsComplete = true;
    }

    public enum StaticEffect { READ_ONLY, OPAQUE_LIBRARY }

    public StaticEffect staticEffect(SourceFile suite, UserKeyword user, Supplier<StaticEffect> prove) {
        if(!staticInputsComplete) return null;
        var key = new EffectKey(suite, user);
        var known = staticEffects.get(key);
        if(known != null) return known.orElse(null);
        StaticEffect result = prove.get();
        if(staticEffects.size() < 32_768) staticEffects.putIfAbsent(key, Optional.ofNullable(result));
        return result;
    }

    StaticVariableLookup.Definition staticDeclaration(SourceFile file, String name,
                                                       Supplier<StaticVariableLookup.Definition> lookup) {
        if(!staticInputsComplete) return SuiteAnalysisContext.declaration(file, name, lookup);
        var key = new StaticDeclarationKey(file, name);
        var known = staticDeclarations.get(key);
        if(known != null) return known.orElse(null);
        if(staticDeclarations.size() >= 16_384) return SuiteAnalysisContext.declaration(file, name, lookup);
        return staticDeclarations.computeIfAbsent(key, ignored -> Optional.ofNullable(lookup.get())).orElse(null);
    }

    boolean mayWriteScope(UserKeyword user, BooleanSupplier lookup) {
        return scopedKeywords.computeIfAbsent(user, ignored -> lookup.getAsBoolean());
    }

    boolean hasCompleteStaticInputs() { return staticInputsComplete; }

    Optional<Set<String>> observedScope() {
        if(!keywordLinksComplete) return Optional.empty();
        var known = observedScope;
        if(known != null) return known;
        known = ScopedVariableReads.scan(this);
        observedScope = known;
        return known;
    }

    public record TerminalLoop(String counter, long first, long last, int iterations) {}

    CountedLoopSummary.Plan countedLoopPlan(UserKeyword user) {
        return countedLoopPlan(user, new HashSet<>());
    }

    CountedLoopSummary.Plan countedLoopPlan(UserKeyword user, Set<UserKeyword> active) {
        var key = new CountedLoopKey(SuiteAnalysisContext.current(), user);
        var known = countedLoopPlans.get(key);
        if(known != null) return known.orElse(null);
        var plan = CountedLoopSummary.prove(user, this, active);
        countedLoopPlans.putIfAbsent(key, Optional.ofNullable(plan));
        return plan;
    }

    TerminalScopedWrites.Plan terminalScopePlan(UserKeyword user) {
        var known = terminalScopePlans.get(user);
        if(known != null) return known.orElse(null);
        var reads = observedScope();
        if(reads.isEmpty()) return null;
        try(var context = SuiteAnalysisContext.restore(null)) {
            return terminalScopePlan(user, reads.get(), new HashSet<>());
        }
    }

    TerminalScopedWrites.Plan terminalScopePlan(UserKeyword user, Set<String> reads, Set<UserKeyword> active) {
        var known = terminalScopePlans.get(user);
        if(known != null) return known.orElse(null);
        var plan = TerminalScopedWrites.prove(user, this, reads, active);
        terminalScopePlans.putIfAbsent(user, Optional.ofNullable(plan));
        return plan;
    }

    public Instant getDate() {
        return date;
    }

    public List<SourceFile> getSourceFiles(){
        return new ArrayList<>(files.values());
    }

    public Optional<SourceFile> getSourceFile(String name) {
        return Optional.ofNullable(files.get(name));
    }

    public Optional<SourceFile> getSourceFile(URI uri){
        String name = generateFileName(new Source(new File(uri.getPath())));
        return getSourceFile(name);
    }

    public Map<String, SourceFile> getFiles(){
        return files;
    }

    public Set<TestCase> getTestCases(){
        Set<TestCase> testCases = new HashSet<>();

        for(SourceFile file: files.values()){
            testCases.addAll(file.getTestCases());
        }

        return testCases;
    }

    public Set<UserKeyword> getUserKeywords(){
        Set<UserKeyword> userKeywords = new HashSet<>();

        for(SourceFile file: files.values()){
            userKeywords.addAll(file.getUserKeywords());
        }

        return userKeywords;
    }

    public Set<VariableAssignment> getVariableAssignments(){
        Set<VariableAssignment> variables = new HashSet<>();

        for(SourceFile file: files.values()){
            variables.addAll(file.getVariables());
        }

        return variables;
    }

    public Set<TestCase> findTestCase(String library, String name) {
        Set<TestCase> testCasesFound = new HashSet<>();

        for(SourceFile file: files.values()){
            testCasesFound.addAll(file.findTestCase(library, Token.fromString(name)));
        }

        return testCasesFound;
    }

    public Set<UserKeyword> findUserKeyword(Token name) {
        Set<UserKeyword> userKeywordsFound = new HashSet<>();

        for(SourceFile file: files.values()){
            userKeywordsFound.addAll(file.findUserKeyword(name));
        }

        return userKeywordsFound;
    }

    public Set<UserKeyword> findUserKeyword(String library, String name) {
        Set<UserKeyword> userKeywordsFound = new HashSet<>();

        for(SourceFile file: files.values()){
            userKeywordsFound.addAll(file.findUserKeyword(library, Token.fromString(name)));
        }

        return userKeywordsFound;
    }

    public Set<VariableAssignment> findVariable(String library, String name) {
        Set<VariableAssignment> variablesFound = new HashSet<>();

        for(SourceFile file: files.values()){
            variablesFound.addAll(file.findVariable(library, Token.fromString(name)));
        }

        return variablesFound;
    }

    public Set<Resources> getExternalResources() {
        Set<Resources> externalResources = new HashSet<>();

        for(SourceFile file: files.values()){
            externalResources.addAll(file.getSettings().getExternalResources());
        }

        return externalResources;
    }

    public long getEpoch() {
        return this.getDate().toEpochMilli();
    }

    public int getLoc() {
        return loc;
    }

    public int getDeadLoc() {
        int deadLoc = 0;

        for(SourceFile file: files.values()){
            deadLoc += file.getDeadLoc();
        }

        return deadLoc;
    }

    public Set<Project> getDependencies() {
        return this.dependencies;
    }

    public boolean isDependency(Project project) {
        return this.dependencies.contains(project);
    }

    public void addFile(Source source){
        String key = generateFileName(source);

        if(files.containsKey(key)){
            return;
        }

        files.put(key, null);
    }

    public void addSourceFile(SourceFile sourceFile){
        if(sourceFile == null){
            return;
        }

        files.put(sourceFile.getName(), sourceFile);
        if(!sourceFile.getSource().isInMemory() && sourceFile.getSource().asFile().getName().equals("__init__.robot"))
            hasSuiteInitializers = true;
        updateSuites(sourceFile);
        updateFiles(sourceFile.getSettings());

        this.loc += sourceFile.getLinesOfCode();
    }

    private void updateSuites(SourceFile sourceFile){
        if(sourceFile.getTestCases().isEmpty()){
            return;
        }

        if(sourceFile.getSource().isInMemory()){
            return;
        }

        String name = SuiteFactory.computeName(sourceFile, true);
        Optional<Suite> suite = suites.stream().filter(s -> s.getName().equals(name)).findAny();

        if(suite.isPresent()){
            suite.get().addSourceFile(sourceFile);
        }
        else {
            suites.add(SuiteFactory.create(sourceFile));
        }
    }

    private void updateFiles(Settings settings){
        for(Resources resources: settings.getInternalResources()){
            addFile(new Source(resources.getFile()));
        }
    }

    public void addDependency(Project dependency) {
        if(dependency != null){
            dependencies.add(dependency);
        }
    }

    public String generateFileName(Source source) {
        if(source.isInMemory()){
            return source.getName();
        }

        Path base = rootFolder.asFile().toPath().toAbsolutePath().normalize();
        Path path = source.asFile().toPath().toAbsolutePath().normalize();
        return base.getRoot().equals(path.getRoot()) ? base.relativize(path).toString() : path.toString();
    }



    @Override
    public int compareTo(Project other) {
        return date.compareTo(other.date);
    }

    @Override
    public boolean equals(Object other) {
        if(other == null){
            return false;
        }

        if(this == other){
            return true;
        }

        if(other.getClass() != this.getClass()){
            return false;
        }

        final Project that = (Project) other;

        return this.date.equals(that.date) && this.identity.equals(that.identity);
    }

    @Override
    public int hashCode() {
        int hashCode = 7;

        hashCode = 31 * hashCode + (date != null ? date.hashCode() : 0);
        hashCode = 31 * hashCode + identity.hashCode();

        return hashCode;
    }
}
