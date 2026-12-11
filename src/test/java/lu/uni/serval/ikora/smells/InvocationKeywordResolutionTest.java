package lu.uni.serval.ikora.smells;

import lu.uni.serval.ikora.core.BuildConfiguration;
import lu.uni.serval.ikora.core.analytics.TestSizeCalculator;
import lu.uni.serval.ikora.core.builder.*;
import lu.uni.serval.ikora.core.model.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class InvocationKeywordResolutionTest {
    @TempDir Path root;
    private static final String PLAIN = "    ${keyword}    Catenate    ExampleKeyword    ${argument}\n    Run Keyword    ${keyword}\n";
    private static final String TARGETS = "*** Keywords ***\nExampleKeyword one\n    Should Be Equal    one    one\n    RETURN    one\nExampleKeyword two\n    Log    two\n    RETURN    two\n";

    private Path write(String path, String text) throws Exception {
        Path file = root.resolve(path); Files.createDirectories(file.getParent()); Files.writeString(file, text); return file;
    }
    private BuildResult fixture(String tests, String parameters, String body) throws Exception {
        write("testcases/suite.robot", "*** Settings ***\nResource    ../keywords/dispatch.resource\nResource    ../keywords/targets.resource\n*** Test Cases ***\n" + tests);
        write("keywords/dispatch.resource", "*** Keywords ***\nDispatch\n    [Arguments]    " + parameters + "\n" + body);
        write("keywords/targets.resource", TARGETS);
        return Builder.build(root.toFile(), new BuildConfiguration(), true);
    }
    private TestCase test(BuildResult result, String name) {
        return result.getProjects().iterator().next().getTestCases().stream().filter(t -> t.getName().equals(name)).findFirst().get();
    }
    private TestSizeCalculator.Result size(BuildResult result, String name) { return new TestSizeCalculator().calculate(test(result, name)); }
    private void healthy(BuildResult result) { assertTrue(result.getErrors().isEmpty(), () -> result.getErrors().getSourceErrors().toString()); }

    @Test void optionalEqualsAssignmentResolvesThroughResourceCaller() throws Exception {
        BuildResult result = fixture("Example\n    Dispatch    one\n", "${argument}", PLAIN);
        healthy(result);
        assertEquals(0, size(result, "Example").getUnresolvedCallCount());
        var detector = new SmellDetector(Set.of(SmellMetric.Type.MISSING_ASSERTION));
        assertEquals(0.0, detector.computeMetrics(test(result, "Example"), new SmellConfiguration()).getRawValue(SmellMetric.Type.MISSING_ASSERTION));
    }
    @Test void assignedRunKeywordResultAndNativeReturnResolve() throws Exception {
        BuildResult result = fixture("Example\n    ${result}    Dispatch    one\n    Should Be Equal    ${result}    one\n", "${argument}",
                "    ${keyword}    Catenate    ExampleKeyword    ${argument}\n    ${result}    Run Keyword    ${keyword}\n    RETURN    ${result}\n");
        healthy(result);
        assertEquals(0, size(result, "Example").getUnresolvedCallCount());
    }
    @Test void twoInvocationsIncludeBothTargetsWithoutOverwritingSharedLinks() throws Exception {
        BuildResult result = fixture("Example\n    Dispatch    one\n    Dispatch    two\n", "${argument}", PLAIN);
        assertEquals(0, size(result, "Example").getUnresolvedCallCount());
        assertEquals(13, size(result, "Example").getInclusiveLoc());
        assertNull(SuiteAnalysisContext.current());
    }

    @ParameterizedTest
    @ValueSource(strings = {"none", "literal", "computed", "scoped"})
    void repeatedCallsThroughNestedWhileBranchesKeepTheirTargetAtTheDefaultBudget(String mode) throws Exception {
        String imports = switch(mode) {
            case "literal" -> "    Import Resource    marker.resource\n    Marker\n";
            case "computed" -> "    Load Marker    marker.resource\n    Marker\n";
            default -> "";
        };
        String loader = mode.equals("computed") ? """
                *** Keywords ***
                Load Marker
                    [Arguments]    ${path}
                    Import Resource    ${path}
                """ : "";
        boolean scoped = mode.equals("scoped");
        if(!imports.isEmpty()) write("marker.resource", "*** Keywords ***\nMarker\n    No Operation\n");
        write("suite.robot", """
                *** Settings ***
                Resource    first.resource
                *** Test Cases ***
                Example
                %s    ${target}=    Set Variable    Target Action
                    Node 0    ${target}
                    Run Keyword    ${target}
                %s%s""".formatted(imports, scoped ? "    Run Keyword    ${published}\n" : "", loader));
        StringBuilder first = new StringBuilder("*** Settings ***\nResource    second.resource\n*** Keywords ***\n");
        StringBuilder second = new StringBuilder("*** Keywords ***\n");
        int depth = scoped ? 12 : 10;
        for(int i = 0; i < depth; i++) {
            (i % 2 == 0 ? first : second).append("""
                    Node %d
                        [Arguments]    ${target}
                        ${n}=    Set Variable    ${0}
                        WHILE    $n < 3
                            IF    $n %% 2 == 0
                                Node %d    ${target}
                            ELSE
                                Node %d    ${target}
                            END
                            ${n}=    Evaluate    $n + 1
                        END
                    """.formatted(i, i + 1, i + 1));
        }
        first.append("""
                Node %d
                    [Arguments]    ${target}
                    Run Keyword    ${target}
                Target Action
                    No Operation
                """.formatted(depth));
        if(scoped) first.append("    VAR    ${published}    Target Action    scope=TEST\n");
        write("first.resource", first.toString());
        write("second.resource", second.toString());
        BuildResult result = Builder.build(root.toFile(), new BuildConfiguration(), true);
        healthy(result);
        Set<String> selected = new HashSet<>();
        var counts = new TestSizeCalculator().calculate(test(result, "Example"), (call, keyword) -> {
            String name = call.getDefinitionToken().getText();
            if(name.equals("${target}") || name.equals("${published}"))
                selected.add(call.getSourceFile().getSource().asFile().getName() + ":" + name + ":" + keyword.getName());
        });
        assertEquals(0, counts.getUnresolvedCallCount());
        Set<String> expected = new HashSet<>(Set.of("first.resource:${target}:Target Action", "suite.robot:${target}:Target Action"));
        if(scoped) expected.add("suite.robot:${published}:Target Action");
        assertEquals(expected, selected);
    }

    @Test void scopedEffectsFromTheSameDynamicCallRetainTheirOwnArguments() throws Exception {
        BuildResult result = fixture("""
                Example
                    FOR    ${route}    IN    one    two
                        Dispatch    ${route}
                        Run Keyword    ${published}
                    END
                    Run Keyword    ${published}
                """, "${argument}", "    Run Keyword    Publish    ${argument}\n"
                + "Publish\n    [Arguments]    ${argument}\n"
                + "    VAR    ${published}    ExampleKeyword ${argument}    scope=TEST\n");
        healthy(result);
        Set<String> selected = new HashSet<>();
        var counts = new TestSizeCalculator().calculate(test(result, "Example"), (call, keyword) -> {
            if(call.getDefinitionToken().getText().equals("${published}"))
                selected.add(call.getRange().getStart().getLine() + ":" + keyword.getName());
        });
        assertEquals(0, counts.getUnresolvedCallCount());
        assertEquals(Set.of("8:ExampleKeyword one", "8:ExampleKeyword two", "10:ExampleKeyword two"), selected);
    }

    @ParameterizedTest
    @ValueSource(strings = {"none", "dynamic", "literal"})
    void nestedDynamicWritesResolveEveryObservedIterationAtTheDefaultBudget(String missing) throws Exception {
        write("suite.robot", """
                *** Settings ***
                Resource    first.resource
                *** Test Cases ***
                Example
                    Iterate 0
                    Run Keyword    ${published}
                """);
        StringBuilder first = new StringBuilder("*** Settings ***\nResource    second.resource\n*** Keywords ***\n");
        StringBuilder second = new StringBuilder("*** Keywords ***\n");
        for(int level = 0; level < 10; level++) {
            (level % 2 == 0 ? first : second).append("""
                    Iterate %d
                        ${index}=    Set Variable    ${0}
                        WHILE    $index < 3
                            VAR    ${iteration%d}    ${index}    scope=TEST
                            IF    $index %% 2 == 0
                                Iterate %d
                            ELSE
                                Iterate %d
                            END
                    %s        ${index}=    Evaluate    $index + 1
                        END
                    """.formatted(level, level, level + 1, level + 1,
                    level == 9 ? "        Run Keyword    ${published}\n" : ""));
        }
        first.append("""
                Iterate 10
                    ${writer}=    Set Variable    Publish
                    Run Keyword    ${writer}    ${iteration9}
                %sPublish
                    [Arguments]    ${index}
                    VAR    ${published}    Target ${index}    scope=TEST
                Target 0
                    No Operation
                %sTarget 2
                    No Operation
                """.formatted(missing.equals("literal") ? "    Missing Leaf\n" : "",
                missing.equals("dynamic") ? "" : "Target 1\n    No Operation\n"));
        write("first.resource", first.toString());
        write("second.resource", second.toString());
        BuildResult result = Builder.build(root.toFile(), new BuildConfiguration(), true);
        if(!missing.equals("literal")) healthy(result);
        Set<String> selected = new HashSet<>();
        var counts = new TestSizeCalculator().calculate(test(result, "Example"), (call, keyword) -> {
            if(call.getDefinitionToken().getText().equals("${published}"))
                selected.add(call.getSourceFile().getSource().asFile().getName() + ":" + keyword.getName());
        });
        Set<String> expected = new HashSet<>(Set.of("second.resource:Target 0", "second.resource:Target 2", "suite.robot:Target 2"));
        if(!missing.equals("dynamic")) expected.add("second.resource:Target 1");
        assertEquals(expected, selected);
        assertEquals(missing.equals("none") ? 0 : 1, counts.getUnresolvedCallCount());
        if(!missing.equals("none")) {
            var unresolved = counts.getUnresolvedCalls().get(0);
            assertEquals("keyword_not_found", unresolved.getResolutionReason());
            assertEquals(List.of(missing.equals("literal") ? "Missing Leaf" : "Target 1"), unresolved.getResolvedKeywords());
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"WHILE", "IN RANGE", "IN", "mixed"})
    void uniqueInputsReachTheFinalScopedWriteWithinTheDefaultBudget(String mode) throws Exception {
        write("suite.robot", """
                *** Settings ***
                Resource    first.resource
                *** Test Cases ***
                Example
                    Iterate 0    ${0}
                    Run Keyword    ${published}
                """);
        var resources = List.of(
                new StringBuilder("*** Settings ***\nResource    second.resource\n*** Keywords ***\n"),
                new StringBuilder("*** Settings ***\nResource    third.resource\n*** Keywords ***\n"),
                new StringBuilder("*** Keywords ***\n"));
        for(int level = 0; level < 12; level++) {
            String loop = mode.equals("mixed") ? List.of("WHILE", "IN RANGE", "IN").get(level % 3) : mode;
            boolean whileLoop = loop.equals("WHILE");
            String header = switch(loop) {
                case "WHILE" -> "    ${index}=    Set Variable    ${0}\n    WHILE    $index < 3\n";
                case "IN RANGE" -> "    FOR    ${index}    IN RANGE    3\n";
                default -> "    FOR    ${index}    IN    ${0}    ${1}    ${2}\n";
            };
            resources.get(level % 3).append("""
                    Iterate %d
                        [Arguments]    ${prefix}
                    %s        ${next}=    Evaluate    $prefix * 3 + $index
                            IF    $index %% 2 == 0
                                Iterate %d    ${next}
                            ELSE
                                Iterate %d    ${next}
                            END
                    %s    END
                    """.formatted(level, header, level + 1, level + 1,
                    whileLoop ? "        ${index}=    Evaluate    $index + 1\n" : ""));
        }
        resources.get(0).append("""
                Iterate 12
                    [Arguments]    ${prefix}
                    ${writer}=    Set Variable    Publish
                    Run Keyword    ${writer}    ${prefix}
                Publish
                    [Arguments]    ${prefix}
                    VAR    ${published}    Target ${prefix}    scope=TEST
                Target 531440
                    No Operation
                """);
        write("first.resource", resources.get(0).toString());
        write("second.resource", resources.get(1).toString());
        write("third.resource", resources.get(2).toString());
        BuildResult result = Builder.build(root.toFile(), new BuildConfiguration(), true);
        healthy(result);
        Set<String> selected = new HashSet<>();
        var counts = new TestSizeCalculator().calculate(test(result, "Example"), (call, keyword) -> {
            if(call.getName().equals("${published}")) selected.add(keyword.getName());
        });
        assertEquals(0, counts.getUnresolvedCallCount());
        assertEquals(Set.of("Target 531440"), selected);
    }

    @Test void retainsWritesUniqueToAnEarlierIteration() throws Exception {
        var source = write("suite.robot", """
                *** Test Cases ***
                Example
                    Publish Values
                    Run Keyword    ${first}
                    Run Keyword    ${last}
                *** Keywords ***
                Publish Values
                    FOR    ${index}    IN RANGE    3
                        IF    $index == 0
                            VAR    ${first}    First Target    scope=TEST
                        ELSE
                            VAR    ${last}    Last Target    scope=TEST
                        END
                    END
                First Target
                    No Operation
                Last Target
                    No Operation
                """);
        BuildResult result = Builder.build(source.toFile(), new BuildConfiguration(), true);
        healthy(result);
        Set<String> selected = new HashSet<>();
        var counts = new TestSizeCalculator().calculate(test(result, "Example"), (call, keyword) -> {
            if(Set.of("${first}", "${last}").contains(call.getName())) selected.add(keyword.getName());
        });
        assertEquals(0, counts.getUnresolvedCallCount());
        assertEquals(Set.of("First Target", "Last Target"), selected);
    }

    @ParameterizedTest
    @ValueSource(strings = {"dispatch", "range-dispatch", "names", "carry", "range-carry", "previous-target",
            "deep-dispatch", "deep-range-dispatch", "deep-carry", "deep-range-carry", "deep-suite-override",
            "deep-dispatch-with-library", "deep-range-carry-with-library"})
    void deepLoopsKeepEachObservedTargetAndCarryScopedValuesForward(String mode) throws Exception {
        boolean deep = mode.startsWith("deep-");
        if(deep) mode = mode.substring("deep-".length());
        boolean withLibrary = mode.endsWith("-with-library");
        if(withLibrary) mode = mode.substring(0, mode.length() - "-with-library".length());
        boolean carry = mode.endsWith("carry");
        boolean previousTarget = mode.equals("previous-target");
        boolean names = mode.equals("names");
        boolean suiteOverride = mode.equals("suite-override");
        boolean range = mode.startsWith("range") || suiteOverride;
        int depth = deep ? 10 : previousTarget ? 4 : 7;
        int iterations = deep ? 59049 : previousTarget ? 81 : 2187;
        long total = (long) iterations * (iterations - 1) / 2;
        String setup = carry ? "    VAR    ${acc}    ${0}    scope=TEST\n"
                : previousTarget ? "    VAR    ${published}    Start Target    scope=TEST\n" : "";
        write("suite.robot", """
                *** Settings ***
                Resource    first.resource
                %s*** Test Cases ***
                Example
                %s    Iterate 0    ${0}
                %s%s""".formatted(withLibrary ? "Library    Collections\n" : "", setup,
                carry || previousTarget ? "    Run Keyword    ${published}\n" : "",
                suiteOverride ? "*** Keywords ***\nEven Target\n    No Operation\n" : ""));
        var resources = List.of(
                new StringBuilder("*** Settings ***\nResource    second.resource\n*** Keywords ***\n"),
                new StringBuilder("*** Settings ***\nResource    third.resource\n*** Keywords ***\n"),
                new StringBuilder("*** Keywords ***\n"));
        for(int level = 0; level < depth; level++) {
            String header = range ? "    FOR    ${index}    IN RANGE    3\n"
                    : "    ${index}=    Set Variable    ${0}\n    WHILE    $index < 3\n";
            resources.get(level % 3).append("""
                    Iterate %d
                        [Arguments]    ${prefix}
                    %s        ${next}=    Evaluate    $prefix * 3 + $index
                            IF    $index %% 2 == 0
                                Iterate %d    ${next}
                            ELSE
                                Iterate %d    ${next}
                            END
                    %s    END
                    """.formatted(level, header, level + 1, level + 1,
                    range ? "" : "        ${index}=    Evaluate    $index + 1\n"));
        }
        StringBuilder leaf = resources.get(0);
        leaf.append("Iterate ").append(depth).append("\n    [Arguments]    ${prefix}\n");
        if(carry) leaf.append("""
                    ${writer}=    Set Variable    Add To Total
                    Run Keyword    ${writer}    ${prefix}
                Add To Total
                    [Arguments]    ${prefix}
                    ${sum}=    Evaluate    $acc + $prefix
                    VAR    ${acc}    ${sum}    scope=TEST
                    VAR    ${published}    Total ${sum}    scope=TEST
                Total %d
                    No Operation
                """.formatted(total));
        else if(names || previousTarget) {
            leaf.append(previousTarget ? "    Run Keyword    ${published}\n"
                    + "    VAR    ${published}    Target ${prefix}    scope=TEST\nStart Target\n    No Operation\n"
                    : "    Run Keyword    Target ${prefix}\n");
            for(int i = 0; i < iterations; i++) leaf.append("Target ").append(i).append("\n    No Operation\n");
        } else leaf.append("""
                    IF    $prefix % 2 == 0
                        ${target}=    Set Variable    Even Target
                    ELSE
                        ${target}=    Set Variable    Odd Target
                    END
                    Run Keyword    ${target}
                Even Target
                    No Operation
                Odd Target
                    No Operation
                """);
        write("first.resource", resources.get(0).toString());
        write("second.resource", resources.get(1).toString());
        write("third.resource", resources.get(2).toString());
        BuildResult result = Builder.build(root.toFile(), new BuildConfiguration(), true);
        healthy(result);
        Map<Long, String> selected = new HashMap<>();
        Set<String> afterLoop = new HashSet<>();
        var counts = new TestSizeCalculator().calculate(test(result, "Example"), (call, keyword) -> {
            if(call.getName().equals("${published}") && call.getSourceFile().getSource().asFile().getName().equals("suite.robot"))
                afterLoop.add(keyword.getName());
            else if(Set.of("${writer}", "${target}", "Target ${prefix}", "${published}").contains(call.getName())) {
                Number prefix = (Number) SuiteAnalysisContext.valuesFor(call).get("${prefix}");
                assertNotNull(prefix);
                if(suiteOverride)
                    assertEquals(prefix.longValue() % 2 == 0 ? "suite.robot" : "first.resource",
                            ((UserKeyword) keyword).getSourceFile().getSource().asFile().getName());
                if(deep && carry && call.getName().equals("${writer}")) {
                    long value = prefix.longValue();
                    Number accumulator = (Number) SuiteAnalysisContext.scopedValues().get("${acc}");
                    assertNotNull(accumulator);
                    assertEquals(value * (value - 1) / 2, accumulator.longValue());
                }
                String previous = selected.put(prefix.longValue(), keyword.getName());
                if(previous != null) assertEquals(previous, keyword.getName());
            }
        });
        assertEquals(0, counts.getUnresolvedCallCount());
        assertEquals(iterations, selected.size());
        for(long i = 0; i < iterations; i++) {
            String expected = carry ? "Add To Total" : names ? "Target " + i
                    : previousTarget ? i == 0 ? "Start Target" : "Target " + (i - 1)
                    : i % 2 == 0 ? "Even Target" : "Odd Target";
            assertEquals(expected, selected.get(i));
        }
        assertEquals(carry ? Set.of("Total " + total) : previousTarget ? Set.of("Target " + (iterations - 1)) : Set.of(), afterLoop);
    }

    @Test void keepsValuesReadByAnIndirectLookupAfterScopedWrites() throws Exception {
        BuildResult result = fixture("""
                Example
                    FOR    ${route}    IN    one    two
                        Dispatch    ${route}
                        ${name}=    Set Variable    stored
                        Run Keyword    ${${name}}
                    END
                """, "${argument}", "    VAR    ${stored}    ExampleKeyword ${argument}    scope=TEST\n");
        healthy(result);
        Set<String> selected = new HashSet<>();
        var counts = new TestSizeCalculator().calculate(test(result, "Example"), (call, keyword) -> {
            if(call.getDefinitionToken().getText().equals("${${name}}")) selected.add(keyword.getName());
        });
        assertEquals(0, counts.getUnresolvedCallCount());
        assertEquals(Set.of("ExampleKeyword one", "ExampleKeyword two"), selected);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void nestedDynamicWritesCanPublishAnAccumulatedValue(boolean multiply) throws Exception {
        int depth = multiply ? 4 : 12;
        int width = multiply ? 2 : 3;
        int target = multiply ? 15 : 24;
        write("suite.robot", """
                *** Settings ***
                Resource    levels.resource
                *** Test Cases ***
                Example
                    Iterate 0    ${0}
                    Run Keyword    ${published}
                """);
        StringBuilder resource = new StringBuilder("*** Keywords ***\n");
        for(int level = 0; level < depth; level++) {
            resource.append("""
                    Iterate %d
                        [Arguments]    ${previous}
                        ${index}=    Set Variable    ${0}
                        WHILE    $index < %d
                            ${next}=    Evaluate    %s + $index
                            IF    $index %% 2 == 0
                                Iterate %d    ${next}
                            ELSE
                                Iterate %d    ${next}
                            END
                            ${index}=    Evaluate    $index + 1
                        END
                    """.formatted(level, width, multiply ? "$previous * 2" : "$previous", level + 1, level + 1));
        }
        resource.append("""
                Iterate %d
                    [Arguments]    ${value}
                    ${writer}=    Set Variable    Publish
                    Run Keyword    ${writer}    ${value}
                Publish
                    [Arguments]    ${value}
                    VAR    ${published}    Target ${value}    scope=TEST
                Target %d
                    No Operation
                """.formatted(depth, target));
        write("levels.resource", resource.toString());
        BuildResult result = Builder.build(root.toFile(), new BuildConfiguration(), true);
        healthy(result);
        Set<String> selected = new HashSet<>();
        var counts = new TestSizeCalculator().calculate(test(result, "Example"), (call, keyword) -> {
            if(call.getDefinitionToken().getText().equals("${published}")) selected.add(keyword.getName());
        });
        assertEquals(0, counts.getUnresolvedCallCount());
        assertEquals(Set.of("Target " + target), selected);
    }

    @Test void aConditionalScopedWriteCanLeaveTheIncomingValueInPlace() throws Exception {
        write("suite.robot", """
                *** Settings ***
                Resource    publish.resource
                *** Test Cases ***
                Example
                    FOR    ${seed}    IN    Target One    Target Two
                        VAR    ${published}    ${seed}    scope=TEST
                        Maybe Publish
                        Run Keyword    ${published}
                    END
                """);
        write("publish.resource", """
                *** Keywords ***
                Maybe Publish
                    IF    $unknown
                        VAR    ${published}    Target One    scope=TEST
                    END
                Target One
                    No Operation
                Target Two
                    No Operation
                """);
        BuildResult result = Builder.build(root.toFile(), new BuildConfiguration(), true);
        healthy(result);
        Set<String> selected = new HashSet<>();
        var counts = new TestSizeCalculator().calculate(test(result, "Example"), (call, keyword) -> {
            if(call.getDefinitionToken().getText().equals("${published}")) selected.add(keyword.getName());
        });
        assertEquals(0, counts.getUnresolvedCallCount());
        assertEquals(Set.of("Target One", "Target Two"), selected);
    }

    @Test void repeatedCallSiteKeepsDifferentArgumentDependentDispatches() throws Exception {
        BuildResult result = fixture("""
                Example
                    FOR    ${argument}    IN    one    one    two
                        Dispatch    ${argument}
                    END
                """, "${argument}", PLAIN);
        healthy(result);
        Set<String> selected = new HashSet<>();
        var counts = new TestSizeCalculator().calculate(test(result, "Example"), (call, keyword) -> {
            if(call.getDefinitionToken().getText().equals("${keyword}")) selected.add(keyword.getName());
        });
        assertEquals(0, counts.getUnresolvedCallCount());
        assertEquals(Set.of("ExampleKeyword one", "ExampleKeyword two"), selected);
    }
    @Test void concurrentTestsKeepDifferentArgumentBindings() throws Exception {
        BuildResult result = fixture("First\n    Dispatch    one\nSecond\n    Dispatch    two\n", "${argument}", PLAIN);
        var detector = new SmellDetector(Set.of(SmellMetric.Type.MISSING_ASSERTION));
        var pool = java.util.concurrent.Executors.newFixedThreadPool(2);
        try {
            List<java.util.concurrent.Future<Double>> futures = new ArrayList<>();
            for(String name : List.of("First", "Second", "First", "Second")) futures.add(pool.submit(() -> {
                assertEquals(0, size(result, name).getUnresolvedCallCount());
                return detector.computeMetrics(test(result, name), new SmellConfiguration()).getRawValue(SmellMetric.Type.MISSING_ASSERTION);
            }));
            for(int index = 0; index < futures.size(); index++) assertEquals(index % 2 == 0 ? 0.0 : 1.0, futures.get(index).get());
        } finally { pool.shutdownNow(); }
    }
    @Test void namedArgumentsAndLiteralDefaultsAreBound() throws Exception {
        BuildResult result = fixture("Named\n    Dispatch    argument=one\nDefault\n    Dispatch\n", "${argument}=one", PLAIN);
        assertEquals(0, size(result, "Named").getUnresolvedCallCount());
        assertEquals(0, size(result, "Default").getUnresolvedCallCount());
    }
    @Test void forwardingAcrossUserKeywordsPreservesKnownValues() throws Exception {
        fixture("Example\n    Relay    one\n", "${argument}", PLAIN);
        Files.writeString(root.resolve("keywords/dispatch.resource"), "\nRelay\n    [Arguments]    ${value}\n    Dispatch    ${value}\n", StandardOpenOption.APPEND);
        BuildResult result = Builder.build(root.toFile(), new BuildConfiguration(), true);
        assertEquals(0, size(result, "Example").getUnresolvedCallCount());
    }
    @Test void localConstantsAndCatenateSeparatorAreRespected() throws Exception {
        fixture("Example\n    Dispatch    one\n", "${argument}", "    ${prefix}    Set Variable    ExampleKeyword\n    ${keyword}    Catenate    SEPARATOR=::    ${prefix}    ${argument}\n    Run Keyword    ${keyword}\n");
        write("keywords/targets.resource", "*** Keywords ***\nExampleKeyword::one\n    No Operation\n");
        assertEquals(0, size(Builder.build(root.toFile(), new BuildConfiguration(), true), "Example").getUnresolvedCallCount());
    }
    @Test void knownMissingNameIsDifferentFromAnUnknownRuntimeValue() throws Exception {
        BuildResult result = fixture("Example\n    Dispatch    missing\n", "${argument}", PLAIN);
        var unresolved = size(result, "Example").getUnresolvedCalls();
        assertEquals(1, unresolved.size());
        assertEquals("keyword_not_found", unresolved.get(0).getResolutionReason());
        assertEquals(List.of("ExampleKeyword missing"), unresolved.get(0).getResolvedKeywords());
    }
    @Test void arbitraryLibraryReturnIsNotEvaluatedOrGuessed() throws Exception {
        BuildResult result = fixture("Example\n    ${value}    Get Time\n    Dispatch    ${value}\n", "${argument}", PLAIN);
        var unresolved = size(result, "Example").getUnresolvedCalls();
        assertEquals(1, unresolved.size());
        assertEquals("dynamic_target", unresolved.get(0).getResolutionReason());
    }
    @Test void unknownInvocationCannotBeHiddenByAnotherKnownInvocation() throws Exception {
        BuildResult result = fixture("Example\n    Dispatch    one\n    ${value}    Get Time\n    Dispatch    ${value}\n", "${argument}", PLAIN);
        var unresolved = size(result, "Example").getUnresolvedCalls();
        assertEquals(1, unresolved.size());
        assertEquals("dynamic_target", unresolved.get(0).getResolutionReason());
    }
    @Test void branchesAndSideEffectsInvalidateLocalInference() throws Exception {
        BuildResult result = fixture("Example\n    Dispatch    one\n", "${argument}",
                "    IF    True\n        ${keyword}    Catenate    ExampleKeyword    ${argument}\n    END\n    Run Keyword    ${keyword}\n");
        assertEquals(0, size(result, "Example").getUnresolvedCallCount());
        result = fixture("Example\n    Dispatch    one\n", "${argument}",
                "    ${flag}    Get Time\n    IF    ${flag}\n        ${keyword}    Catenate    ExampleKeyword    ${argument}\n"
                + "    ELSE\n        ${keyword}    Get Time\n    END\n    Run Keyword    ${keyword}\n");
        assertEquals(1, size(result, "Example").getUnresolvedCallCount());
    }
    @Test void recursiveForwardingTerminates() throws Exception {
        BuildResult result = fixture("Example\n    Dispatch    one\n", "${argument}", "    Dispatch    ${argument}\n" + PLAIN);
        assertTimeoutPreemptively(java.time.Duration.ofSeconds(5), () -> assertEquals(1, size(result, "Example").getUnresolvedCallCount()));
    }

    @Test void dynamicallySelectedBuiltinAndQualifiedBuiltinResolve() throws Exception {
        BuildResult result = fixture("Plain\n    Dispatch    No Operation\nQualified\n    Dispatch    BuiltIn.No Operation\n", "${argument}",
                "    ${keyword}    Set Variable    ${argument}\n    Run Keyword    ${keyword}\n");
        assertEquals(0, size(result, "Plain").getUnresolvedCallCount());
        assertEquals(0, size(result, "Qualified").getUnresolvedCallCount());
    }

    @Test void unknownArgumentShadowsAnExistingFileVariable() throws Exception {
        fixture("Example\n    ${value}    Get Time\n    Dispatch    ${value}\n", "${argument}", PLAIN);
        Files.writeString(root.resolve("keywords/dispatch.resource"), "\n*** Variables ***\n${argument}    one\n", StandardOpenOption.APPEND);
        assertEquals(1, size(Builder.build(root.toFile(), new BuildConfiguration(), true), "Example").getUnresolvedCallCount());
    }

    @Test void fixedArgumentsSurviveVariadicTailsAndNamedOnlyParameters() throws Exception {
        BuildResult variadic = fixture("Example\n    Dispatch    one    extra    option=value\n", "${argument}    @{extra}    &{options}", PLAIN);
        assertEquals(0, size(variadic, "Example").getUnresolvedCallCount());
        BuildResult named = fixture("Example\n    Dispatch    argument=one\n", "@{}    ${argument}", PLAIN);
        assertEquals(0, size(named, "Example").getUnresolvedCallCount());
    }

    @Test void typedArgumentConversionIsNotGuessed() throws Exception {
        BuildResult result = fixture("Example\n    Dispatch    1\n", "${argument: int}", PLAIN);
        assertEquals("dynamic_target", size(result, "Example").getUnresolvedCalls().get(0).getResolutionReason());
    }

    @ParameterizedTest
    @ValueSource(ints = {12, 66})
    void boundedWhileDispatchThroughNestedResourcesKeepsTheTarget(int transitions) throws Exception {
        assertBoundedResourceDispatch(transitions, transitions == 66 ? null : "$False");
    }

    @ParameterizedTest
    @ValueSource(strings = {"$n + 1 == 1", "$n in [0]", "not $n"})
    void numericConditionsKeepNestedResourceDispatchWithinBudget(String condition) throws Exception {
        assertBoundedResourceDispatch(16, condition);
    }

    private void assertBoundedResourceDispatch(int transitions, String condition) throws Exception {
        write("suite.robot", """
                *** Settings ***
                Resource    layer0.resource
                *** Test Cases ***
                Example
                    ${target}=    Set Variable    Chosen Target
                    Relay 0    ${target}
                    Run Keyword    ${target}
                *** Keywords ***
                Chosen Target
                    No Operation
                """);
        for(int layer = 0; layer < 3; layer++) {
            var resource = new StringBuilder(layer == 2 ? "" : "*** Settings ***\nResource    layer" + (layer + 1) + ".resource\n");
            resource.append("*** Keywords ***\n");
            for(int index = layer * transitions / 3; index < (layer + 1) * transitions / 3; index++) {
                int next = index + 1;
                resource.append("Relay " + index + "\n    [Arguments]    ${target}\n");
                if(condition == null) resource.append("""
                            ${n}=    Set Variable    ${0}
                            WHILE    $n < 1
                                Relay %d    ${target}
                                ${n}=    Evaluate    $n + 1
                            END
                        """.formatted(next));
                else resource.append("""
                            ${n}=    Set Variable    ${0}
                            WHILE    $n < 1
                                TRY
                                    IF    %s
                                        Relay %d    ${target}
                                    ELSE
                                        Relay %d    ${target}
                                    END
                                FINALLY
                                    Log Variables
                                END
                                ${n}=    Evaluate    $n + 1
                            END
                        """.formatted(condition, next, next));
            }
            if(layer == 2) resource.append("Relay " + transitions + "\n    [Arguments]    ${target}\n    Run Keyword    ${target}\n");
            write("layer" + layer + ".resource", resource.toString());
        }
        BuildResult result = Builder.build(root.toFile(), new BuildConfiguration(), true);
        healthy(result);
        var selected = new ArrayList<String>();
        var output = new TestSizeCalculator().calculate(test(result, "Example"), (call, keyword) -> {
            if(call.getName().equals("${target}")) selected.add(keyword.getName());
        });
        assertEquals(0, output.getUnresolvedCallCount());
        assertEquals(List.of("Chosen Target", "Chosen Target"), selected);
    }

    @Test void sizeCollectionDoesNotMutateAnImmutableAnalysisList() throws Exception {
        Path suite = write("suite.robot", """
                *** Settings ***
                Library    Collections
                *** Test Cases ***
                Example
                    ${target}=    Set Variable    Chosen Target
                    ${data}=    Create Dictionary    first=one
                    ${values}=    Get Dictionary Values    ${data}
                    Log List    ${values}
                    Relay    ${target}
                *** Keywords ***
                Relay
                    [Arguments]    ${target}
                    Run Keyword    ${target}
                Chosen Target
                    No Operation
                """);
        BuildResult result = Builder.build(suite.toFile(), new BuildConfiguration(), true);
        healthy(result);
        assertEquals(0, size(result, "Example").getUnresolvedCallCount());
    }

    @ParameterizedTest
    @ValueSource(strings = {"$index == 1", "$index + 1 == 2", "$index * 2 == 2", "$index - 1 == 0",
            "$index in [1]", "not ($index - 1)"})
    void runtimeResourceImportedInTheSecondWhileIterationIsVisibleAfterTheCall(String condition) throws Exception {
        Path suite = write("suite.robot", """
                *** Settings ***
                Resource    relay.resource
                *** Test Cases ***
                Example
                    Relay
                    ${target}=    Set Variable    Late Imported
                    Run Keyword    ${target}
                """);
        write("relay.resource", """
                *** Keywords ***
                Relay
                    ${index}=    Set Variable    ${0}
                    WHILE    $index < 2
                        IF    %s
                            Import Resource    ${CURDIR}/late.resource
                        END
                        ${index}=    Evaluate    $index + 1
                    END
                """.formatted(condition));
        write("late.resource", "*** Keywords ***\nLate Imported\n    No Operation\n");
        BuildResult result = Builder.build(suite.toFile(), new BuildConfiguration(), true);
        healthy(result);
        assertEquals(0, size(result, "Example").getUnresolvedCallCount());
    }

    @Test void numericMembershipDoesNotCoerceAStringArgument() throws Exception {
        BuildResult result = Builder.build("""
                *** Test Cases ***
                Example
                    ${value}=    Set Variable    0
                    IF    $value in [0]
                        ${target}=    Set Variable    Wrong Choice
                    ELSE
                        ${target}=    Set Variable    Right Choice
                    END
                    Run Keyword    ${target}
                *** Keywords ***
                Wrong Choice
                    No Operation
                Right Choice
                    No Operation
                """, true);
        healthy(result);
        var selected = new ArrayList<String>();
        var output = new TestSizeCalculator().calculate(test(result, "Example"), (call, keyword) -> {
            if(call.getName().equals("${target}")) selected.add(keyword.getName());
        });
        assertEquals(0, output.getUnresolvedCallCount());
        assertEquals(List.of("Right Choice"), selected);
    }

    @Test void unknownQuotedRobotSubstitutionKeepsBothBranchesVisible() throws Exception {
        BuildResult result = Builder.build("""
                *** Test Cases ***
                Example
                    ${value}=    Get Time
                    IF    '${value}' == 'fixed'
                        First Route
                    ELSE
                        Second Route
                    END
                *** Keywords ***
                First Route
                    No Operation
                Second Route
                    No Operation
                """, true);
        healthy(result);
        var selected = new HashSet<String>();
        new TestSizeCalculator().calculate(test(result, "Example"), (call, keyword) -> {
            if(keyword instanceof UserKeyword) selected.add(keyword.getName());
        });
        assertEquals(Set.of("First Route", "Second Route"), selected);
    }

    @ParameterizedTest
    @ValueSource(strings = {"prefix", "length"})
    void knownReadOnlyConditionEstablishesRuntimeImports(String condition) throws Exception {
        String body = condition.equals("prefix") ? """
                    FOR    ${item}    IN    one
                        IF    $item.startswith('o')
                            Import Resource    action.resource
                        END
                    END
                """ : """
                    IF    len([1]) == 1
                        Import Resource    action.resource
                    END
                """;
        Path suite = write("suite.robot", "*** Test Cases ***\nExample\n" + body + "    Resource Marker\n");
        write("action.resource", "*** Keywords ***\nResource Marker\n    No Operation\n");
        BuildResult result = Builder.build(suite.toFile(), new BuildConfiguration(), true);
        healthy(result);
        assertEquals(0, size(result, "Example").getUnresolvedCallCount());
    }

    @Test void excessiveInvocationDepthIsReportedExplicitly() throws Exception {
        fixture("Example\n    Relay0    one\n", "${argument}", PLAIN);
        StringBuilder relays = new StringBuilder();
        int chainLength = SuiteAnalysisContext.MAX_INVOCATION_DEPTH + 6;
        for(int index = 0; index < chainLength; index++) relays.append("\nRelay" + index + "\n    [Arguments]    ${value}\n    "
                + (index == chainLength - 1 ? "Dispatch" : "Relay" + (index + 1)) + "    ${value}\n");
        Files.writeString(root.resolve("keywords/dispatch.resource"), relays, StandardOpenOption.APPEND);
        var unresolved = size(Builder.build(root.toFile(), new BuildConfiguration(), true), "Example").getUnresolvedCalls();
        assertEquals(1, unresolved.size());
        assertEquals("analysis_limit", unresolved.get(0).getResolutionReason());
    }

    @Test void aSingleElementContainerIsNotMistakenForItsScalarElement() throws Exception {
        fixture("Example\n    Dispatch    ${items}\n", "${argument}", PLAIN);
        Files.writeString(root.resolve("testcases/suite.robot"), "\n*** Variables ***\n@{items}    one\n", StandardOpenOption.APPEND);
        assertEquals(1, size(Builder.build(root.toFile(), new BuildConfiguration(), true), "Example").getUnresolvedCallCount());
    }

    @Test void loggingAndNoOperationPreserveKnownDispatchArguments() throws Exception {
        BuildResult result = fixture("Example\n    Dispatch    one\n", "${argument}",
                "    Log    Preparing ${argument}\n    ${keyword}    Catenate    ExampleKeyword    ${argument}\n"
                + "    No Operation\n    Log    ${keyword}\n    Run Keyword    ${keyword}\n");
        assertEquals(0, size(result, "Example").getUnresolvedCallCount());
    }

    @Test void suiteScalarVariablesCanBeUsedDirectlyInCatenate() throws Exception {
        fixture("Example\n    ${keyword}    Catenate    ${prefix}    ${suffix}\n    Run Keyword    ${keyword}\n", "${argument}", PLAIN);
        Files.writeString(root.resolve("testcases/suite.robot"), "\n*** Variables ***\n${prefix}    ExampleKeyword\n${suffix}    one\n", StandardOpenOption.APPEND);
        assertEquals(0, size(Builder.build(root.toFile(), new BuildConfiguration(), true), "Example").getUnresolvedCallCount());
    }

    @Test void resourceScalarVariablesCanBeUsedInCatenate() throws Exception {
        fixture("Example\n    Dispatch    one\n", "${argument}",
                "    ${keyword}    Catenate    ${prefix}    ${argument}\n    Run Keyword    ${keyword}\n");
        Files.writeString(root.resolve("keywords/dispatch.resource"), "\n*** Variables ***\n${prefix}    ExampleKeyword\n", StandardOpenOption.APPEND);
        assertEquals(0, size(Builder.build(root.toFile(), new BuildConfiguration(), true), "Example").getUnresolvedCallCount());
    }

    @Test void siblingScalarVariablesAreVisibleThroughTheImportingSuite() throws Exception {
        fixture("Example\n    Dispatch    one\n", "${argument}",
                "    ${keyword}    Catenate    ${prefix}    ${argument}\n    Run Keyword    ${keyword}\n");
        Files.writeString(root.resolve("keywords/targets.resource"), "\n*** Variables ***\n${prefix}    ExampleKeyword\n", StandardOpenOption.APPEND);
        assertEquals(0, size(Builder.build(root.toFile(), new BuildConfiguration(), true), "Example").getUnresolvedCallCount());
    }

    @Test void scalarDefaultsCanComeFromSiblingResources() throws Exception {
        fixture("Example\n    Dispatch\n", "${argument}=${suffix}", PLAIN);
        Files.writeString(root.resolve("keywords/targets.resource"), "\n*** Variables ***\n${suffix}    one\n", StandardOpenOption.APPEND);
        assertEquals(0, size(Builder.build(root.toFile(), new BuildConfiguration(), true), "Example").getUnresolvedCallCount());
    }

    @Test void suiteVariablesTakePriorityOverResourceVariables() throws Exception {
        fixture("Example\n    Dispatch    one\n", "${argument}", "    ${keyword}    Catenate    ${prefix}    ${argument}\n    Run Keyword    ${keyword}\n");
        Files.writeString(root.resolve("testcases/suite.robot"), "\n*** Variables ***\n${prefix}    ExampleKeyword\n", StandardOpenOption.APPEND);
        Files.writeString(root.resolve("keywords/dispatch.resource"), "\n*** Variables ***\n${prefix}    Wrong\n", StandardOpenOption.APPEND);
        assertEquals(0, size(Builder.build(root.toFile(), new BuildConfiguration(), true), "Example").getUnresolvedCallCount());
    }
    @Test void unknownVariableWritesInvalidateAConstructedTarget() throws Exception {
        BuildResult result = fixture("Example\n    Dispatch    one\n", "${argument}",
                "    ${keyword}    Catenate    ExampleKeyword    ${argument}\n    Set Local Variable    $keyword    changed\n    Run Keyword    ${keyword}\n");
        assertEquals(1, size(result, "Example").getUnresolvedCallCount());
    }
    @Test void unrelatedReadOnlyReturnDoesNotEraseKnownValues() throws Exception {
        BuildResult result = fixture("Example\n    Dispatch    one\n", "${argument}",
                "    ${keyword}    Catenate    ExampleKeyword    ${argument}\n    ${time}    Get Time\n    Run Keyword    ${keyword}\n");
        assertEquals(0, size(result, "Example").getUnresolvedCallCount());
    }
    @Test void aReadOnlyUserHelperPreservesItsCallersValues() throws Exception {
        fixture("Example\n    Dispatch    one\n", "${argument}", "    Prepare\n" + PLAIN);
        Files.writeString(root.resolve("keywords/dispatch.resource"), "\nPrepare\n    Log    preparing\n    No Operation\n", StandardOpenOption.APPEND);
        assertEquals(0, size(Builder.build(root.toFile(), new BuildConfiguration(), true), "Example").getUnresolvedCallCount());
    }
    @Test void defaultsDoNotReuseFileValuesAfterASuiteVariableWrite() throws Exception {
        fixture("Example\n    Set Suite Variable    $suffix    changed\n    Dispatch\n", "${argument}=${suffix}", PLAIN);
        Files.writeString(root.resolve("keywords/targets.resource"), "\n*** Variables ***\n${suffix}    one\n", StandardOpenOption.APPEND);
        var calls = size(Builder.build(root.toFile(), new BuildConfiguration(), true), "Example").getUnresolvedCalls();
        assertEquals(1, calls.size());
        assertEquals(List.of("ExampleKeyword changed"), calls.get(0).getResolvedKeywords());
    }
    @Test void calleesDoNotReuseFileConstantsInvalidatedByTheirCaller() throws Exception {
        fixture("Example\n    Set Suite Variable    $prefix    changed\n    Dispatch    one\n", "${argument}",
                "    ${keyword}    Catenate    ${prefix}    ${argument}\n    Run Keyword    ${keyword}\n");
        Files.writeString(root.resolve("keywords/targets.resource"), "\n*** Variables ***\n${prefix}    ExampleKeyword\n", StandardOpenOption.APPEND);
        assertEquals(1, size(Builder.build(root.toFile(), new BuildConfiguration(), true), "Example").getUnresolvedCallCount());
    }
    @Test void repeatedReadOnlyDispatchesKeepSiblingConstantsAvailable() throws Exception {
        fixture("Example\n    Dispatch    one\n    Dispatch    two\n", "${argument}",
                "    ${keyword}    Catenate    ${prefix}    ${argument}\n    Run Keyword    ${keyword}\n");
        Files.writeString(root.resolve("keywords/targets.resource"), "\n*** Variables ***\n${prefix}    ExampleKeyword\n", StandardOpenOption.APPEND);
        assertEquals(0, size(Builder.build(root.toFile(), new BuildConfiguration(), true), "Example").getUnresolvedCallCount());
    }
}
