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

import lu.uni.serval.ikora.core.builder.*;
import lu.uni.serval.ikora.core.model.*;
import lu.uni.serval.ikora.core.analytics.KeywordStatistics;
import lu.uni.serval.ikora.core.analytics.clones.*;
import lu.uni.serval.ikora.core.analytics.visitor.*;
import lu.uni.serval.ikora.smells.checks.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import java.util.*;
import java.util.stream.Collectors;
import static org.junit.jupiter.api.Assertions.*;

class NativeControlFlowTest {
    @Test void wrapperBranchSeparatorsAreSyntaxAndTheBranchTargetsStillLink() {
        var result = build("""
                    Run Keyword If    ${False}    Log    first
                    ...    ELSE IF    ${False}    Log    second
                    ...    ELSE    Log    third
                    Log    ELSE
                """);
        noErrors(result);
        var arguments = test(result).getStep(0).getArgumentList();
        assertEquals(List.of("${False}", "Log", "ELSE IF", "${False}", "Log", "ELSE", "Log"),
                arguments.stream().map(Argument::getName).toList());
        assertFalse(arguments.get(2).isLiteral());
        assertFalse(arguments.get(5).isLiteral());
        for(int position : List.of(1, 4, 6)) {
            var call = assertInstanceOf(KeywordCall.class, arguments.get(position).getDefinition());
            assertEquals("log", call.getKeyword().orElseThrow().getName());
        }
        assertTrue(test(result).getStep(1).getArgumentList().get(0).isLiteral());
    }

    @Test void declaringANativeVariableDoesNotCountAsUsingIt() {
        ControlBlock declaration = (ControlBlock) test(build("    VAR    ${unused}    value\n    No Operation\n")).getStep(0);
        assertTrue(declaration.getDeclaration().getDependencies().isEmpty());
    }
    @Test void nativeVariableValueTypeAndScopeChangesAreVisibleToAstDifferences() {
        Step original = test(build("    VAR    ${value: int}    42\n")).getStep(0);
        for(String body : List.of("    VAR    ${value: int}    43\n", "    VAR    ${value: str}    42\n", "    VAR    ${value: int}    42    scope=SUITE\n"))
            assertFalse(original.differences(test(build(body)).getStep(0)).isEmpty());
    }
    @Test void typedNamedOnlyKeywordParametersAreNotVariadicSlots() {
        String code = "*** Test Cases ***\nExample\n    Helper    1    option=no\n*** Keywords ***\nHelper\n"
                + "    [Arguments]    ${value: int}    @{}    ${option}=yes\n    No Operation\n";
        noErrors(Builder.build(code, true));
        assertFalse(Builder.build(code.replace("1    option=no", "1    extra"), true).getErrors().isEmpty());
    }
    @Test void variableDeclarationsAndGroupsAreNativeAndShareLexicalScope() {
        BuildResult result = build("    GROUP    prepare\n        VAR    ${value: int}    42\n"
                + "        VAR    @{items}    one    two\n        VAR    &{options}    key=value\n"
                + "        GROUP\n            Log Many    ${value}    @{items}    &{options}\n        END\n    END\n"
                + "    Log    ${value}\n");
        noErrors(result);
        ControlBlock group = (ControlBlock) test(result).getStep(0);
        assertEquals(ControlBlock.Kind.GROUP, group.getKind());
        ControlBlock declaration = (ControlBlock) group.getSteps().get(0);
        assertEquals(ControlBlock.Kind.VAR, declaration.getKind());
        assertEquals("${value}", declaration.getDeclaration().getVariable().getName());
        Variable value = (Variable) test(result).getStep(1).getArgumentList().get(0).getDefinition();
        assertEquals(Set.of(declaration.getDeclaration()), value.getDefinition(Link.Import.BOTH));
        assertEquals(0, new lu.uni.serval.ikora.core.analytics.TestSizeCalculator().calculate(test(result)).getUnresolvedCallCount());
    }
    @ParameterizedTest @ValueSource(strings={"LOCAL", "TEST", "TASK", "SUITE", "SUITES", "GLOBAL"})
    void nativeVariableScopesAreRetained(String scope) {
        BuildResult result = build("    VAR    ${value}    one    scope=" + scope + "\n    Log    ${value}\n");
        noErrors(result);
        assertEquals(scope, ((ControlBlock) test(result).getStep(0)).getVariableScope());
    }
    @Test void pipeTablesTasksTypedDeclarationsAndKeywordSetupPreserveCalls() {
        BuildResult result = Builder.build("| *** Settings *** |\n| Task Setup | No Operation |\n"
                + "| Task Timeout | 1 minute |\n| *** Variables *** |\n| ${value: int} | 42 |\n"
                + "| *** Tasks *** |\n| Example |\n| | GROUP | batch |\n| | | VAR | ${name} | first | second | separator=_ |\n"
                + "| | | Helper |\n| | END |\n| | Log | ${value} |\n| | # comment |\n"
                + "| *** Keywords *** |\n| Helper |\n| | [Setup] | No Operation |\n| | No Operation |\n", true);
        noErrors(result);
        TestCase task = test(result);
        assertEquals(2, task.getSteps().size());
        assertEquals(ControlBlock.Kind.GROUP, ((ControlBlock) task.getStep(0)).getKind());
        assertEquals(6, calls(task.getStep(0)).get(0).getDefinitionToken().getStartOffset());
        assertTrue(result.getProjects().iterator().next().getUserKeywords().iterator().next().getSetup().isPresent());
    }
    @Test void typedAssignmentsAndContainerItemAssignmentsRemainAssignments() {
        BuildResult result = build("    ${value: int}=    Set Variable    42\n"
                + "    ${items}=    Create List    one\n    ${items}[0]=    Set Variable    updated\n    Log    ${value}\n");
        noErrors(result);
        assertEquals("${value}", ((Assignment) test(result).getStep(0)).getLeftHandOperand().get(0).getName());
        assertTrue(test(result).getStep(2) instanceof Assignment);
    }
    @ParameterizedTest @ValueSource(strings={"VAR", "VAR    not-a-variable    value", "VAR    ${value}    one    scope=BAD", "VAR    @{values}    one    separator=_", "GROUP    too    many\n    No Operation\n    END"})
    void malformedDeclarationsAndGroupsRemainErrors(String body) {
        assertFalse(build("    " + body + "\n").getErrors().isEmpty());
    }
    @Test void whileAndTryBranchesKeepNestedCallsAndFollowingStatements() {
        BuildResult result = build("    WHILE    True    limit=2    on_limit=pass\n"
                + "        TRY\n            Helper\n        EXCEPT    expected*    type=GLOB    AS    ${error}\n"
                + "            Log    ${error}\n        ELSE\n            No Operation\n        FINALLY\n            Log    cleanup\n        END\n"
                + "        BREAK\n    END\n    Log    after\n");
        noErrors(result);
        ControlBlock loop = (ControlBlock) test(result).getStep(0);
        assertEquals(ControlBlock.Kind.WHILE, loop.getKind());
        ControlBlock attempt = (ControlBlock) loop.getSteps().get(0);
        assertEquals(ControlBlock.Kind.TRY, attempt.getKind());
        assertEquals(List.of("Helper", "Log", "No Operation", "Log"), calls(attempt).stream().map(KeywordCall::getName).collect(Collectors.toList()));
        assertEquals(0, new lu.uni.serval.ikora.core.analytics.TestSizeCalculator().calculate(test(result)).getUnresolvedCallCount());
        assertEquals("Log", test(result).getStep(1).getName());
        ControlBlock handler = (ControlBlock) attempt.getSteps().get(1);
        Variable error = (Variable) handler.getSteps().get(0).getArgumentList().get(0).getDefinition();
        assertEquals(Set.of(handler), error.getDefinition(Link.Import.BOTH));
    }
    @ParameterizedTest @ValueSource(strings={"WHILE\n    BREAK\n    END", "WHILE    limit=1\n    CONTINUE\n    END", "TRY\n    Helper\n    FINALLY\n    No Operation\n    END", "TRY\n    Helper\n    EXCEPT\n    No Operation\n    END"})
    void optionalWhileConditionAndTryFinalizationAreNative(String body) { noErrors(build("    " + body + "\n")); }
    @ParameterizedTest @ValueSource(strings={"TRY\n    Helper\n    END", "TRY    argument\n    Helper\n    FINALLY\n    No Operation\n    END", "TRY\n    Helper\n    ELSE\n    No Operation\n    END", "TRY\n    Helper\n    EXCEPT\n    No Operation\n    EXCEPT    late\n    No Operation\n    END", "TRY\n    Helper\n    EXCEPT    AS    not_a_variable\n    No Operation\n    END", "WHILE    True    extra-condition\n    No Operation\n    END", "EXCEPT", "FINALLY"})
    void malformedNewControlsRemainSyntaxErrors(String body) {
        BuildResult result = build("    " + body + "\n");
        assertFalse(result.getErrors().inMemory().getSyntaxErrors().isEmpty());
        assertTrue(result.getErrors().inMemory().getInternalErrors().isEmpty());
    }
    private BuildResult build(String body) {
        return Builder.build("*** Test Cases ***\nExample\n" + body + "\n*** Keywords ***\nHelper\n    No Operation\n", true);
    }
    private void noErrors(BuildResult result) {
        assertTrue(result.getErrors().isEmpty(), () -> result.getErrors().inMemory().getAll().stream()
                .map(e -> e.getMessage()).collect(Collectors.joining("\n")));
    }
    private TestCase test(BuildResult result) { return result.getProjects().iterator().next().getTestCases().iterator().next(); }
    private List<KeywordCall> calls(Step step) {
        return ControlBlock.descendants(step).map(Step::getKeywordCall).filter(Optional::isPresent)
                .map(Optional::get).collect(Collectors.toList());
    }
    @Test void nestedBodiesBranchesAndFollowingStepArePreserved() throws Exception {
        BuildResult result = build("    FOR    ${item}    IN    a    b\n"
                + "        IF    '${item}' == 'a'\n            Helper\n"
                + "        ELSE IF    '${item}' == 'b'\n            Should Be Equal    ${item}    b\n"
                + "        ELSE\n            Log    other\n        END\n    END\n    Log    after\n");
        noErrors(result);
        TestCase test = test(result);
        assertEquals(2, test.getSteps().size());
        ControlBlock loop = (ControlBlock) test.getStep(0);
        assertEquals(ControlBlock.Kind.FOR, loop.getKind());
        assertEquals("IN", loop.getLoopMode());
        assertEquals(2, loop.getArgumentList().size());
        ControlBlock branch = (ControlBlock) loop.getSteps().get(0);
        assertEquals(ControlBlock.Kind.IF, branch.getKind());
        assertEquals(3, branch.getSteps().size());
        assertEquals(ControlBlock.Kind.ELSE_IF, ((ControlBlock) branch.getSteps().get(1)).getKind());
        assertEquals(ControlBlock.Kind.ELSE, ((ControlBlock) branch.getSteps().get(2)).getKind());
        assertEquals(List.of("Helper", "Should Be Equal", "Log"), calls(loop).stream().map(KeywordCall::getName).collect(Collectors.toList()));
        calls(loop).forEach(c -> assertTrue(c.getKeyword().isPresent(), c.getName()));
        assertEquals("Log", test.getStep(1).getName());
        assertEquals(19, SmellDetector.all().computeMetrics(test, new SmellConfiguration()).getNumberMetrics());
        assertEquals(0, new MissingAssertionCheck().computeMetric(test, new SmellConfiguration()).getRawValue());
        assertEquals(1, new ConditionalAssertionCheck().computeMetric(test, new SmellConfiguration()).getRawValue());
        assertTrue(loop.getRange().getEnd().getLine() > branch.getRange().getStart().getLine());
    }
    @Test void unindentedBodiesStillUseEndMarkers() {
        BuildResult result = build("    FOR    ${item}    IN    a\n    IF    True\n    Helper\n    ELSE\n    Log    other\n    END\n    END\n    No Operation\n");
        noErrors(result);
        assertEquals(2, test(result).getSteps().size());
        assertEquals(1, ((ControlBlock) test(result).getStep(0)).getSteps().size());
    }
    @ParameterizedTest @ValueSource(strings={"IN", "IN RANGE", "IN ENUMERATE", "IN ZIP"})
    void loopModesAndMultipleVariables(String mode) {
        String variables = mode.equals("IN RANGE") ? "${a}" : "${a}    ${b}";
        String values = mode.equals("IN RANGE") ? "3" : "one    two";
        BuildResult result = build("    FOR    " + variables + "    " + mode + "    " + values + "\n        Log Many    " + variables + "\n    END\n");
        noErrors(result);
        ControlBlock loop = (ControlBlock) test(result).getStep(0);
        assertEquals(mode.equals("IN RANGE") ? 1 : 2, loop.getIterators().size());
        assertEquals(mode, loop.getLoopMode());
        loop.getSteps().get(0).getArgumentList().forEach(a ->
                assertTrue(((Variable) a.getDefinition()).getDefinition(Link.Import.BOTH).contains(loop)));
    }
    @Test void nestedLoopVariablesUseTheNearestLoop() {
        BuildResult result = build("    FOR    ${item}    IN    outer\n        FOR    ${item}    IN    inner\n            Log    ${item}\n        END\n        Log    ${item}\n    END\n");
        noErrors(result);
        ControlBlock outer = (ControlBlock) test(result).getStep(0);
        ControlBlock inner = (ControlBlock) outer.getSteps().get(0);
        Variable in = (Variable) inner.getSteps().get(0).getArgumentList().get(0).getDefinition();
        Variable out = (Variable) outer.getSteps().get(1).getArgumentList().get(0).getDefinition();
        assertEquals(Set.of(inner), in.getDefinition(Link.Import.BOTH));
        assertEquals(Set.of(outer), out.getDefinition(Link.Import.BOTH));
    }
    @Test void assignmentsInBranchesRemainVisibleAfterTheBlock() {
        BuildResult result = build("    IF    True\n        ${value}=    Set Variable    yes\n    ELSE\n        ${value}=    Set Variable    no\n    END\n    Log    ${value}\n");
        noErrors(result);
        Variable variable = (Variable) test(result).getStep(1).getArgumentList().get(0).getDefinition();
        assertEquals(2, variable.getDefinition(Link.Import.BOTH).size());
    }
    @Test void nativeReturnsKeepValuesAndAreNotKeywordCalls() {
        BuildResult result = Builder.build("*** Keywords ***\nChoose\n    [Arguments]    ${flag}\n    IF    ${flag}\n        RETURN    one    two\n    END\n    RETURN\n", true);
        noErrors(result);
        UserKeyword keyword = result.getProjects().iterator().next().getUserKeywords().iterator().next();
        ControlBlock branch = (ControlBlock) keyword.getStep(0);
        ControlBlock early = (ControlBlock) branch.getSteps().get(0);
        assertEquals(ControlBlock.Kind.RETURN, early.getKind());
        assertTrue(early.getKeywordCall().isEmpty());
        assertEquals(2, early.getArgumentList().size());
        assertEquals(2, keyword.getReturnValues().size());
        assertEquals(0, ((ControlBlock) keyword.getStep(1)).getArgumentList().size());
        assertEquals(3, KeywordStatistics.getStatementCount(keyword));
    }
    @Test void inlineIfWithElseAndAssignment() {
        BuildResult result = build("    ${value}=    IF    True    Set Variable    yes    ELSE IF    False    Set Variable    maybe    ELSE    Set Variable    no\n    Log    ${value}\n");
        noErrors(result);
        ControlBlock branch = (ControlBlock) test(result).getStep(0);
        assertEquals(3, calls(branch).size());
        assertTrue(branch.getSteps().get(0) instanceof Assignment);
        Variable value = (Variable) test(result).getStep(1).getArgumentList().get(0).getDefinition();
        assertEquals(3, value.getDefinition(Link.Import.BOTH).size());
    }
    @Test void inlineReturnAndLoopControl() {
        BuildResult result = Builder.build("*** Keywords ***\nFind\n    FOR    ${i}    IN RANGE    5\n        IF    ${i} == 1    CONTINUE\n        IF    ${i} == 2    BREAK\n        IF    ${i} == 3    RETURN    ${i}\n    END\n    RETURN    missing\n", true);
        noErrors(result);
        UserKeyword keyword = result.getProjects().iterator().next().getUserKeywords().iterator().next();
        assertEquals(2, keyword.getReturnValues().size());
        assertEquals(0, calls(keyword.getStep(0)).size());
    }
    @Test void nestedUnknownKeywordsAreStillReportedInTests() {
        BuildResult result = build("    IF    True\n        FOR    ${i}    IN    one\n            Missing Company Keyword\n        END\n    END\n");
        assertEquals(1, result.getErrors().inMemory().getSymbolErrors().size());
        assertTrue(result.getErrors().inMemory().getSymbolErrors().iterator().next().getMessage().contains("Missing Company Keyword"));
    }
    @ParameterizedTest @ValueSource(strings={"END", "ELSE", "ELSE IF    True", "IF", "FOR    ${i}", "FOR    not-a-variable    IN    a", "IF    True\n    No Operation", "IF    True\n    ELSE\n    ELSE IF    True\n    END", "FOR    ${i}    IN    a\n    ELSE\n    END", "RETURN    a", "BREAK", "CONTINUE", "IF    True    No Operation    ELSE"})
    void malformedControlFlowRemainsAnError(String body) {
        BuildResult result = build("    " + body + "\n");
        assertFalse(result.getErrors().inMemory().getSyntaxErrors().isEmpty(), body);
        assertTrue(result.getErrors().inMemory().getInternalErrors().isEmpty());
    }
    @Test void missingEndDoesNotConsumeTheNextKeyword() {
        BuildResult result = Builder.build("*** Keywords ***\nBroken\n    IF    True\n        No Operation\nNext Keyword\n    No Operation\n", true);
        assertFalse(result.getErrors().inMemory().getSyntaxErrors().isEmpty());
        assertEquals(2, result.getProjects().iterator().next().getUserKeywords().size());
    }
    @Test void legacyKeywordCallsAndArgumentsAreNotReinterpreted() {
        BuildResult result = build("    ${value}=    Set Variable    IF\n    Log    ${value}\n    Run Keyword If    True    Helper\n");
        noErrors(result);
        assertTrue(test(result).getStep(0) instanceof Assignment);
        assertTrue(test(result).getStep(2) instanceof KeywordCall);
    }
    @Test void matchingIsCaseSensitiveForNativeSyntax() {
        assertFalse(build("    if    True\n").getErrors().inMemory().getSymbolErrors().isEmpty());
    }
    @Test void cloneHashesAreStableAndDistinguishControlStructure() {
        String body = "    IF    True\n        Log    one\n    ELSE\n        Log    two\n    END\n";
        TestCase one = test(build(body)), same = test(build(body));
        TestCase changed = test(build(body.replace("True", "False")));
        assertEquals(Clones.Type.TYPE_1, KeywordCloneDetection.getCloneType(one, same));
        assertNotEquals(Clones.Type.TYPE_1, KeywordCloneDetection.getCloneType(one, changed));
    }
    @Test void conditionalAssertionRuleMatchesEquivalentLegacySyntax() {
        TestCase nativeTest = test(build("    IF    True\n        Should Be Equal    a    a\n    END\n"));
        TestCase legacy = test(build("    Run Keyword If    True    Should Be Equal    a    a\n"));
        ConditionalAssertionCheck check = new ConditionalAssertionCheck();
        assertEquals(check.computeMetric(legacy, new SmellConfiguration()).getRawValue(), check.computeMetric(nativeTest, new SmellConfiguration()).getRawValue());
        assertEquals(check.computeMetric(legacy, new SmellConfiguration()).getNormalizedValue(), check.computeMetric(nativeTest, new SmellConfiguration()).getNormalizedValue());
    }
    @Test void dependenciesPassThroughNativeBlocksToTheCallingTest() {
        BuildResult result = build("    FOR    ${i}    IN    one\n        IF    True\n            Helper\n        END\n    END\n");
        noErrors(result);
        UserKeyword helper = result.getProjects().iterator().next().getUserKeywords().iterator().next();
        assertTrue(KeywordStatistics.getDependencies(helper).contains(test(result)));
    }
    @Test void smellTraversalFindsAnAssertionThroughAComputedCallInAForLoop() throws InterruptedException {
        var result = Builder.build("""
                *** Test Cases ***
                Loop dispatch
                    ${name}    Set Variable    Verify
                    FOR    ${row}    IN RANGE    2
                        Run Keyword    ${name}
                    END
                *** Keywords ***
                Verify
                    Should Be True    ${True}
                """, true);
        var detector = new SmellDetector(Set.of(SmellMetric.Type.MISSING_ASSERTION, SmellMetric.Type.OVER_CHECKING));
        var metrics = detector.computeMetrics(test(result), new SmellConfiguration());
        assertEquals(0.0, metrics.getRawValue(SmellMetric.Type.MISSING_ASSERTION));
        assertEquals(1.0, metrics.getRawValue(SmellMetric.Type.OVER_CHECKING));
    }
    @Test void structuralTraversalDoesNotChooseOneOfSeveralLoopTargets() {
        var result = build("    FOR    ${row}    IN    No Operation    Fail\n"
                + "        Run Keyword    ${row}\n    END\n");
        TestCase example = test(result);
        KeywordCall wrapper = example.getStep(0).getSteps().get(0).getKeywordCall().orElseThrow();
        KeywordCall target = assertInstanceOf(KeywordCall.class, wrapper.getArgumentList().get(0).getDefinition());
        try(var ignored = SuiteAnalysisContext.forTest(example)) {
            assertTrue(target.getKeyword().isEmpty());
        }
    }

    @Test void allSmellChecksFindTheSameDefinitionsThroughNestedComputedCalls() throws InterruptedException {
        var result = Builder.build("""
                *** Variables ***
                @{items}    e1    e2    e3    e4    e5    e6    e7    e8    e9    e10
                *** Test Cases ***
                Nested dispatch
                    Expand Names    ${items}
                *** Keywords ***
                Expand Names
                    [Arguments]    ${input}
                    FOR    ${a}    IN    @{input}
                        FOR    ${b}    IN    @{input}
                            FOR    ${c}    IN    @{input}
                                Run Keyword    Step ${a} ${b} ${c}
                            END
                        END
                    END
                Step ${x} ${y} ${z}
                    No Operation
                """, true);
        var type = SmellMetric.Type.MISSING_DOCUMENTATION;
        try(var session = SmellDetector.all().openSession()) {
            for(int run = 0; run < 3; run++) {
                var metrics = session.computeMetrics(test(result), new SmellConfiguration());
                assertEquals(2.0, metrics.getRawValue(type));
                assertEquals(1.0, metrics.getNormalizedValue(type));
                assertEquals(Set.of("Expand Names", "Step ${x} ${y} ${z}"), metrics.getNodes(type).stream()
                        .map(node -> ((UserKeyword) node).getName()).collect(Collectors.toSet()));
            }
        }
    }
    @Test void anUnknownEmbeddedArgumentCanStillHaveAProvenLocalTarget() throws InterruptedException {
        var result = Builder.build("""
                *** Test Cases ***
                Embedded dispatch
                    ${value}    Evaluate    object()
                    Verify entry ${value}
                *** Keywords ***
                Verify entry ${argument}
                    Should Be True    ${True}
                """, true);
        var metrics = new SmellDetector(Set.of(SmellMetric.Type.MISSING_ASSERTION))
                .computeMetrics(test(result), new SmellConfiguration());
        assertEquals(0.0, metrics.getRawValue(SmellMetric.Type.MISSING_ASSERTION));
    }

    @Test void anUnknownEmbeddedArgumentDoesNotOverrideAPossibleExactMatch() {
        var result = Builder.build("""
                *** Test Cases ***
                Embedded dispatch
                    ${value}    Evaluate    object()
                    Verify entry ${value}
                *** Keywords ***
                Verify entry ${argument}
                    Should Be True    ${True}
                Verify entry fixed
                    No Operation
                """, true);
        TestCase example = test(result);
        try(var ignored = SuiteAnalysisContext.forTest(example)) {
            assertTrue(example.getStep(1).getKeywordCall().orElseThrow().getKeyword().isEmpty());
        }
    }
    @Test void locatorUsesTheValueOfAnEmbeddedKeywordArgument() throws InterruptedException {
        var result = Builder.build("""
                *** Settings ***
                Library    SeleniumLibrary
                *** Test Cases ***
                Enter order
                    Enter 1 for Glass Container
                *** Keywords ***
                Enter ${amount} for ${product}
                    Input Text    xpath=.//input[@title='${product}']    ${amount}
                """, true);
        var metrics = new SmellDetector(Set.of(SmellMetric.Type.SENSITIVE_LOCATOR))
                .computeMetrics(test(result), new SmellConfiguration());
        assertEquals(1.0, metrics.getRawValue(SmellMetric.Type.SENSITIVE_LOCATOR));
        assertEquals(1.0, metrics.getNormalizedValue(SmellMetric.Type.SENSITIVE_LOCATOR));
    }
    @Test void legacyForLoopsRemainSupported() {
        BuildResult result = build("    :FOR    ${i}    IN RANGE    2\n    \\    Log    ${i}\n    Log    after\n");
        noErrors(result);
        assertTrue(test(result).getStep(0) instanceof ForLoop);
        assertEquals(1, test(result).getStep(0).getSteps().size());
        assertTrue(test(result).getStep(0).getSteps().get(0).getKeywordCall().orElseThrow().getKeyword().isPresent());
    }
    @ParameterizedTest @ValueSource(strings={"IN    one    two", "IN RANGE    0    48", "IN ENUMERATE    one    two", "IN ZIP    ${EMPTY}"})
    void legacyLoopHeaderValuesAreNotKeywordInvocations(String header) {
        BuildResult result = build("    :FOR    ${i}    " + header + "\n    \\    Log    ${i}\n");
        noErrors(result);
        assertEquals(0, new lu.uni.serval.ikora.core.analytics.TestSizeCalculator().calculate(test(result)).getUnresolvedCallCount());
        assertFalse(((ForLoop)test(result).getStep(0)).getInterval() instanceof KeywordCall);
    }
    @Test void harborLegacyRangeHeaderDoesNotHideAnUnresolvedBodyCall() {
        BuildResult result = build("    :FOR  ${idx}  IN RANGE  0  48\n    \\   Actual Missing Keyword\n");
        var size = new lu.uni.serval.ikora.core.analytics.TestSizeCalculator().calculate(test(result));
        assertEquals(1, size.getUnresolvedCallCount());
        assertEquals("Actual Missing Keyword",size.getUnresolvedCalls().get(0).getKeyword());
    }
    @Test void returnValuesWithEqualsAreLiterals() {
        BuildResult result = Builder.build("*** Keywords ***\nReturn Text\n    RETURN    a=b\n", true);
        noErrors(result);
        UserKeyword keyword = result.getProjects().iterator().next().getUserKeywords().iterator().next();
        assertTrue(keyword.getReturnValues().get(0) instanceof Literal);
        assertTrue(keyword.getStep(0).getArgumentList().get(0).isLiteral());
        assertEquals("a=b", keyword.getReturnValues().get(0).getName());
    }
    @Test void commentsAndContinuationsInControlHeaders() {
        BuildResult result = build("    FOR    ${i}    IN\n    ...    one    two\n        IF    False\n            No Operation\n        ELSE IF    True # comment\n            Log    ${i}\n        END\n    END\n");
        noErrors(result);
        assertEquals(2, test(result).getStep(0).getArgumentList().size());
    }

}
