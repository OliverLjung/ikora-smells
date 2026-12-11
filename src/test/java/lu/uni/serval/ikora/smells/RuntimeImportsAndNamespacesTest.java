package lu.uni.serval.ikora.smells;

import java.nio.file.*;
import java.util.*;
import lu.uni.serval.ikora.core.BuildConfiguration;
import lu.uni.serval.ikora.core.analytics.TestSizeCalculator;
import lu.uni.serval.ikora.core.builder.*;
import lu.uni.serval.ikora.core.model.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class RuntimeImportsAndNamespacesTest {
    @Test void wrappedRuntimeImportLetsAResourceDispatchToItsOwnKeywords() throws Exception {
        write("names.yaml", "ResourceChoice: Local Target\n");
        write("names.py", "def produce_name(): return 'Local Target'\n");
        write("late.resource", """
                *** Settings ***
                Variables    names.yaml
                Library    names.py
                *** Keywords ***
                Resource Entry
                    ${choice}=    Produce Name
                    Run Keyword    ${choice}
                    Run Keyword    ${ResourceChoice}
                Local Target
                    No Operation
                """);
        var result = build("", """
                Before Import
                    Resource Entry
                After Import
                    Load Resource
                    Resource Entry
                *** Keywords ***
                Load Resource
                    Run Keyword    Import Resource    ${CURDIR}/late.resource
                """);
        var test = result.getProjects().iterator().next().getTestCases().stream()
                .filter(item -> item.getName().equals("After Import")).findFirst().orElseThrow();
        var targets = new HashMap<String, String>();
        var size = new TestSizeCalculator().calculate(test, (call, keyword) -> {
            if(keyword instanceof UserKeyword user && user.getName().equals("Local Target"))
                targets.put(call.getName(), user.getSourceFile().getSource().asFile().getName());
        });
        assertEquals(0, size.getUnresolvedCallCount());
        assertEquals(Map.of("${choice}", "late.resource", "${ResourceChoice}", "late.resource"), targets);
        var before = size(result, "Before Import");
        assertEquals(1, before.getUnresolvedCallCount());
        assertEquals("keyword_not_found", before.getUnresolvedCalls().get(0).getResolutionReason());
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {
            "${target}    Produce Scalar\n    Run Keyword    ${target}",
            "${targets}    Produce Mapping\n    Run Keyword    ${targets}[key]",
            "@{targets}    Produce List\n    Run Keyword    ${targets}[0]",
            "${targets}    Produce Larger Mapping\n    Run Keyword    ${targets}[target]",
            "@{targets}    Produce Larger List\n    Run Keyword    ${targets}[2]"
    })
    void selectsLiteralReturnsFromPythonWithoutExecutingTheKeyword(String steps) throws Exception {
        write("values.py", "def produce_scalar(): return 'Expected'\n"
                + "def produce_mapping(): return {'key': 'Expected'}\n"
                + "def produce_list(): return ['Expected']\n"
                + "def produce_larger_mapping(): return {'other': 'Wrong', 'target': 'Expected'}\n"
                + "def produce_larger_list(): return ['First', 'Second', 'Expected']\n");
        var result = build("Library    values.py\n", "Example\n    " + steps
                + "\n*** Keywords ***\nExpected\n    No Operation\n");
        var test = result.getProjects().iterator().next().getTestCases().iterator().next();
        var selected = new HashSet<String>();
        var size = new TestSizeCalculator().calculate(test, (call, keyword) -> {
            if(keyword instanceof UserKeyword user) selected.add(user.getName());
        });
        assertEquals(0, size.getUnresolvedCallCount());
        assertEquals(Set.of("Expected"), selected);
    }

    @Test void resolvesOnlyTheImmediateExpansionOfALiteralPythonGenerator() throws Exception {
        write("values.py", "def produce_targets():\n    yield 'First Action'\n    yield 'Second Action'\n");
        var result = build("Library    values.py\n", """
                Fresh Generator
                    ${targets}=    Produce Targets
                    FOR    ${target}    IN    @{targets}
                        Run Keyword    ${target}
                    END
                Generator That May Be Consumed
                    ${targets}=    Produce Targets
                    Log Many    @{targets}
                    FOR    ${target}    IN    @{targets}
                        Run Keyword    ${target}
                    END
                *** Keywords ***
                First Action
                    No Operation
                Second Action
                    No Operation
                """);
        var test = result.getProjects().iterator().next().getTestCases().stream()
                .filter(item -> item.getName().equals("Fresh Generator")).findFirst().orElseThrow();
        var selected = new HashSet<String>();
        var size = new TestSizeCalculator().calculate(test, (call, keyword) -> {
            if(keyword instanceof UserKeyword user) selected.add(user.getName());
        });
        assertEquals(0, size.getUnresolvedCallCount());
        assertEquals(Set.of("First Action", "Second Action"), selected);
        assertEquals(1, size(result, "Generator That May Be Consumed").getUnresolvedCallCount());
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {
            "${preferred}    Preferred\n    Set Library Search Order    ${preferred}    Alpha",
            "Run Keyword    Set Library Search Order    Beta    Alpha",
            "Select Beta"
    })
    void observesSearchOrderThroughLiteralReturningKeywordsAndWrappers(String before) throws Exception {
        write("first.py", "def shared(): return 'wrong'\n");
        write("second.py", "def shared(): return 'right'\n");
        write("selector.py", "def preferred(): return 'Beta'\n");
        var result = build("Library    first.py    AS    Alpha\nLibrary    second.py    AS    Beta\nLibrary    selector.py\n",
                "Example\n    " + before + "\n    Shared\n*** Keywords ***\nSelect Beta\n"
                        + "    Set Library Search Order    Beta    Alpha\n");
        var test = result.getProjects().iterator().next().getTestCases().iterator().next();
        var selected = new ArrayList<String>();
        var size = new TestSizeCalculator().calculate(test, (call, keyword) -> {
            if(call.getName().equals("Shared") && keyword instanceof lu.uni.serval.ikora.core.libraries.LibraryKeyword library)
                selected.add(library.getLibraryName());
        });
        assertEquals(0, size.getUnresolvedCallCount());
        assertEquals(1, selected.size());
        assertTrue(selected.get(0).endsWith("second.py"), selected::toString);
    }

    @Test void readOnlyCollectionCallsLeaveOriginalDispatchTargetsAvailable() throws Exception {
        var result = build("Library    Collections\n", """
                Example
                    ${items}=    Create List    First Action    Second Action
                    ${matches}=    Get Matches    ${items}    * Action
                    Run Keyword    ${items}[0]
                    ${unique}=    Remove Duplicates    ${items}
                    Run Keyword    ${items}[1]
                *** Keywords ***
                First Action
                    No Operation
                Second Action
                    No Operation
                """);
        var test = result.getProjects().iterator().next().getTestCases().iterator().next();
        var targets = new HashMap<String, String>();
        var size = new TestSizeCalculator().calculate(test, (call, keyword) -> {
            if(call.getName().startsWith("${items}[")) targets.put(call.getName(), keyword.getName());
        });
        assertEquals(0, size.getUnresolvedCallCount());
        assertEquals(Map.of("${items}[0]", "First Action", "${items}[1]", "Second Action"), targets);
    }

    @Test void unrelatedRuntimeResourceCannotMaskALiteralLibraryCallAfterExhaustion() throws Exception {
        write("active.py", "def selected():\n    pass\n");
        write("other.resource", "*** Keywords ***\nSelected\n    No Operation\n");
        var result = build("Library    active.py\n", """
                Example
                    Selected
                *** Keywords ***
                Unused
                    Import Resource    ${CURDIR}/other.resource
                """);
        var test = result.getProjects().iterator().next().getTestCases().iterator().next();
        var call = test.getStep(0).getKeywordCall().orElseThrow();
        try(var scope = SuiteAnalysisContext.forSizeAnalysis(test)) {
            SuiteAnalysisContext.chargeAnalysis(1_000_001, call, AnalysisBudgetTrace.Phase.CONTROL_FLOW);
            assertTrue(SuiteAnalysisContext.analysisBudgetExhausted());
            assertTrue(call.getKeyword().orElseThrow() instanceof lu.uni.serval.ikora.core.libraries.LibraryKeyword selected
                    && selected.getLibraryName().endsWith("active.py"));
        }
    }

    @Test void aLiteralLibraryCallIgnoresAnUnreachableCompetingRuntimeImport() throws Exception {
        write("first.py", "def shared():\n    return 'right'\n");
        write("other.py", "def shared():\n    return 'wrong'\n");
        write("suite.robot", """
                *** Settings ***
                Library    first.py
                *** Test Cases ***
                Example
                    Prepare
                    Shared
                *** Keywords ***
                Prepare
                    TRY
                        No Operation
                    FINALLY
                        No Operation
                    END
                Unused
                    Import Library    ${CURDIR}/other.py
                """);
        String property = "ikora.analysis.workBudget";
        String previous = System.getProperty(property);
        System.setProperty(property, "4");
        try {
            var result = Builder.build(root.toFile(), config(), true);
            var test = result.getProjects().iterator().next().getTestCases().iterator().next();
            try(var context = SuiteAnalysisContext.forSizeAnalysis(test)) {
                assertTrue(SuiteAnalysisContext.chargeAnalysis(4, test.getStep(0), AnalysisBudgetTrace.Phase.CONTROL_FLOW));
                assertTrue(test.getStep(1).getKeywordCall().orElseThrow().getKeyword().isPresent());
            }
            var libraries = new ArrayList<String>();
            var size = new TestSizeCalculator().calculate(test, (call, keyword) -> {
                if(call.getName().equals("Shared")
                        && keyword instanceof lu.uni.serval.ikora.core.libraries.LibraryKeyword library)
                    libraries.add(library.getLibraryName());
            });
            assertEquals(0, size.getUnresolvedCallCount());
            assertEquals(1, libraries.size());
            assertTrue(libraries.get(0).endsWith("first.py"), libraries::toString);
        } finally {
            if(previous == null) System.clearProperty(property);
            else System.setProperty(property, previous);
        }
    }

    @Test void orderedSiblingSuitesCanReadAGlobalSetByAnEarlierTest() throws Exception {
        write("01_seed.robot", "*** Test Cases ***\nSeed\n    Set Global Variable    ${TARGET}    Local Target\n");
        Path consumer = write("03_consume.robot", "*** Test Cases ***\nConsumer\n    Run Keyword    ${TARGET}\n"
                + "*** Keywords ***\nLocal Target\n    No Operation\n");

        resolved(Builder.build(root.toFile(), config(), true), "Consumer");
        assertEquals(1, size(Builder.build(consumer.toFile(), config(), true), "Consumer").getUnresolvedCallCount());

        write("02_unknown.robot", "*** Test Cases ***\nUnknown Effects\n    Run Keyword    ${opaque}\n");
        var calls = size(Builder.build(root.toFile(), config(), true), "Consumer").getUnresolvedCalls();
        assertEquals(1, calls.size());
        assertEquals("dynamic_target", calls.get(0).getResolutionReason());
    }

    @Test void anEarlierTestInTheConsumerSuiteCanUpdateTheInheritedGlobal() throws Exception {
        write("01_seed.robot", "*** Test Cases ***\nSeed\n    Set Global Variable    ${TARGET}    First Target\n");
        write("02_consume.robot", """
                *** Test Cases ***
                Change The Target
                    Set Global Variable    ${TARGET}    Replacement Target
                Consumer
                    Run Keyword    ${TARGET}
                *** Keywords ***
                Replacement Target
                    No Operation
                """);
        resolved(Builder.build(root.toFile(), config(), true), "Consumer");
    }

    @Test void librarySearchOrderPreventsAFalseMissingSymbolDiagnostic() throws Exception {
        write("first.py", "def shared():\n    pass\n");
        write("second.py", "def shared():\n    pass\n");
        String imports = "Library    first.py    AS    First\nLibrary    second.py    AS    Second\n";
        resolved(build(imports + "Test Setup    BuiltIn.Set Library Search Order    Second    First\n",
                "Example\n    Run Keyword    Shared\n"), "Example");
        var ambiguous = build(imports, "Example\n    Shared\n");
        assertFalse(ambiguous.getErrors().isEmpty());
        assertEquals(1, size(ambiguous, "Example").getUnresolvedCallCount());
    }

    @Test void aComputedResourceDispatchHasNoSpuriousLinkingDiagnostic() throws Exception {
        write("assets/actions.resource", "*** Keywords ***\nTarget Action\n    No Operation\n");
        resolved(build("", """
                Example
                    ${path}    Set Variable    ${CURDIR}/assets/actions.resource
                    Import Resource    ${path}
                    ${name}    Set Variable    actions.Target Action
                    Run Keyword    ${name}
                """), "Example");
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"after", "assertions", "resource", "library", "unknown", "scoped", "indexed", "computed_key"})
    void aRepeatedResourceGraphDoesNotReplayEachPathForImports(String variant) throws Exception {
        var resource = new StringBuilder("*** Keywords ***\n");
        int depth = 18;
        for(int level = 0; level < depth; level++) {
            resource.append(("Descend %d\n    Descend %d\n    Run Keyword    Descend %d\n")
                    .formatted(level, level + 1, level + 1));
        }
        resource.append("Descend ").append(depth).append(switch(variant) {
            case "resource" -> "\n    Import Resource    ${CURDIR}/assets/late.resource\n";
            case "library" -> "\n    Import Library    ${CURDIR}/assets/late.py\n";
            case "assertions" -> "\n    Should Be Equal    known    known\n";
            case "unknown", "computed_key" -> "\n    Import Resource    ${runtime_file}[${runtime_key}]\n";
            case "scoped" -> "\n    Import Resource    ${runtime_file}\n";
            case "indexed" -> "\n    Import Resource    ${runtime_file}[path]\n";
            default -> "\n    No Operation\n";
        });
        write("deep.resource", resource.toString());
        boolean library = variant.equals("library");
        boolean unknown = variant.equals("unknown");
        boolean computedKey = variant.equals("computed_key");
        boolean indexed = variant.equals("indexed") || computedKey;
        boolean scoped = variant.equals("scoped") || indexed;
        String file = library ? "late.py" : "late.resource";
        write("assets/" + file, library ? "def imported_action():\n    pass\n"
                : "*** Keywords ***\nImported Action\n    No Operation\n");
        if(scoped) write("assets/other.resource", "*** Keywords ***\nImported Action\n    No Operation\n");
        var tests = new StringBuilder("""
                Before Import
                    late.Imported Action
                """);
        if(unknown) tests.append("""
                Register Import Candidate
                    Import Resource    ${CURDIR}/assets/late.resource
                    late.Imported Action
                """);
        for(int index = 0; index < (unknown ? 1 : 12); index++) {
            String namespace = scoped && index % 2 == 1 ? "other" : "late";
            tests.append("Example ").append(index).append('\n');
            if(indexed) tests.append("    ${paths}=    Create Dictionary    path=${CURDIR}/assets/").append(namespace)
                    .append(".resource\n    VAR    ${runtime_file}    ${paths}    scope=TEST\n");
            else if(scoped) tests.append("    VAR    ${runtime_file}    ${CURDIR}/assets/").append(namespace)
                    .append(".resource    scope=TEST\n");
            if(computedKey) tests.append("    VAR    ${runtime_key}    path    scope=TEST\n");
            tests.append("    Descend 0\n");
            if(variant.equals("after") || variant.equals("assertions")) tests.append("""
                        ${path}=    Set Variable    ${CURDIR}/assets/late.resource
                        Import Resource    ${path}
                    """);
            tests.append("    ").append(namespace).append(".Imported Action\n");
        }
        assertTimeoutPreemptively(java.time.Duration.ofSeconds(15), () -> {
            BuildResult result = build("Resource    deep.resource\n", tests.toString());
            try(var detector = SmellDetector.all().openSession()) {
                var testCases = result.getProjects().iterator().next().getTestCases();
                var calculator = new TestSizeCalculator();
                for(TestCase test : testCases) {
                    if(test.getName().equals("Before Import")) {
                        assertEquals(1, calculator.calculate(test).getUnresolvedCallCount());
                        continue;
                    }
                    var smells = detector.computeMetrics(test, new SmellConfiguration());
                    assertEquals(SmellDetector.all().getNumberMetrics(), smells.getNumberMetrics());
                    Set<String> imported = new HashSet<>();
                    var size = calculator.calculate(test, (call, target) -> {
                        if(call.getName().endsWith(".Imported Action")) {
                            if(target instanceof UserKeyword user) imported.add(user.getSourceFile().getSource().asFile().getName());
                            else if(target instanceof lu.uni.serval.ikora.core.libraries.LibraryKeyword selected)
                                imported.add(Path.of(selected.getLibraryName()).getFileName().toString());
                        }
                    });
                    if(unknown && test.getName().startsWith("Example")) {
                        assertTrue(imported.isEmpty());
                        assertEquals(1, size.getUnresolvedCallCount());
                        var unresolved = size.getUnresolvedCalls().get(0);
                        assertEquals("keyword_not_found", unresolved.getResolutionReason());
                        assertNull(unresolved.getDynamicOrigin());
                        assertTrue(size.getAnalysisWorkJson().contains("\"stop_reason\":\"completed\""), size::getAnalysisWorkJson);
                    } else {
                        int index = scoped ? Integer.parseInt(test.getName().substring("Example ".length())) : 0;
                        assertEquals(Set.of(index % 2 == 1 ? "other.resource" : file), imported);
                        assertEquals(0, size.getUnresolvedCallCount());
                    }
                }
            }
        });
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"1000000000", "10000000000"})
    void largeWorkRequestsReuseComputedImportEffects(String budget) throws Exception {
        String property = "ikora.analysis.workBudget";
        String previous = System.getProperty(property);
        System.setProperty(property, budget);
        try {
            aRepeatedResourceGraphDoesNotReplayEachPathForImports("unknown");
        } finally {
            if(previous == null) System.clearProperty(property);
            else System.setProperty(property, previous);
        }
    }

    @Test void aRuntimeVariableImportCanSupplyAnAliasedDispatchWithoutADiagnostic() throws Exception {
        write("assets/targets.yaml", "alias: Loaded\nkeyword: Target Action\n");
        write("assets/actions.py", "def target_action():\n    pass\n");
        resolved(build("", """
                Example
                    Import Variables    ${CURDIR}/assets/targets.yaml
                    ${namespace}    Set Variable    ${alias}
                    Import Library    ${CURDIR}/assets/actions.py    AS    ${namespace}
                    Run Keyword    ${namespace}.${keyword}
                """), "Example");
    }

    @Test void directAndTransitiveDefinitionsConflictFromSuiteButSameFileWinsWithinResource() throws Exception {
        write("a.resource", "*** Settings ***\nResource    b.resource\n*** Keywords ***\n"
                + "X\n    No Operation\nDispatch\n    X\n");
        write("b.resource", "*** Keywords ***\nX\n    Missing In B\n");
        BuildResult result = build("Resource    a.resource\n", "Ambiguous\n    X\n"
                + "Same File\n    Dispatch\nQualified\n    b.X\n");
        assertEquals(1, size(result, "Ambiguous").getUnresolvedCallCount());
        assertEquals("X", size(result, "Ambiguous").getUnresolvedCalls().get(0).getKeyword());
        assertEquals(0, size(result, "Same File").getUnresolvedCallCount());
        assertEquals("Missing In B", size(result, "Qualified").getUnresolvedCalls().get(0).getKeyword());
        TestCase test = result.getProjects().iterator().next().getTestCases().iterator().next();
        assertEquals(2, test.getSourceFile().findUserKeyword(Token.fromString("X")).size());
    }

    @Test void aResourceImportDoesNotHideAConflictingSuiteSibling() throws Exception {
        write("caller.resource", "*** Settings ***\nResource    b.resource\n*** Keywords ***\nDispatch\n    X\n");
        write("b.resource", "*** Keywords ***\nX\n    No Operation\n");
        write("c.resource", "*** Keywords ***\nX\n    No Operation\n");
        for(String imports : List.of("Resource    caller.resource\nResource    c.resource\n",
                "Resource    c.resource\nResource    caller.resource\n")) {
            BuildResult result = build(imports, "Example\n    Dispatch\n");
            assertEquals(1, size(result, "Example").getUnresolvedCallCount());
            assertEquals("X", size(result, "Example").getUnresolvedCalls().get(0).getKeyword());
        }
    }

    @Test void publicAndExactResourceKeywordsWinAtTheirRespectivePriorities() throws Exception {
        write("a.resource", "*** Keywords ***\nChoose\n    [Tags]    robot:private\n    Missing Private\n"
                + "Open ${item}\n    Missing Embedded\n");
        write("b.resource", "*** Keywords ***\nChoose\n    No Operation\nOpen Door\n    No Operation\n");
        BuildResult result = build("Resource    a.resource\nResource    b.resource\n", "Example\n    Choose\n    Open Door\n");
        assertEquals(0, size(result, "Example").getUnresolvedCallCount());
    }

    @Test void wrappedSuiteSetupImportDoesNotLeakIntoOtherSuitesOrSharedResourceInvocations() throws Exception {
        library();
        write("init.resource","*** Keywords ***\nInitialize\n    Import Library    ${CURDIR}/ClusterLib.py    AS    Loaded\n");
        write("shared.resource","*** Keywords ***\nDispatch\n    Loaded.Get\n");
        write("included.robot","*** Settings ***\nResource    init.resource\nResource    shared.resource\n"
                + "Suite Setup    BuiltIn.Run Keywords    Initialize    AND    No Operation\n*** Test Cases ***\nIncluded\n    Dispatch\n");
        write("excluded.robot","*** Settings ***\nResource    init.resource\nResource    shared.resource\n"
                + "*** Test Cases ***\nExcluded\n    Dispatch\n");
        BuildResult result=Builder.build(root.toFile(),config(),true);
        assertEquals(1,size(result,"Excluded").getUnresolvedCallCount());
        assertEquals(0,size(result,"Included").getUnresolvedCallCount());
        assertEquals(1,size(result,"Excluded").getUnresolvedCallCount());
    }
    @Test void missingLibraryFileIsReportedBeforeAttemptingPython() throws Exception {
        Path suite=write("suite.robot","*** Settings ***\nLibrary    ${CURDIR}/missing/Absent.py    AS    Missing\n"
                + "*** Test Cases ***\nExample\n    Missing.Get\n");
        BuildConfiguration config=config(); config.setLibdocPython("must-not-start-missing-library-python");
        BuildResult result=Builder.build(suite.toFile(),config,true);
        assertEquals(1,size(result,"Example").getUnresolvedCallCount());
        String report=Files.readString(root.resolve("libraries.json"));
        assertTrue(report.contains("library_file_not_found"));
        assertTrue(report.contains("unresolved_import"));
        assertFalse(report.contains("Cannot start configured Python"));
    }
    @Test void incorrectModuleLetterCaseIsReportedWithoutGuessingAnAlias() throws Exception {
        write("CaseSensitiveLib.py","def exported_keyword(): pass\n");
        BuildResult result=build("Library    casesensitivelib\n","Example\n    Exported Keyword\n");
        assertEquals(1,size(result,"Example").getUnresolvedCallCount());
        String report=Files.readString(root.resolve("libraries.json"));
        assertTrue(report.contains("import_name_case_mismatch"),report);
        assertTrue(report.contains("CaseSensitiveLib"));
        assertTrue(report.contains("unresolved_import"));
    }
    @Test void suiteSetupRuntimeImportsSurviveRunKeywordsNamedArgumentsAndContinuations() throws Exception {
        library();
        write("init.resource", "*** Keywords ***\nInitialize\n    [Arguments]    ${arg_a}=${False}    ${arg_b}=${False}\n"
                + "    Import Library    ${CURDIR}/ClusterLib.py\n");
        for(String setup : List.of("Initialize", "Run Keywords    Initialize    AND    No Operation",
                "Run Keywords    Initialize    arg_a=${True}\n...    arg_b=${True}    AND    No Operation",
                "Run Keywords    Initialize    No Operation")) {
            resolved(build("Resource    init.resource\nSuite Setup    " + setup + "\n",
                    "Example\n    ClusterLib.Get\n    Reload Config\n"), "Example");
        }
    }
    @Test void everySmellMetricUsesSuiteNamespaceForQualifiedHyphenatedSiblingResources() throws Exception {
        write("helper.resource","*** Keywords ***\nDispatch\n    hyphen-name.Validate Value\n");
        write("hyphen-name.resource","*** Keywords ***\nValidate Value\n    Should Be Equal    literal    literal\n");
        write("included.robot","*** Settings ***\nResource    helper.resource\nResource    hyphen-name.resource\n*** Test Cases ***\nIncluded\n    Dispatch\n");
        write("excluded.robot","*** Settings ***\nResource    helper.resource\n*** Test Cases ***\nExcluded\n    Dispatch\n");
        BuildResult contextual=Builder.build(root.toFile(),config(),true);
        TestCase included=contextual.getProjects().iterator().next().getTestCases().stream().filter(t -> t.getName().equals("Included")).findFirst().orElseThrow();
        TestCase excluded=contextual.getProjects().iterator().next().getTestCases().stream().filter(t -> t.getName().equals("Excluded")).findFirst().orElseThrow();
        SmellConfiguration options=new SmellConfiguration();
        options.setClones(lu.uni.serval.ikora.core.analytics.clones.KeywordCloneDetection.findClones(contextual.getProjects()));
        var before=SmellDetector.all().computeMetrics(included,options);
        SmellDetector.all().computeMetrics(excluded,options);
        var after=SmellDetector.all().computeMetrics(included,options);
        Map<SmellMetric.Type,SmellResult> stable=new HashMap<>(); for(var metric:before) stable.put(metric.getType(),metric);
        assertEquals(19,stable.size());
        for(var metric:after) {
            assertEquals(stable.get(metric.getType()).getRawValue(),metric.getRawValue());
            assertEquals(stable.get(metric.getType()).getNormalizedValue(),metric.getNormalizedValue());
        }
        // Make the dependency lexical as well, without changing the suite namespace.
        write("helper.resource","*** Settings ***\nResource    hyphen-name.resource\n*** Keywords ***\nDispatch\n    hyphen-name.Validate Value\n");
        BuildResult explicit=Builder.build(root.toFile(),config(),true);
        TestCase lexical=explicit.getProjects().iterator().next().getTestCases().stream().filter(t -> t.getName().equals("Included")).findFirst().orElseThrow();
        SmellConfiguration lexicalOptions=new SmellConfiguration();
        lexicalOptions.setClones(lu.uni.serval.ikora.core.analytics.clones.KeywordCloneDetection.findClones(explicit.getProjects()));
        for(var metric:SmellDetector.all().computeMetrics(lexical,lexicalOptions)) {
            assertEquals(stable.get(metric.getType()).getRawValue(),metric.getRawValue(),metric.getType().name());
            assertEquals(stable.get(metric.getType()).getNormalizedValue(),metric.getNormalizedValue(),metric.getType().name());
        }
        assertEquals(0,size(contextual,"Included").getUnresolvedCallCount());
        assertEquals(1,size(contextual,"Excluded").getUnresolvedCallCount());
    }

    @TempDir Path root;

    @Test void decoratedPythonKeywordCanReturnAProvenConstant() throws Exception {
        write("actions.py", """
                from robot.api.deco import keyword
                @keyword('Route Name')
                def route():
                    return 'Local Target'
                @keyword('Opaque Route')
                def opaque():
                    print('side effect')
                    return 'Local Target'
                """);
        BuildResult result = build("Library    actions.py\n", """
                Example
                    ${target}    Route Name
                    Run Keyword    ${target}
                Unknown
                    ${target}    Opaque Route
                    Run Keyword    ${target}
                *** Keywords ***
                Local Target
                    No Operation
                """);
        resolved(result, "Example");
        assertEquals(1, size(result, "Unknown").getUnresolvedCallCount());
    }

    @Test void dynamicDispatcherCanReturnAProvenConstantForOneExport() throws Exception {
        write("actions.py", """
                class actions:
                    def get_keyword_names(self):
                        return ['Route Name', 'Local Target']
                    def run_keyword(self, name, args):
                        if name == 'Route Name':
                            return 'Local Target'
                        return None
                """);
        resolved(build("Library    actions.py\n", """
                Example
                    ${target}    Route Name
                    Run Keyword    ${target}
                """), "Example");
    }

    @Test void oneRuntimeImportSiteCanUseDifferentAliasesInDifferentTests() throws Exception {
        write("fixture.py", "def archived_action():\n    pass\n");
        BuildResult result = build("", """
                First
                    Load As    FirstAlias
                    Run Keyword    FirstAlias.Archived Action
                Second
                    [Setup]    Load As    SecondAlias
                    Run Keyword    SecondAlias.Archived Action
                Missing Alias
                    Load As    FirstAlias
                    Run Keyword    SecondAlias.Archived Action
                *** Keywords ***
                Load As
                    [Arguments]    ${alias}
                    Run Keyword    Import Library    ${CURDIR}/fixture.py    AS    ${alias}
                """);
        assertEquals(0, size(result, "First").getUnresolvedCallCount());
        assertEquals(0, size(result, "Second").getUnresolvedCallCount());
        assertEquals(1, size(result, "Missing Alias").getUnresolvedCallCount());
    }

    @Test void contextComputesDifferentRuntimeLibraryPathsAtOneWrappedImport() throws Exception {
        write("lib/first.py", "def first_action():\n    pass\n");
        write("lib/second.py", "def second_action():\n    pass\n");
        BuildResult result = build("Library    String\n", """
                First
                    Load    xxfirst
                    Loaded.First Action
                Second
                    Load    xxsecond
                    Loaded.Second Action
                Other Library Remains Missing
                    Load    xxsecond
                    Loaded.First Action
                *** Keywords ***
                Load
                    [Arguments]    ${name}
                    ${basename}    Replace String Using Regexp    ${name}    ^xx    ${EMPTY}
                    ${filename}    Build Filename    ${basename}
                    Run Keyword    Import Library    ${CURDIR}/lib/${filename}    AS    Loaded
                Build Filename
                    [Arguments]    ${basename}
                    RETURN    ${basename}.py
                """);
        assertEquals(0, size(result, "First").getUnresolvedCallCount());
        assertEquals(0, size(result, "Second").getUnresolvedCallCount());
        assertEquals(1, size(result, "Other Library Remains Missing").getUnresolvedCallCount());
    }

    @Test void pythonModuleImportEffectsFollowRobotExecutionOrder() throws Exception {
        write("lib/tool.py", "def launch_action():\n    pass\n");
        write("bootstrap.py", """
                from pathlib import Path as P
                from robot.libraries.BuiltIn import BuiltIn

                def load_tool():
                    BuiltIn().import_library((P(__file__).parent / 'lib' / 'tool.py').as_posix())

                def via_helper():
                    load_tool()

                def conditional_loader():
                    if False:
                        load_tool()
                """);
        BuildResult result = build("Library    bootstrap.py\n", """
                Direct
                    Launch Action
                    Load Tool
                    Launch Action
                Nested
                    Run Keyword    Via Helper
                    tool.Launch Action
                Branch
                    IF    True
                        Load Tool
                    END
                    Launch Action
                Fixture
                    [Setup]    Load Tool
                    Launch Action
                Inactive Robot Branch
                    IF    False
                        Load Tool
                    END
                    Launch Action
                Opaque Python Loader
                    Conditional Loader
                    Launch Action
                With Invalid Arguments
                    Load Tool    unexpected
                    Launch Action
                """);
        assertEquals(1, size(result, "Direct").getUnresolvedCallCount());
        assertEquals(5, size(result, "Direct").getUnresolvedCalls().get(0).getLine());
        for(String name : List.of("Nested", "Branch", "Fixture"))
            assertEquals(0, size(result, name).getUnresolvedCallCount(), name);
        for(String name : List.of("Inactive Robot Branch", "Opaque Python Loader", "With Invalid Arguments"))
            assertEquals(1, size(result, name).getUnresolvedCallCount(), name);
    }

    @Test void pythonMethodImportsUseArgumentsBoundInRobot() throws Exception {
        write("lib/tool.py", "def launch_action():\n    pass\n");
        write("paths.yaml", "tool: tool.py\n");
        write("bootstrap.py", """
                from pathlib import Path
                from robot.libraries.BuiltIn import BuiltIn

                class bootstrap:
                    def load_tool(self, directory, filename):
                        self._load(Path(directory) / filename)

                    @staticmethod
                    def _load(path):
                        BuiltIn().import_library(path.as_posix())
                """);
        BuildResult result = build("Library    bootstrap.py\nVariables    paths.yaml\n", """
                Known Path
                    Relay    ${tool}
                    tool.Launch Action
                Missing Path
                    Relay    absent.py
                    tool.Launch Action
                *** Keywords ***
                Relay
                    [Arguments]    ${name}
                    Run Keyword    Load Tool    filename=${name}    directory=${CURDIR}/lib
                """);
        assertEquals(0, size(result, "Known Path").getUnresolvedCallCount());
        assertEquals(1, size(result, "Missing Path").getUnresolvedCallCount());
    }

    @Test void followsAnAlreadyImportedSiblingPythonHelper() throws Exception {
        write("tool.py", "def launch_action():\n    pass\n");
        write("relay.py", """
                from robot.libraries.BuiltIn import BuiltIn

                class Loader:
                    def load(self, path):
                        BuiltIn().import_library(path)
                """);
        write("bootstrap.py", """
                from pathlib import Path
                import sys
                sys.path.insert(0, str(Path(__file__).parent))
                import relay

                class Forwarder(relay.Loader):
                    def forward(self, path):
                        super().load(path)

                class bootstrap:
                    def load_tool(self, path):
                        Forwarder().forward(path)
                """);
        BuildResult result = build("Library    bootstrap.py\n", """
                Reached Loader
                    Run Keyword    Load Tool    ${CURDIR}/tool.py
                    tool.Launch Action
                Skipped Loader
                    Run Keyword If    False    Load Tool    ${CURDIR}/tool.py
                    Launch Action
                """);
        assertEquals(0, size(result, "Reached Loader").getUnresolvedCallCount());
        assertEquals(1, size(result, "Skipped Loader").getUnresolvedCallCount());
    }

    @Test void constructorArgumentsSelectTheLibraryForEachAlias() throws Exception {
        write("one.py", "def first_action():\n    pass\n");
        write("two.py", "def second_action():\n    pass\n");
        write("bootstrap.py", """
                from robot.libraries.BuiltIn import BuiltIn
                class bootstrap:
                    def __init__(self, path):
                        self.options = {'path': path}
                    def load_tool(self):
                        BuiltIn().import_library(self.options['path'])
                """);
        var result = build("""
                Library    bootstrap.py    ${CURDIR}/one.py    AS    First
                Library    bootstrap.py    path=${CURDIR}/two.py    AS    Second
                """, """
                First Path
                    First.Load Tool
                    one.First Action
                    two.Second Action
                Second Path
                    Second.Load Tool
                    two.Second Action
                    one.First Action
                """);
        assertEquals(List.of("two.Second Action"), size(result, "First Path").getUnresolvedCalls().stream()
                .map(TestSizeCalculator.UnresolvedCall::getKeyword).toList());
        assertEquals(List.of("one.First Action"), size(result, "Second Path").getUnresolvedCalls().stream()
                .map(TestSizeCalculator.UnresolvedCall::getKeyword).toList());
    }

    @Test void pythonFieldWritesFollowOrderedRobotCallsAndInvalidateOnUnknownBranches() throws Exception {
        write("one.py", "def first_action():\n    pass\n");
        write("bootstrap.py", """
                from robot.libraries.BuiltIn import BuiltIn
                class bootstrap:
                    def set_path(self, path):
                        self.path = path
                    def load_tool(self):
                        BuiltIn().import_library(self.path)
                """);
        var result = build("Library    bootstrap.py\n", """
                Ordered
                    Run Keywords    Set Path    ${CURDIR}/one.py    AND    Load Tool
                    First Action
                Uninitialized
                    Load Tool
                    First Action
                Uncertain Overwrite
                    Set Path    ${CURDIR}/one.py
                    IF    $unknown
                        Set Path    unavailable
                    END
                    Load Tool
                    First Action
                """);
        assertEquals(0, size(result, "Ordered").getUnresolvedCallCount());
        assertEquals(1, size(result, "Uninitialized").getUnresolvedCallCount());
        assertEquals(1, size(result, "Uncertain Overwrite").getUnresolvedCallCount());
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"property", "context", "static", "class"})
    void pythonImportFollowsProvenWrapper(String kind) throws Exception {
        write("tool.py", "def launch_action():\n    pass\n");
        String implementation = switch(kind) {
            case "property" -> """
                    class bootstrap:
                        @property
                        def loader(self):
                            return install
                        def load_tool(self, path):
                            self.loader(path)
                    """;
            case "context" -> """
                    from contextlib import contextmanager
                    @contextmanager
                    def selected(path):
                        yield path
                    class bootstrap:
                        def load_tool(self, path):
                            with selected(path) as value:
                                install(value)
                    """;
            default -> {
                write("relay.py", "from robot.libraries.BuiltIn import BuiltIn\nclass Loader:\n    @"
                        + (kind.equals("static") ? "staticmethod\n    def load(path):\n" : "classmethod\n    def load(cls, path):\n")
                        + "        BuiltIn().import_library(path)\n");
                yield """
                        from pathlib import Path
                        import sys
                        sys.path.insert(0, str(Path(__file__).parent))
                        from relay import Loader
                        class bootstrap:
                            def load_tool(self, path):
                                Loader.load(path)
                        """;
            }
        };
        write("bootstrap.py", """
                from robot.libraries.BuiltIn import BuiltIn
                def install(path):
                    BuiltIn().import_library(path)
                """ + implementation);
        var result = build("Library    bootstrap.py\n", """
                Example
                    Load Tool    ${CURDIR}/tool.py
                    Launch Action
                """);
        assertEquals(0, size(result, "Example").getUnresolvedCallCount());
    }

    @Test void pythonResourceImportIsLinkedAtTheCallThatLoadsIt() throws Exception {
        write("resources/task.resource", "*** Keywords ***\nLocal Action\n    No Operation\n");
        write("bootstrap.py", """
                from pathlib import Path
                from robot.libraries.BuiltIn import BuiltIn

                class bootstrap:
                    def load_resource(self, path):
                        def load(value):
                            BuiltIn().import_resource(Path(value).as_posix())
                        load(path)
                """);
        BuildResult result = build("Library    bootstrap.py\n", """
                Visible
                    Load Resource    ${CURDIR}/resources/task.resource
                    task.Local Action
                Hidden
                    Local Action
                """);
        assertEquals(0, size(result, "Visible").getUnresolvedCallCount());
        assertEquals(1, size(result, "Hidden").getUnresolvedCallCount());
    }

    @Test void literalPythonBooleanPrunesDeepBranchAtDefaultBudget() throws Exception {
        write("flags.py", "def branch_enabled():\n    return False\n");
        StringBuilder tests = new StringBuilder("""
                Example
                    ${action}    Set Variable    Known Action
                    Layer 0
                    Run Keyword    ${action}
                *** Keywords ***
                Known Action
                    No Operation
                """);
        for(int i = 0; i < 12; i++) {
            tests.append("Layer ").append(i).append("\n    ${flag}    Branch Enabled\n");
            String wrapper = "    Run Keyword If    ${flag}    Layer " + (i + 1) + "\n";
            tests.append(wrapper).append(wrapper);
        }
        tests.append("Layer 12\n    No Operation\n");
        BuildResult result = build("Library    flags.py\n", tests.toString());
        assertEquals(0, size(result, "Example").getUnresolvedCallCount());
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {
            "Evaluate    'TARGET WITH SPACE.RESOURCE'.lower()",
            "Evaluate    ''.join(['target with ', 'space.resource'])",
            "Convert To Lower Case    TARGET WITH SPACE.RESOURCE"
    })
    void discoveryRetainsThePrefixOfAComputedResourcePath(String producer) throws Exception {
        write("nested/target with space.resource", "*** Keywords ***\nShared Action\n    No Operation\n");
        BuildResult result = build("Library    String\n", "Example\n    ${path}    " + producer
                + "\n    Import Resource    ${CURDIR}/nested/${path}\n    Shared Action\n");
        assertEquals(0, size(result, "Example").getUnresolvedCallCount());
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {
            "${name}    Resource Filename\n    Import Resource    ${CURDIR}/nested/${name}",
            "${path}    Join Path    ${CURDIR}    nested    actions.resource\n    Import Resource    ${path}",
            "${path}    Normalize Path    ${CURDIR}/nested/../nested/actions.resource\n    Import Resource    ${path}"
    })
    void contextualDiscoveryLoadsAComputedResourceOnlyWhereImported(String statements) throws Exception {
        write("nested/actions.resource", "*** Settings ***\nResource    marker.resource\n");
        write("nested/marker.resource", "*** Keywords ***\nShared Action\n    No Operation\n");
        var result = build("Library    OperatingSystem\n", "Example\n    " + statements + "\n    Shared Action\n"
                + "Unrelated\n    Shared Action\n"
                + "*** Keywords ***\nResource Filename\n    RETURN    actions.resource\n");
        resolved(result, "Example");
        var calls = size(result, "Unrelated").getUnresolvedCalls();
        assertEquals(1, calls.size());
        assertEquals("keyword_not_found", calls.get(0).getResolutionReason());
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"resource", "wrapped", "library", "alias", "evaluate"})
    void staticallyKnownReturnsCanSupplyRuntimeImports(String kind) throws Exception {
        write("feeder.py", """
                def resource_filename():
                    return "marker.resource"
                def library_filename():
                    return "Tool.py"
                def library_alias():
                    return "AliasTool"
                """);
        write("assets/marker.resource", "*** Keywords ***\nResource Marker\n    No Operation\n");
        write("assets/Tool.py", "def launch_action():\n    pass\n");
        String statements = switch(kind) {
            case "resource" -> "${name}    Resource Filename\n    Import Resource    ${CURDIR}/assets/${name}\n    Resource Marker";
            case "wrapped" -> "${name}    Resource Filename\n    Run Keyword    Import Resource    ${CURDIR}/assets/${name}\n    Resource Marker";
            case "library" -> "${name}    Library Filename\n    Import Library    ${CURDIR}/assets/${name}\n    Launch Action";
            case "alias" -> "${alias}    Library Alias\n    Import Library    ${CURDIR}/assets/Tool.py    AS    ${alias}\n    AliasTool.Launch Action";
            case "evaluate" -> "${name}    Evaluate    ''.join(map(chr, [109,97,114,107,101,114,46,114,101,115,111,117,114,99,101]))"
                    + "\n    Import Resource    ${CURDIR}/assets/${name}\n    Resource Marker";
            default -> throw new IllegalArgumentException(kind);
        };
        resolved(build("Library    feeder.py\n", "Example\n    " + statements + "\n"), "Example");
    }

    @Test void runtimeResourceImportUsesElseOnlyAfterSuccessfulTry() throws Exception {
        write("nested/actions.resource", "*** Keywords ***\nShared Action\n    No Operation\n");
        var result = build("", """
                Example
                    TRY
                        No Operation
                    EXCEPT
                        Fail    Unexpected failure
                    ELSE
                        Import Resource    ${CURDIR}/nested/actions.resource
                    END
                    Shared Action
                Failed Body
                    TRY
                        Fail    Expected failure
                    EXCEPT
                        No Operation
                    ELSE
                        Import Resource    ${CURDIR}/nested/actions.resource
                    END
                    Shared Action
                """);
        resolved(result, "Example");
        assertEquals(1, size(result, "Failed Body").getUnresolvedCallCount());
    }

    @Test void libraryPathInNestedResourceCanUseTheImportingSuitesVariable() throws Exception {
        write("suite.robot", """
                *** Settings ***
                Resource    res/outer.resource
                *** Variables ***
                ${LIB_DIR}    ${CURDIR}
                *** Test Cases ***
                Example
                    Local Action
                """);
        write("res/outer.resource", "*** Settings ***\nResource    inner.resource\n");
        write("res/inner.resource", "*** Settings ***\nLibrary    ${LIB_DIR}/actions.py\n");
        write("actions.py", "def local_action():\n    pass\n");
        resolved(Builder.build(root.toFile(), config(), true), "Example");
    }

    @Test void libraryFileInNestedResourceIsFoundInThePreparedDependencyPaths() throws Exception {
        var suite = write("suite.robot", "*** Settings ***\nResource    res/outer.resource\n"
                + "*** Test Cases ***\nExample\n    Staged Action\n");
        write("res/outer.resource", "*** Settings ***\nResource    inner.resource\n");
        write("res/inner.resource", "*** Settings ***\nLibrary    staged_actions.py\n");
        write("deps/staged_actions.py", "def staged_action():\n    pass\n");
        BuildConfiguration config = config();
        config.setLibdocDependencyPaths(List.of(root.resolve("deps").toFile()));
        resolved(Builder.build(suite.toFile(), config, true), "Example");
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"json", "python", "wrapped"})
    void runtimeVariableFilesCanSupplyTheNextResourcePath(String kind) throws Exception {
        write("shared/actions.resource", "*** Keywords ***\nShared Action\n    No Operation\n");
        write("data/routes.json", "{\"PATHS\":{\"resource\":\"../../shared/actions.resource\"}}");
        write("data/routes.py", "def get_variables(folder):\n    return {'ROUTE': folder + '/actions.resource'}\n");
        String producer = kind.equals("json") ? "Import Variables    ../../data/routes.json"
                : (kind.equals("wrapped") ? "Run Keyword    " : "")
                + "Import Variables    ../../data/routes.py    ../../shared";
        String route = kind.equals("json") ? "${PATHS}[resource]" : "${ROUTE}";
        Path suite = write("suites/nested/suite.robot", "*** Test Cases ***\nExample\n"
                + "    " + producer + "\n    Import Resource    " + route + "\n    Shared Action\n"
                + "Unrelated\n    Shared Action\n");
        BuildResult result = Builder.build(suite.toFile(), config(), true);
        assertEquals(0, size(result, "Example").getUnresolvedCallCount());
        assertEquals(1, size(result, "Unrelated").getUnresolvedCallCount());
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"global", "children"})
    void parentInitializerCanSetATargetForChildSuites(String scope) throws Exception {
        write("__init__.robot", "*** Settings ***\nSuite Setup    " + (scope.equals("global")
                ? "Set Global Variable    ${TARGET}    Local Target"
                : "Set Suite Variable    ${TARGET}    Local Target    children=True") + "\n");
        Path suite = write("nested/suite.robot", """
                *** Test Cases ***
                Example
                    Run Keyword    ${TARGET}
                *** Keywords ***
                Local Target
                    No Operation
                """);
        assertEquals(0, size(Builder.build(root.toFile(), config(), true), "Example").getUnresolvedCallCount());
        assertEquals(1, size(Builder.build(suite.toFile(), config(), true), "Example").getUnresolvedCallCount());
    }

    private Path write(String path, String text) throws Exception {
        Path file = root.resolve(path); Files.createDirectories(file.getParent()); Files.writeString(file, text); return file;
    }
    private BuildConfiguration config() {
        BuildConfiguration config = new BuildConfiguration();
        config.setLibdocPython(System.getProperty("ikora.testPython", System.getProperty("ikora.libdoc.python", "python")));
        config.setLibdocCacheDirectory(root.resolve(".cache").toFile());
        config.setLibdocReport(root.resolve("libraries.json").toFile());
        return config;
    }
    private BuildResult build(String settings, String tests) throws Exception {
        return Builder.build(write("suite.robot", "*** Settings ***\n" + settings + "*** Test Cases ***\n" + tests).toFile(), config(), true);
    }
    private TestSizeCalculator.Result size(BuildResult result, String name) {
        return new TestSizeCalculator().calculate(result.getProjects().iterator().next().getTestCases().stream()
                .filter(t -> t.getName().equals(name)).findFirst().orElseThrow());
    }
    private void resolved(BuildResult result, String name) {
        assertTrue(result.getErrors().isEmpty(), () -> result.getErrors().getSourceErrors().values().stream()
                .flatMap(errors -> errors.getAll().stream()).map(error -> error.getMessage())
                .collect(java.util.stream.Collectors.joining("; ")));
        assertEquals(0, size(result, name).getUnresolvedCallCount(), name);
    }
    private void library() throws Exception {
        write("ClusterLib.py", "class ClusterLib:\n    def get(self):\n        return 'ok'\n    def reload_config(self):\n        pass\n");
    }
    private void initializer(String extra) throws Exception {
        library();
        write("init.resource", "*** Keywords ***\nInitialize\n    Import Library    ${CURDIR}/ClusterLib.py" + extra + "\n");
    }
    @Test void pythonLibraryStylesUseRobotsOwnDiscovery() throws Exception {
        Map<String, String> cases = new LinkedHashMap<>();
        cases.put("ModuleFns", "def exported_keyword():\n    pass\n");
        cases.put("Inherited", "class Parent:\n    def exported_keyword(self): pass\nclass Inherited(Parent): pass\n");
        cases.put("Decorated", "from robot.api.deco import library, keyword, not_keyword\n@library(auto_keywords=False)\nclass Decorated:\n    @keyword('Exported Keyword')\n    def unconventional(self): pass\n    @not_keyword\n    def ignored(self): pass\n");
        cases.put("Static", "class Static:\n    @staticmethod\n    def exported_keyword(): pass\n");
        cases.put("Dynamic", "class Dynamic:\n    def get_keyword_names(self): return ['Exported Keyword']\n    def get_keyword_arguments(self, name): return []\n    def run_keyword(self, name, args, kwargs=None): pass\n");
        cases.put("Hybrid", "class Hybrid:\n    def get_keyword_names(self): return ['exported_keyword']\n    def exported_keyword(self): pass\n");
        for(var entry : cases.entrySet()) {
            write(entry.getKey() + ".py", entry.getValue());
            resolved(build("Library    ${CURDIR}/" + entry.getKey() + ".py\n",
                    "Example\n    Exported Keyword\n    " + entry.getKey() + ".Exported Keyword\n"), "Example");
        }
    }
    @Test void pythonEmbeddedKeywordNamesAreResolvedAndTheirArgumentsAreNotCellArguments() throws Exception {
        write("Embedded.py", "from robot.api.deco import keyword\n@keyword('Select ${value}')\ndef select(value): pass\n");
        resolved(build("Library    Embedded.py\n", "Example\n    Select item\n    Embedded.Select another\n"), "Example");
    }
    @Test void oneDuplicatePythonKeywordDoesNotHideUnrelatedValidKeywords() throws Exception {
        write("Partial.py", "def conflicting_keyword(): pass\ndef conflictingKeyword(): pass\ndef exported_keyword(): pass\n");
        resolved(build("Library    Partial.py\n", "Example\n    Exported Keyword\n"), "Example");
        assertTrue(Files.readString(root.resolve("libraries.json")).contains("invalidKeywords"));
        resolved(build("Library    Partial.py\n", "Example\n    Exported Keyword\n"), "Example");
        assertTrue(Files.readString(root.resolve("libraries.json")).contains("invalidKeywords"));
        assertEquals(1, size(build("Library    Partial.py\n", "Example\n    Conflicting Keyword\n"), "Example").getUnresolvedCallCount());
    }
    @Test void genuinePythonImportApiFailuresKeepTheirModuleOriginInTheReport() throws Exception {
        write("decorators.py", "OTHER_API = True\n");
        write("Local.py", "from decorators import provide_current_config\ndef exported_keyword(): pass\n");
        BuildResult result = build("Library    Local.py\n", "Example\n    Exported Keyword\n");
        assertEquals(1, size(result, "Example").getUnresolvedCallCount());
        String report = Files.readString(root.resolve("libraries.json"));
        assertTrue(report.contains("missing_symbol"));
        assertTrue(report.contains("provide_current_config"));
        assertTrue(report.contains("moduleOrigin"));
        assertTrue(report.contains("moduleCandidates"));
    }
    @Test void runtimeImportsInsideBuiltinWrappersAreDiscoveredBeforeMetadataGeneration() throws Exception {
        library();
        for(String prefix : List.of("Run Keyword", "Run Keyword And Return Status", "Run Keyword And Ignore Error",
                "Run Keyword And Continue On Failure", "Run Keyword And Warn On Failure", "Run Keyword And Return",
                "Wait Until Keyword Succeeds    1x    0s", "Run Keywords    No Operation    AND")) {
            write("init.resource", "*** Keywords ***\nInitialize\n    " + prefix + "    Import Library    ${CURDIR}/ClusterLib.py\n");
            resolved(build("Resource    init.resource\n", "Example\n    Initialize\n    ClusterLib.Get\n"), "Example");
        }
    }
    @Test void customKeywordsNamedLikeWrappersDoNotCreatePhantomLibraryImports() throws Exception {
        resolved(build("", "Example\n    Run Keyword    Import Library    NoSuchLibrary0000\n"
                + "*** Keywords ***\nRun Keyword\n    [Arguments]    @{args}\n    No Operation\n"), "Example");
    }
    @Test void separateRuntimeImportsAtTheSameColumnKeepTheirOwnLibraryMetadata() throws Exception {
        library();
        write("OtherLib.py", "def fetch(): pass\n");
        write("init.resource", "*** Keywords ***\nInitialize\n    Import Library    ${CURDIR}/ClusterLib.py\n    Import Library    ${CURDIR}/OtherLib.py\n");
        resolved(build("Resource    init.resource\n", "Example\n    Initialize\n    ClusterLib.Get\n    OtherLib.Fetch\n"), "Example");
        String report = Files.readString(root.resolve("libraries.json"));
        assertTrue(report.contains("enclosingKeyword"));
        assertTrue(report.contains("Initialize"));
    }
    @Test void runtimeImportRetainsNamedConstructorArgumentsAndKeywordOnlyParameters() throws Exception {
        write("Configured.py", "class Configured:\n    def __init__(self, *, name): self.name=name\n"
                + "    def get_keyword_names(self): return [self.name]\n    def get_keyword_arguments(self, name): return []\n"
                + "    def run_keyword(self, name, args, kwargs=None): pass\n");
        write("init.resource", "*** Keywords ***\nInitialize\n    Run Keyword    Import Library    ${CURDIR}/Configured.py    name=Available    AS    Loaded\n");
        resolved(build("Resource    init.resource\n", "Example\n    Initialize\n    Loaded.Available\n"), "Example");
    }
    @Test void qualifiedCallAndUnqualifiedLocalSelfScopeBeatImportedDuplicates() throws Exception {
        write("one.resource", "*** Settings ***\nResource    two.resource\n*** Keywords ***\nWrapper\n    Example Keyword\n"
                + "Example Keyword\n    Should Be Equal    one    one\n");
        write("two.resource", "*** Keywords ***\nExample Keyword\n    No Operation\n");
        BuildResult result = build("Resource    one.resource\nResource    two.resource\n",
                "Example\n    one.Wrapper\n    one.Example Keyword\n    two.Example Keyword\n");
        resolved(result, "Example");
        BuildResult suiteOverride = build("Resource    one.resource\n", "Example\n    one.Wrapper\n*** Keywords ***\nExample Keyword\n    No Operation\n");
        TestCase test = suiteOverride.getProjects().iterator().next().getTestCases().iterator().next();
        try(var context = SuiteAnalysisContext.forTest(test)) {
            KeywordCall outer = test.getSteps().get(0).getKeywordCall().orElseThrow();
            UserKeyword wrapper = (UserKeyword)outer.getKeyword().orElseThrow();
            try(var invocation = SuiteAnalysisContext.forCall(outer, wrapper)) {
                UserKeyword target = (UserKeyword)wrapper.getSteps().get(0).getKeywordCall().orElseThrow().getKeyword().orElseThrow();
                assertSame(test.getSourceFile(), target.getSourceFile());
            }
        }
    }
    @Test void genuineImportedAmbiguityIsNotArbitrarilyResolved() throws Exception {
        write("one.resource", "*** Keywords ***\nExample Keyword\n    No Operation\n");
        write("two.resource", "*** Keywords ***\nExample Keyword\n    No Operation\n");
        assertEquals(1, size(build("Resource    one.resource\nResource    two.resource\n",
                "Example\n    Example Keyword\n"), "Example").getUnresolvedCallCount());
    }
    @Test void initializationHelperMakesRuntimeLibraryMethodsVisible() throws Exception {
        initializer("");
        resolved(build("Resource    init.resource\n", "Example\n    Initialize\n    ClusterLib.Get\n    Reload Config\n"), "Example");
    }
    @Test void runtimeAliasAndNestedSiblingHelpersAreSupported() throws Exception {
        initializer("    AS    Cluster");
        write("dispatch.resource", "*** Keywords ***\nDispatch\n    Cluster.Get\n");
        resolved(build("Resource    init.resource\nResource    dispatch.resource\n",
                "Example\n    Initialize\n    Dispatch\n"), "Example");
    }
    @Test void importsDoNotLeakBackwardsOrAcrossTests() throws Exception {
        initializer("");
        BuildResult result = build("Resource    init.resource\n", "Before\n    ClusterLib.Get\n    Initialize\n"
                + "After\n    Initialize\n    ClusterLib.Get\nUnrelated\n    ClusterLib.Get\n");
        assertEquals(1, size(result, "Before").getUnresolvedCallCount());
        assertEquals(0, size(result, "After").getUnresolvedCallCount());
        assertEquals(1, size(result, "Unrelated").getUnresolvedCallCount());
    }
    @Test void suiteAndTestSetupImportsApplyToTheirSubsequentCalls() throws Exception {
        initializer("");
        for(String setup : List.of("Suite Setup", "Test Setup"))
            resolved(build("Resource    init.resource\n" + setup + "    Initialize\n", "Example\n    ClusterLib.Get\n"), "Example");
    }
    @Test void conditionalAndEarlyReturnImportsAreNotAssumedToExecute() throws Exception {
        library();
        for(String body : List.of("    IF    False\n        Import Library    ${CURDIR}/ClusterLib.py\n    END\n",
                "    IF    True\n        RETURN\n    END\n    Import Library    ${CURDIR}/ClusterLib.py\n",
                "    Return From Keyword\n    Import Library    ${CURDIR}/ClusterLib.py\n")) {
            write("init.resource", "*** Keywords ***\nInitialize\n" + body);
            assertEquals(1, size(build("Resource    init.resource\n", "Example\n    Initialize\n    ClusterLib.Get\n"), "Example").getUnresolvedCallCount());
        }
    }
    @Test void repeatedIdenticalRuntimeImportsAreNotFalseAmbiguities() throws Exception {
        initializer("");
        resolved(build("Resource    init.resource\n", "Example\n    Initialize\n    Initialize\n    ClusterLib.Get\n"), "Example");
    }
    @Test void knownNativeBranchPublishesItsRuntimeLibrary() throws Exception {
        library();
        resolved(build("", "Example\n    IF    True\n"
                + "        Import Library    ${CURDIR}/ClusterLib.py    AS    Loaded\n"
                + "        Loaded.Get\n    END\n    Loaded.Get\n"), "Example");
    }
    @Test void conditionalWrapperPublishesOnlyTheSelectedRuntimeImport() throws Exception {
        library();
        String imports = "Run Keyword If    ${False}    Import Library    ${CURDIR}/ClusterLib.py    AS    Skipped\n"
                + "    ...    ELSE    Import Library    ${CURDIR}/ClusterLib.py    AS    Loaded\n";
        BuildResult result = build("", "Example\n    " + imports + "    Loaded.Get\n    Skipped.Get\n");
        var unresolved = size(result, "Example").getUnresolvedCalls();
        assertEquals(1, unresolved.size());
        assertEquals("Skipped.Get", unresolved.get(0).getKeyword());
    }
    @Test void conditionalFixturePublishesItsRuntimeLibrary() throws Exception {
        library();
        for(String wrapper : List.of("Run Keyword If    ${True}", "Run Keyword Unless    ${False}"))
            resolved(build("Suite Setup    " + wrapper + "    Import Library    ${CURDIR}/ClusterLib.py    AS    Loaded\n",
                    "Example\n    Loaded.Get\n"), "Example");
    }
    @Test void aRuntimeImportIsVisibleInsideItsOwnBranchAndNestedBlocks() throws Exception {
        library();
        String load = "Import Library    ${CURDIR}/ClusterLib.py    AS    Loaded\n";
        BuildResult result = build("", "Unknown Condition\n    ${flag}    Get Time\n    IF    $flag\n"
                + "        " + load + "        Loaded.Get\n    ELSE\n        Loaded.Get\n    END\n    Loaded.Get\n"
                + "Nested Group\n    IF    True\n        GROUP    dispatch\n"
                + "            " + load + "            Loaded.Get\n        END\n    END\n");
        var unresolved = size(result, "Unknown Condition").getUnresolvedCalls();
        assertEquals(2, unresolved.size());
        assertEquals(Set.of(9, 11), Set.of(unresolved.get(0).getLine(), unresolved.get(1).getLine()));
        assertEquals(0, size(result, "Nested Group").getUnresolvedCallCount());
    }
    @Test void dynamicDispatchInLoopDoesNotReenterRuntimeImportAnalysis() throws Exception {
        library();
        resolved(build("", "Example\n    Import Library    ${CURDIR}/ClusterLib.py    AS    Loaded\n"
                + "    FOR    ${i}    IN RANGE    2\n        IF    $i == 0\n            CONTINUE\n        END\n"
                + "        ${target}    Set Variable    Loaded.Get\n        Run Keyword    ${target}\n    END\n"), "Example");
    }
    @Test void runtimeResourcePublishesTransitiveKeywordsAndLibrariesOnlyAfterImport() throws Exception {
        library();
        write("outer.resource", "*** Settings ***\nResource    inner.resource\n");
        write("inner.resource", "*** Settings ***\nLibrary    ${CURDIR}/ClusterLib.py    AS    Loaded\n"
                + "*** Keywords ***\nFrom Resource\n    No Operation\n");
        BuildResult result = build("", "Before\n    inner.From Resource\n    Import Resource    ${CURDIR}/outer.resource\n"
                + "After\n    Run Keyword If    ${False}    No Operation\n"
                + "    ...    ELSE IF    ${True}    Run Keyword    Import Resource    ${CURDIR}/outer.resource\n"
                + "    inner.From Resource\n    Loaded.Get\n");
        assertEquals(1, size(result, "Before").getUnresolvedCallCount());
        assertEquals(0, size(result, "After").getUnresolvedCallCount());
    }
    @Test void deadReturnDoesNotHideLaterRuntimeImport() throws Exception {
        library();
        write("init.resource", "*** Keywords ***\nInitialize\n    IF    False\n        RETURN\n    END\n"
                + "    Import Library    ${CURDIR}/ClusterLib.py    AS    Loaded\n");
        resolved(build("Resource    init.resource\n", "Example\n    Initialize\n    Loaded.Get\n"), "Example");
    }
    @Test void returnsCarryOnlyImportsThatRanBeforeExit() throws Exception {
        library();
        String load = "Import Library    ${CURDIR}/ClusterLib.py    AS    Loaded\n";
        for(String body : List.of(
                "    GROUP    startup\n        IF    True\n            " + load + "            RETURN\n        END\n    END\n",
                "    Run Keyword If    ${True}    Run Keyword And Return    " + load,
                "    Run Keyword If    ${False}    Return From Keyword\n    " + load,
                "    Run Keyword And Return If    ${True}    " + load,
                "    Return From Keyword If    ${False}\n    " + load,
                "    TRY\n        " + load + "        RETURN\n    FINALLY\n        No Operation\n    END\n",
                "    TRY\n        TRY\n            RETURN\n        FINALLY\n            No Operation\n        END\n"
                        + "    FINALLY\n        " + load + "    END\n")) {
            resolved(build("", "Example\n    Initialize\n    Loaded.Get\n*** Keywords ***\nInitialize\n" + body), "Example");
        }
        BuildResult guard = build("", "Example\n    Initialize\n    Loaded.Get\n*** Keywords ***\nInitialize\n"
                + "    GROUP    startup\n        IF    True\n            RETURN\n        END\n        " + load + "    END\n");
        assertEquals(1, size(guard, "Example").getUnresolvedCallCount());
    }
    @Test void importsSurviveTheTrySuccessArmAndGuaranteedLoopPrefix() throws Exception {
        library();
        String load = "Import Library    ${CURDIR}/ClusterLib.py    AS    Loaded\n";
        for(String body : List.of(
                "    TRY\n        " + load + "    EXCEPT\n        Fail    unexpected\n    ELSE\n        Loaded.Get\n    END\n",
                "    FOR    ${item}    IN    one\n        " + load + "        CONTINUE\n    END\n    Loaded.Get\n",
                "    WHILE    True    limit=1\n        " + load + "        BREAK\n    END\n    Loaded.Get\n")) {
            resolved(build("", "Example\n" + body), "Example");
        }
        BuildResult guard = build("", "Example\n    FOR    ${item}    IN RANGE    0\n        " + load
                + "    END\n    Loaded.Get\n");
        assertEquals(1, size(guard, "Example").getUnresolvedCallCount());
    }
    @Test void aCaughtFailureDoesNotPublishImportsAfterFail() throws Exception {
        library();
        BuildResult guard = build("", "Example\n    Run Keyword And Ignore Error    Initialize\n    Loaded.Get\n"
                + "*** Keywords ***\nInitialize\n    Fail    expected\n"
                + "    Import Library    ${CURDIR}/ClusterLib.py    AS    Loaded\n");
        var unresolved = size(guard, "Example").getUnresolvedCalls();
        assertEquals(1, unresolved.size());
        assertEquals("keyword_not_found", unresolved.get(0).getResolutionReason());
    }
    @Test void failureWrappersResumeOnlyAfterAnOrdinaryFailureTheyHandle() throws Exception {
        library();
        String source = "Example\n    Run Keyword And Ignore Error    Initialize\n    Loaded.Get\n"
                + "*** Keywords ***\nInitialize\n";
        String load = "    Import Library    ${CURDIR}/ClusterLib.py    AS    Loaded\n";
        for(String prefix : List.of("Run Keyword And Ignore Error", "Run Keyword And Return Status",
                "Run Keyword And Expect Error    expected", "Run Keyword And Continue On Failure"))
            resolved(build("", source + "    " + prefix + "    Fail    expected\n" + load), "Example");
        for(String body : List.of("    Run Keyword And Ignore Error    Return From Keyword\n",
                "    [Setup]    Fail    expected\n", "    FOR    ${item}    IN    one\n        Fail    expected\n    END\n"))
            assertEquals(1, size(build("", source + body + load), "Example").getUnresolvedCallCount());
    }
    @Test void onlyProvenIterationsPublishImportsToLaterCalls() throws Exception {
        library();
        String load = "Import Library    ${CURDIR}/ClusterLib.py    AS    Loaded\n";
        resolved(build("", "Example\n    FOR    ${i}    IN RANGE    2\n        IF    $i == 1\n            "
                + load + "        END\n    END\n    Loaded.Get\n"), "Example");
        for(String exit : List.of("Exit For Loop", "Continue For Loop")) {
            BuildResult result = build("", "Example\n    FOR    ${item}    IN    one\n        " + exit
                    + "\n        " + load + "    END\n    Loaded.Get\n");
            assertEquals(1, size(result, "Example").getUnresolvedCallCount());
        }
        BuildResult unknown = build("", "Example\n    ${items}    Evaluate    list(range(int('0')))\n"
                + "    FOR    ${item}    IN    @{items}\n        " + load + "    END\n    Loaded.Get\n");
        assertEquals(1, size(unknown, "Example").getUnresolvedCallCount());
    }
    @Test void reusedImportEffectsKeepInvocationAndIterationBindings() throws Exception {
        library();
        String targets = "    Loaded.Get\n".repeat(8);
        BuildResult result = build("", "Imported\n    Initialize    load\n" + targets
                + "Skipped\n    Initialize    skip\n" + targets
                + "*** Keywords ***\nInitialize\n    [Arguments]    ${mode}\n"
                + "    IF    '${mode}' == 'load'\n        FOR    ${index}    IN RANGE    2\n            IF    $index == 1\n"
                + "                Import Library    ${CURDIR}/ClusterLib.py    AS    Loaded\n"
                + "            END\n        END\n    END\n");
        assertEquals(0, size(result, "Imported").getUnresolvedCallCount());
        assertEquals(8, size(result, "Skipped").getUnresolvedCallCount());
    }
    @Test void importsAreVisibleToLaterSegmentsOfTheSameWrapper() throws Exception {
        library();
        write("loaded.resource", "*** Keywords ***\nFrom Resource\n    No Operation\n");
        resolved(build("", "Example\n    Run Keyword If    ${True}    Run Keywords    Import Library"
                + "    ${CURDIR}/ClusterLib.py    AS    Loaded    AND    Loaded.Get\n"
                + "    Run Keywords    Import Resource    ${CURDIR}/loaded.resource    AND    loaded.From Resource\n"), "Example");
        BuildResult guard = build("", "Example\n    Run Keywords    Run Keyword And Return Status    Loaded.Get"
                + "    AND    Import Library    ${CURDIR}/ClusterLib.py    AS    Loaded\n");
        assertEquals(1, size(guard, "Example").getUnresolvedCallCount());
    }
    @Test void onlyTheMatchingExpectedErrorOrExceptArmPublishesItsImports() throws Exception {
        library();
        String source = "Example\n    Run Keyword And Ignore Error    Initialize\n    Loaded.Get\n"
                + "*** Keywords ***\nInitialize\n";
        String load = "Import Library    ${CURDIR}/ClusterLib.py    AS    Loaded\n";
        for(String pattern : List.of("STARTS: expected", "GLOB: exp*fail?re"))
            resolved(build("", source + "    Run Keyword And Expect Error    " + pattern
                    + "    Fail    expected failure\n    " + load), "Example");
        BuildResult guard = build("", source + "    Run Keyword And Expect Error    expected    No Operation\n    " + load);
        assertEquals(1, size(guard, "Example").getUnresolvedCallCount());
        resolved(build("", "Example\n    TRY\n        No Operation\n        Fail    expected\n    EXCEPT    other\n        Fail    wrong handler\n"
                + "    EXCEPT    expected\n        " + load + "    END\n    Loaded.Get\n"), "Example");
    }
    @Test void runtimeImportIsVisibleInsideItsLoopOrTryArm() throws Exception {
        library();
        String load = "Import Library    ${CURDIR}/ClusterLib.py    AS    Loaded\n";
        for(String body : List.of(
                "    FOR    ${value}    IN    one\n        " + load + "        Loaded.Get\n    END\n",
                "    TRY\n        " + load + "        Loaded.Get\n    FINALLY\n        No Operation\n    END\n",
                "    TRY\n        Fail    expected\n    EXCEPT    expected\n        " + load + "        Loaded.Get\n    END\n")) {
            resolved(build("", "Example\n" + body), "Example");
        }
        BuildResult guard = build("", "Example\n    TRY\n        Fail    expected\n        " + load
                + "    EXCEPT    expected\n        Loaded.Get\n    END\n");
        assertEquals(1, size(guard, "Example").getUnresolvedCallCount());
    }
    @Test void pythonVariableFilesCanResolveFurtherResourceImportsAndDynamicNames() throws Exception {
        write("variables.py", "from pathlib import Path\nROOT = str(Path(__file__).parent)\nNAME = 'From Resource'\n");
        write("resource.resource", "*** Keywords ***\nFrom Resource\n    No Operation\n");
        resolved(build("Variables    ${CURDIR}/variables.py\nResource    ${ROOT}/resource.resource\n",
                "Example\n    Run Keyword    ${NAME}\n"), "Example");
    }
    @Test void pythonGetVariablesArgumentsAndUnknownContainersStayDistinct() throws Exception {
        write("variables.py", "def get_variables(suffix='one'):\n    return {'NAME': 'Keyword ' + suffix, 'CONTAINER': ['No Operation']}\n");
        resolved(build("Variables    variables.py    two\n", "Example\n    Run Keyword    ${NAME}\n"
                + "*** Keywords ***\nKeyword two\n    No Operation\n"), "Example");
        BuildResult result = build("Variables    variables.py\n", "Example\n    Run Keyword    ${CONTAINER}\n");
        assertEquals("dynamic_target", size(result, "Example").getUnresolvedCalls().get(0).getResolutionReason());
    }
    @Test void failedPythonVariableImportsProduceDiagnosticsAndTimeoutsAreBounded() throws Exception {
        write("variables.py", "import ikora_missing_variable_dependency_0000\n");
        assertFalse(build("Variables    variables.py\n", "Example\n    No Operation\n").getErrors().isEmpty());
        write("variables.py", "import time\ntime.sleep(20)\n");
        Path suite = write("suite.robot", "*** Settings ***\nVariables    variables.py\n*** Test Cases ***\nExample\n    No Operation\n");
        BuildConfiguration config = config(); config.setLibdocTimeoutSeconds(1);
        assertTimeoutPreemptively(java.time.Duration.ofSeconds(8), () ->
                assertFalse(Builder.build(suite.toFile(), config, true).getErrors().isEmpty()));
    }
    @Test void unknownKeywordsAreNotInventedFromInstalledButUnimportedLibraries() throws Exception {
        initializer("");
        BuildResult result = build("Resource    init.resource\n", "Example\n    No Such Keyword In Any Import\n");
        assertEquals(1, size(result, "Example").getUnresolvedCallCount());
        assertEquals("keyword_not_found", size(result, "Example").getUnresolvedCalls().get(0).getResolutionReason());
    }
    @Test void installedLibraryKeywordsAreVisibleThroughSiblingAndNestedResourcesOnlyInTheirSuite() throws Exception {
        library();
        write("dependencies.resource", "*** Settings ***\nLibrary    ${CURDIR}/ClusterLib.py\n");
        write("nested.resource", "*** Settings ***\nResource    dependencies.resource\n");
        write("shared.resource", "*** Keywords ***\nDispatch\n    ClusterLib.Get\n    Reload Config\n");
        write("included.robot", "*** Settings ***\nResource    nested.resource\nResource    shared.resource\n*** Test Cases ***\nIncluded\n    Dispatch\n");
        write("excluded.robot", "*** Settings ***\nResource    shared.resource\n*** Test Cases ***\nExcluded\n    Dispatch\n");
        BuildResult result = Builder.build(root.toFile(), config(), true);
        assertEquals(0, size(result, "Included").getUnresolvedCallCount());
        assertEquals(2, size(result, "Excluded").getUnresolvedCallCount());
    }
    @Test void libraryAmbiguitiesRequireQualificationRatherThanPickingAnArbitraryImport() throws Exception {
        library();
        write("OtherLib.py", "def get():\n    pass\n");
        BuildResult result = build("Library    ClusterLib.py\nLibrary    OtherLib.py\n",
                "Qualified\n    ClusterLib.Get\n    OtherLib.Get\nAmbiguous\n    Get\n");
        assertEquals(0, size(result, "Qualified").getUnresolvedCallCount());
        assertEquals(1, size(result, "Ambiguous").getUnresolvedCallCount());
    }
    @Test void realKubeLibraryRuntimeMetadataIncludesGetAndReloadConfig() throws Exception {
        String site = System.getProperty("ikora.testKubeSite");
        org.junit.jupiter.api.Assumptions.assumeTrue(site != null && Files.isDirectory(Path.of(site)));
        Path suite = write("suite.robot", "*** Settings ***\nResource    init.resource\n*** Test Cases ***\nExample\n"
                + "    Initialize\n    KubeLibrary.Get    v1    Pod\n    Reload Config\n");
        write("init.resource", "*** Keywords ***\nInitialize\n    Import Library    KubeLibrary\n");
        BuildConfiguration config = config();
        config.setLibdocDependencyPaths(List.of(Path.of(site).toAbsolutePath().toFile()));
        config.setImportSearchPaths(List.of(Path.of(site).toAbsolutePath().toFile()));
        config.setLibdocTimeoutSeconds(90); // Large installed-client trees can be slow under parallel fixture I/O.
        resolved(Builder.build(suite.toFile(), config, true), "Example");
        write("init.resource","*** Keywords ***\nInitialize\n    [Arguments]    ${arg_a}=${False}    ${arg_b}=${False}\n"
                + "    Import Library    KubeLibrary\n");
        write("suite.robot","*** Settings ***\nResource    init.resource\n"
                + "Suite Setup    Run Keywords    Initialize    arg_a=${True}\n...    arg_b=${True}    AND    No Operation\n"
                + "*** Test Cases ***\nExample\n    KubeLibrary.Get    v1    Pod\n    Reload Config\n");
        resolved(Builder.build(suite.toFile(),config,true),"Example");
    }
    @Test void aCustomLibraryWinsTheRobotStandardLibraryConflictRule() throws Exception {
        write("CustomFiles.py", "def file_should_not_exist(path):\n    return 'custom'\n");
        resolved(build("Library    OperatingSystem\nLibrary    CustomFiles.py\n", "Example\n    File Should Not Exist    unused\n"), "Example");
    }
}
