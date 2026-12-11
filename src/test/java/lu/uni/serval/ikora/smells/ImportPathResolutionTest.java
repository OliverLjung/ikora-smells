package lu.uni.serval.ikora.smells;

/*-
 * #%L
 * Ikora Smells
 * %%
 * Copyright (C) 2020 - 2021 University of Luxembourg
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

import lu.uni.serval.ikora.core.BuildConfiguration;
import lu.uni.serval.ikora.core.analytics.TestSizeCalculator;
import lu.uni.serval.ikora.core.builder.*;
import lu.uni.serval.ikora.core.model.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class ImportPathResolutionTest {
    @TempDir Path directory;

    @Test void missingResourceOnAnotherWindowsDriveProducesAnIoDiagnostic() throws Exception {
        org.junit.jupiter.api.Assumptions.assumeTrue(FileSystems.getDefault().getSeparator().equals("\\"));
        String otherDrive = directory.toAbsolutePath().getRoot().toString().startsWith("Z:") ? "Y:" : "Z:";
        String missing = otherDrive + "/ikora-" + UUID.randomUUID() + ".resource";
        Path suite = write("suite.robot", "*** Settings ***\nResource    " + missing
                + "\n*** Test Cases ***\nExample\n    No Operation\n");
        var result = Builder.build(suite.toFile(), new BuildConfiguration(), false);
        assertTrue(result.getErrors().getSourceErrors().values().stream().flatMap(errors -> errors.getAll().stream())
                .anyMatch(error -> error instanceof lu.uni.serval.ikora.core.error.IOError io
                        && io.getSource().asFile().toPath().equals(Path.of(missing))));
    }

    @Test void singleFileProjectRetainsTheInputNameAndResolvesSiblingResources() throws Exception {
        Path suite = write("suite.robot", "*** Settings ***\nResource    shared.resource\n"
                + "*** Test Cases ***\nExample\n    Shared Keyword\n");
        write("shared.resource", "*** Keywords ***\nShared Keyword\n    No Operation\n");
        var result = build(suite, new BuildConfiguration());
        var project = result.getProject("suite.robot").orElseThrow();
        assertEquals(directory, project.getRootFolder().asFile().toPath());
        assertEquals(directory, project.getExecutionDirectory().toPath());
        healthy(result);
    }
    @Test void reportedDirectSiblingImportsWorkWhenBuildingTheWholeRepository() throws Exception {
        write("testcases/test.robot", "*** Settings ***\nResource    ${CURDIR}/../keywords/helper_two.resource\nResource    ${CURDIR}/../keywords/helper_one.resource\n*** Test Cases ***\nExampleTest\n    Wrapper\n");
        write("keywords/helper_one.resource", "*** Keywords ***\nWrapper\n    Example Keyword\n");
        write("keywords/helper_two.resource", "*** Keywords ***\nExample Keyword\n    No Operation\n");
        healthy(build(directory, new BuildConfiguration()));
    }
    @Test void unrelatedSuiteKeywordsDoNotRescueAResourceCall() throws Exception {
        write("first.robot", "*** Settings ***\nResource    wrapper.resource\n*** Test Cases ***\nFirst\n    Wrapper\n");
        write("second.robot", "*** Keywords ***\nHelper\n    No Operation\n*** Test Cases ***\nSecond\n    Helper\n");
        write("wrapper.resource", "*** Keywords ***\nWrapper\n    Helper\n");
        BuildResult result = build(directory, new BuildConfiguration());
        assertFalse(result.getErrors().isEmpty());
        TestCase first = result.getProjects().iterator().next().getTestCases().stream().filter(t -> t.getName().equals("First")).findFirst().get();
        assertEquals(1, new TestSizeCalculator().calculate(first).getUnresolvedCallCount());
    }
    @Test void sharedResourceUsesEachSuitesKeywordTarget() throws Exception {
        for(String name : List.of("first", "second")) {
            write(name + ".robot", "*** Settings ***\nResource    wrapper.resource\nResource    " + name + ".resource\n*** Test Cases ***\n" + name + "\n    Wrapper\n");
            write(name + ".resource", "*** Keywords ***\nHelper\n" + (name.equals("first") ? "    Should Be Equal    one    one\n" : "    Log    message\n"));
        }
        write("wrapper.resource", "*** Keywords ***\nWrapper\n    Helper\n");
        BuildResult result = build(directory, new BuildConfiguration());
        healthy(result);
        var tests = result.getProjects().iterator().next().getTestCases();
        var detector = new SmellDetector(Set.of(SmellMetric.Type.MISSING_ASSERTION));
        var pool = java.util.concurrent.Executors.newFixedThreadPool(2);
        try {
            List<java.util.concurrent.Future<?>> futures = new ArrayList<>();
            for(int repeat = 0; repeat < 3; repeat++) for(TestCase test : tests) {
                futures.add(pool.submit(() -> {
                    try {
                        var metrics = detector.computeMetrics(test, new SmellConfiguration());
                        assertEquals(test.getName().equals("first") ? 0.0 : 1.0, metrics.getRawValue(SmellMetric.Type.MISSING_ASSERTION));
                        assertEquals(0, new TestSizeCalculator().calculate(test).getUnresolvedCallCount());
                        assertNull(SuiteAnalysisContext.current());
                    } catch(InterruptedException error) { throw new RuntimeException(error); }
                }));
            }
            for(var future : futures) future.get();
        } finally { pool.shutdownNow(); }
        assertNull(SuiteAnalysisContext.current());
    }
    @Test void missingSiblingInAnotherSuiteDoesNotInvalidateTheValidSuite() throws Exception {
        write("first.robot", "*** Settings ***\nResource    wrapper.resource\nResource    helper.resource\n*** Test Cases ***\nFirst\n    Wrapper\n");
        write("second.robot", "*** Settings ***\nResource    wrapper.resource\n*** Test Cases ***\nSecond\n    Wrapper\n");
        write("wrapper.resource", "*** Keywords ***\nWrapper\n    Helper\n");
        write("helper.resource", "*** Keywords ***\nHelper\n    No Operation\n");
        BuildResult result = build(directory, new BuildConfiguration());
        assertFalse(result.getErrors().isEmpty());
        for(TestCase test : result.getProjects().iterator().next().getTestCases())
            assertEquals(test.getName().equals("First") ? 0 : 1, new TestSizeCalculator().calculate(test).getUnresolvedCallCount());
    }
    @Test void resourceCallsSeeSiblingResourcesImportedByTheirSuite() throws Exception {
        Path suite = write("suite.robot", "*** Settings ***\nResource    common/entry.resource\n*** Test Cases ***\nExample\n    Wrapper\n");
        write("common/entry.resource", "*** Settings ***\nResource    callers/wrapper.resource\nResource    helpers/helper.resource\n");
        write("common/callers/wrapper.resource", "*** Keywords ***\nWrapper\n    Helper\n");
        write("common/helpers/helper.resource", "*** Keywords ***\nHelper\n    No Operation\n");
        healthy(build(suite, new BuildConfiguration()));
    }
    @Test void nestedImportsResolveAgainstEachDeclaringResourceDirectory() throws Exception {
        Path suite = write("product/testcases/quality_attr/test.robot", "*** Settings ***\nResource    ${CURDIR}/../../../common/quality_attr/keywords/resource_file_one.resource\n" + CALL);
        Path first = write("common/quality_attr/keywords/resource_file_one.resource", "*** Settings ***\nResource    ${CURDIR}/../../cli/vm/keywords/resource_file_two.resource\n");
        write("common/cli/vm/keywords/resource_file_two.resource", KEYWORD);
        healthy(build(suite, new BuildConfiguration()));
        Files.writeString(first, "*** Settings ***\nResource    ${CURDIR}/../../../common/cli/vm/keywords/resource_file_two.resource\n");
        BuildResult repeatedCommon = build(suite, new BuildConfiguration());
        healthy(repeatedCommon);
        Resources imported = repeatedCommon.getSourceFile(first.toUri()).getSettings().getResources().get(0);
        assertEquals(directory.resolve("common/cli/vm/keywords/resource_file_two.resource"), imported.getTarget().get().getSource().asFile().toPath().normalize());
    }
    @Test void typedVariableValuesAreNotGuessedAsStringKeywordNames() throws Exception {
        Path suite = write("suite.robot", "*** Variables ***\n${keyword: int}    42\n*** Test Cases ***\nExample\n    Run Keyword    ${keyword}\n*** Keywords ***\n42\n    No Operation\n");
        BuildResult result = build(suite, new BuildConfiguration());
        assertEquals(1, new TestSizeCalculator().calculate(result.getProjects().iterator().next().getTestCases().iterator().next()).getUnresolvedCallCount());
    }
    @Test void repeatedSectionsRetainEarlierResourceImportsAndKeywordDefinitions() throws Exception {
        Path suite = write("suite.robot", "*** Settings ***\nResource    shared.resource\n*** Settings ***\nDocumentation    More settings\n"
                + "*** Test Cases ***\nFirst\n    Earlier Helper\n*** Test Cases ***\nSecond\n    Later Helper\n");
        write("shared.resource", "*** Keywords ***\nEarlier Helper\n    No Operation\n*** Keywords ***\nLater Helper\n    No Operation\n");
        BuildResult result = build(suite, new BuildConfiguration());
        healthy(result);
        assertEquals(2, result.getProjects().iterator().next().getTestCases().size());
        assertEquals(2, result.getProjects().iterator().next().getUserKeywords().size());
    }
    @Test void literalCatenateAndSetVariableTargetsResolveWithoutExecutingCode() throws Exception {
        Path suite = write("suite.robot", "*** Test Cases ***\nExample\n"
                + "    ${prefix}=    Set Variable    Helper\n    ${keyword}=    Catenate    ${prefix}    Name\n"
                + "    Run Keyword    ${keyword}\n    VAR    ${direct}    Helper Name\n    Run Keyword    ${direct}\n"
                + "*** Keywords ***\nHelper Name\n    No Operation\n");
        healthy(build(suite, new BuildConfiguration()));
    }
    @Test void reportedThreeParentPathAndTransitiveImportsResolveWithoutGlobalKeywordLookup() throws Exception {
        Path suite = write("product1/testcases/test_type/test.robot", "*** Settings ***\nResource    ${CURDIR}/../../../common/example/example.resource\n" + CALL);
        Path resource = write("common/example/example.resource", KEYWORD);
        healthy(build(suite, new BuildConfiguration()));
        Files.writeString(resource, "*** Settings ***\nResource    nested.resource\n");
        write("common/example/nested.resource", KEYWORD);
        byte[] before = Files.readAllBytes(suite);
        healthy(build(suite, new BuildConfiguration()));
        healthy(build(directory, new BuildConfiguration()));
        assertArrayEquals(before, Files.readAllBytes(suite));
        Files.writeString(suite, CALL);
        BuildResult missing = build(directory, new BuildConfiguration());
        TestCase test = missing.getProjects().iterator().next().getTestCases().iterator().next();
        assertEquals(1, new TestSizeCalculator().calculate(test).getUnresolvedCallCount(), "Unimported repository keywords must not become globally visible");
    }
    @Test void staticVariablesAndKnownCallerArgumentsResolveKeywordNames() throws Exception {
        Path suite = write("suite.robot", "*** Variables ***\n${keyword}    Helper\n*** Test Cases ***\nExample\n    Run Keyword    ${keyword}\n*** Keywords ***\nHelper\n    No Operation\n");
        healthy(build(suite, new BuildConfiguration()));
        Files.writeString(suite, "*** Variables ***\n${keyword}    Helper\n*** Test Cases ***\nExample\n    Wrapper    Helper\n*** Keywords ***\nWrapper\n    [Arguments]    ${keyword}\n    Run Keyword    ${keyword}\nHelper\n    No Operation\n");
        BuildResult dynamic = build(suite, new BuildConfiguration());
        TestCase test = dynamic.getProjects().iterator().next().getTestCases().iterator().next();
        assertEquals(0, new TestSizeCalculator().calculate(test).getUnresolvedCallCount());
    }

    private Path write(String name, String code) throws Exception {
        Path path = directory.resolve(name);
        Files.createDirectories(path.getParent());
        Files.writeString(path, code);
        return path;
    }

    private BuildResult build(Path suite, BuildConfiguration configuration) {
        return Builder.build(suite.toFile(), configuration, true);
    }

    private void healthy(BuildResult build) {
        assertTrue(build.getErrors().isEmpty(), () -> build.getErrors().getSourceErrors().toString());
        for(Project project : build.getProjects()) {
            for(TestCase test : project.getTestCases()) {
                assertEquals(0, new TestSizeCalculator().calculate(test).getUnresolvedCallCount());
            }
        }
    }

    private static final String KEYWORD = "*** Keywords ***\nHelper\n    No Operation\n";
    private static final String CALL = "*** Test Cases ***\nExample\n    Helper\n";

    @Test void builtinsAndNestedRelativeImportsPreserveBytesAndTokens() throws Exception {
        Path suite = write("suite.robot", "*** Settings ***\nResource    ${CURDIR}${/}a/shared.resource\n" + CALL);
        write("a/shared.resource", "*** Settings ***\nResource    ${CURDIR}/../b/nested.resource\n");
        write("b/nested.resource", KEYWORD);
        byte[] before = Files.readAllBytes(suite);
        BuildResult build = build(suite, new BuildConfiguration());
        healthy(build);
        assertArrayEquals(before, Files.readAllBytes(suite));
        Resources resource = build.getSourceFile(suite.toUri()).getSettings().getResources().get(0);
        assertEquals("${CURDIR}${/}a/shared.resource", resource.getFilePath().getText());
        assertEquals(12, resource.getFilePath().getStartOffset());
        assertEquals(3, build.getProjects().iterator().next().getSourceFiles().size());
    }

    @Test void executionDirectoryIsExplicitAndOtherwiseDefaultsToProjectRoot() throws Exception {
        Path suite = write("suite.robot", "*** Settings ***\nResource    ${EXECDIR}/shared.resource\n" + CALL);
        write("shared.resource", KEYWORD);
        healthy(build(suite, new BuildConfiguration()));
        Files.delete(directory.resolve("shared.resource"));
        write("run/shared.resource", KEYWORD);
        BuildConfiguration config = new BuildConfiguration();
        config.setExecutionDirectory(directory.resolve("run").toFile());
        healthy(build(suite, config));
    }

    @Test void configuredVariablesNormalizeNamesAndDoNotInterpretReplacementCharacters() throws Exception {
        Path folder = directory.resolve("resources with $1 space");
        write("resources with $1 space/shared.resource", KEYWORD);
        Path suite = write("suite.robot", "*** Settings ***\nResource    ${global resources DIR}/shared.resource\n"
                + "*** Variables ***\n${GLOBAL_RESOURCES_DIR}    wrong\n" + CALL);
        BuildConfiguration config = new BuildConfiguration();
        config.setImportVariables(Map.of("${GLOBAL_RESOURCES_DIR}", folder.toString()));
        healthy(build(suite, config));
    }

    @Test void localScalarVariablesCanReferToEachOther() throws Exception {
        write("resources/shared.resource", KEYWORD);
        Path suite = write("suite.robot", "*** Settings ***\nResource    ${ROOT}/${FILE}\n"
                + "*** Variables ***\n${ROOT}    ${CURDIR}/resources\n${FILE}    shared.resource\n" + CALL);
        healthy(build(suite, new BuildConfiguration()));
    }

    @Test void importedScalarUsesTheDirectoryOfItsDefiningResource() throws Exception {
        write("config/paths.resource", "*** Variables ***\n${HELPERS}    ${CURDIR}/../helpers\n");
        write("helpers/shared.resource", KEYWORD);
        Path suite = write("suite.robot", "*** Settings ***\nResource    config/paths.resource\nResource    ${HELPERS}/shared.resource\n" + CALL);
        healthy(build(suite, new BuildConfiguration()));
    }

    @Test void configuredValuesDoNotLeakBetweenBuilds() throws Exception {
        write("first/shared.resource", KEYWORD);
        Path suite = write("suite.robot", "*** Settings ***\nResource    ${ROOT}/shared.resource\n" + CALL);
        BuildConfiguration config = new BuildConfiguration();
        config.setImportVariables(Map.of("ROOT", directory.resolve("first").toString()));
        healthy(build(suite, config));
        BuildResult missing = build(suite, new BuildConfiguration());
        assertFalse(missing.getErrors().isEmpty());
        assertEquals(1, missing.getProjects().iterator().next().getSourceFiles().size());
    }

    @Test void unknownVariablesAreReportedAtImportWithoutCreatingPhantomFiles() throws Exception {
        Path suite = write("suite.robot", "*** Settings ***\nResource    ${UNKNOWN}/shared.resource\n*** Test Cases ***\nExample\n    No Operation\n");
        BuildResult build = build(suite, new BuildConfiguration());
        assertEquals(1, build.getErrors().in(build.getSourceFile(suite.toUri()).getSource()).getSymbolErrors().size());
        assertEquals(1, build.getProjects().iterator().next().getSourceFiles().size());
        assertEquals(0, new TestSizeCalculator().calculate(build.getProjects().iterator().next().getTestCases().iterator().next()).getUnresolvedCallCount());
    }

    @Test void cyclicScalarDefinitionsStopAndRemainErrors() throws Exception {
        Path suite = write("suite.robot", "*** Settings ***\nResource    ${A}/shared.resource\n*** Variables ***\n${A}    ${B}\n${B}    ${A}\n*** Test Cases ***\nExample\n    No Operation\n");
        assertFalse(build(suite, new BuildConfiguration()).getErrors().isEmpty());
    }

    @Test void environmentValuesAndDefaultsAreSupported() throws Exception {
        String absent = "IKORA_TEST_MISSING_" + UUID.randomUUID().toString().replace("-", "");
        write("shared.resource", KEYWORD);
        Path suite = write("suite.robot", "");
        // Environment defaults are literal; scalar expansion is written outside the default.
        Files.writeString(suite, "*** Settings ***\nResource    ${CURDIR}/%{" + absent + "=shared.resource}\n" + CALL);
        healthy(build(suite, new BuildConfiguration()));
        String env = System.getenv().entrySet().stream().filter(e -> e.getValue().matches("[A-Za-z0-9_-]+"))
                .findFirst().orElseThrow().getKey();
        // Verify real environment substitution separately, without executing variable files.
        Files.writeString(suite, "*** Settings ***\nVariables    %{" + env + "}\n*** Test Cases ***\nExample\n    No Operation\n");
        BuildResult build = build(suite, new BuildConfiguration());
        assertEquals(System.getenv(env), build.getSourceFile(suite.toUri()).getSettings().getVariableFiles().get(0).getResolvedName());
    }

    @Test void resourceImportCyclesAndExternalRelativePathsAreFinite() throws Exception {
        Path suite = write("tests/suite.robot", "*** Settings ***\nResource    ../shared.resource\n" + CALL);
        write("shared.resource", "*** Settings ***\nResource    tests/suite.robot\n" + KEYWORD);
        BuildResult build = build(suite, new BuildConfiguration());
        healthy(build);
        assertEquals(2, build.getProjects().iterator().next().getSourceFiles().size());
    }

    @Test void missingResolvedResourceRemainsAnIoError() throws Exception {
        Path suite = write("suite.robot", "*** Settings ***\nResource    ${CURDIR}/absent.resource\n*** Test Cases ***\nExample\n    No Operation\n");
        BuildResult build = build(suite, new BuildConfiguration());
        assertFalse(build.getErrors().isEmpty());
        assertEquals(2, build.getProjects().iterator().next().getSourceFiles().size());
    }

    @Test void variableLibraryModuleNamesRetainNamespaceMatching() throws Exception {
        Path suite = write("suite.robot", "*** Settings ***\nLibrary    ${LIB}\n*** Test Cases ***\nExample\n    OperatingSystem.Remove Files    one    two\n");
        BuildConfiguration config = new BuildConfiguration();
        config.setImportVariables(Map.of("LIB", "OperatingSystem"));
        healthy(build(suite, config));
    }

    @Test void pythonLibraryPathsUseResolvedMetadataAndRetainAliases() throws Exception {
        Path library = write("local libs/Example.py", "raise RuntimeError('must not execute')\n");
        String identifier = library.toString().replace("\\", "\\\\");
        Path metadata = write("metadata.json", "[{\"name\":\"" + identifier + "\",\"keywords\":[{\"name\":\"Work\",\"type\":\"UNKNOWN\",\"signature\":true,\"arguments\":[]}]}]");
        Path suite = write("suite.robot", "*** Settings ***\nLibrary    ${CURDIR}/local libs/Example.py    WITH NAME    Local\n*** Test Cases ***\nExample\n    Local.Work\n");
        String previous = System.getProperty("ikora.libraryMetadata");
        System.setProperty("ikora.libraryMetadata", metadata.toString());
        try {
            healthy(build(suite, new BuildConfiguration()));
        } finally {
            if(previous == null) System.clearProperty("ikora.libraryMetadata");
            else System.setProperty("ikora.libraryMetadata", previous);
        }
    }

    @Test void variablesImportsKeepOriginalTokenAndExposeResolvedIdentifier() throws Exception {
        Path suite = write("suite.robot", "*** Settings ***\nVariables    ${CURDIR}/values.py\n*** Test Cases ***\nExample\n    No Operation\n");
        write("values.py", "raise RuntimeError('must not execute')\n");
        BuildResult build = Builder.build(suite.toFile(), new BuildConfiguration(), false);
        assertTrue(build.getErrors().isEmpty());
        VariableFile variables = build.getSourceFile(suite.toUri()).getSettings().getVariableFiles().get(0);
        assertEquals("${CURDIR}/values.py", variables.getDefinitionToken().getText());
        assertEquals(directory.resolve("values.py"), Path.of(variables.getResolvedName()));
    }

    @Test void unknownLibraryAndVariableImportsRemainVisibleErrors() throws Exception {
        Path suite = write("suite.robot", "*** Settings ***\nLibrary    ${UNKNOWN}/Example.py\nVariables    ${UNKNOWN}/values.py\n*** Test Cases ***\nExample\n    No Operation\n");
        BuildResult build = build(suite, new BuildConfiguration());
        assertEquals(2, build.getErrors().in(build.getSourceFile(suite.toUri()).getSource()).getSymbolErrors().size());
    }


    @Test void relativeAnalysisEntryStillGivesAnAbsoluteCurdir() throws Exception {
        Path suite = write("suite.robot", "*** Settings ***\nResource    ${CURDIR}/shared.resource\n" + CALL);
        write("shared.resource", KEYWORD);
        Path relative = Path.of("").toAbsolutePath().relativize(suite);
        healthy(build(relative, new BuildConfiguration()));
    }

    @Test void unsupportedItemAccessDoesNotBecomeAGuessedFilename() throws Exception {
        Path suite = write("suite.robot", "*** Settings ***\nResource    ${ROOT}[0]/shared.resource\n*** Test Cases ***\nExample\n    No Operation\n");
        BuildConfiguration config = new BuildConfiguration();
        config.setImportVariables(Map.of("ROOT", "resources"));
        BuildResult build = build(suite, config);
        assertEquals(1, build.getProjects().iterator().next().getSourceFiles().size());
        assertEquals(1, build.getErrors().in(build.getSourceFile(suite.toUri()).getSource()).getSymbolErrors().size());
    }


    private SourceFile file(Project project, String name) throws Exception {
        Path path = Files.createFile(directory.resolve(name));
        SourceFile file = new SourceFile(project, new Source(path.toFile()));
        project.getFiles().put(file.getName(), file);
        return file;
    }

    private void imports(SourceFile from, SourceFile to) {
        from.getSettings().addResources(new Resources(Token.fromString("Resource"),
                Token.fromString(to.getPath()), new NodeList<>()));
    }

    private Library library(SourceFile file, String name) {
        Library library = new Library(Token.fromString("Library"),
                Token.fromString(name), new NodeList<>());
        file.getSettings().addLibrary(library);
        return library;
    }

    @Test void collectsDirectAndNestedLibraries() throws Exception {
        Project project = new Project(new Source(directory.toFile()));
        SourceFile root = file(project, "test.robot");
        SourceFile first = file(project, "first.resource");
        SourceFile second = file(project, "second.resource");
        imports(root, first);
        imports(first, second);
        Library own = library(root, "Own");
        Library direct = library(first, "Direct");
        Library nested = library(second, "Nested");
        assertEquals(Set.of(own, direct, nested), root.getAllLibraries());
    }

    @Test void handlesCyclicAndSelfImports() throws Exception {
        Project project = new Project(new Source(directory.toFile()));
        SourceFile root = file(project, "test.robot");
        SourceFile resource = file(project, "cycle.resource");
        imports(root, root);
        imports(root, resource);
        imports(resource, root);
        Library own = library(root, "Own");
        Library nested = library(resource, "Nested");
        assertEquals(Set.of(own, nested), root.getAllLibraries());
    }

    @Test void handlesSharedImportsWithoutDuplicateLibraries() throws Exception {
        Project project = new Project(new Source(directory.toFile()));
        SourceFile root = file(project, "test.robot");
        SourceFile left = file(project, "left.resource");
        SourceFile right = file(project, "right.resource");
        SourceFile shared = file(project, "shared.resource");
        imports(root, left);
        imports(root, right);
        imports(left, shared);
        imports(right, shared);
        Library expected = library(shared, "Shared");
        assertEquals(Set.of(expected), root.getAllLibraries());
    }
}
