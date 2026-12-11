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
import static org.junit.jupiter.api.Assertions.*;

class TestSizeCalculatorTest {
    @TempDir Path directory;

    private TestCase test(String code) {
        return Builder.build(code, true).getProjects().iterator().next().getTestCases().iterator().next();
    }

    private void assertSelection(String body, int inclusiveLoc, String... expected) {
        var selected = new java.util.HashSet<String>();
        var measured = new TestSizeCalculator().calculate(test("*** Test Cases ***\nExample\n" + body
                + "*** Keywords ***\nFirst Target\n    No Operation\nSecond Target\n    No Operation\n"),
                (call, keyword) -> { if(keyword instanceof UserKeyword user) selected.add(user.getName()); });
        assertEquals(java.util.Set.of(expected), selected);
        assertEquals(inclusiveLoc, measured.getInclusiveLoc());
        assertEquals(inclusiveLoc, measured.getInclusiveSloc());
        assertEquals(0, measured.getUnresolvedCallCount());
    }

    @Test void unconditionalReturnInsideTheSelectedBranchSkipsFollowingCalls() {
        var result = new TestSizeCalculator().calculate(test("""
                *** Test Cases ***
                Example
                    Helper
                *** Keywords ***
                Helper
                    IF    True
                        RETURN
                    END
                    Missing Keyword
                """));
        assertEquals(0, result.getUnresolvedCallCount());
    }

    @Test void conditionalReturnDoesNotHideAReachableCallInAnotherInvocation() {
        var result = new TestSizeCalculator().calculate(test("""
                *** Test Cases ***
                Example
                    Helper    ${FALSE}
                    Helper    ${TRUE}
                *** Keywords ***
                Helper
                    [Arguments]    ${done}
                    IF    ${done}
                        IF    True
                            RETURN
                        END
                    END
                    Missing Keyword
                """));
        assertEquals(1, result.getUnresolvedCallCount());
    }

    @Test void aFailedResolutionRetainsTheSiteAndOtherSizeDiagnostics() {
        var parsed = test("*** Test Cases ***\nExample\n    Failing Call\n    Missing Call\n    No Operation\n");
        parsed.getStep(0).getKeywordCall().orElseThrow().setDynamicKeywordResolver(name -> {
            throw new IllegalStateException("outer", new IllegalArgumentException("inner"));
        });
        var result = new TestSizeCalculator().calculate(parsed);
        assertEquals(2, result.getUnresolvedCallCount());
        var failed = result.getUnresolvedCalls().stream().filter(call -> call.getKeyword().equals("Failing Call")).findFirst().orElseThrow();
        assertEquals("analysis_failed", failed.getResolutionReason());
        assertTrue(failed.getAnalysisError().contains("Caused by: java.lang.IllegalArgumentException: inner"));
        assertTrue(result.getUnresolvedCalls().stream().anyMatch(call -> call.getResolutionReason().equals("keyword_not_found")));
    }

    @Test void successfulTryDoesNotSelectItsHandler() {
        assertSelection("""
                    TRY
                        First Target
                    EXCEPT
                        Second Target
                    END
                """, 8, "First Target");
    }

    @Test void scansSiblingStatementsOnceForNativeExits() {
        TestCase parsed = test("*** Test Cases ***\nExample\n" + "    No Operation\n".repeat(128));
        class CountingTest extends TestCase {
            int stepReads;
            CountingTest() { super(parsed.getDefinitionToken()); }
            @Override public SourceFile getSourceFile() { return parsed.getSourceFile(); }
            @Override public NodeList<Step> getSteps() {
                stepReads++;
                return super.getSteps();
            }
        }
        CountingTest example = new CountingTest();
        parsed.getSteps().toList().forEach(example::addStep);
        assertEquals(0, new TestSizeCalculator().calculate(example).getUnresolvedCallCount());
        assertTrue(example.stepReads < 16, "Sibling step lists read: " + example.stepReads);
    }

    @Test void caughtFailureIsSelectedAtItsCallSite() {
        TestCase example = test("""
                *** Test Cases ***
                Example
                    TRY
                        Fail    expected
                        No Operation
                    EXCEPT    expected
                        Log    caught
                    END
                """);
        var selected = new java.util.HashMap<Integer, String>();
        var measured = new TestSizeCalculator().calculate(example,
                (call, keyword) -> selected.put(call.getDefinitionToken().getLine(), keyword.getName()));
        assertEquals(java.util.Map.of(4, "fail", 7, "log"), selected);
        assertEquals(7, measured.getInclusiveLoc());
        assertEquals(0, measured.getUnresolvedCallCount());
    }

    @Test void falseWhileDoesNotSelectItsBody() {
        assertSelection("""
                    WHILE    False
                        First Target
                    END
                    Second Target
                """, 7, "Second Target");
    }

    @Test void boundedWhileSelectsTheTargetOfEachIteration() {
        assertSelection("""
                    @{targets}    Create List    First Target    Second Target
                    ${i}    Set Variable    ${0}
                    WHILE    ${i} < 2
                        Run Keyword    ${targets}[${i}]
                        ${i}    Evaluate    ${i} + 1
                    END
                """, 11, "First Target", "Second Target");
    }

    @Test void writesInNestedGroupsAffectTheSelectedTarget() {
        assertSelection("""
                    ${name}    Set Variable    First Target
                    GROUP    outer
                        GROUP    inner
                            ${name}    Set Variable    Second Target
                        END
                    END
                    Run Keyword    ${name}
                """, 10, "Second Target");
    }

    @Test void countsInclusiveEndLineAndSeparatesBlankAndCommentLines() {
        TestSizeCalculator.Result result = new TestSizeCalculator().calculate(test(
                "*** Test Cases ***\nExample\n    Log    hello\n\n    # explanation\n    No Operation\n"));
        assertEquals(5, result.getTestLoc());
        assertEquals(3, result.getTestSloc());
        assertEquals(5, result.getInclusiveLoc());
        assertEquals(3, result.getInclusiveSloc());
        assertEquals(0, result.getUnresolvedCallCount());
    }

    @Test void syntheticTrailingPositionDoesNotDiscardSourceMetrics() {
        TestCase original = test("*** Test Cases ***\nExample\n    No Operation\n");
        original.addToken(new Token("synthetic", 200, 4, 13, Token.Type.TEXT));
        TestSizeCalculator.Result result = new TestSizeCalculator().calculate(original);
        assertEquals(2, result.getTestLoc());
        assertEquals(2, result.getInclusiveSloc());
    }

    @Test void mutableRobotListCanComeFromAnImmutableModeledResult() {
        var result = new TestSizeCalculator().calculate(test("""
                *** Settings ***
                Library    Collections
                *** Test Cases ***
                Example
                    ${items}    Evaluate    sorted(['First'])
                    Append To List    ${items}    Target Action
                    Run Keyword    ${items}[1]
                *** Keywords ***
                Target Action
                    No Operation
                """));
        assertEquals(0, result.getUnresolvedCallCount());
    }

    @Test void recursiveListArgumentsDoNotCrashSizeCollection() {
        var result = new TestSizeCalculator().calculate(test("""
                *** Settings ***
                Library    Collections
                *** Test Cases ***
                Example
                    ${items}    Create List    Target Action
                    Append To List    ${items}    ${items}
                    Run Helper    ${items}
                *** Keywords ***
                Run Helper
                    [Arguments]    ${items}
                    Run Keyword    ${items}[0]
                Target Action
                    No Operation
                """));
        assertEquals(0, result.getUnresolvedCallCount());
    }

    private TestCase testWithAliasedModeledList() {
        return test("""
                *** Settings ***
                Library    Collections
                *** Test Cases ***
                Example
                    ${result}=    Evaluate    sorted(['First'])
                    ${container}=    Create List    ${result}
                    Append To List    ${result}    Chosen Target
                    Relay    ${container}[0][1]
                *** Keywords ***
                Relay
                    [Arguments]    ${target}
                    Run Keyword    ${target}
                Chosen Target
                    Should Be Equal    expected    expected
                """);
    }

    @Test void listMutationFollowsAnAliasToAModeledResult() {
        var selected = new java.util.HashSet<String>();
        var result = new TestSizeCalculator().calculate(testWithAliasedModeledList(), (call, keyword) -> {
            if(keyword instanceof UserKeyword user) selected.add(user.getName());
        });
        assertEquals(java.util.Set.of("Relay", "Chosen Target"), selected);
        assertEquals(0, result.getUnresolvedCallCount());
    }

    @Test void assertionReachedThroughAModeledListAliasIsCounted() throws InterruptedException {
        var metrics = SmellDetector.all().computeMetrics(testWithAliasedModeledList(), new SmellConfiguration());
        assertEquals(0, metrics.getRawValue(SmellMetric.Type.MISSING_ASSERTION));
    }

    @Test void includesSuccessfulTryPrefixButExcludesCallsAfterProvenFailure() {
        var result = new TestSizeCalculator().calculate(test("""
                *** Test Cases ***
                Example
                    TRY
                        Before Failure
                        Fail    expected
                        Unreachable
                    EXCEPT    expected
                        No Operation
                    END
                *** Keywords ***
                Before Failure
                    Log    reached
                Unreachable
                    No Operation
                """));
        assertEquals(10, result.getInclusiveLoc());
        assertEquals(0, result.getUnresolvedCallCount());
    }

    @Test void repeatedLiteralAssignmentsWithinNestedLoopsKeepTheIteratorResolvable() {
        StringBuilder code = new StringBuilder("""
                *** Test Cases ***
                Example
                    FOR    ${outer}    IN RANGE    32
                        FOR    ${inner}    IN RANGE    16
                """);
        for(int i = 0; i < 60; i++) code.append("            ${local").append(i).append("}    Set Variable    x\n");
        code.append("            Run Keyword    Target ${inner}\n        END\n    END\n"
                + "*** Keywords ***\nTarget ${number:\\d+}\n    No Operation\n");
        assertEquals(0, new TestSizeCalculator().calculate(test(code.toString())).getUnresolvedCallCount());
    }

    @Test void repeatedAndRecursiveHelpersContributeTheirLinesOnlyOnce() {
        TestSizeCalculator.Result result = new TestSizeCalculator().calculate(test(
                "*** Test Cases ***\nExample\n    Helper\n    Helper\n*** Keywords ***\nHelper\n    Helper\n    No Operation\n"));
        assertEquals(3, result.getTestLoc());
        assertEquals(6, result.getInclusiveLoc());
        assertEquals(6, result.getInclusiveSloc());
        assertEquals(0, result.getUnresolvedCallCount());
    }

    @Test void includesEffectiveTestFixturesButExcludesSuiteFixtures() {
        TestSizeCalculator.Result result = new TestSizeCalculator().calculate(test(
                "*** Settings ***\nTest Setup    Setup\nTest Teardown    Teardown\nSuite Setup    Suite\n*** Test Cases ***\nExample\n    No Operation\n*** Keywords ***\nSetup\n    No Operation\nTeardown\n    No Operation\nSuite\n    No Operation\n"));
        assertEquals(2, result.getTestLoc());
        assertEquals(8, result.getInclusiveLoc());
        assertEquals(8, result.getInclusiveSloc());
        assertEquals(0, result.getUnresolvedCallCount());
    }

    @Test void explicitNoneDoesNotIncludeTheDefaultSetup() {
        TestSizeCalculator.Result result = new TestSizeCalculator().calculate(test(
                "*** Settings ***\nTest Setup    Missing Default\n*** Test Cases ***\nExample\n    [Setup]    NONE\n    No Operation\n"));
        assertEquals(3, result.getTestLoc());
        assertEquals(result.getTestLoc(), result.getInclusiveLoc());
        assertEquals(0, result.getUnresolvedCallCount());
    }

    @Test void templateDeclarationsAreNotUnresolvedExecutions() {
        TestSizeCalculator.Result result = new TestSizeCalculator().calculate(test(
                "*** Test Cases ***\nExample\n    [Template]    Check\n    one    two\n*** Keywords ***\nCheck\n    [Arguments]    ${a}    ${b}\n    No Operation\n"));
        assertEquals(3, result.getTestLoc());
        assertEquals(6, result.getInclusiveLoc());
        assertEquals(0, result.getUnresolvedCallCount());
    }

    @Test void unresolvedLocationsAreDistinctCallSitesNotTraversalOccurrences() {
        TestSizeCalculator.Result result = new TestSizeCalculator().calculate(test(
                "*** Test Cases ***\nExample\n    Helper\n    Helper\n    Missing Direct\n*** Keywords ***\nHelper\n    Missing Nested\n"));
        assertEquals(2, result.getUnresolvedCallCount());
        TestSizeCalculator.UnresolvedCall nested = result.getUnresolvedCalls().stream()
                .filter(call -> call.getKeyword().equals("Missing Nested")).findFirst().orElseThrow();
        assertEquals(8, nested.getLine());
        assertEquals(4, nested.getColumn());
        assertEquals("<IN_MEMORY>", nested.getSource());
        assertThrows(UnsupportedOperationException.class, () -> result.getUnresolvedCalls().clear());
    }

    @Test void crossFileLineNumbersDoNotOverlapAndUnrelatedCodeIsExcluded() throws Exception {
        Files.writeString(directory.resolve("suite.robot"), "*** Settings ***\nResource    helper.resource\n*** Test Cases ***\nExample\n    Helper\n");
        Files.writeString(directory.resolve("helper.resource"), "*** Keywords ***\nHelper\n    No Operation\nUnrelated\n    Log    ignore me\n");
        BuildResult build = Builder.build(directory.toFile(), new BuildConfiguration(), true);
        TestCase test = build.getProjects().iterator().next().getTestCases().iterator().next();
        TestSizeCalculator.Result result = new TestSizeCalculator().calculate(test);
        assertEquals(2, result.getTestLoc());
        assertEquals(4, result.getInclusiveLoc());
        assertEquals(4, result.getInclusiveSloc());
    }

    @Test void rejectsMissingSourcesAndInvalidRangesInsteadOfReturningZero() {
        TestSizeCalculator calculator = new TestSizeCalculator();
        assertThrows(IllegalArgumentException.class, () -> calculator.calculate(new TestCase(Token.fromString("detached"))));
        TestCase test = test("*** Test Cases ***\nExample\n    No Operation\n");
        test.getSourceFile().getLines().clear();
        assertThrows(IllegalArgumentException.class, () -> calculator.calculate(test));
    }
}
