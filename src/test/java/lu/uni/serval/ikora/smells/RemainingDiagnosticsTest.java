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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import java.nio.file.*;
import java.util.*;
import java.util.stream.Collectors;
import static org.junit.jupiter.api.Assertions.*;

class RemainingDiagnosticsTest {
    @TempDir Path directory;
    private BuildResult build(String body) { return Builder.build("*** Test Cases ***\nExample\n" + body, true); }
    private void noErrors(BuildResult result) {
        assertTrue(result.getErrors().isEmpty(), () -> result.getErrors().inMemory().getAll().stream().map(e -> e.getMessage()).collect(Collectors.joining("\n")));
    }
    private TestCase test(BuildResult result) { return result.getProjects().iterator().next().getTestCases().iterator().next(); }

    @Test void reusesCompletedMutableHelperTraversalForTheSameInputs() throws Exception {
        Files.writeString(directory.resolve("dispatch.resource"), """
                *** Settings ***
                Library    Collections
                *** Keywords ***
                Visit Targets
                    [Arguments]    ${initial}
                    FOR    ${value}    IN    ${initial}    Second Target
                        IF    '${value}' != 'skip'
                            Visit One    ${value}
                        END
                    END
                Visit One
                    [Arguments]    ${value}
                    ${items}=    Create List
                    Append To List    ${items}    ${value}
                    ${selection}=    Get From List    ${items}    0
                    ${length}=    Evaluate    len(str($value))
                    Set Test Variable    $selected_target    ${selection}
                    Run Keyword    ${selected_target}
                First Target
                    Log    first
                Second Target
                    No Operation
                Publish Target
                    FOR    ${target}    IN    First Target    Second Target
                        Set Test Variable    $published    ${target}
                    END
                """);
        Files.writeString(directory.resolve("suite.robot"), """
                *** Settings ***
                Resource    dispatch.resource
                *** Test Cases ***
                First
                    Visit Targets    First Target
                Twin
                    Visit Targets    First Target
                Different
                    Visit Targets    Missing Target
                Publish First
                    Publish Target
                    Run Keyword    ${published}
                Publish Twin
                    Publish Target
                    Run Keyword    ${published}
                """);
        var result = Builder.build(directory.toFile(), new BuildConfiguration(), true);
        var tests = result.getProjects().iterator().next().getTestCases().stream()
                .collect(Collectors.toMap(TestCase::getName, test -> test));
        var calculator = new TestSizeCalculator();
        var first = calculator.calculateWithClassificationCoverage(tests.get("First"));
        var twin = calculator.calculateWithClassificationCoverage(tests.get("Twin"));
        var different = calculator.calculateWithClassificationCoverage(tests.get("Different"));
        assertEquals(0, first.size().getUnresolvedCallCount());
        assertEquals(0, twin.size().getUnresolvedCallCount());
        assertEquals(first.size().getInclusiveSloc(), twin.size().getInclusiveSloc());
        assertEquals(first.resolvedSitesByLibrary(), twin.resolvedSitesByLibrary());
        var work = new com.fasterxml.jackson.databind.ObjectMapper();
        var cold = work.readTree(first.size().getAnalysisWorkJson()).get(0);
        var warm = work.readTree(twin.size().getAnalysisWorkJson()).get(0);
        assertTrue(warm.path("spent").asLong() < cold.path("spent").asLong(), warm::toString);
        assertTrue(warm.path("reused_work").asLong() > 0, warm::toString);
        assertEquals(List.of("Missing Target"), different.size().getUnresolvedCalls().get(0).getResolvedKeywords());
        assertEquals(1, different.size().getUnresolvedCallCount());
        var selections = new HashSet<String>();
        calculator.calculate(tests.get("Twin"), (call, keyword) -> {
            if(call.getName().equals("${selected_target}")) selections.add(keyword.getName());
        });
        assertEquals(Set.of("First Target", "Second Target"), selections);
        var publishFirst = calculator.calculate(tests.get("Publish First"));
        var publishTwin = calculator.calculate(tests.get("Publish Twin"));
        assertEquals(0, publishFirst.getUnresolvedCallCount());
        assertEquals(0, publishTwin.getUnresolvedCallCount());
        assertTrue(work.readTree(publishTwin.getAnalysisWorkJson()).get(0).path("reused_work").asLong() > 0);
        var publishedTargets = new HashSet<String>();
        calculator.calculate(tests.get("Publish Twin"), (call, keyword) -> {
            if(call.getName().equals("${published}")) publishedTargets.add(keyword.getName());
        });
        assertEquals(Set.of("Second Target"), publishedTargets);
    }

    @Test void reusedTraversalRetainsManyResolvedUnknownCallSites() throws Exception {
        var library = new StringBuilder();
        var body = new StringBuilder();
        var expectedKeywords = new HashSet<String>();
        for(int i = 0; i < 24; i++) {
            library.append("def check_").append(i).append("():\n    pass\n");
            body.append("        Bulk.Check ").append(i).append('\n');
            expectedKeywords.add("check " + i);
        }
        Files.writeString(directory.resolve("BulkChecks.py"), library);
        Files.writeString(directory.resolve("suite.robot"), """
                *** Settings ***
                Library    BulkChecks.py    AS    Bulk
                *** Test Cases ***
                First
                    Visit Checks    payload-a
                    Run Keyword    Missing Target
                Twin
                    Visit Checks    payload-a
                    Run Keyword    Missing Target
                Unique Input
                    Visit Checks    payload-b
                    Run Keyword    Missing Target
                *** Keywords ***
                Visit Checks
                    [Arguments]    ${payload}
                    FOR    ${row}    IN    first    second    third
                        ${values}=    Create List    ${payload}    ${row}
                %s    END
                """.formatted(body));
        var configuration = new BuildConfiguration();
        configuration.setLibdocPython(System.getProperty("ikora.testPython", "python"));
        var result = Builder.build(directory.toFile(), configuration, true);
        var tests = result.getProjects().iterator().next().getTestCases().stream()
                .collect(Collectors.toMap(TestCase::getName, test -> test));
        var calculator = new TestSizeCalculator();
        var first = calculator.calculateWithClassificationCoverage(tests.get("First"));
        var twin = calculator.calculateWithClassificationCoverage(tests.get("Twin"));
        var unique = calculator.calculateWithClassificationCoverage(tests.get("Unique Input"));
        assertEquals(24, first.unclassifiedCalls().size());
        assertEquals(24, first.unclassifiedCalls().stream().map(TestSizeCalculator.UnclassifiedCall::site).distinct().count());
        assertEquals(expectedKeywords, first.unclassifiedCalls().stream().map(TestSizeCalculator.UnclassifiedCall::keyword)
                .map(keyword -> keyword.toLowerCase(Locale.ROOT)).collect(Collectors.toSet()));
        assertEquals(Set.copyOf(first.unclassifiedCalls()), Set.copyOf(twin.unclassifiedCalls()));
        assertEquals(Set.copyOf(first.unclassifiedCalls()), Set.copyOf(unique.unclassifiedCalls()));
        assertEquals(first.resolvedSitesByLibrary(), twin.resolvedSitesByLibrary());
        assertEquals(1, twin.size().getUnresolvedCallCount());
        assertEquals("keyword_not_found", twin.size().getUnresolvedCalls().get(0).getResolutionReason());
        var work = new com.fasterxml.jackson.databind.ObjectMapper().readTree(twin.size().getAnalysisWorkJson()).get(0);
        assertTrue(work.path("reused_work").asLong() > 0, work::toString);
        var uniqueWork = new com.fasterxml.jackson.databind.ObjectMapper().readTree(unique.size().getAnalysisWorkJson()).get(0);
        assertTrue(uniqueWork.path("reused_work").asLong() > 0, uniqueWork::toString);
    }

    @Test void reusesOnlyThePrefixWhenTheInputSelectsTheTail() throws Exception {
        var library = new StringBuilder("def marker_a():\n    pass\ndef marker_b():\n    pass\n");
        var body = new StringBuilder();
        for(int i = 0; i < 24; i++) {
            library.append("def check_").append(i).append("():\n    pass\n");
            body.append("        Bulk.Check ").append(i).append('\n');
        }
        Files.writeString(directory.resolve("BulkChecks.py"), library);
        Files.writeString(directory.resolve("suite.robot"), """
                *** Settings ***
                Library    BulkChecks.py    AS    Bulk
                *** Test Cases ***
                First
                    Inspect And Dispatch    Target-A
                Second
                    Inspect And Dispatch    Target-B
                Missing
                    Inspect And Dispatch    Target-Missing
                *** Keywords ***
                Inspect And Dispatch
                    [Arguments]    ${choice}
                    FOR    ${row}    IN    first    second    third
                %s    END
                    Set Test Variable    $selected    ${choice}
                    Run Keyword    ${selected}
                Target-A
                    Set Test Variable    $published    Read-A
                    Run Keyword    ${published}
                Target-B
                    Set Test Variable    $published    Read-B
                    Run Keyword    ${published}
                Read-A
                    Bulk.Marker A
                Read-B
                    Bulk.Marker B
                """.formatted(body));
        var configuration = new BuildConfiguration();
        configuration.setLibdocPython(System.getProperty("ikora.testPython", "python"));
        var result = Builder.build(directory.toFile(), configuration, true);
        var tests = result.getProjects().iterator().next().getTestCases().stream()
                .collect(Collectors.toMap(TestCase::getName, test -> test));
        var calculator = new TestSizeCalculator();
        var first = calculator.calculateWithClassificationCoverage(tests.get("First"));
        var second = calculator.calculateWithClassificationCoverage(tests.get("Second"));
        var missing = calculator.calculateWithClassificationCoverage(tests.get("Missing"));
        for(var sample : List.of(first, second)) assertEquals(0, sample.size().getUnresolvedCallCount());
        var checkSites = first.unclassifiedCalls().stream().filter(call -> call.keyword().startsWith("Check ")).toList();
        assertEquals(24, checkSites.size());
        assertEquals(Set.copyOf(checkSites), second.unclassifiedCalls().stream()
                .filter(call -> call.keyword().startsWith("Check ")).collect(Collectors.toSet()));
        assertEquals(List.of("Marker A"), first.unclassifiedCalls().stream().map(TestSizeCalculator.UnclassifiedCall::keyword)
                .filter(name -> name.startsWith("Marker ")).toList());
        assertEquals(List.of("Marker B"), second.unclassifiedCalls().stream().map(TestSizeCalculator.UnclassifiedCall::keyword)
                .filter(name -> name.startsWith("Marker ")).toList());
        assertEquals(1, missing.size().getUnresolvedCallCount());
        assertEquals(List.of("Target-Missing"), missing.size().getUnresolvedCalls().get(0).getResolvedKeywords());
        assertEquals(Set.copyOf(checkSites), Set.copyOf(missing.unclassifiedCalls()));
        assertFalse(second.size().getAnalysisWorkJson().contains("\"reused_work\":0"), second.size()::getAnalysisWorkJson);
        assertFalse(missing.size().getAnalysisWorkJson().contains("\"reused_work\":0"), missing.size()::getAnalysisWorkJson);
    }

    @Test void retainsAReusedPrefixAcrossMoreThan128DifferentInputs() {
        var suite = new StringBuilder("*** Test Cases ***\n");
        for(int i = 0; i < 150; i++) {
            suite.append(String.format(Locale.ROOT, "T%03d%n    Inspect And Dispatch    value-%03d    Target-%s%n",
                    i, i, i % 2 == 0 ? "A" : "B"));
        }
        suite.append("""
                *** Keywords ***
                Inspect And Dispatch
                    [Arguments]    ${payload}    ${target}
                    FOR    ${row}    IN    first    second    third
                        Log    ${payload}
                    END
                    Set Test Variable    $selected    ${target}
                    Run Keyword    ${selected}
                Target-A
                    No Operation
                Target-B
                    Log    second
                """);
        var result = Builder.build(suite.toString(), true);
        var calculator = new TestSizeCalculator();
        var cold = new ArrayList<String>();
        var tests = result.getProjects().iterator().next().getTestCases().stream()
                .sorted(Comparator.comparing(TestCase::getName)).toList();
        for(var test : tests) {
            var size = calculator.calculate(test);
            assertEquals(0, size.getUnresolvedCallCount());
            if(size.getAnalysisWorkJson().contains("\"helper_reused_work\":0")) cold.add(test.getName());
        }
        assertEquals(List.of("T000"), cold);
    }

    @Test void observesFixedLibraryBodiesWithoutSkippingLaterIterationReads() throws Exception {
        Files.writeString(directory.resolve("BulkChecks.py"), """
                def check():
                    pass
                def marker_a():
                    pass
                def marker_b():
                    pass
                """);
        Files.writeString(directory.resolve("suite.robot"), """
                *** Settings ***
                Library    BulkChecks.py    AS    Bulk
                *** Test Cases ***
                First
                    Traverse    Write-A
                Second
                    Traverse    Write-B
                *** Keywords ***
                Traverse
                    [Arguments]    ${target}
                    FOR    ${outer}    IN    one    two    three
                        FOR    ${inner}    IN    write    read
                            IF    '${inner}' == 'write'
                                Run Keyword    ${target}
                            ELSE
                                Run Keyword    ${published}
                            END
                        END
                        Audit
                    END
                Audit
                    FOR    ${row}    IN    first    second    third
                        Bulk.Check
                    END
                Write-A
                    Set Test Variable    $published    Read-A
                Write-B
                    Set Test Variable    $published    Read-B
                Read-A
                    Bulk.Marker A
                Read-B
                    Bulk.Marker B
                """);
        var configuration = new BuildConfiguration();
        configuration.setLibdocPython(System.getProperty("ikora.testPython", "python"));
        var result = Builder.build(directory.toFile(), configuration, true);
        var calculator = new TestSizeCalculator();
        var json = new com.fasterxml.jackson.databind.ObjectMapper();
        for(TestCase test : result.getProjects().iterator().next().getTestCases()) {
            var coverage = calculator.calculateWithClassificationCoverage(test);
            assertEquals(0, coverage.size().getUnresolvedCallCount());
            assertEquals(Set.of("Check", test.getName().equals("First") ? "Marker A" : "Marker B"),
                    coverage.unclassifiedCalls().stream().map(TestSizeCalculator.UnclassifiedCall::keyword)
                            .collect(Collectors.toSet()));
            var work = json.readTree(coverage.size().getAnalysisWorkJson()).get(0);
            assertEquals(2, work.path("workByPhase").path("loop_summary").asLong(), work::toString);
        }
    }

    @Test void reusedTraversalKeepsUniqueScopedValuesAndInputDependentBranches() {
        var result = Builder.build("""
                *** Test Cases ***
                Prime Traversal
                    Publish Through Fixed Loop    Target-A
                First
                    Publish Through Fixed Loop    Target-A
                    Run Keyword    ${published}
                Second
                    Publish Through Fixed Loop    Target-B
                    Run Keyword    ${published}
                Input Branch One
                    Branch On Input    Target-A
                Input Branch Two
                    Branch On Input    Target-B
                Reassigned Iterator One
                    Branch After Assignment    Target-A
                Reassigned Iterator Two
                    Branch After Assignment    Target-B
                *** Keywords ***
                Publish Through Fixed Loop
                    [Arguments]    ${value}
                    FOR    ${row}    IN    first    skip    last
                        IF    '${row}' != 'skip'
                            Set Test Variable    $published    ${value}
                        END
                    END
                Branch On Input
                    [Arguments]    ${value}
                    FOR    ${row}    IN    first    last
                        IF    '${value}' == 'Target-A'
                            Target-A
                        ELSE
                            Missing Target
                        END
                    END
                Branch After Assignment
                    [Arguments]    ${value}
                    FOR    ${row}    IN    first    last
                        ${row}=    Set Variable    ${value}
                        IF    '${row}' == 'Target-A'
                            Target-A
                        ELSE
                            Missing Target
                        END
                    END
                Target-A
                    No Operation
                Target-B
                    Log    second
                """, true);
        var tests = result.getProjects().iterator().next().getTestCases().stream()
                .collect(Collectors.toMap(TestCase::getName, test -> test));
        var calculator = new TestSizeCalculator();
        assertEquals(0, calculator.calculate(tests.get("Prime Traversal")).getUnresolvedCallCount());
        assertEquals(0, calculator.calculate(tests.get("First")).getUnresolvedCallCount());
        var reused = calculator.calculate(tests.get("Second"));
        assertEquals(0, reused.getUnresolvedCallCount());
        assertFalse(reused.getAnalysisWorkJson().contains("\"reused_work\":0"), reused::getAnalysisWorkJson);
        for(var pair : Map.of("First", "Target-A", "Second", "Target-B").entrySet()) {
            var targets = new HashSet<String>();
            calculator.calculate(tests.get(pair.getKey()), (call, keyword) -> {
                if(call.getName().equals("${published}")) targets.add(keyword.getName());
            });
            assertEquals(Set.of(pair.getValue()), targets);
        }
        for(String guard : List.of("Input Branch", "Reassigned Iterator")) {
            assertEquals(0, calculator.calculate(tests.get(guard + " One")).getUnresolvedCallCount());
            var missing = calculator.calculate(tests.get(guard + " Two")).getUnresolvedCalls();
            assertEquals(1, missing.size());
            assertEquals("Missing Target", missing.get(0).getKeyword());
        }
    }

    @Test void catenateStringifiesTypedLoopCountersAndBooleansForDispatch() {
        var result = Builder.build("""
                *** Test Cases ***
                Example
                    FOR    ${row}    IN RANGE    2
                        ${target}=    Catenate    Target    ${row}    ${TRUE}
                        Run Keyword    ${target}
                    END
                *** Keywords ***
                Target 0 True
                    No Operation
                Target 1 True
                    No Operation
                """, true);
        var targets = new HashSet<String>();
        var size = new TestSizeCalculator().calculate(test(result), (call, keyword) -> {
            if(call.getName().equals("${target}")) targets.add(keyword.getName());
        });
        assertEquals(0, size.getUnresolvedCallCount());
        assertEquals(Set.of("Target 0 True", "Target 1 True"), targets);
    }

    @Test void exhaustedDiamondReusesItsOutcomeAndRebasesTheTraceInEitherOrder() throws Exception {
        String property = "ikora.analysis.workBudget";
        String previous = System.getProperty(property);
        System.setProperty(property, "48");
        try {
            var build = Builder.build("""
                    *** Test Cases ***
                    First
                        Diamond
                    Second
                        Diamond
                    *** Keywords ***
                    Diamond
                        Left
                        Right
                    Left
                        Run Keyword And Return Status    Walk
                    Right
                        Walk
                    Walk
                        FOR    ${row}    IN RANGE    20
                            ${name}=    Catenate    Target    ${row}
                            Run Keyword    ${name}
                        END
                    Target ${number}
                        No Operation
                    """, true);
            var tests = build.getProjects().iterator().next().getTestCases().stream()
                    .sorted(Comparator.comparing(TestCase::getName)).toList();
            var json = new com.fasterxml.jackson.databind.ObjectMapper();
            for(int start : List.of(0, 1)) {
                var calculator = new TestSizeCalculator();
                var cold = calculator.calculate(tests.get(start));
                var warm = calculator.calculate(tests.get(1 - start));
                assertTrue(cold.getUnresolvedCallCount() > 0);
                assertEquals(cold.getUnresolvedCallCount(), warm.getUnresolvedCallCount());
                assertEquals(cold.getInclusiveSloc(), warm.getInclusiveSloc());
                var work = json.readTree(warm.getAnalysisWorkJson()).get(0);
                assertTrue(work.get("exhausted").asBoolean());
                assertTrue(work.path("reused_work").asInt() > 0, warm::getAnalysisWorkJson);
                assertEquals(0, work.get("spent").asInt());
                int currentLine = tests.get(1 - start).getStep(0).getRange().getStart().getLine();
                var chain = json.readTree(warm.getUnresolvedCalls().get(0).getDynamicChain());
                assertTrue(chain.findValuesAsText("line").contains(Integer.toString(currentLine)), chain::toString);
            }
        } finally {
            if(previous == null) System.clearProperty(property);
            else System.setProperty(property, previous);
        }
    }

    @Test void budgetTraceCombinesRepeatedChargesAndReportsWhatWasActuallyCharged() throws Exception {
        String property = "ikora.analysis.workBudget";
        String previous = System.getProperty(property);
        System.setProperty(property, "20");
        try {
            var test = test(build("    No Operation\n"));
            var step = test.getStep(0);
            try(var context = SuiteAnalysisContext.forSizeAnalysis(test)) {
                for(int i = 0; i < 7; i++)
                    assertTrue(SuiteAnalysisContext.chargeAnalysis(1, step, AnalysisBudgetTrace.Phase.UNKNOWN_EFFECTS));
                assertFalse(SuiteAnalysisContext.chargeAnalysis(14, step, AnalysisBudgetTrace.Phase.RUNTIME_IMPORTS));
                var work = SuiteAnalysisContext.analysisWorkSummary();
                assertEquals(20L, work.get("spent"));
                assertEquals(20L, work.get("effective"));
                assertEquals("work_limit", work.get("stop_reason"));
                var trace = new com.fasterxml.jackson.databind.ObjectMapper().readTree(SuiteAnalysisContext.exhaustedBudgetChain());
                assertEquals(1, trace.get(0).get("distinctSites").asInt());
                assertEquals(7, trace.get(0).get("workByPhase").get("unknown_effects").asInt());
                assertEquals(13, trace.get(0).get("workByPhase").get("runtime_imports").asInt());
                assertEquals(1.0, trace.get(0).get("topConsumers").get(0).get("share").asDouble());
                assertEquals(7, trace.get(2).get("count").asInt());
            }
        } finally {
            if(previous == null) System.clearProperty(property);
            else System.setProperty(property, previous);
        }
    }

    @Test void shortConcreteLeafLoopPreservesExactEmbeddedDispatch() {
        String cells = String.join("    ", java.util.stream.IntStream.range(0, 12).mapToObj(Integer::toString).toList());
        var result = Builder.build("""
                *** Variables ***
                @{items}    %s
                *** Test Cases ***
                Example
                    Dispatch    ${items}
                *** Keywords ***
                Dispatch
                    [Arguments]    ${items}
                    FOR    ${i}    IN    @{items}
                        FOR    ${j}    IN    @{items}
                            FOR    ${k}    IN    @{items}
                                ${name}    Catenate    Pick    ${i}${j}${k}
                                Run Keyword    ${name}
                            END
                        END
                    END
                Pick 000
                    No Operation
                Pick ${suffix}
                    No Operation
                """.formatted(cells), true);
        var selected = new HashSet<String>();
        var size = new TestSizeCalculator().calculate(test(result), (call, keyword) -> {
            if(call.getName().equals("${name}")) selected.add(keyword.getName());
        });
        assertEquals(0, size.getUnresolvedCallCount());
        assertEquals(Set.of("Pick 000", "Pick ${suffix}"), selected);
    }

    @Test void equivalentTestsReuseHelperWorkAndKeepTheSelectedSites() throws Exception {
        var result = Builder.build("""
                *** Test Cases ***
                First
                    Dispatch    Alpha
                Equal input
                    Dispatch    Alpha
                Other input
                    Dispatch    Beta
                Missing input
                    Dispatch    Missing
                *** Keywords ***
                Dispatch
                    [Arguments]    ${target}
                    FOR    ${row}    IN RANGE    3
                        ${name}=    Catenate    ${target}    Target
                        Run Keyword    ${name}
                    END
                Alpha Target
                    No Operation
                Beta Target
                    No Operation
                    Catenate    Beta
                """, true);
        var cases = new HashMap<String, TestCase>();
        result.getProjects().iterator().next().getTestCases().forEach(test -> cases.put(test.getName(), test));
        var calculator = new TestSizeCalculator();
        var first = calculator.calculateWithClassificationCoverage(cases.get("First"));
        var equal = calculator.calculateWithClassificationCoverage(cases.get("Equal input"));
        var other = calculator.calculateWithClassificationCoverage(cases.get("Other input"));
        var missing = calculator.calculateWithClassificationCoverage(cases.get("Missing input"));
        var json = new com.fasterxml.jackson.databind.ObjectMapper();
        assertTrue(json.readTree(equal.size().getAnalysisWorkJson()).get(0).get("spent").asInt()
                < json.readTree(first.size().getAnalysisWorkJson()).get(0).get("spent").asInt());
        assertEquals(first.size().getInclusiveSloc(), equal.size().getInclusiveSloc());
        assertEquals(first.resolvedSitesByLibrary(), equal.resolvedSitesByLibrary());
        assertEquals(first.resolvedSites() + 1, other.resolvedSites());
        assertEquals(0, first.size().getUnresolvedCallCount());
        assertEquals(0, equal.size().getUnresolvedCallCount());
        assertEquals(List.of("Missing Target"), missing.size().getUnresolvedCalls().get(0).getResolvedKeywords());
    }

    @Test void extendingTheWorkBudgetKeepsTheSameTraversalAndSelectedKeyword() {
        String property = "ikora.analysis.workBudget";
        String previous = System.getProperty(property);
        System.setProperty(property, "1000000000");
        try {
            var clean = test(build("    No Operation\n"));
            var cleanCall = clean.getStep(0).getKeywordCall().orElseThrow();
            var noOperation = cleanCall.getKeyword().orElseThrow();
            var cleanVisits = new java.util.concurrent.atomic.AtomicInteger();
            cleanCall.setDynamicKeywordResolver(name -> {
                cleanVisits.incrementAndGet();
                SuiteAnalysisContext.chargeAnalysis(100_001, cleanCall, AnalysisBudgetTrace.Phase.CONTROL_FLOW);
                return Optional.of(noOperation);
            });
            var calculator = new TestSizeCalculator();
            assertEquals(0, calculator.calculateWithClassificationCoverage(clean).size().getUnresolvedCallCount());
            assertEquals(1, cleanVisits.get());

            var limited = test(build("    ${target}=    Set Variable    No Operation\n    Run Keyword    ${target}\n"));
            var wrapper = limited.getStep(1).getKeywordCall().orElseThrow();
            var nested = (KeywordCall) wrapper.getArgumentList().get(0).getDefinition();
            var limitedVisits = new java.util.concurrent.atomic.AtomicInteger();
            nested.setDynamicKeywordResolver(name -> {
                limitedVisits.incrementAndGet();
                return SuiteAnalysisContext.chargeAnalysis(100_001, nested, AnalysisBudgetTrace.Phase.CONTROL_FLOW)
                        ? Optional.of(noOperation) : Optional.empty();
            });
            assertEquals(0, calculator.calculateWithClassificationCoverage(limited).size().getUnresolvedCallCount());
            assertEquals(1, limitedVisits.get());
            var observed = new java.util.IdentityHashMap<KeywordCall, Keyword>();
            var result = calculator.calculate(limited, observed::put);
            assertEquals(0, result.getUnresolvedCallCount());
            assertSame(noOperation, observed.get(nested));
            assertTrue(result.getAnalysisWorkJson().contains("\"effective\":1000000000"), result::getAnalysisWorkJson);
        } finally {
            if(previous == null) System.clearProperty(property);
            else System.setProperty(property, previous);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"1000000000", "10_000_000_000"})
    void requestedWorkIsTheOnlyBudget(String request) {
        String property = "ikora.analysis.workBudget";
        String previous = System.getProperty(property);
        System.setProperty(property, request);
        try {
            var result = build("    No Operation\n");
            var test = test(result);
            var site = test.getStep(0).getKeywordCall().orElseThrow();
            try(var context = SuiteAnalysisContext.forTestWithBudgetTrace(test)) {
                for(int i = 0; i <= 16_384; i++)
                    SuiteAnalysisContext.forIteration(site, null, 1);
                assertFalse(SuiteAnalysisContext.analysisBudgetExhausted());
                assertTrue(SuiteAnalysisContext.chargeAnalysis(200_000, site, AnalysisBudgetTrace.Phase.CONTROL_FLOW));
                assertTrue(SuiteAnalysisContext.chargeAnalysis(60_000, site, AnalysisBudgetTrace.Phase.UNKNOWN_EFFECTS));
                assertTrue(SuiteAnalysisContext.chargeAnalysis(40_001, site, AnalysisBudgetTrace.Phase.RUNTIME_IMPORTS));
                assertFalse(SuiteAnalysisContext.analysisBudgetExhausted());
                long limit = Long.parseLong(request.replace("_", ""));
                var summary = SuiteAnalysisContext.analysisWorkSummary();
                assertEquals(limit, summary.get("effective"));
                assertEquals(limit, summary.get("initial"));
                assertEquals(limit - 300_001L, SuiteAnalysisContext.workAllowance());
            }
        } finally {
            if(previous == null) System.clearProperty(property);
            else System.setProperty(property, previous);
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void reusesEffectsAcrossAWideResourceClosureWithoutLosingStaticDefects(boolean localBranch) throws Exception {
        String property = "ikora.analysis.workBudget";
        String previous = System.getProperty(property);
        System.setProperty(property, "100000");
        try {
            int resources = 16;
            Files.writeString(directory.resolve("names.yaml"), "input: sample\n");
            StringBuilder caller = new StringBuilder("Prepare Target\n    [Arguments]    ${value}\n");
            for(int i = 0; i < resources; i++) {
                StringBuilder file = new StringBuilder("*** Settings ***\nLibrary    OperatingSystem\n");
                for(int child = i * 2 + 1; child < resources && child <= i * 2 + 2; child++)
                    file.append("Resource    part-").append(child).append(".resource\n");
                file.append("*** Keywords ***\nResource Batch ").append(i).append("\n    [Arguments]    ${value}\n");
                for(int j = 0; j < 10; j++)
                    file.append("    Inspect ").append(i).append(' ').append(j).append("    ${value}\n");
                for(int j = 0; j < 10; j++) {
                    file.append("Inspect ").append(i).append(' ').append(j).append("\n    [Arguments]    ${value}\n");
                    String input = "value";
                    if(localBranch) {
                        file.append("""
                                    ${local}=    Set Variable    ${value}
                                    IF    $local is not None
                                        No Operation
                                    END
                                """);
                        input = "local";
                    }
                    file.append(("    Run Keyword And Ignore Error    OperatingSystem.List Directory    ${%1$s}\n"
                            + "    Run Keyword And Return Status    Evaluate    len(str($%1$s))\n").formatted(input).repeat(10));
                }
                Files.writeString(directory.resolve("part-" + i + ".resource"), file);
                caller.append("    Resource Batch ").append(i).append("    ${value}\n");
            }
            caller.append("    Set Test Variable    ${target}    Expected\n");
            String body = "    Prepare Target    ${input}\n    Run Keyword    ${target}\n    Log    tail\n    Mispeled Step\n";
            Files.writeString(directory.resolve("suite.robot"), "*** Settings ***\nResource    part-0.resource\n"
                    + "Variables    names.yaml\n*** Test Cases ***\nFirst\n" + body + "Second\n" + body
                    + "*** Keywords ***\n" + caller + "Expected\n    No Operation\n");
            var configuration = new BuildConfiguration();
            configuration.setLibdocPython(System.getProperty("ikora.testPython", "python"));
            var result = Builder.build(directory.toFile(), configuration, true);
            var tests = result.getProjects().iterator().next().getTestCases().stream()
                    .sorted(Comparator.comparing(TestCase::getName)).toList();
            var calculator = new TestSizeCalculator();
            var mapper = new com.fasterxml.jackson.databind.ObjectMapper();
            for(var test : List.of(tests.get(1), tests.get(0))) {
                var selected = new HashSet<String>();
                var size = calculator.calculate(test, (call, keyword) -> {
                    if(call.getName().equals("${target}")) selected.add(keyword.getName());
                });
                assertEquals(Set.of("Expected"), selected);
                assertEquals(1, size.getUnresolvedCallCount());
                assertEquals("keyword_not_found", size.getUnresolvedCalls().get(0).getResolutionReason());
                var work = mapper.readTree(size.getAnalysisWorkJson()).get(0);
                assertFalse(work.path("exhausted").asBoolean(), size::getAnalysisWorkJson);
                assertTrue(work.path("cache_hits").asInt() > 0, size::getAnalysisWorkJson);
                assertTrue(work.path("spent").asInt() < 5_000, size::getAnalysisWorkJson);
            }
        } finally {
            if(previous == null) System.clearProperty(property);
            else System.setProperty(property, previous);
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void dispatchesEveryRowOfALargeDeclaredListAndKeepsTheFinalScopedWrite(boolean mutateAlias) throws Exception {
        int rows = 200;
        var names = java.util.stream.IntStream.range(0, rows).mapToObj(index -> "Target " + index).toList();
        String header = "*** Settings ***\nLibrary    OperatingSystem\nLibrary    Collections\nResource    writer.resource\n"
                + "*** Variables ***\n@{rows}    "
                + java.util.stream.IntStream.range(0, mutateAlias ? rows - 1 : rows)
                        .mapToObj(Integer::toString).collect(Collectors.joining("    "));
        String mutation = mutateAlias ? """
                    ${alias}=    Set Variable    ${rows}
                    Append To List    ${alias}    199
                """ : "";
        Files.writeString(directory.resolve("suite.robot"), header + """

                *** Test Cases ***
                Rows
                """ + mutation + """
                    FOR    ${row}    IN    @{rows}
                        Visit Row    ${row}
                    END
                    Run Keyword    ${published}
                *** Keywords ***
                Visit Row
                    [Arguments]    ${row}
                    IF    $row is not None
                        Run Keyword And Ignore Error    OperatingSystem.Get Environment Variable    V20_UNKNOWN    fallback
                        Publish Row    ${row}
                    END
                    Run Keyword    ${published}
                """ + names.stream().map(name -> name + "\n    No Operation\n").collect(Collectors.joining()));
        Files.writeString(directory.resolve("writer.resource"), """
                *** Keywords ***
                Publish Row
                    [Arguments]    ${row}
                    Set Test Variable    $published    Target ${row}
                """);
        var configuration = new BuildConfiguration();
        configuration.setLibdocPython(System.getProperty("ikora.testPython", "python"));
        var build = Builder.build(directory.toFile(), configuration, true);
        var test = test(build);
        var inner = new HashSet<String>();
        var outer = new HashSet<String>();
        var result = new TestSizeCalculator().calculate(test, (call, keyword) -> {
            if(!call.getName().equals("${published}")) return;
            (lu.uni.serval.ikora.core.utils.Ast.getParentByType(call, TestCase.class).isPresent()
                    ? outer : inner).add(keyword.getName());
        });
        assertEquals(0, result.getUnresolvedCallCount());
        assertEquals(Set.copyOf(names), inner);
        assertEquals(Set.of(names.get(rows - 1)), outer);
    }

    @Test void wrappedRuntimeImportKeepsTheScopedDispatchWrittenAfterIt() throws Exception {
        Files.writeString(directory.resolve("suite.robot"), """
                *** Test Cases ***
                First
                    Prepare    left
                    Run Keyword    ${target}
                Second
                    Prepare    right
                    Run Keyword    ${target}
                *** Keywords ***
                Prepare
                    [Arguments]    ${resource}
                    Run Keyword If    True    Import Target Resource    ${resource}
                    Set Test Variable    $target    ${resource}.Action
                Import Target Resource
                    [Arguments]    ${resource}
                    Import Resource    ${CURDIR}/assets/${resource}.resource
                """);
        Path assets = Files.createDirectory(directory.resolve("assets"));
        for(String name : List.of("left", "right"))
            Files.writeString(assets.resolve(name + ".resource"), "*** Keywords ***\nAction\n    No Operation\n");
        var build = Builder.build(directory.toFile(), new BuildConfiguration(), true);
        var calculator = new TestSizeCalculator();
        for(var test : build.getProjects().iterator().next().getTestCases()) {
            var selected = new HashSet<String>();
            var result = calculator.calculate(test, (call, keyword) -> {
                if(call.getName().equals("${target}") && keyword instanceof UserKeyword user)
                    selected.add(user.getSourceFile().getSource().asFile().getName());
            });
            assertEquals(0, result.getUnresolvedCallCount());
            assertEquals(Set.of(test.getName().equals("First") ? "left.resource" : "right.resource"), selected);
        }
    }

    @Test void aLongScopedHelperUsesTheWorkBudgetRatherThanItsStatementCount() {
        var build = Builder.build("""
                *** Test Cases ***
                Example
                    Prepare
                    Run Keyword    ${target}
                *** Keywords ***
                Prepare
                """ + "    No Operation\n".repeat(80) + """
                    Set Test Variable    $target    Expected
                Expected
                    No Operation
                """, true);
        var selected = new HashSet<String>();
        var result = new TestSizeCalculator().calculate(test(build), (call, keyword) -> {
            if(call.getName().equals("${target}")) selected.add(keyword.getName());
        });
        assertEquals(0, result.getUnresolvedCallCount());
        assertEquals(Set.of("Expected"), selected);
    }

    @ParameterizedTest @ValueSource(strings={"Set Variable If    True    yes    no", "Catenate    one    two    three", "Should Contain Any    text    a    b    c", "Should Not Contain Any    text    a    b    c", "Pass Execution    message    tag1    tag2", "Skip If    True    message"})
    void verifiedBuiltInSignatures(String call) { noErrors(build("    " + call + "\n")); }
    @ParameterizedTest @ValueSource(strings={"Skip", "Skip    reason", "Skip    msg=reason", "BuiltIn.Skip", "BuiltIn.Skip    reason"})
    void skipBuiltInResolvesWithOptionalMessage(String call) {
        BuildResult result = build("    " + call + "\n");
        noErrors(result);
        assertTrue(test(result).getStep(0).getKeywordCall().orElseThrow().getKeyword().isPresent());
    }
    @ParameterizedTest @ValueSource(strings={"Skip    one    two", "Skipp    reason"})
    void invalidSkipCallsRemainDiagnostics(String call) { assertFalse(build("    " + call + "\n").getErrors().isEmpty()); }
    @Test void runKeywordIfSeparatesAllBranches() {
        BuildResult result = Builder.build("*** Test Cases ***\nExample\n    Run Keyword If    True    One    a\n    ...    ELSE IF    False    Two    b    c\n    ...    ELSE    One    d\n*** Keywords ***\nOne\n    [Arguments]    ${x}\n    No Operation\nTwo\n    [Arguments]    ${x}    ${y}\n    No Operation\n", true);
        noErrors(result);
        List<KeywordCall> branches = test(result).getStep(0).getArgumentList().stream().filter(Argument::isKeywordCall).map(a -> (KeywordCall) a.getDefinition()).collect(Collectors.toList());
        assertEquals(List.of("One", "Two", "One"), branches.stream().map(KeywordCall::getName).collect(Collectors.toList()));
        assertEquals(List.of(1, 2, 1), branches.stream().map(c -> c.getArgumentList().size()).collect(Collectors.toList()));
        branches.forEach(c -> assertTrue(c.getKeyword().isPresent()));
    }
    @ParameterizedTest @ValueSource(strings={"Run Keyword If    True", "Run Keyword If    True    No Operation    ELSE", "Run Keyword If    True    No Operation    ELSE IF", "Run Keyword If    True    Missing Keyword"})
    void malformedOrUnknownBranchesAreStillReported(String call) { assertFalse(build("    " + call + "\n").getErrors().isEmpty()); }
    @Test void hashesInsideCellsAreNotComments() {
        String value = "jq -er '#TRANSACTIONINFO' # shell comment";
        BuildResult result = build("    Log    " + value + "\n");
        noErrors(result);
        assertEquals(value, test(result).getStep(0).getArgumentList().get(0).getName());
    }
    @Test void separateCommentCellsAreIgnored() {
        BuildResult result = build("    No Operation    # comment\n");
        noErrors(result);
        assertTrue(test(result).getStep(0).getArgumentList().isEmpty());
    }
    @Test void timeoutSettingIsNotAKeywordCall() {
        BuildResult result = build("    [Timeout]    10 minutes\n    No Operation\n");
        noErrors(result);
        assertEquals(1, test(result).getSteps().size());
        assertEquals("10 minutes", test(result).getTimeOut().getName());
    }
    @Test void templatesKeepIndependentArgumentsAndNestedRows() {
        BuildResult result = Builder.build("*** Test Cases ***\nExample\n    [Template]    Check\n    one    401\n    FOR    ${item}    IN    a    b\n        ${item}    200\n    END\n*** Keywords ***\nCheck\n    [Arguments]    ${url}    ${status}\n    No Operation\n", true);
        noErrors(result);
        KeywordCall first = test(result).getStep(0).getKeywordCall().orElseThrow();
        KeywordCall second = test(result).getStep(1).getSteps().get(0).getKeywordCall().orElseThrow();
        assertNotSame(first, second);
        assertEquals("Check", first.getName());
        assertEquals("401", first.getArgumentList().get(1).getName());
        assertEquals("200", second.getArgumentList().get(1).getName());
        assertTrue(first.getKeyword().isPresent());
        assertTrue(second.getKeyword().isPresent());
    }
    @Test void staticallyKnownKeywordNamesResolveWithoutWildcardGuessing() {
        BuildResult result = Builder.build("*** Variables ***\n${kind}    bucket\n*** Test Cases ***\nExample\n    Run Keyword    Create ${kind}s\n*** Keywords ***\nCreate buckets\n    No Operation\n", true);
        noErrors(result);
        BuildResult unknown = build("    Run Keyword    Create ${unknown}s\n");
        noErrors(unknown);
        assertEquals(1, new lu.uni.serval.ikora.core.analytics.TestSizeCalculator().calculate(test(unknown)).getUnresolvedCallCount());
    }
    @Test void unknownAndQualifiedLibraryNamesRemainScoped() {
        assertFalse(build("    Open Connection    host\n").getErrors().isEmpty());
        String previous = System.getProperty("ikora.libraryMetadata");
        System.setProperty("ikora.libraryMetadata", "@library-signatures.json");
        try {
            noErrors(Builder.build("*** Settings ***\nLibrary    SSHLibrary\n*** Test Cases ***\nExample\n    SSHLibrary.Open Connection    host\n    Close Connection\n", true));
            assertFalse(Builder.build("*** Settings ***\nLibrary    SSHLibrary\n*** Test Cases ***\nExample\n    UnknownLibrary.Open Connection    host\n", true).getErrors().isEmpty());
        } finally {
            if(previous == null) System.clearProperty("ikora.libraryMetadata"); else System.setProperty("ikora.libraryMetadata", previous);
        }
    }
    @Test void importerLibrariesAreVisibleToResourcesButNotUnrelatedFiles() throws Exception {
        Path resource = directory.resolve("helper.resource");
        Files.writeString(resource, "*** Keywords ***\nHelper\n    Generate Random String    10\n");
        Path suite = directory.resolve("suite.robot");
        Files.writeString(suite, "*** Settings ***\nLibrary    String\nResource    helper.resource\n*** Test Cases ***\nExample\n    Helper\n");
        BuildResult result = Builder.build(suite.toFile(), new BuildConfiguration(), true);
        assertTrue(result.getErrors().isEmpty(), () -> {
            StringBuilder errors = new StringBuilder();
            for(Project project: result.getProjects()) for(SourceFile file: project.getSourceFiles())
                result.getErrors().in(file.getSource()).getAll().forEach(e -> errors.append(e.getMessage()).append("\n"));
            return errors.toString();
        });
        Path unrelated = directory.resolve("unrelated.robot");
        Files.writeString(unrelated, "*** Test Cases ***\nUnrelated\n    Generate Random String    10\n");
        BuildResult all = Builder.build(directory.toFile(), new BuildConfiguration(), true);
        assertEquals(1, all.getErrors().in(all.getSourceFile(unrelated.toUri()).getSource()).getSymbolErrors().size());
    }
    @Test void missingResourcesAndUnimportedKeywordsRemainErrors() throws Exception {
        Path suite = directory.resolve("suite.robot");
        Files.writeString(suite, "*** Settings ***\nResource    missing.resource\n*** Test Cases ***\nExample\n    Other Keyword\n");
        Files.writeString(directory.resolve("other.robot"), "*** Keywords ***\nOther Keyword\n    No Operation\n");
        BuildResult result = Builder.build(directory.toFile(), new BuildConfiguration(), true);
        assertFalse(result.getErrors().in(result.getSourceFile(suite.toUri()).getSource()).getSymbolErrors().isEmpty());
        assertFalse(result.getErrors().isEmpty());
    }
    @Test void suppliedMetadataValidatesZeroFixedAndVariadicSignatures() throws Exception {
        Path metadata = directory.resolve("metadata.json");
        Files.writeString(metadata, "[{\"name\":\"ExampleLibrary\",\"keywords\":[{\"name\":\"Fixed\",\"type\":\"UNKNOWN\",\"signature\":true,\"arguments\":[{\"type\":\"Object\",\"name\":\"value\"}]},{\"name\":\"Empty\",\"type\":\"UNKNOWN\",\"signature\":true,\"arguments\":[]},{\"name\":\"Many\",\"type\":\"UNKNOWN\",\"signature\":true,\"variadic\":0,\"arguments\":[{\"type\":\"List\",\"name\":\"values\"}]}]}]");
        String previous = System.getProperty("ikora.libraryMetadata");
        System.setProperty("ikora.libraryMetadata", metadata.toString());
        try {
            String prefix = "*** Settings ***\nLibrary    ExampleLibrary\n*** Test Cases ***\nExample\n";
            noErrors(Builder.build(prefix + "    Fixed    value\n    Empty\n    Many    one    two    three\n", true));
            assertFalse(Builder.build(prefix + "    Fixed    one    two\n", true).getErrors().isEmpty());
            assertFalse(Builder.build(prefix + "    Fixed\n", true).getErrors().isEmpty());
            assertFalse(Builder.build(prefix + "    Empty    unexpected\n", true).getErrors().isEmpty());
        } finally {
            if(previous == null) System.clearProperty("ikora.libraryMetadata"); else System.setProperty("ikora.libraryMetadata", previous);
        }
    }
    @Test void relativePythonImportsWithoutAFileContextRemainUnresolvedWithoutCrashing() {
        BuildResult result = Builder.build("*** Settings ***\nLibrary    absent.py\n*** Test Cases ***\nExample\n    Missing Keyword\n", true);
        assertEquals(1, result.getErrors().inMemory().getSymbolErrors().size());
    }

}
