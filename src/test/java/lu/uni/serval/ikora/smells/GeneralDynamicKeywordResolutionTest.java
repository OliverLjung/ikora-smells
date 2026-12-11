package lu.uni.serval.ikora.smells;

import lu.uni.serval.ikora.core.BuildConfiguration;
import lu.uni.serval.ikora.core.analytics.TestSizeCalculator;
import lu.uni.serval.ikora.core.builder.*;
import lu.uni.serval.ikora.core.model.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class GeneralDynamicKeywordResolutionTest {
    @TempDir Path root;
    private static final String MAKER = "Make Name\n    [Arguments]    ${suffix}=one\n"
            + "    ${name}    Catenate    ExampleKeyword    ${suffix}\n    RETURN    ${name}\n";
    private static final String COLLECTIONS_AND_STRING = MAKER + "*** Settings ***\nLibrary    Collections\nLibrary    String\n";
    private BuildResult build(String tests, String helpers) throws Exception {
        Files.writeString(root.resolve("suite.robot"), "*** Settings ***\nResource    helpers.resource\nResource    targets.resource\n"
                + "*** Test Cases ***\n" + tests);
        Files.writeString(root.resolve("helpers.resource"), "*** Keywords ***\n" + helpers);
        Files.writeString(root.resolve("targets.resource"), "*** Variables ***\n${PREFIX}    ExampleKeyword\n*** Keywords ***\n"
                + "ExampleKeyword one\n    Should Be Equal    one    one\nExampleKeyword two\n    No Operation\n");
        return Builder.build(root.toFile(), new BuildConfiguration(), true);
    }
    private TestSizeCalculator.Result size(BuildResult result, String name) {
        TestCase test = result.getProjects().iterator().next().getTestCases().stream()
                .filter(t -> t.getName().equals(name)).findFirst().orElseThrow();
        return new TestSizeCalculator().calculate(test);
    }
    private void resolved(BuildResult result, String name) {
        assertTrue(result.getErrors().isEmpty(), () -> result.getErrors().getSourceErrors().toString());
        assertEquals(0, size(result, name).getUnresolvedCallCount(), name);
    }
    private void unknown(BuildResult result) {
        var calls = size(result, "Example").getUnresolvedCalls();
        assertEquals(1, calls.size());
        assertEquals("dynamic_target", calls.get(0).getResolutionReason());
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {
            "Evaluate    'examplekeyword one'.capitalize()",
            "Evaluate    {\"name\": \"ExampleKeyword one\"}.pop(\"name\")",
            "Evaluate    json.loads(json.dumps(\"ExampleKeyword one\"))",
            "Evaluate    (lambda x,y: x.lower()+y)(\"EXAMPLEKEYWORD\", \" one\")",
            "Evaluate    '{} {}'.format(*['ExampleKeyword', 'one'])",
            "Evaluate    '{word} {end}'.format(word='ExampleKeyword', end='one')",
            "Evaluate    [x['name'] for x in [{'name':'ExampleKeyword one'}] if x['name'] == 'ExampleKeyword one'][0]",
            "Evaluate    next(x['word'] + ' one' for x in [{'word':'ExampleKeyword', 'enabled':True}] if x['enabled'])",
            "Evaluate    (lambda x: x.pop('word') + x.pop('end'))({'word':'ExampleKeyword', 'end':' one'}.copy())",
            "Call Method    ${PREFIX} one    lower"
    })
    void boundedExpressionFeedsDynamicDispatch(String producer) throws Exception {
        resolved(build("Example\n    ${target}    " + producer + "\n    Run Keyword    ${target}\n", MAKER), "Example");
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {
            "bytes($PARTS).decode('ascii')",
            "''.join(chr(n) for n in $PARTS)",
            "''.join(map(chr, $PARTS))"
    })
    void pythonVariableFileIntegersFeedComputedResourceReturns(String expression) throws Exception {
        Files.writeString(root.resolve("values.py"), "PARTS = list(b'ExampleKeyword one')\n");
        BuildResult result = build("""
                Example
                    TRY
                        ${target}=    Make Name
                        Run Keyword    ${target}
                    FINALLY
                        No Operation
                    END
                """, "Make Name\n    ${name}=    Evaluate    " + expression + "\n    RETURN    ${name}\n"
                        + "*** Settings ***\nVariables    values.py\n");
        resolved(result, "Example");
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {
            "''.join(reversed(list(reversed('ExampleKeyword one'))))",
            "''.join([c for c in 'ExampleKeyword one' if c])",
            "(lambda x: x if x else 'Missing Target')('ExampleKeyword one')",
            "(lambda d: d.pop('target') if False else d.pop('target'))({'target':'ExampleKeyword one'}.copy())"
    })
    void stringsAndConditionalLambdasFeedDispatch(String expression) throws Exception {
        resolved(build("Example\n    ${target}=    Evaluate    " + expression + "\n    Run Keyword    ${target}\n", MAKER), "Example");
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(ints = {0, -2})
    void listRemovalReturnsTheItemAndUpdatesItsAliasOnce(int index) throws Exception {
        BuildResult result = build("""
                Example
                    @{names}=    Create List    ExampleKeyword one    ExampleKeyword two
                    ${alias}=    Set Variable    ${names}
                    ${removed}=    Remove From List    ${names}    %d
                    Run Keyword    ${removed}
                    Run Keyword    ${alias}[0]
                """.formatted(index), COLLECTIONS_AND_STRING);
        resolved(result, "Example");
        var selected = new HashSet<String>();
        var test = result.getProjects().iterator().next().getTestCases().iterator().next();
        new TestSizeCalculator().calculate(test, (call, keyword) -> {
            if(keyword instanceof UserKeyword) selected.add(keyword.getName());
        });
        assertEquals(Set.of("ExampleKeyword one", "ExampleKeyword two"), selected);
    }

    @Test void invalidAsciiDecodingDoesNotInventAKeywordName() throws Exception {
        BuildResult result = build("""
                Example
                    ${target}=    Evaluate    bytes([195,169]).decode('ascii')
                    Run Keyword    ${target}
                """, MAKER);
        unknown(result);
    }

    @Test void embeddedRecursionCanUseAConvertedInteger() throws Exception {
        resolved(build("Example\n    Take 3 Steps\n", """
                Take ${count:\\d+} Steps
                    ${count}    Convert To Integer    ${count}
                    IF    $count > 0
                        ${next}    Evaluate    $count - 1
                        Take ${next} Steps
                    END
                """), "Example");
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {
            "Nested Cleanup Before Dictionary Dispatch", "Known Conditional Import",
            "Runtime Conditional With Two Known Imports", "Unless Import Behind Status",
            "Nested Return Through Two Cleanup Blocks", "Inner Break Through Try Preserves Outer Progress",
            "Dead Dispatch After Nested Continue", "Conditional Import May Be Skipped",
            "Unknown Inner Iterable Can Skip Return", "Conditional Import Inside Nested Return And Cleanup",
            "Skipped Import Keeps File Based Dispatch"
    })
    void nestedReportDispatch(String name) throws Exception {
        var config = new BuildConfiguration();
        String python = System.getProperty("ikora.testPython");
        if(Set.of("Known Conditional Import", "Runtime Conditional With Two Known Imports",
                "Unless Import Behind Status", "Conditional Import Inside Nested Return And Cleanup").contains(name))
            org.junit.jupiter.api.Assumptions.assumeTrue(python != null, "Set -Dikora.testPython to a Robot Framework interpreter");
        if(python != null) config.setLibdocPython(python);
        try(var input = getClass().getResourceAsStream("/nested-report-dispatch.robot")) {
            Files.copy(Objects.requireNonNull(input), root.resolve("suite.robot"));
        }
        Files.writeString(root.resolve("red.py"), "TARGET = \"Step Red\"\n");
        Files.writeString(root.resolve("blue.py"), "TARGET = \"Step Blue\"\n");
        Files.writeString(root.resolve("dispatch.json"), "{\"target\":\"Step Red\"}");
        var calls = size(Builder.build(root.toFile(), config, true), name).getUnresolvedCalls();
        if(Set.of("Conditional Import May Be Skipped", "Unknown Inner Iterable Can Skip Return").contains(name)) {
            assertEquals(1, calls.size(), name);
            assertEquals("dynamic_target", calls.get(0).getResolutionReason(), name);
        } else assertEquals(0, calls.size(), name);
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {
            "Conditional Return Inside Try", "Finally Mutates An Early Return", "Except Returns Same Container",
            "Direct Wrapped Import Then Loop", "Status Wrapped Import Through Helper", "Nested Loops Over Branch Built Lists",
            "Except Can Return A Runtime Target", "Wrapped Unknown Import Path", "Nested List Can Contain A Runtime Name",
            "Wrapped Import With Try Return And Nested Loops", "Finally Appends To Returned List"
    })
    void deepDispatchPreservesKnownPaths(String name) throws Exception {
        var config = new BuildConfiguration();
        String python = System.getProperty("ikora.testPython");
        if(Set.of("Direct Wrapped Import Then Loop", "Status Wrapped Import Through Helper",
                "Wrapped Import With Try Return And Nested Loops").contains(name))
            org.junit.jupiter.api.Assumptions.assumeTrue(python != null, "Set -Dikora.testPython to a Robot Framework interpreter");
        if(python != null) config.setLibdocPython(python);
        try(var input = getClass().getResourceAsStream("/deeper-dynamic-dispatch.robot")) {
            Files.copy(Objects.requireNonNull(input), root.resolve("suite.robot"));
        }
        Files.writeString(root.resolve("steps.py"), "STEPS = [\"Step Red\", \"Step Blue\"]\n");
        var result = Builder.build(root.toFile(), config, true);
        var calls = size(result, name).getUnresolvedCalls();
        if(Set.of("Except Can Return A Runtime Target", "Wrapped Unknown Import Path",
                "Nested List Can Contain A Runtime Name").contains(name)) {
            assertEquals(1, calls.size(), name);
            assertEquals("dynamic_target", calls.get(0).getResolutionReason(), name);
        } else assertEquals(0, calls.size(), name);
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {
            "Branch Lists Carry Loop State", "Returned Branch Lists Feed Enumerate",
            "While Break Before Conditional Return", "Python Import Behind Helper And Loop",
            "Imported Data Returned And Iterated", "Returned Alternatives Forwarded To Helper",
            "Nested Data Through Missing Call And Runtime Write", "Loop Can Leave A Runtime Name",
            "Unknown Import Path In Helper", "Conditional Helper Imports",
            "Numeric Runtime Condition And Container Return", "File Values Through Missing Wrapped Call",
            "Try Join Before Conditional Return"
    })
    void combinedDispatchRetainsKnownValuesAndReportsUnknownOnes(String name) throws Exception {
        var config = new BuildConfiguration();
        String python = System.getProperty("ikora.testPython");
        if(name.startsWith("Python Import") || name.startsWith("Imported Data") || name.equals("Conditional Helper Imports"))
            org.junit.jupiter.api.Assumptions.assumeTrue(python != null, "Set -Dikora.testPython to a Robot Framework interpreter");
        if(python != null) config.setLibdocPython(python);
        try(var input = getClass().getResourceAsStream("/combined-dynamic-dispatch.robot")) {
            Files.copy(Objects.requireNonNull(input), root.resolve("suite.robot"));
        }
        Files.writeString(root.resolve("names.py"), "NAMES = [\"Step Red\", \"Step Blue\"]\n");
        Files.writeString(root.resolve("red.py"), "NAMES = [\"Step Red\"]\n");
        Files.writeString(root.resolve("blue.py"), "NAMES = [\"Step Blue\"]\n");
        Files.writeString(root.resolve("table.yaml"), "prefix: Step\n");
        var result = Builder.build(root.toFile(), config, true);
        if(name.equals("Loop Can Leave A Runtime Name") || name.equals("Unknown Import Path In Helper")) {
            var calls = size(result, name).getUnresolvedCalls();
            assertEquals(1, calls.size(), name);
            assertEquals("dynamic_target", calls.get(0).getResolutionReason(), name);
        } else if(name.equals("Nested Data Through Missing Call And Runtime Write")
                || name.equals("File Values Through Missing Wrapped Call")) {
            var calls = size(result, name).getUnresolvedCalls();
            assertEquals(1, calls.size(), name);
            assertEquals("keyword_not_found", calls.get(0).getResolutionReason());
            assertEquals(List.of("Missing Setup Keyword"), calls.get(0).getResolvedKeywords());
        } else assertEquals(0, size(result, name).getUnresolvedCallCount(), name);
    }

    @Test void conditionalReturnsPreserveAnAgreedDictionary() throws Exception {
        resolved(build("""
                Example
                    ${flag}    Get Time
                    ${step}    Make Step    ${flag}
                    Run Keyword    ${step}[target]
                """, """
                Make Step
                    [Arguments]    ${flag}
                    ${step}    Create Dictionary    target=ExampleKeyword one
                    IF    $flag
                        RETURN    ${step}
                    END
                    RETURN    ${step}
                """), "Example");
    }

    @Test void listAlternativesCanContainDictionaries() throws Exception {
        resolved(build("""
                Example
                    ${flag}    Get Time
                    ${steps}    Create List
                    ${one}    Create Dictionary    target=ExampleKeyword one
                    ${two}    Create Dictionary    target=ExampleKeyword two
                    IF    $flag
                        Append To List    ${steps}    ${one}
                    ELSE
                        Append To List    ${steps}    ${two}
                    END
                    FOR    ${step}    IN    @{steps}
                        Run Keyword    ${step}[target]
                    END
                """, COLLECTIONS_AND_STRING), "Example");
    }

    @Test void aDefinitelyEnteredWhileLoopCarriesItsBreakStateForward() throws Exception {
        var result = build("""
                Example
                    ${name}    Set Variable    Missing Before Loop
                    WHILE    True    limit=2
                        ${name}    Set Variable    ExampleKeyword two
                        BREAK
                        ${name}    Set Variable    Unreachable Name
                    END
                    Run Keyword    ${name}
                """, MAKER);
        resolved(result, "Example");
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {
            """
                VAR    ${target}    ExampleKeyword one
                WHILE    $False
                    VAR    ${target}    Missing Keyword
                END
            """,
            """
                VAR    ${target}    Missing Keyword
                WHILE    $True
                    VAR    ${target}    ExampleKeyword one
                    BREAK
                END
            """,
            """
                VAR    ${i}    ${0}
                VAR    ${target}    Missing Keyword
                WHILE    ${i} < 2
                    ${i}    Evaluate    ${i} + 1
                    IF    ${i} == 1    CONTINUE
                    VAR    ${target}    ExampleKeyword one
                END
            """,
            """
                ${i}    Set Variable    ${0}
                ${target}    Set Variable    Missing Keyword
                WHILE    ${i} < 1
                    ${target}    Set Variable    ExampleKeyword one
                    ${i}    Evaluate    ${i} + 1
                END
            """
    })
    void whileCarriesKnownValuesToTheNextStatement(String body) throws Exception {
        resolved(build("Example\n" + body + "    Run Keyword    ${target}\n", MAKER), "Example");
    }

    @Test void whileCarriesTestScopeOutOfAResourceKeyword() throws Exception {
        resolved(build("Example\n    Select In Loop\n    Run Keyword    ${target}\n", """
                Select In Loop
                    VAR    ${i}    ${0}
                    WHILE    ${i} < 1
                        VAR    ${target}    ExampleKeyword one    scope=TEST
                        ${i}    Evaluate    ${i} + 1
                    END
                """), "Example");
    }

    @Test void whileReplayLimitDoesNotPublishAStaleTarget() throws Exception {
        unknown(build("""
                Example
                    VAR    ${i}    ${0}
                    VAR    ${target}    ExampleKeyword one
                    WHILE    ${i} < 20
                        ${i}    Evaluate    ${i} + 1
                        IF    ${i} == 20    VAR    ${target}    Missing Keyword
                    END
                    Run Keyword    ${target}
                """, MAKER));
    }

    @Test void whileCanPassAtItsRuntimeIterationLimit() throws Exception {
        resolved(build("""
                Example
                    VAR    ${i}    ${0}
                    VAR    ${target}    Missing Keyword
                    WHILE    $True    limit=2    on_limit=pass
                        ${i}    Evaluate    ${i} + 1
                        IF    ${i} == 2    VAR    ${target}    ExampleKeyword one
                    END
                    Run Keyword    ${target}
                """, MAKER), "Example");
    }

    @Test void tryElseKeepsItsNameWhenTheTryBodyCannotFail() throws Exception {
        resolved(build("""
                Example
                    TRY
                        No Operation
                    EXCEPT
                        VAR    ${target}    Missing Keyword
                    ELSE
                        VAR    ${target}    ExampleKeyword one
                    END
                    Run Keyword    ${target}
                """, MAKER), "Example");
    }

    @Test void unknownTryOutcomeStillReportsTheMissingHandlerTarget() throws Exception {
        var result = build("""
                Example
                    ${value}    Get Time
                    TRY
                        Should Be Equal    ${value}    10:00
                    EXCEPT
                        VAR    ${target}    Missing Keyword
                    ELSE
                        VAR    ${target}    ExampleKeyword one
                    END
                    Run Keyword    ${target}
                """, MAKER);
        var calls = size(result, "Example").getUnresolvedCalls();
        assertEquals(1, calls.size());
        assertEquals("keyword_not_found", calls.get(0).getResolutionReason());
        assertEquals(List.of("Missing Keyword"), calls.get(0).getResolvedKeywords());
    }

    @Test void tryCatchesTheFailureOfAnEmptyUserKeyword() throws Exception {
        resolved(build("""
                Example
                    TRY
                        Empty User Keyword
                    EXCEPT    User keyword cannot be empty.
                        VAR    ${target}    ExampleKeyword one
                    ELSE
                        VAR    ${target}    Missing Keyword
                    END
                    Run Keyword    ${target}
                """, "Empty User Keyword\n    [Documentation]    No executable statements.\n"), "Example");
    }

    @Test void inlineIfUsesBooleanReferenceWithLocalShadowing() throws Exception {
        var result = build("""
                Example
                    IF    $True    VAR    ${target}    ExampleKeyword one
                    Run Keyword    ${target}
                Shadowed
                    VAR    ${True}    ${False}
                    IF    $True    VAR    ${target}    Missing Keyword    ELSE    VAR    ${target}    ExampleKeyword one
                    Run Keyword    ${target}
                """, MAKER);
        resolved(result, "Example");
        resolved(result, "Shadowed");
    }

    @Test void conditionalWrapperReturnsTheSelectedKeywordValue() throws Exception {
        resolved(build("""
                Example
                    ${target}    Run Keyword If    $False    Return Missing    ELSE IF    $True    Make Name    ELSE    Return Missing
                    Run Keyword    ${target}
                """, MAKER + "Return Missing\n    RETURN    Missing Keyword\n"), "Example");
    }

    @Test void listExpansionResolvesVariableSliceBounds() throws Exception {
        resolved(build("""
                Example
                    @{targets}    Create List    Missing First    ExampleKeyword one    Missing Last
                    ${start}    Set Variable    ${1}
                    ${stop}    Set Variable    ${-1}
                    FOR    ${target}    IN    @{targets}[${start}:${stop}]
                        Run Keyword    ${target}
                    END
                """, MAKER), "Example");
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {
            "Run Keyword    ${target}",
            "Forward To    ${target}",
            "Execute ${target} safely",
            "Run Keyword If    $True    ${target}"
    })
    void repeatedReadOnlyDispatchFitsTheDefaultBudget(String dispatch) throws Exception {
        String helpers = """
                Forward To
                    [Arguments]    ${name}
                    Run Keyword    ${name}
                Execute ${name} safely
                    Run Keyword    ${name}
                """;
        resolved(build("""
                Example
                    ${target}    Set Variable    ExampleKeyword two
                    FOR    ${a}    IN RANGE    32
                        FOR    ${b}    IN RANGE    32
                """ + ("            " + dispatch + "\n").repeat(15) + "        END\n    END\n", helpers), "Example");
    }

    @Test void readOnlyGroupDispatchFitsTheDefaultBudgetWithAnImportedTarget() throws Exception {
        Files.writeString(root.resolve("route.json"), "{\"TARGET\":\"Target Action\"}");
        resolved(build("""
                Example
                    FOR    ${a}    IN RANGE    32
                        FOR    ${b}    IN RANGE    32
                            GROUP    dispatch
                """ + "                Run Keyword    ${TARGET}\n".repeat(15)
                + "            END\n        END\n    END\n",
                "Target Action\n    No Operation\n*** Settings ***\nVariables    route.json\n"), "Example");
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {
            "''.join(map(chr, [78, 111, 32, 79, 112, 101, 114, 97, 116, 105, 111, 110]))",
            "__import__('pathlib').PurePath('dir/No Operation').name"
    })
    void boundedCharacterAndPathExpressionsResolveKeywordNames(String expression) throws Exception {
        resolved(build("Example\n    ${target}    Evaluate    " + expression + "\n"
                + "    Run Keyword    ${target}\n", MAKER), "Example");
    }

    @Test void evaluateDoesNotGuessAnUnknownCodePointOrModule() throws Exception {
        for(String expression : List.of("''.join(map(chr, [$code]))",
                "__import__('os').environ.get('ROBOT_TARGET')")) {
            unknown(build("Example\n    ${code}    Get Time\n    ${target}    Evaluate    " + expression + "\n"
                    + "    Run Keyword    ${target}\n", MAKER));
        }
    }

    @Test void readOnlyLoopCanSummarizeBeyondTheExactRowLimit() throws Exception {
        resolved(build("""
                Example
                    ${target}    Set Variable    ExampleKeyword two
                    FOR    ${a}    IN RANGE    33
                        FOR    ${b}    IN RANGE    33
                            Run Keyword    ${target}
                        END
                    END
                """, MAKER), "Example");
    }

    @Test void iteratorDependentLoopStillUsesTheExactRowLimit() throws Exception {
        var result = build("""
                Example
                    FOR    ${a}    IN RANGE    33
                        FOR    ${b}    IN RANGE    33
                            Run Keyword    Select ${b}
                        END
                    END
                """, "Select ${index}\n    No Operation\n");
        var calls = size(result, "Example").getUnresolvedCalls();
        assertEquals(1, calls.size());
        assertEquals("dynamic_target", calls.get(0).getResolutionReason());
        assertEquals("loop_limit", calls.get(0).getDynamicOrigin());
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"list read", "inline IF", "TRY FINALLY"})
    void nestedInvariantLoopsResolveWithinTheDefaultBudget(String workload) throws Exception {
        String body = switch(workload) {
            case "list read" -> "            ${name}=    Get From List    ${items}    0\n".repeat(24);
            case "inline IF" -> "            IF    ${True}    No Operation\n".repeat(24);
            default -> """
                        TRY
                            ${name}=    Set Variable    ${target}
                        FINALLY
                            No Operation
                        END
                    """.indent(12).repeat(12);
        };
        String tests = """
                Example
                    ${target}=    Set Variable    ExampleKeyword one
                    @{items}=    Create List    ExampleKeyword one
                    FOR    ${outer}    IN RANGE    32
                        FOR    ${inner}    IN RANGE    32
                """ + body + "            Run Keyword    ${target}\n        END\n    END\n";
        resolved(build(tests, COLLECTIONS_AND_STRING), "Example");
    }

    @Test void loopWithIteratorDependentBranchesStillVisitsBothTargets() throws Exception {
        BuildResult result = build("""
                Example
                    ${first}=    Set Variable    ExampleKeyword one
                    ${last}=    Set Variable    ExampleKeyword two
                    FOR    ${index}    IN RANGE    32
                        IF    $index == 31
                            Run Keyword    ${last}
                        ELSE
                            Run Keyword    ${first}
                        END
                    END
                """, MAKER);
        var selected = new HashSet<String>();
        var test = result.getProjects().iterator().next().getTestCases().iterator().next();
        var output = new TestSizeCalculator().calculate(test, (call, keyword) -> {
            if(keyword instanceof UserKeyword) selected.add(keyword.getName());
        });
        assertEquals(0, output.getUnresolvedCallCount());
        assertEquals(Set.of("ExampleKeyword one", "ExampleKeyword two"), selected);
    }

    @Test void summarizedLoopStillMakesItsLastIteratorVisible() throws Exception {
        resolved(build("""
                Example
                    FOR    ${i}    IN RANGE    33
                        Run Keyword    ExampleKeyword two
                    END
                    Run Keyword    After ${i}
                """, "After 32\n    No Operation\n"), "Example");
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {
            "@{add}    Create List    ExampleKeyword two\n    Append To List    ${inner}    @{add}\n    Run Keyword    ${outer}[0][2]",
            "Append To List    ${outer}[0]    ExampleKeyword two\n    Run Keyword    ${outer}[0][2]",
            "Set List Value    ${outer}[0]    0    ExampleKeyword two\n    Run Keyword    ${inner}[0]",
            "Remove From List    ${outer}[0]    0\n    Run Keyword    ${outer}[0][0]",
            "Reverse List    ${outer}[0]\n    Run Keyword    ${inner}[0]",
            "@{replacement}    Create List    ExampleKeyword two\n    ${outer}[0][0:1]    Set Variable    ${replacement}\n    Run Keyword    ${inner}[0]"
    })
    void collectionWritesRetainNestedListAliases(String steps) throws Exception {
        resolved(build("""
                Example
                    @{inner}    Create List    Missing Keyword    ExampleKeyword two
                    @{outer}    Create List    ${inner}
                """ + "    " + steps + "\n", COLLECTIONS_AND_STRING), "Example");
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {
            "Set To Dictionary    ${outer}[inner]    target=ExampleKeyword two",
            "${outer}[inner][target]    Set Variable    ExampleKeyword two"
    })
    void collectionWritesRetainNestedDictionaryAliases(String write) throws Exception {
        resolved(build("""
                Example
                    &{inner}    Create Dictionary    target=Missing Keyword
                    &{outer}    Create Dictionary    inner=${inner}
                """ + "    " + write + "\n    Run Keyword    ${inner}[target]\n", COLLECTIONS_AND_STRING), "Example");
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"::${step}", "::2", "-2::-2"})
    void listExpansionHonorsKnownSliceSteps(String slice) throws Exception {
        resolved(build("""
                Example
                    @{targets}    Create List    ExampleKeyword one    Missing Keyword    ExampleKeyword two    Missing Keyword
                    ${step}    Set Variable    ${2}
                    FOR    ${target}    IN    @{targets}[%s]
                        Run Keyword    ${target}
                    END
                """.formatted(slice), MAKER), "Example");
    }

    @Test void sliceWithUnknownStepDoesNotGuessAnIterationTarget() throws Exception {
        unknown(build("""
                Example
                    @{targets}    Create List    ExampleKeyword one    Missing Keyword
                    ${step}    Get Time
                    FOR    ${target}    IN    @{targets}[::${step}]
                        Run Keyword    ${target}
                    END
                """, MAKER));
    }

    @Test void pythonSliceDoesNotTreatAnUnknownListItemAsAnOmittedBound() throws Exception {
        unknown(build("""
                Example
                    ${start}    Evaluate    random.randint(0, 1)    modules=random
                    @{bounds}    Create List    ${start}
                    ${target}    Evaluate    'ExampleKeyword one'[slice($bounds[0], None)]
                    Run Keyword    ${target}
                """, MAKER));
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {
            "Evaluate    'ExampleKeyword one'[slice(None)]",
            "Evaluate    'eno drowyeKelpmaxE'[slice(None, None, -1)]",
            "Fetch From Left    ExampleKeyword one|Missing Keyword    |",
            "Fetch From Right    EEEExampleKeyword one    EEE"
    })
    void modeledSliceAndFetchResultsFeedDispatch(String producer) throws Exception {
        resolved(build("Example\n    ${target}    " + producer + "\n    Run Keyword    ${target}\n",
                COLLECTIONS_AND_STRING), "Example");
    }

    @Test void runtimePythonVariableImportMakesValuesAvailableAtTheCall() throws Exception {
        String python = System.getProperty("ikora.testPython");
        org.junit.jupiter.api.Assumptions.assumeTrue(python != null, "Set -Dikora.testPython to a Robot Framework interpreter");
        Files.writeString(root.resolve("targets.py"), "TARGET = 'Target Keyword'\n");
        Files.writeString(root.resolve("suite.robot"), """
                *** Test Cases ***
                Example
                    Import Variables    ${CURDIR}/targets.py
                    Run Keyword    ${TARGET}
                *** Keywords ***
                Target Keyword
                    No Operation
                """);
        var config = new BuildConfiguration();
        config.setLibdocPython(python);
        resolved(Builder.build(root.toFile(), config, true), "Example");
    }

    @Test void knownMissingDispatchKeepsTheCollectionPassedAsAnArgument() throws Exception {
        var result = build("""
                Example
                    ${table}    Create Dictionary    target=ExampleKeyword one
                    ${missing}    Set Variable    Missing Keyword
                    Run Keyword    ${missing}    ${table}
                    Run Keyword    ${table}[target]
                """, COLLECTIONS_AND_STRING);
        var calls = size(result, "Example").getUnresolvedCalls();
        assertEquals(1, calls.size(), () -> calls.stream().map(c -> c.getKeyword() + " " + c.getResolutionReason()).toList().toString());
        assertEquals("keyword_not_found", calls.get(0).getResolutionReason());
        assertEquals(List.of("Missing Keyword"), calls.get(0).getResolvedKeywords());
    }

    @Test void unmodelledCallInsideReturnBuilderKeepsItsKnownReturn() throws Exception {
        resolved(build("""
                Example
                    ${name}    Make Name
                    Run Keyword    ${name}
                """, """
                Make Name
                    ${name}    Set Variable    ExampleKeyword one
                    Should Not Contain    abc    z
                    RETURN    ${name}
                """), "Example");
    }

    @Test void changedGlobalDictionaryDoesNotHideAnIndependentFileNameInACallee() throws Exception {
        resolved(build("""
                Example
                    Set To Dictionary    ${table}    option=new
                    Dispatch From File
                """, """
                Dispatch From File
                    Run Keyword    ${name}
                *** Settings ***
                Library    Collections
                *** Variables ***
                &{table}    option=old
                ${name}    ExampleKeyword one
                """), "Example");
    }

    @Test void opaqueSuiteAndTestSetupsPreserveFileVariables() throws Exception {
        Files.writeString(root.resolve("suite.robot"), """
                *** Settings ***
                Suite Setup    Should Not Contain    abc    z
                Test Setup    Should Start With    abc    a
                *** Variables ***
                ${name}    Target
                *** Test Cases ***
                Example
                    Run Keyword    ${name}
                *** Keywords ***
                Target
                    No Operation
                """);
        resolved(Builder.build(root.toFile(), new BuildConfiguration(), true), "Example");
    }

    @Test void unknownIterableWithContinuePreservesAnIndependentName() throws Exception {
        resolved(build("""
                Example
                    ${names}    Evaluate    list(range(2))
                    ${target}    Set Variable    ExampleKeyword one
                    FOR    ${item}    IN    @{names}
                        IF    $item
                            Log    Skip this item
                            CONTINUE
                        END
                        Run Keyword    ${target}
                    END
                    Run Keyword    ${target}
                """, MAKER), "Example");
    }

    @Test void branchDictionaryWritesPreserveUnchangedKeysThroughAliases() throws Exception {
        resolved(build("""
                Example
                    ${table}    Create Dictionary    target=ExampleKeyword one
                    ${alias}    Set Variable    ${table}
                    ${runtime}    Get Time
                    IF    $runtime
                        Set To Dictionary    ${alias}    option=left
                    ELSE
                        Set To Dictionary    ${alias}    option=right
                    END
                    Run Keyword    ${table}[target]
                """, COLLECTIONS_AND_STRING), "Example");
    }

    @Test void dictionaryGetterAcceptsNestedContainers() throws Exception {
        resolved(build("""
                Example
                    ${entry}    Create Dictionary    name=ExampleKeyword one
                    ${table}    Create Dictionary    entry=${entry}
                    ${name}    Get From Dictionary    ${table}[entry]    name
                    Run Keyword    ${name}
                """, COLLECTIONS_AND_STRING), "Example");
    }

    @Test void unknownCallAndExpressionPreserveTheLoopNameAcrossAContinue() throws Exception {
        resolved(build("""
                Example
                    FOR    ${name}    IN    ExampleKeyword one    ExampleKeyword two
                        ${flag}    Get Time
                        IF    $flag
                            Log    skipping
                            CONTINUE
                            ${name}    Set Variable    Missing Target
                        END
                        ${unused}    Evaluate    $flag[1:]
                        Should Not Contain    abc    z
                        Run Keyword    ${name}
                    END
                """, MAKER), "Example");
    }

    @Test void variableDeclarationsKeepNestedContainerReferences() throws Exception {
        resolved(build("""
                Example
                    Run Keyword    ${sequence}[steps][0][target]
                    FOR    ${step}    IN    @{sequence}[steps]
                        Run Keyword    ${step}[target]
                    END
                """, """
                *** Variables ***
                &{step}    target=ExampleKeyword one
                @{steps}    ${step}
                &{sequence}    steps=${steps}
                """), "Example");
    }

    @Test void conditionalListRemovalRetainsPossibleNames() throws Exception {
        resolved(build("""
                Example
                    ${names}    Create List    ExampleKeyword one    ExampleKeyword two
                    ${flag}    Get Time
                    IF    $flag
                        Remove Values From List    ${names}    ExampleKeyword two
                    END
                    FOR    ${name}    IN    @{names}
                        Run Keyword    ${name}
                    END
                """, COLLECTIONS_AND_STRING), "Example");
    }

    @Test void runtimeImportCarriesDataIntoTheCalledKeyword() throws Exception {
        Files.writeString(root.resolve("targets.yaml"), "names: [ExampleKeyword one]");
        resolved(build("""
                Example
                    Import Variables    ${CURDIR}/targets.yaml
                    Dispatch
                """, """
                Dispatch
                    Run Keyword    ${names}[0]
                """), "Example");
    }

    @Test void dynamicCallReportsTheAssignmentThatLostItsName() throws Exception {
        var result = build("""
                Example
                    ${name}    Evaluate    random.choice(['ExampleKeyword one'])    modules=random
                    Run Keyword    ${name}
                """, MAKER);
        var calls = size(result, "Example").getUnresolvedCalls();
        assertEquals(1, calls.size());
        assertEquals("dynamic_target", calls.get(0).getResolutionReason());
        assertEquals("unsupported_evaluate", calls.get(0).getDynamicOrigin());
        assertTrue(calls.get(0).getDynamicChain().contains("evaluate"));
    }

    @Test void listItemAssignmentUpdatesAliases() throws Exception {
        resolved(build("""
                Example
                    ${names}    Create List    Missing
                    ${alias}    Set Variable    ${names}
                    ${alias}[-1]=    Set Variable    ExampleKeyword two
                    Run Keyword    ${names}[0]
                """, COLLECTIONS_AND_STRING), "Example");
    }

    @Test void getFromListReturnsTheSelectedContainer() throws Exception {
        resolved(build("""
                Example
                    ${item}    Create Dictionary    name=ExampleKeyword two
                    ${names}    Create List    ${item}
                    ${picked}    Get From List    ${names}    -1
                    Run Keyword    ${picked}[name]
                """, COLLECTIONS_AND_STRING), "Example");
    }

    @Test void splitStringUsesWhitespaceByDefault() throws Exception {
        resolved(build("""
                Example
                    ${words}    Split String    one two
                    Run Keyword    ExampleKeyword ${words}[1]
                """, COLLECTIONS_AND_STRING), "Example");
    }

    @Test void splitStringHonorsMaximumSplits() throws Exception {
        resolved(build("""
                Example
                    ${words}    Split String    prefix:ExampleKeyword one    :    max_split=1
                    Run Keyword    ${words}[1]
                """, COLLECTIONS_AND_STRING), "Example");
    }

    @Test void getFromListAcceptsAnIndexedContainer() throws Exception {
        resolved(build("""
                Example
                    ${row}    Create List    ExampleKeyword two
                    ${table}    Create Dictionary    row=${row}
                    ${kw}    Get From List    ${table}[row]    0
                    Run Keyword    ${kw}
                """, COLLECTIONS_AND_STRING), "Example");
    }

    @Test void selectedListWritesReachTheOriginalList() throws Exception {
        resolved(build("""
                Example
                    ${row}    Create List    Missing
                    ${table}    Create List    ${row}
                    ${selected}    Get From List    ${table}    0
                    Set List Value    ${selected}    0    ExampleKeyword two
                    Run Keyword    ${row}[0]
                """, COLLECTIONS_AND_STRING), "Example");
    }

    @Test void runtimeListAssignmentRemainsDynamic() throws Exception {
        unknown(build("""
                Example
                    ${names}    Create List    ExampleKeyword two
                    ${runtime}    Get Time
                    ${names}[0]=    Set Variable    ${runtime}
                    Run Keyword    ${names}[0]
                """, COLLECTIONS_AND_STRING));
    }

    @Test void runtimeSplitLimitRemainsDynamic() throws Exception {
        unknown(build("""
                Example
                    ${limit}    Get Time
                    ${names}    Split String    one:two    :    ${limit}
                    Run Keyword    ${names}[0]
                """, COLLECTIONS_AND_STRING));
    }

    @Test void wrappedFileCheckPreservesTheCallersTarget() throws Exception {
        resolved(build("""
                Example
                    ${kw}    Set Variable    ExampleKeyword two
                    Check File Through Wrapper
                    Run Keyword    ${kw}
                """, "Check File Through Wrapper\n    Run Keyword And Ignore Error    OperatingSystem.File Should Exist    ${CURDIR}/suite.robot\n*** Settings ***\nLibrary    OperatingSystem\n"), "Example");
    }

    @Test void linkingBeforeATestContextHandlesALoopInAnEarlierKeyword() throws Exception {
        var result = build("""
                Example
                    Walk Items
                    ${name}    Set Variable    ExampleKeyword one
                    Run Keyword    ${name}
                """, """
                Walk Items
                    FOR    ${item}    IN    first    second
                        Log    ${item}
                    END
                """);
        resolved(result, "Example");
    }

    @Test void listDefaultsIndirectNamesAndBoundedBranchTargetsResolve() throws Exception {
        String variables = "*** Variables ***\n@{GROUP}    ExampleKeyword one    ExampleKeyword two\n";
        var result = build("List default\n    &{data}    Create Dictionary\n"
                + "    ${items}    Evaluate    $data.get('missing', [])\n"
                + "    IF    ${items} == @{EMPTY}\n        ${target}    Set Variable    ExampleKeyword one\n"
                + "    END\n    Run Keyword    ${target}\n"
                + "Indirect\n    ${selector}    Set Variable    GROUP\n"
                + "    FOR    ${target}    IN    @{${selector}}\n        Run Keyword    ${target}\n    END\n"
                + "Branch\n    IF    $flag\n        ${target}    Set Variable    ExampleKeyword one\n"
                + "    ELSE\n        ${target}    Set Variable    ExampleKeyword two\n    END\n    Run Keyword    ${target}\n"
                + "Short Circuit\n    IF    $flag or True\n        ${target}    Set Variable    ExampleKeyword two\n"
                + "    END\n    Run Keyword    ${target}\n"
                + "Guarded jump\n    FOR    ${target}    IN    @{GROUP}\n"
                + "        IF    $flag\n            CONTINUE\n        END\n"
                + "        Run Keyword    ${target}\n    END\n"
                + "Empty loop\n    ${target}    Set Variable    ExampleKeyword one\n    @{items}    Create List\n"
                + "    FOR    ${item}    IN    @{items}\n        Run Keyword    ${item}\n    END\n"
                + "    Run Keyword    ${target}\n", variables);
        for(String name : List.of("List default", "Indirect", "Branch", "Short Circuit", "Guarded jump", "Empty loop"))
            assertEquals(0, size(result, name).getUnresolvedCallCount(), name);
        var missing = build("Example\n    IF    $flag\n        ${target}    Set Variable    ExampleKeyword one\n"
                + "    ELSE\n        ${target}    Set Variable    Missing Target\n    END\n    Run Keyword    ${target}\n", variables);
        var calls = size(missing, "Example").getUnresolvedCalls();
        assertEquals(1, calls.size());
        assertEquals(List.of("Missing Target"), calls.get(0).getResolvedKeywords());
    }

    @Test void readOnlyBranchTracksBothConcreteDispatchTargets() throws Exception {
        String alternatives = "    ${flag}    Get Time\n    IF    $flag\n"
                + "        ${name}    Set Variable    ExampleKeyword one\n"
                + "    ELSE\n        ${name}    Set Variable    ExampleKeyword two\n    END\n";
        var result = build("Branch\n" + alternatives + "    Run Keyword    ${name}\n"
                + "Direct\n    ExampleKeyword one\n    ExampleKeyword two\n", MAKER);
        resolved(result, "Branch");
        var direct = size(result, "Direct");
        var branch = size(result, "Branch");
        assertEquals(direct.getInclusiveSloc() - direct.getTestSloc(), branch.getInclusiveSloc() - branch.getTestSloc());
        var missing = build("Branch\n" + alternatives.replace("ExampleKeyword two", "Missing Alternative")
                + "    Run Keyword    ${name}\n", MAKER);
        var calls = size(missing, "Branch").getUnresolvedCalls();
        assertEquals(1, calls.size());
        assertEquals("keyword_not_found", calls.get(0).getResolutionReason());
        assertEquals(List.of("Missing Alternative"), calls.get(0).getResolvedKeywords());
    }

    @Test void dictionaryDispatchWithAnUnknownKeyReportsTheFiniteTargets() throws Exception {
        Files.writeString(root.resolve("commands.yaml"), "commands:\n  a: [ExampleKeyword one]\n  b: [ExampleKeyword two]\n");
        var result = build("Example\n    Dispatch    ${runtime_key}\n",
                "Dispatch\n    [Arguments]    ${key}\n    ${entry}    Get From Dictionary    ${commands}    ${key}\n"
                + "    ${target}    Set Variable    ${entry}[0]\n    Run Keyword    ${target}\n"
                + "*** Settings ***\nLibrary    Collections\nVariables    commands.yaml\n");
        var calls = size(result, "Example").getUnresolvedCalls();
        assertEquals(1, calls.size());
        assertEquals("dynamic_data_driven", calls.get(0).getResolutionReason());
        assertEquals(List.of("ExampleKeyword one", "ExampleKeyword two"), calls.get(0).getResolvedKeywords());
    }

    @Test void indexedListExpansionPassesTheFirstItemAndTheTail() throws Exception {
        Files.writeString(root.resolve("commands.yaml"), "commands:\n  smoke: [Relay, ExampleKeyword one]\n");
        var result = build("Direct\n    Run Keyword    @{commands}[smoke]\n"
                + "Forwarded\n    Relay    @{commands}[smoke][1:]\n",
                "Relay\n    [Arguments]    ${name}\n    Run Keyword    ${name}\n"
                + "*** Settings ***\nVariables    commands.yaml\n");
        resolved(result, "Direct");
        resolved(result, "Forwarded");
    }

    @Test void nestedLoopsAndTryReplayWithoutErasingKnownDictionaryValues() throws Exception {
        String table = "*** Settings ***\nLibrary    Collections\nLibrary    String\n";
        var result = build("Nested\n    &{table}    Create Dictionary    a=ExampleKeyword one    b=ExampleKeyword two\n"
                + "    FOR    ${key}    IN    a    b\n"
                + "        ${name}    Get From Dictionary    ${table}    ${key}\n"
                + "        @{items}    Split String    x,y    ,\n"
                + "        TRY\n            FOR    ${item}    IN    @{items}\n"
                + "                ${flag}    Evaluate    '${item}' not in ['z']\n"
                + "                Run Keyword    ${name}\n            END\n"
                + "        EXCEPT    AS    ${err}\n            Fail    ${err}\n        END\n    END\n",
                MAKER + table);
        resolved(result, "Nested");
    }

    @Test void readOnlyConditionsKeepAgreementAndOpaqueExpressionsStillInvalidate() throws Exception {
        String start = "Example\n    ${name}    Set Variable    ExampleKeyword one\n";
        resolved(build(start + "    IF    $flag\n        Fail    stop\n    END\n"
                + "    ${choice}    Evaluate    'x' not in ['y']\n    Run Keyword    ${name}\n", MAKER), "Example");
        unknown(build(start + "    ${unused}    Evaluate    opaque($name)\n    Run Keyword    ${name}\n", MAKER));
        unknown(build(start + "    IF    $flag\n        ${name}    Get Time\n    END\n    Run Keyword    ${name}\n", MAKER));
    }

    @Test void runtimeResultsLeaveUnrelatedNamesAndTheirOwnAssignmentsDistinct() throws Exception {
        String settings = MAKER + "*** Settings ***\nLibrary    OperatingSystem\n";
        String known = "Example\n    ${name}    Set Variable    ExampleKeyword one\n";
        String query = "    Run Keyword And Ignore Error    Get Environment Variable    IKORA_ROUND12_VALUE    fallback\n";
        resolved(build(known + query + "    Run Keyword    ${name}\n", settings), "Example");
        unknown(build(known + "    ${name}    Get Environment Variable    IKORA_ROUND12_VALUE    fallback\n"
                + "    Run Keyword    ${name}\n", settings));
    }

    @Test void nestedCreatedCollectionsKeepAliasesAndExpandStringMethods() throws Exception {
        String settings = MAKER + "*** Settings ***\nLibrary    Collections\n";
        var data = build("Example\n    ${names}    Create List    x_ONE\n"
                + "    ${entry}    Create Dictionary    names=${names}\n    ${bag}    Create List    ${entry}\n"
                + "    Set List Value    ${names}    0    x_TWO\n"
                + "    FOR    ${name}    IN    @{bag}[0][names]\n"
                + "        Run Keyword    ExampleKeyword ${name.replace('x_', '')}\n    END\n"
                + "Expected\n    ExampleKeyword two\n", settings);
        resolved(data, "Example");
        var actual = size(data, "Example");
        var expected = size(data, "Expected");
        assertEquals(expected.getInclusiveSloc() - expected.getTestSloc(), actual.getInclusiveSloc() - actual.getTestSloc());
    }

    @Test void fileRemovalDoesNotRevalidateStaleJsonInACalledKeyword() throws Exception {
        Files.writeString(root.resolve("dispatch.json"), "{\"name\":\"ExampleKeyword one\"}");
        unknown(build("Example\n    Run Keyword And Ignore Error    Remove File    dispatch.json\n    Load Dispatch\n",
                "Load Dispatch\n    ${text}    Get File    dispatch.json\n"
                + "    ${data}    Evaluate    json.loads($text)\n    Run Keyword    ${data}[name]\n"
                + "*** Settings ***\nLibrary    OperatingSystem\n"));
    }

    @Test void knownKeyReplacementReindexesACommandTable() throws Exception {
        resolved(build("Example\n    &{table}    Create Dictionary    a_TOKEN=ExampleKeyword one\n"
                + "    ${commands}    Evaluate    {k.replace('TOKEN', 'today'): v for k, v in $table.items()}\n"
                + "    Run Keyword    ${commands}[a_today]\n", MAKER), "Example");
    }

    @Test void boundedLoopsResolveEachIterationAndPreserveOrder() throws Exception {
        String settings = "*** Settings ***\nLibrary    Collections\n*** Variables ***\n"
                + "@{SUITE_LIST}    ExampleKeyword one    ExampleKeyword two\n";
        BuildResult result = build("Literal\n    FOR    ${name}    IN    ExampleKeyword one    ExampleKeyword two\n"
                + "        Run Keyword    ${name}\n    END\n"
                + "Created\n    @{names}    Create List    ExampleKeyword one    ExampleKeyword two\n"
                + "    FOR    ${index}    ${name}    IN ENUMERATE    @{names}\n        Dispatch    ${name}\n    END\n"
                + "Suite List\n    Run All    @{SUITE_LIST}\n"
                + "Zip\n    ${other}    Create List    a    b\n"
                + "    FOR    ${name}    ${skip}    IN ZIP    ${SUITE_LIST}    ${other}\n"
                + "        Run Keyword    ${name}\n    END\n"
                + "Dictionary Items\n    &{map}    Create Dictionary    a=ExampleKeyword one    b=ExampleKeyword two\n"
                + "    FOR    ${key}    ${name}    IN    &{map}\n        Run Keyword    ${name}\n    END\n"
                + "Dictionary Keys\n    &{map}    Create Dictionary    a=ExampleKeyword one    b=ExampleKeyword two\n"
                + "    ${keys}    Get Dictionary Keys    ${map}\n    FOR    ${key}    IN    @{keys}\n"
                + "        ${name}    Get From Dictionary    ${map}    ${key}\n        Run Keyword    ${name}\n    END\n"
                + "Direct Calls\n    ExampleKeyword one\n    ExampleKeyword two\n"
                + "Range\n    FOR    ${index}    IN RANGE    2\n        Run Keyword    Missing ${index}\n    END\n"
                + "Carried\n    ${name}    Set Variable    ExampleKeyword one\n    FOR    ${item}    IN    a    b\n"
                + "        Run Keyword    ${name}\n        ${name}    Set Variable    Missing Next\n    END\n",
                "Dispatch\n    [Arguments]    ${target}\n    Run Keyword    ${target}\n"
                + "Run All\n    [Arguments]    @{names}\n    FOR    ${name}    IN    @{names}\n"
                + "        Run Keyword And Return Status    ${name}\n    END\n" + settings);
        for(String name : List.of("Literal", "Created", "Suite List", "Zip", "Dictionary Items", "Dictionary Keys"))
            assertEquals(0, size(result, name).getUnresolvedCallCount(), name);
        var direct = size(result, "Direct Calls");
        var loop = size(result, "Literal");
        assertEquals(direct.getInclusiveSloc() - direct.getTestSloc(), loop.getInclusiveSloc() - loop.getTestSloc());
        for(var expected : Map.of("Range", List.of("Missing 0", "Missing 1"), "Carried", List.of("Missing Next")).entrySet()) {
            var unknowns = size(result, expected.getKey()).getUnresolvedCalls();
            assertEquals(1, unknowns.size(), expected.getKey());
            assertEquals("keyword_not_found", unknowns.get(0).getResolutionReason());
            assertEquals(expected.getValue(), unknowns.get(0).getResolvedKeywords());
        }
    }

    @Test void dataFileCollectionsFlowThroughGettersWrappersAndLoops() throws Exception {
        Files.writeString(root.resolve("plan.yaml"), """
                COMMANDS:
                  cmd-a: [ExampleKeyword one]
                  cmd-b: [ExampleKeyword two]
                  cmd-c: [Missing Old Name]
                PLAN:
                  login:
                    - keyword: ExampleKeyword one
                    - keyword: ExampleKeyword two
                """);
        BuildResult result = build("Commands\n    Command    cmd-a\n    Command    cmd-b\n"
                + "Nested Alias\n    ${items}    Get From Dictionary    ${COMMANDS}    cmd-c\n"
                + "    Set List Value    ${items}    0    ExampleKeyword one\n    Run Keyword    ${COMMANDS}[cmd-c][0]\n"
                + "Plan\n    Execute Steps    ${PLAN}[login]\n"
                + "Direct\n    ${steps}    Set Variable    ${PLAN}[login]\n"
                + "    FOR    ${step}    IN    @{steps}\n        Run Keyword    ${step}[keyword]\n    END\n",
                "Command\n    [Arguments]    ${command}\n    ${parts}    Get From Dictionary    ${COMMANDS}    ${command}\n"
                + "    ${name}    Set Variable    ${parts}[0]\n    ${args}    Evaluate    $parts[1:]\n"
                + "    Run Keyword    ${name}    @{args}\n"
                + "Execute Steps\n    [Arguments]    ${steps}\n    FOR    ${index}    ${step}    IN ENUMERATE    @{steps}\n"
                + "        ${name}    Evaluate    $step.get('keyword', '')\n        Run Keyword    ${name}\n    END\n"
                + "*** Settings ***\nLibrary    Collections\nVariables    plan.yaml\n");
        for(String name : List.of("Commands", "Nested Alias", "Plan", "Direct")) resolved(result, name);
    }

    @Test void unknownLoopsAndPythonExpressionsStayDynamic() throws Exception {
        unknown(build("Example\n    FOR    ${name}    IN    @{unknown}\n        Run Keyword    ${name}\n    END\n", MAKER));
        unknown(build("Example\n    FOR    ${index}    IN RANGE    100\n        Run Keyword    Missing ${index}\n    END\n", MAKER));
        unknown(build("Example\n    ${name}    Evaluate    random.choice(['ExampleKeyword one'])    modules=random\n"
                + "    Run Keyword    ${name}\n", MAKER));
    }

    @Test void knownWriteToAFutureYamlLoopItemReportsItsMissingTarget() throws Exception {
        Files.writeString(root.resolve("plan.yaml"), """
                PLAN:
                  - keyword: ExampleKeyword one
                  - keyword: ExampleKeyword two
                """);
        var result = build("Example\n    FOR    ${step}    IN    @{PLAN}\n"
                + "        Run Keyword    ${step}[keyword]\n"
                + "        Set To Dictionary    ${PLAN}[1]    keyword=Changed\n    END\n",
                MAKER + "*** Settings ***\nLibrary    Collections\nVariables    plan.yaml\n");
        var calls = size(result, "Example").getUnresolvedCalls();
        assertEquals(1, calls.size());
        assertEquals("keyword_not_found", calls.get(0).getResolutionReason());
        assertEquals(List.of("Changed"), calls.get(0).getResolvedKeywords());
    }

    @Test void knownBranchesAndScopeSettersSelectTheActualTarget() throws Exception {
        BuildResult result = build("Branch\n    IF    ${FLAG}\n        ${name}    Set Variable    ExampleKeyword one\n"
                + "    ELSE\n        ${name}    Set Variable    Missing Else Target\n    END\n    Run Keyword    ${name}\n"
                + "Conditional Keyword\n    ${name}    Set Variable If    ${FLAG}    ExampleKeyword one    Missing Else Target\n"
                + "    Run Keyword    ${name}\n"
                + "Test Setter\n    Set Test Variable    ${local_name}    ExampleKeyword one\n    Run Keyword    ${local_name}\n"
                + "Local Setter\n    Set Local Variable    $local_name    ExampleKeyword one\n    Run Keyword    ${local_name}\n"
                + "Suite Setter\n    Set Suite Variable    ${override}    ExampleKeyword two\n    Run Keyword    ${override}\n"
                + "Global Setter\n    Set Global Variable    $local_name    ExampleKeyword one\n    Run Keyword    ${local_name}\n"
                + "Setup Value\n    Run Keyword    ${setup_name}\n",
                "Init Names\n    Set Suite Variable    $setup_name    ExampleKeyword one\n"
                + "*** Variables ***\n${FLAG}    ${True}\n${override}    Missing Table Target\n");
        for(String name : List.of("Branch", "Conditional Keyword", "Test Setter", "Local Setter", "Suite Setter", "Global Setter"))
            assertEquals(0, size(result, name).getUnresolvedCallCount(), name);
        Path suite = root.resolve("suite.robot");
        Files.writeString(suite, Files.readString(suite).replace("*** Settings ***\n", "*** Settings ***\nSuite Setup    Init Names\n"));
        BuildResult withSetup = Builder.build(root.toFile(), new BuildConfiguration(), true);
        assertEquals(0, size(withSetup, "Setup Value").getUnresolvedCallCount());
    }

    @Test void knownStringExpressionsSelectTargetsWithoutPythonExecution() throws Exception {
        BuildResult result = build("Reference\n    ${base}    Set Variable    ExampleKeyword\n"
                + "    ${name}    Evaluate    $base + ' one'\n    Run Keyword    ${name}\n"
                + "Concatenate\n    ${name}    Evaluate    'ExampleKeyword ' + 'two'\n    Run Keyword    ${name}\n"
                + "Ternary\n    ${name}    Evaluate    'Missing Name' if False else 'ExampleKeyword one'\n    Run Keyword    ${name}\n"
                + "Replace\n    ${name}    Replace String    ExampleKeyword unknown    unknown    two\n    Run Keyword    ${name}\n",
                MAKER + "*** Settings ***\nLibrary    String\n");
        for(String name : List.of("Reference", "Concatenate", "Ternary", "Replace")) resolved(result, name);
    }

    @Test void dictionaryComprehensionsSelectTheExactCommandAndKeepLaterOverrides() throws Exception {
        Files.writeString(root.resolve("commands.yaml"), """
                BASE:
                  smoke: [Old Missing Target]
                  other: [ExampleKeyword one]
                OVERRIDES:
                  smoke: [ExampleKeyword two]
                TABLES:
                  - smoke: [Old Missing Target]
                  - smoke: [ExampleKeyword two]
                """);
        String helpers = "*** Settings ***\nLibrary    Collections\nVariables    commands.yaml\n";
        String lookup = "    ${key}    Set Variable    smoke\n    ${parts}    Get From Dictionary    ${map}    ${key}\n"
                + "    ${name}    Set Variable    ${parts}[0]\n    Run Keyword    ${name}\n";
        BuildResult result = build("Tuple\n    ${map}    Evaluate    {k: v for d in ($BASE, $OVERRIDES) for k, v in d.items()}\n" + lookup
                + "List\n    ${map}    Evaluate    {k: v for d in $TABLES for k, v in d.items()}\n" + lookup
                + "Interpolation\n    ${map}    Evaluate    {k: v for d in [${BASE}, ${OVERRIDES}] for k, v in d.items()}\n" + lookup
                + "Copy\n    ${map}    Evaluate    {k: v for k,v in ${OVERRIDES}.items()}\n"
                + "    ${parts}    Get From Dictionary    ${map}    smoke\n"
                + "    Set List Value    ${parts}    0    New Missing Target\n    Run Keyword    ${OVERRIDES}[smoke][0]\n", helpers);
        for(String name : List.of("Tuple", "List", "Interpolation", "Copy")) resolved(result, name);
        for(String expression : List.of("{k: v for d in ($BASE, $UNKNOWN) for k,v in d.items()}",
                "{k: v for k,v in $OVERRIDES.items() if runtime(k)}",
                "{k: rewrite(v) for k,v in $OVERRIDES.items()}",
                "{k: v for d in ($OVERRIDES) for k,v in d.items()}"))
            unknown(build("Example\n    ${map}    Evaluate    " + expression + "\n" + lookup, helpers));
    }

    @Test void robotEvaluateFixtureFormsCanFeedDispatch() throws Exception {
        // Adapted from Robot Framework atest/testdata/standard_libraries/builtin/evaluate.robot.
        BuildResult result = build("Example\n    ${world}    Evaluate    [item for item in $HELLO]\n"
                + "    ${foo}    Set Variable    value\n    ${flag}    Evaluate    $FOO == 'value'\n"
                + "    ${name}    Set Variable If    ${flag}    ${world}[0]    Missing Target\n"
                + "    Run Keyword    ${name}\n", "*** Variables ***\n@{HELLO}    ExampleKeyword one    world\n");
        resolved(result, "Example");
    }

    @Test void dataDrivenExecutorKeepsNamedDispatchValuesAcrossIterations() throws Exception {
        Files.writeString(root.resolve("named.yaml"), """
                PLAN:
                  - keyword: Relay
                    args: {target: ExampleKeyword one}
                  - keyword: Relay
                    args: {target: ExampleKeyword two}
                """);
        String steps = "Example\n    FOR    ${step}    IN    @{PLAN}\n"
                + "        ${name}    Evaluate    $step.get('keyword', '')\n"
                + "        ${args}    Evaluate    $step.get('args', {})\n"
                + "        Run Keyword    ${name}    &{args}\n    END\n";
        String helper = "Relay\n    [Arguments]    ${target}\n    Run Keyword    ${target}\n"
                + "*** Settings ***\nVariables    named.yaml\n";
        resolved(build(steps, helper), "Example");
        unknown(build("Example\n    Run Keyword    Relay    &{unknown}\n", helper));
    }

    @Test void roundNineUnpackingAndEmptyArgumentDefaultsResolveCombinedDispatch() throws Exception {
        Files.writeString(root.resolve("tables.yaml"), """
                BASE:
                  start: [Old Missing Target]
                OVERRIDES:
                  start: [ExampleKeyword one]
                  stop: [ExampleKeyword two]
                PLAN:
                  login:
                    - keyword: Target With Arguments
                      args: {x: 1}
                    - keyword: ExampleKeyword two
                  logout:
                    - keyword: ExampleKeyword two
                """);
        String settings = "*** Settings ***\nLibrary    Collections\nVariables    tables.yaml\n";
        String commands = "Command\n    [Arguments]    ${command}\n"
                + "    ${all}    Evaluate    {**$BASE, **$OVERRIDES}\n"
                + "    ${parts}    Get From Dictionary    ${all}    ${command}\n"
                + "    ${name}    Set Variable    ${parts}[0]\n    ${args}    Evaluate    $parts[1:]\n"
                + "    Run Keyword    ${name}    @{args}\n";
        String steps = "Execute\n    [Arguments]    ${steps}\n    FOR    ${i}    ${step}    IN ENUMERATE    @{steps}\n"
                + "        ${name}    Evaluate    $step.get('keyword', '')\n"
                + "        ${args}    Evaluate    $step.get('args', {})\n"
                + "        Run Keyword    ${name}    &{args}\n    END\n";
        BuildResult result = build("Start\n    Command    start\nStop\n    Command    stop\n"
                + "Commands In Loop\n    FOR    ${command}    IN    start    stop\n        Command    ${command}\n    END\n"
                + "Login Plan\n    Execute    ${PLAN}[login]\nLogout Plan\n    Execute    ${PLAN}[logout]\n"
                + "Direct Loop\n    FOR    ${step}    IN    @{PLAN}[login]\n        Run Keyword    ${step}[keyword]\n    END\n",
                commands + steps + "Target With Arguments\n    [Arguments]    ${x}=\n    No Operation\n" + settings);
        for(String name : List.of("Start", "Stop", "Commands In Loop", "Login Plan", "Logout Plan", "Direct Loop"))
            assertEquals(0, size(result, name).getUnresolvedCallCount(), name);
        for(String expression : List.of("{**$BASE, **$unknown}", "{**$BASE, 'start': runtime()}"))
            unknown(build("Example\n    ${all}    Evaluate    " + expression
                    + "\n    Run Keyword    ${all}[start][0]\n", MAKER + settings));
    }

    @Test void robotVariableScopesFixtureSupportsPromotionAndNestedSetters() throws Exception {
        // Adapted from Robot Framework atest/testdata/variables/variable_scopes.robot.
        String tests = "Example\n    ${test}    Set Variable    ExampleKeyword one\n"
                + "    Set Test Variable    $test\n    Observe Test Scope\n    Update Test Scope\n"
                + "    Run Keyword    ${test}\n    Run Keyword    ${kw}\n";
        String helpers = "Observe Test Scope\n    Run Keyword    ${test}\n"
                + "Update Test Scope\n    Set Test Variable    $test    ExampleKeyword two\n"
                + "    Set Task Variable    $kw    ExampleKeyword one\n";
        resolved(build(tests, helpers), "Example");
        for(String setter : List.of("Set Suite Variable", "Set Global Variable", "Set Local Variable", "Set Test Variable", "Set Task Variable")) {
            String body = "Example\n    ${name}    Set Variable    ExampleKeyword one\n    " + setter + "    $name\n";
            if(setter.equals("Set Local Variable")) {
                resolved(build(body + "    Run Keyword    ${name}\n", MAKER), "Example");
                unknown(build(body + "    Observe\n", "Observe\n    Run Keyword    ${name}\n"));
            } else resolved(build(body + "    Observe\n", "Observe\n    Run Keyword    ${name}\n"), "Example");
        }
    }

    @Test void knownCounterDoesNotLoseTheNameInRecursiveDispatch() throws Exception {
        BuildResult result = build("Example\n    Recurse    2    ExampleKeyword one\n",
                "Recurse\n    [Arguments]    ${count}    ${name}\n    Run Keyword    ${name}\n"
                + "    IF    ${count} > 0\n        ${next}    Evaluate    ${count} - 1\n"
                + "        Recurse    ${next}    ${name}\n"
                + "    ELSE\n        Run Keyword    ${name}\n    END\n");
        assertTimeoutPreemptively(java.time.Duration.ofSeconds(5), () -> resolved(result, "Example"));
    }

    @Test void returnedValuesAreBoundSeparatelyForEachInvocation() throws Exception {
        BuildResult result = build("First\n    ${name}    Make Name    one\n    Run Keyword    ${name}\n"
                + "Second\n    ${name}    Make Name    suffix=two\n    Run Keyword    ${name}\n"
                + "Default\n    ${name}    Make Name\n    Run Keyword    ${name}\n", MAKER);
        for(String name : List.of("First", "Second", "Default")) resolved(result, name);
    }

    @Test void suiteResourceSiblingAndTransitiveReturnHelpersResolve() throws Exception {
        for(String location : List.of("suite", "resource", "sibling", "transitive")) {
            BuildResult result = build("Example\n    Dispatch\n", "Dispatch\n    ${name}    Make Name    one\n    Run Keyword    ${name}\n");
            Path file = root.resolve(location.equals("suite") ? "suite.robot" : location.equals("resource") ? "helpers.resource" : "targets.resource");
            if(location.equals("transitive")) {
                Files.writeString(root.resolve("maker.resource"), "*** Keywords ***\n" + MAKER);
                Files.writeString(file, "\n*** Settings ***\nResource    maker.resource\n", StandardOpenOption.APPEND);
            } else Files.writeString(file, "\n*** Keywords ***\n" + MAKER, StandardOpenOption.APPEND);
            result = Builder.build(root.toFile(), new BuildConfiguration(), true);
            resolved(result, "Example");
            Files.deleteIfExists(root.resolve("maker.resource"));
        }
    }

    @Test void nestedReturnsAndLegacyReturnSettingsResolve() throws Exception {
        for(String statement : List.of("RETURN", "[Return]")) {
            BuildResult result = build("Example\n    ${name}    Relay    one\n    Run Keyword    ${name}\n", MAKER
                    + "Relay\n    [Arguments]    ${value}\n    ${name}    Make Name    ${value}\n    " + statement + "    ${name}\n");
            resolved(result, "Example");
        }
    }

    @Test void returnedLocalVarAndSiblingConstantsResolve() throws Exception {
        resolved(build("Example\n    ${name}    Make Name    one\n    Run Keyword    ${name}\n",
                "Make Name\n    [Arguments]    ${suffix}\n    VAR    ${name}    ${PREFIX}    ${suffix}\n    RETURN    ${name}\n"), "Example");
    }

    @Test void runKeywordTransparentlyReturnsTheSelectedHelpersValue() throws Exception {
        resolved(build("Example\n    ${maker}    Set Variable    Make Name\n    ${name}    Run Keyword    ${maker}    one\n"
                + "    Run Keyword    ${name}\n", MAKER), "Example");
    }

    @Test void knownWrapperTargetsSurviveForwardedVariadicArguments() throws Exception {
        BuildResult result = build("First\n    Relay    Target One    option\nSecond\n    Relay    Target Two    other\n",
                "Relay\n    [Arguments]    ${keyword}    @{args}\n    Dispatch    ${keyword}    @{args}\n"
                + "Dispatch\n    [Arguments]    ${keyword}    @{args}\n    Run Keyword    ${keyword}    @{args}\n"
                + "Target One\n    [Arguments]    @{args}\n    No Operation\n"
                + "Target Two\n    [Arguments]    @{args}\n    Log    Ready\n");
        resolved(result, "First");
        resolved(result, "Second");
    }

    @Test void knownListExpansionCanSupplyFixedParameters() throws Exception {
        resolved(build("Example\n    Relay    Target\n",
                "Relay\n    [Arguments]    @{args}\n    Dispatch    @{args}\n"
                + "Dispatch\n    [Arguments]    ${keyword}    @{args}\n    Run Keyword    ${keyword}\n"
                + "Target\n    No Operation\n"), "Example");
    }

    @Test void firstVariadicItemResolvesThroughWholeListForwardingAndIndexing() throws Exception {
        BuildResult result = build("First\n    Relay    Target One    yes\nSecond\n    Relay    Target Two    yes\n"
                        + "Indexed\n    Select First    unused    Target Two    yes\n",
                "Relay\n    [Arguments]    @{args}\n    Dispatch    @{args}\n"
                + "Dispatch\n    [Arguments]    @{args}\n    Run Keyword    @{args}\n"
                + "Select First\n    [Arguments]    ${fixed}    @{rest}\n    ${name}    Set Variable    ${rest}[0]\n"
                + "    Run Keyword And Return Status    ${name}    @{rest}[1:]\n"
                + "Target One\n    [Arguments]    ${value}\n    Should Be Equal    ${value}    yes\n"
                + "Target Two\n    [Arguments]    ${value}\n    Should Be Equal    ${value}    yes\n");
        for(String name : List.of("First", "Second", "Indexed")) resolved(result, name);
        assertEquals(11, size(result, "First").getInclusiveSloc());
        assertEquals(11, size(result, "Second").getInclusiveSloc());
    }

    @Test void firstItemFromStaticRobotAndImportedListsResolves() throws Exception {
        Files.writeString(root.resolve("choices.yaml"), "TARGET: [ExampleKeyword two]\n");
        resolved(build("Example\n    Run Keyword    @{list}\n    Run Keyword And Return Status    @{target}\n",
                "Unused\n    No Operation\n*** Variables ***\n@{list}    ExampleKeyword one\n"
                + "*** Settings ***\nVariables    choices.yaml\n"), "Example");
    }

    @Test void unknownEmptyAndReassignedVariadicHeadsStayUnresolved() throws Exception {
        String dispatch = "Dispatch\n    [Arguments]    @{args}\n    Run Keyword    @{args}\n";
        unknown(build("Example\n    ${name}    Get Time\n    Dispatch    ${name}\n", dispatch));
        unknown(build("Example\n    Dispatch\n", dispatch + "*** Variables ***\n@{args}    ExampleKeyword one\n"));
        unknown(build("Example\n    Dispatch    ExampleKeyword one\n",
                "Dispatch\n    [Arguments]    @{args}\n    ${runtime}    Get Time\n    VAR    @{args}    ${runtime}\n    Run Keyword    @{args}\n"));
        resolved(build("Example\n    Dispatch    Missing Name\n",
                MAKER + "Dispatch\n    [Arguments]    @{args}\n    VAR    @{args}    ExampleKeyword one\n    Run Keyword    @{args}\n"), "Example");
    }

    @Test void dispatchBindsForwardedTailAndPreservesDefaultOnlyWhenOmitted() throws Exception {
        String dispatch = "Dispatch\n    [Arguments]    @{args}\n    Run Keyword    @{args}\n"
                + "Select\n    [Arguments]    ${target}=ExampleKeyword one\n    Run Keyword    ${target}\n";
        BuildResult result = build("Provided\n    Dispatch    Select    ExampleKeyword two\n"
                + "Default\n    Dispatch    Select\n"
                + "Missing\n    Dispatch    Select    Missing Keyword\n", dispatch);
        resolved(result, "Provided");
        resolved(result, "Default");
        assertEquals(List.of("Missing Keyword"), size(result, "Missing").getUnresolvedCalls().get(0).getResolvedKeywords());
        unknown(build("Example\n    ${target}    Get Time\n    Dispatch    Select    ${target}\n", dispatch));
    }

    @Test void explicitSliceAndImportedListsPreserveLaterItems() throws Exception {
        Files.writeString(root.resolve("choices.yaml"), "CALL: [Select, ignored, ExampleKeyword two]\n");
        String select = "Select\n    [Arguments]    @{args}\n    Run Keyword    ${args}[1]\n";
        BuildResult result = build("Imported\n    Run Keyword    @{call}\n"
                + "Sliced\n    Dispatch    Select    ignored    ExampleKeyword one\n"
                + "Partial\n    ${unknown}    Get Time\n    Dispatch    Select    ${unknown}    ExampleKeyword one\n"
                + "Last\n    Select Last    ignored    ExampleKeyword one\n",
                "Dispatch\n    [Arguments]    @{args}\n    Run Keyword    ${args}[0]    @{args}[1:]\n"
                + select + "Select Last\n    [Arguments]    @{args}\n    Run Keyword    ${args}[-1]\n"
                + "*** Settings ***\nVariables    choices.yaml\n");
        resolved(result, "Imported");
        resolved(result, "Sliced");
        resolved(result, "Partial");
        resolved(result, "Last");
        unknown(build("Example\n    Select    ignored    ExampleKeyword one\n",
                "Select\n    [Arguments]    @{args}\n    Run Keyword    ${args}[]\n2\n    No Operation\n"));
    }

    @Test void listItemsContainingEqualsStayPositional() throws Exception {
        BuildResult result = build("Example\n    Dispatch    Select    target=Literal\n",
                "Dispatch\n    [Arguments]    @{args}\n    Run Keyword    @{args}\n"
                + "Select\n    [Arguments]    ${target}\n    Run Keyword    ${target}\n"
                + "target=Literal\n    No Operation\n");
        resolved(result, "Example");
    }

    @Test void dictionaryLookupBeforeTryResolvesWithAnImportedMapPassedThroughAWrapper() throws Exception {
        Files.writeString(root.resolve("keywords.yaml"), "keywords:\n  alpha: ExampleKeyword one\n");
        BuildResult result = build("Known\n    Dispatch    ${keywords}    alpha\n"
                + "Default\n    Dispatch    ${keywords}    missing\n",
                "Dispatch\n    [Arguments]    ${table}    ${key}\n"
                + "    ${name}    Collections.Get From Dictionary    ${table}    key=${key}    default=ExampleKeyword two\n"
                + "    TRY\n        Run Keyword    ${name}\n    FINALLY\n        No Operation\n    END\n"
                + "*** Settings ***\nLibrary    Collections\nVariables    keywords.yaml\n");
        resolved(result, "Known");
        resolved(result, "Default");
    }

    @Test void localAndDeclaredDictionariesResolveInsideTheTryBody() throws Exception {
        String settings = "*** Settings ***\nLibrary    Collections\n*** Variables ***\n&{declared}    alpha=ExampleKeyword one\n";
        BuildResult result = build("Declared\n    TRY\n"
                + "        ${name}    Get From Dictionary    ${declared}    alpha\n"
                + "        Run Keyword    ${name}\n    FINALLY\n        No Operation\n    END\n"
                + "Created\n    &{lookup}    Create Dictionary    alpha    ExampleKeyword one    beta=ExampleKeyword two\n"
                + "    ${alias}    Set Variable    ${lookup}\n"
                + "    ${name}    Get From Dictionary    ${alias}    beta\n    Run Keyword    ${name}\n"
                + "Local\n    VAR    &{lookup}    alpha=ExampleKeyword one\n"
                + "    ${name}    Get From Dictionary    ${lookup}    alpha\n"
                + "    TRY\n        ${name}    Set Variable    ExampleKeyword two\n"
                + "        Run Keyword    ${name}\n    FINALLY\n        No Operation\n    END\n",
                "Unused\n    No Operation\n" + settings);
        for(String name : List.of("Declared", "Created", "Local")) resolved(result, name);
    }

    @Test void dictionaryMutationAndAnUnknownKeyRemainDynamic() throws Exception {
        String settings = "Unused\n    No Operation\n*** Settings ***\nLibrary    Collections\n"
                + "*** Variables ***\n&{lookup}    known=ExampleKeyword one\n";
        unknown(build("Example\n    ${key}    Get Time\n    ${name}    Get From Dictionary    ${lookup}    ${key}\n"
                + "    TRY\n        Run Keyword    ${name}\n    FINALLY\n        No Operation\n    END\n", settings));
        unknown(build("Example\n    ${target}    Get Time\n    Set To Dictionary    ${lookup}    known=${target}\n"
                + "    ${name}    Get From Dictionary    ${lookup}    known\n    Run Keyword    ${name}\n", settings));
        unknown(build("Example\n    ${alias}    Set Variable    ${lookup}\n    ${target}    Get Time\n"
                + "    ${alias}[known]=    Set Variable    ${target}\n"
                + "    ${name}    Get From Dictionary    ${lookup}    known\n    Run Keyword    ${name}\n", settings));
    }

    @Test void setToDictionaryTracksKnownEntriesAcrossAliasesAndTry() throws Exception {
        BuildResult result = build("Example\n"
                + "    ${keywords}    Create Dictionary    smoke=Obsolete Target\n"
                + "    ${unrelated}    Create Dictionary    smoke=Obsolete Target\n"
                + "    ${alias}    Set Variable    ${keywords}\n"
                + "    ${key}    Set Variable    smoke\n"
                + "    ${new}    Set Variable    ExampleKeyword one\n"
                + "    Collections.Set To Dictionary    ${alias}    ${key}    ${new}    second=ExampleKeyword two\n"
                + "    ${name}    Get From Dictionary    ${keywords}    ${key}\n"
                + "    TRY\n        Run Keyword    ${name}\n        Relay    ${alias}\n"
                + "        Run Keyword    ${unrelated}[smoke]\n    FINALLY\n        No Operation\n    END\n",
                "Relay\n    [Arguments]    ${table}\n    ${name}    Get From Dictionary    ${table}    second\n"
                + "    Run Keyword    ${name}\n*** Settings ***\nLibrary    Collections\n");
        var calls = size(result, "Example").getUnresolvedCalls();
        assertEquals(1, calls.size());
        assertEquals(List.of("Obsolete Target"), calls.get(0).getResolvedKeywords());
    }

    @Test void writesToDeclaredAndImportedDictionariesAreVisibleThroughAllStaticReads() throws Exception {
        Files.writeString(root.resolve("names.yaml"), "names:\n  nested:\n    target: Obsolete Target\n");
        BuildResult result = build("Example\n    ${alias}    Set Variable    ${declared}\n"
                + "    Set To Dictionary    dictionary=${alias}    target=ExampleKeyword one\n"
                + "    Run Keyword    ${declared}[target]\n"
                + "    Set To Dictionary    ${names.nested}    target=ExampleKeyword two\n"
                + "    Run Keyword    ${names.nested.target}\n    Run Keyword    ${names}[nested][target]\n",
                "Unused\n    No Operation\n*** Settings ***\nLibrary    Collections\nVariables    names.yaml\n"
                + "*** Variables ***\n&{declared}    target=Obsolete Target\n");
        resolved(result, "Example");
        unknown(build("Example\n    Set To Dictionary    ${declared}    target=ExampleKeyword two\n    Read Global\n",
                "Read Global\n    Run Keyword    ${declared}[target]\n*** Settings ***\nLibrary    Collections\n"
                + "*** Variables ***\n&{declared}    target=ExampleKeyword one\n"));
    }

    @Test void dictionaryAssignmentCopiesRatherThanAliasesTheOriginal() throws Exception {
        BuildResult result = build("Example\n    ${original}    Create Dictionary    target=Obsolete Target\n"
                + "    &{copy}    Set Variable    ${original}\n"
                + "    Set To Dictionary    ${copy}    target=ExampleKeyword one\n"
                + "    Run Keyword    ${copy}[target]\n    Run Keyword    ${original}[target]\n",
                "Unused\n    No Operation\n*** Settings ***\nLibrary    Collections\n");
        var calls = size(result, "Example").getUnresolvedCalls();
        assertEquals(1, calls.size());
        assertEquals(List.of("Obsolete Target"), calls.get(0).getResolvedKeywords());
    }

    @Test void getFromListUsesKnownIndicesAndListAliases() throws Exception {
        Files.writeString(root.resolve("choices.yaml"), "names: [Missing Name, ExampleKeyword two]\nindex: 1\n");
        BuildResult result = build("Imported\n    ${name}    Collections.Get From List    list_=${names}    index=${index}\n"
                + "    Run Keyword    ${name}\n"
                + "Created\n    ${items}    Create List    Missing Name    ExampleKeyword one\n"
                + "    ${alias}    Set Variable    ${items}\n    ${name}    Get From List    ${alias}    ${-1}\n"
                + "    Run Keyword    ${name}\n"
                + "Local\n    VAR    @{items}    Missing Name    ExampleKeyword two\n"
                + "    ${name}    Get From List    ${items}    1\n    Run Keyword    ${name}\n"
                + "Partial\n    ${runtime}    Get Time\n    ${items}    Create List    ${runtime}    ExampleKeyword one\n"
                + "    ${name}    Get From List    ${items}    1\n    Run Keyword    ${name}\n",
                MAKER + "*** Settings ***\nLibrary    Collections\nVariables    choices.yaml\n");
        for(String name : List.of("Imported", "Created", "Local", "Partial")) resolved(result, name);
        for(String index : List.of("9", "${unknown}"))
            unknown(build("Example\n    ${name}    Get From List    ${names}    " + index + "\n    Run Keyword    ${name}\n",
                    MAKER + "*** Settings ***\nLibrary    Collections\nVariables    choices.yaml\n"));
    }

    @Test void collectionsUpdatesReachListAliasesAndListReads() throws Exception {
        Files.writeString(root.resolve("lists.yaml"), "names: [Missing Name]\n");
        String settings = MAKER + "*** Settings ***\nLibrary    Collections\nVariables    lists.yaml\n";
        BuildResult result = build("Append\n    ${items}    Create List    Missing Name\n"
                + "    ${alias}    Set Variable    ${items}\n"
                + "    Collections.Append To List    ${alias}    Other Missing Name    ExampleKeyword one\n"
                + "    ${name}    Get From List    ${items}    -1\n    Run Keyword    ${name}\n"
                + "Replace\n    VAR    @{items}    Missing Name\n    ${alias}    Set Variable    ${items}\n"
                + "    ${index}    Set Variable    -1\n    ${ignored}    Set List Value    ${alias}    ${index}    ExampleKeyword two\n"
                + "    ${name}    Get From List    ${items}    0\n    Run Keyword    ${name}\n"
                + "Imported\n    ${alias}    Set Variable    ${names}\n"
                + "    Append To List    ${alias}    ExampleKeyword one\n    Run Keyword    ${names}[1]\n"
                + "    ${name}    Get From List    ${names}    ${-1}\n    Run Keyword    ${name}\n"
                + "Copied\n    ${items}    Create List    ExampleKeyword one\n"
                + "    @{copy}    Set Variable    ${items}\n    Set List Value    ${copy}    0    Missing Name\n"
                + "    ${name}    Get From List    ${items}    0\n    Run Keyword    ${name}\n", settings);
        for(String name : List.of("Append", "Replace", "Imported", "Copied")) resolved(result, name);
    }

    @Test void unknownListWritesNeverReuseTheOldItem() throws Exception {
        String settings = MAKER + "*** Settings ***\nLibrary    Collections\n";
        String start = "Example\n    ${items}    Create List    ExampleKeyword one\n    ${runtime}    Get Time\n";
        for(String write : List.of("Set List Value    ${items}    ${runtime}    ExampleKeyword two",
                "Set List Value    ${items}    0    ${runtime}", "Append To List    ${items}    ${runtime}"))
            unknown(build(start + "    " + write
                    + "\n    ${name}    Get From List    ${items}    -1\n    Run Keyword    ${name}\n", settings));
        resolved(build(start + "    Append To List    ${items}    ${runtime}\n"
                + "    ${name}    Get From List    ${items}    0\n    Run Keyword    ${name}\n", settings), "Example");
    }

    @Test void dispatchUsesAnUpdatedListImportedFromJsonByAResource() throws Exception {
        Files.writeString(root.resolve("lists.json"),
                "{\"names\": [\"Missing Name\"], \"fallback\": \"ExampleKeyword one\"}");
        BuildResult result = build("Example\n    ${alias}    Set Variable    ${names}\n"
                + "    Append To List    ${alias}    ${fallback}\n"
                + "    ${name}    Get From List    ${names}    1\n    Run Keyword    ${name}\n",
                MAKER + "*** Settings ***\nLibrary    Collections\nVariables    lists.json\n");
        resolved(result, "Example");
    }

    @Test void getFileAndJsonLoadsResolveAKnownDictionaryKey() throws Exception {
        Files.writeString(root.resolve("dispatch.json"), "{\"smoke\":\"ExampleKeyword one\"}");
        String settings = MAKER + "*** Settings ***\nLibrary    OperatingSystem\nLibrary    Collections\n";
        String steps = "    ${key}    Set Variable    smoke\n"
                + "    ${text}    OperatingSystem.Get File    path=${CURDIR}${/}dispatch.json    encoding=UTF-8\n"
                + "    ${data}    Evaluate    json.loads($text)    modules=json\n";
        BuildResult result = build("Lookup\n" + steps
                + "    ${name}    Get From Dictionary    ${data}    ${key}\n    Run Keyword    ${name}\n"
                + "Bracket\n    ${text}    Get File    dispatch.json\n"
                + "    ${data}    Evaluate    json.loads($text)\n    Run Keyword    ${data}[smoke]\n", settings);
        resolved(result, "Lookup");
        resolved(result, "Bracket");
    }

    @Test void fileDispatchStaysDynamicWithoutVerifiedInput(@TempDir Path outside) throws Exception {
        Files.writeString(root.resolve("good.json"), "{\"smoke\":\"ExampleKeyword one\"}");
        Files.writeString(root.resolve("bad.json"), "{\"smoke\":\"ExampleKeyword one\"} trailing");
        Path external = Files.writeString(outside.resolve("dispatch.json"), "{\"smoke\":\"ExampleKeyword one\"}");
        String settings = MAKER + "*** Settings ***\nLibrary    OperatingSystem\n";
        for(String path : List.of("missing.json", "bad.json", external.toString().replace('\\', '/'), "${runtime}"))
            unknown(build("Example\n    ${text}    Get File    " + path
                    + "\n    ${data}    Evaluate    json.loads($text)\n    Run Keyword    ${data}[smoke]\n", settings));
        unknown(build("Example\n    ${text}    Get File    good.json\n"
                + "    ${data}    Evaluate    json.loads($text)\n    Run Keyword    ${data}[${key}]\n", settings));
        String transformed = "    ${text}    Get File    good.json\n"
                + "    ${data}    Evaluate    json.loads($text.replace('one','two'))\n    Run Keyword    ${data}[smoke]\n";
        BuildResult known = build("Example\n" + transformed, settings);
        var selected = new HashSet<String>();
        var knownTest = known.getProjects().iterator().next().getTestCases().iterator().next();
        var measured = new TestSizeCalculator().calculate(knownTest, (call, keyword) -> {
            if(keyword instanceof UserKeyword user) selected.add(user.getName());
        });
        assertEquals(0, measured.getUnresolvedCallCount());
        assertEquals(Set.of("ExampleKeyword two"), selected);
        unknown(build("Example\n    ${runtime}    Get Time\n" + transformed.replace("'two'", "$runtime"), settings));
        unknown(build("Example\n    Create File    good.json    {}\n    ${text}    Get File    good.json\n"
                + "    ${data}    Evaluate    json.loads($text)\n    Run Keyword    ${data}[smoke]\n", settings));
    }

    @Test void knownConditionalValuesResolveAndUnknownExpressionsStayDynamic() throws Exception {
        Files.writeString(root.resolve("flags.yaml"), "FLAG: false\n");
        String settings = MAKER + "*** Settings ***\nVariables    flags.yaml\n";
        BuildResult result = build("True Branch\n    ${name}    Set Variable If    ${True}    ExampleKeyword one    ${unused}\n"
                + "    Run Keyword    ${name}\n"
                + "False Branch\n    ${name}    Set Variable If    ${FLAG}    Missing Name    ExampleKeyword two\n"
                + "    Run Keyword    ${name}\n"
                + "Chain\n    ${code}    Set Variable    2\n"
                + "    ${name}    Set Variable If    ${code} == ${0}    Missing Name    ${code} >= 2    ExampleKeyword one    Missing Name\n"
                + "    GROUP    Dispatch\n        Run Keyword    ${name}\n    END\n"
                + "String Comparison\n    ${mode}    Set Variable    smoke\n"
                + "    ${name}    Set Variable If    '${mode}' == 'smoke'    ExampleKeyword two    Missing Name\n"
                + "    Run Keyword    ${name}\n", settings);
        for(String name : List.of("True Branch", "False Branch", "Chain", "String Comparison")) resolved(result, name);
        for(String condition : List.of("some_function()", "${unknown}"))
            unknown(build("Example\n    ${name}    Set Variable If    " + condition
                    + "    ExampleKeyword one    ExampleKeyword two\n    Run Keyword    ${name}\n", settings));
    }

    @Test void dictionaryItemsAcceptKnownKeysAndRightHandSides() throws Exception {
        BuildResult result = build("Example\n    ${dictionary}    Create Dictionary    smoke=Obsolete Target\n"
                + "    ${alias}    Set Variable    ${dictionary}\n    ${key}    Set Variable    smoke\n"
                + "    ${alias}[${key}]=    Set Variable If    True    ExampleKeyword one    Missing Name\n"
                + "    ${alias}[extra]    Set Variable    ExampleKeyword two\n"
                + "    ${name}    Get From Dictionary    ${dictionary}    smoke\n    Run Keyword    ${name}\n"
                + "    Run Keyword    ${dictionary}[extra]\n", MAKER + "*** Settings ***\nLibrary    Collections\n");
        resolved(result, "Example");
    }

    @Test void exceptionHandlersDoNotInheritTheLastAssignmentFromTry() throws Exception {
        unknown(build("Example\n    ${name}    Set Variable    ExampleKeyword one\n    ${number}    Get Time    epoch\n"
                + "    TRY\n        IF    $number % 2\n            Fail    before assignment\n        END\n"
                + "        ${name}    Set Variable    ExampleKeyword two\n        Fail    after assignment\n"
                + "    EXCEPT\n        Run Keyword    ${name}\n    END\n", MAKER));
    }

    @Test void aKnownFailureSelectsItsHandlerAndPreservesTheErrorMessage() throws Exception {
        resolved(build("Example\n    ${selected}    Choose Route\n    Run Keyword    ${selected}\n"
                + "    ${unreachable}    Get Time\n    TRY\n        Fail    ExampleKeyword two\n"
                + "    EXCEPT    different error\n        Run Keyword    ${unreachable}\n"
                + "    EXCEPT    ExampleKeyword two    AS    ${message}\n        Run Keyword    ${message}\n    END\n",
                "Choose Route\n    TRY\n        No Operation\n        Fail    choose fallback\n"
                        + "        RETURN    Missing Target\n    EXCEPT    choose fallback\n"
                        + "        RETURN    ExampleKeyword one\n    FINALLY\n        No Operation\n    END\n"), "Example");
    }

    @Test void collectionDefaultsAndKnownFiltersPreserveACommandCell() throws Exception {
        resolved(build("""
                Example
                    ${opaque}    Get Time
                    ${selected}    Select Routes    opaque=${opaque}
                    FOR    ${row}    IN    @{selected}
                        Run Keyword    ${row}[1]
                    END
                """, """
                Select Routes
                    [Arguments]    ${source}=${DATA}[route]    ${opaque}=${EMPTY}
                    ${r}    Create List    CLI    ${source}    ${opaque}
                    ${s}    Create List    OTHER    Missing Target
                    ${rows}    Create List    ${r}    ${s}
                    ${selected}    Evaluate    [row for row in $rows if row[0] == 'CLI']
                    RETURN    ${selected}
                *** Variables ***
                &{DATA}    route=ExampleKeyword one
                """), "Example");
    }

    @Test void finiteDictionaryWritePreservesEntriesOutsideThePossibleKeys() throws Exception {
        resolved(build("""
                Example
                    &{table}    Create Dictionary    a=old    b=old    dispatch=ExampleKeyword one
                    ${opaque}    Get Time    epoch
                    IF    $opaque % 2
                        ${key}    Set Variable    a
                    ELSE
                        ${key}    Set Variable    b
                    END
                    Set To Dictionary    ${table}    ${key}    new
                    Run Keyword    ${table}[dispatch]
                """, COLLECTIONS_AND_STRING), "Example");
    }

    @Test void textSplitAndAnEarlyLoopExitDoNotLoseKnownTargets() throws Exception {
        resolved(build("""
                Example
                    FOR    ${index}    IN RANGE    25000
                        ${text}    Set Variable    ExampleKeyword one,ignored
                        ${parts}    Evaluate    $text.split(',', 1)
                        Run Keyword    ${parts}[${index}]
                        BREAK
                    END
                """, MAKER), "Example");
    }

    @Test void embeddedArgumentsEnforceQuantifiersAndAlternatives() throws Exception {
        BuildResult result = build("""
                Example
                    Route 12 To green
                    Route 1 To green
                    Route 12 To red
                """, """
                Route ${number:[0-9]{2}} To ${color:green|blue}
                    No Operation
                """);
        assertEquals(List.of("Route 1 To green", "Route 12 To red"), size(result, "Example").getUnresolvedCalls()
                .stream().map(TestSizeCalculator.UnresolvedCall::getKeyword).sorted().toList());
    }

    @Test void provenanceFollowsAssignmentsBackToTheUnknownInput() throws Exception {
        var calls = size(build("""
                Example
                    ${source}    Get Environment Variable    ROUTE
                    ${first}    Evaluate    $source.upper()
                    ${second}    Set Variable    ${first}
                    Run Keyword    ${second}
                """, "*** Settings ***\nLibrary    OperatingSystem\n"), "Example").getUnresolvedCalls();
        assertEquals(1, calls.size());
        assertEquals("dynamic_target", calls.get(0).getResolutionReason());
        assertEquals("[{\"statementKind\":\"assignment\",\"reason\":\"unmodelled_call\"},"
                + "{\"statementKind\":\"evaluate\",\"reason\":\"unsupported_evaluate\"},"
                + "{\"statementKind\":\"assignment\",\"reason\":\"environment_value\"}]", calls.get(0).getDynamicChain());
    }

    @Test void runtimeDictionaryKeyCanSelectEitherExistingOrWrittenValue() throws Exception {
        resolved(build("""
                Example
                    &{table}    Create Dictionary    a=blue
                    ${opaque}    Get Time
                    Set To Dictionary    ${table}    ${opaque}    green
                    Run Keyword    Route ${table}[a]
                """, """
                Route ${colour:blue|green}
                    No Operation
                *** Settings ***
                Library    Collections
                """), "Example");
    }

    @Test void aKnownComprehensionInAHelperPreservesTheCallersTable() throws Exception {
        resolved(build("""
                Example
                    Inspect Routes
                    ${row}    Get From Dictionary    ${TABLE}    a
                    Run Keyword    ${row}[0]
                """, """
                Inspect Routes
                    FOR    ${left}    IN    1    2
                        FOR    ${right}    IN    1    2
                            ${date}    Evaluate    datetime.date.today().isoformat()    modules=datetime
                            ${routes}    Evaluate    {key: [s.replace('DAY', '${date}') if isinstance(s, str) else s for s in row] for key, row in $TABLE.items()}
                            ${row}    Get From Dictionary    ${routes}    a
                            Run Keyword    ${row}[0]
                        END
                    END
                *** Settings ***
                Library    Collections
                *** Variables ***
                @{ROW}    ExampleKeyword one    DAY
                &{TABLE}    a=${ROW}
                """), "Example");
    }

    @Test void aTryInAReadOnlyHelperPreservesItsLoopCallbackBindings() throws Exception {
        resolved(build("""
                Example
                    Route Through Helper
                    Run Cmd    a
                """, """
                Route Through Helper
                    TRY
                        ${row}    Create List    CLI    a
                        ${rows}    Create List    ${row}
                        ${rows}    Evaluate    [r for r in $rows if r[0] == 'CLI']
                        FOR    ${pick}    IN    @{rows}
                            Run Cmd    ${pick}[1]
                        END
                    EXCEPT
                        Log    unexpected
                    END
                Run Cmd
                    [Arguments]    ${key}
                    ${parts}    Get From Dictionary    ${TABLE}    ${key}
                    Run Keyword    ${parts}[0]
                *** Settings ***
                Library    Collections
                *** Variables ***
                @{ROW}    ExampleKeyword one
                &{TABLE}    a=${ROW}
                """), "Example");
    }

    @Test void aRobotVariableInTheComprehensionBodyIsNotInPythonScope() throws Exception {
        unknown(build("""
                Example
                    ${replacement}    Set Variable    today
                    &{source}    Create Dictionary    a=ExampleKeyword one
                    ${table}    Evaluate    {k.replace('TOKEN', $replacement): v for k, v in $source.items()}
                    Run Keyword    ${table}[a]
                """, MAKER));
    }

    @Test void budgetExhaustionKeepsDynamicAndMissingCallsVisible() throws Exception {
        StringBuilder loopBody = new StringBuilder();
        for(int i = 0; i < 120; i++) loopBody.append("            ${noise}    Set Variable    x").append(i).append('\n');
        BuildResult result = build("""
                Example
                    FOR    ${a}    IN RANGE    64
                        FOR    ${b}    IN RANGE    16
                """ + loopBody + """
                            Run Keyword    ExampleKeyword ${b}
                        END
                    END
                    Missing Keyword
                """, MAKER + "ExampleKeyword ${index:\\d+}\n    No Operation\n");
        var measured = assertTimeout(java.time.Duration.ofSeconds(30), () -> size(result, "Example"));
        assertTrue(measured.getUnresolvedCalls().stream()
                .anyMatch(call -> "budget_exhausted".equals(call.getDynamicOrigin())));
        assertTrue(measured.getUnresolvedCalls().stream().anyMatch(call ->
                "Missing Keyword".equals(call.getKeyword()) && "keyword_not_found".equals(call.getResolutionReason())));
    }

    @Test void repeatedDynamicCallsReuseTheAlreadyAnalyzedPrefix() throws Exception {
        resolved(build("Example\n    ${target}    Set Variable    ExampleKeyword one\n"
                + "    Run Keyword    ${target}\n".repeat(500), MAKER), "Example");
    }

    @Test void numericArgumentsKeepTheirTypeAcrossConditionalReturns() throws Exception {
        resolved(build("""
                Example
                    ${name}    Delegate    ${7}
                    Run Keyword    ${name}
                """, """
                Delegate
                    [Arguments]    ${number}
                    ${value}    Choose    ${number}
                    RETURN    ${value}
                Choose
                    [Arguments]    ${number}
                    IF    $number > 5
                        RETURN    ExampleKeyword one
                    END
                    RETURN    Unknown
                """), "Example");
    }

    @Test void knownPythonBindingsSupportInlineExpressionsAndListProjection() throws Exception {
        resolved(build("""
                Example
                    ${part}    Set Variable    EXAMPLEKEYWORD
                    Run Keyword    ${{$part.lower() + ' one'}}
                    @{input}    Create List    Unknown    ExampleKeyword two
                    @{names}    Evaluate    list(reversed($input))
                    Run Keyword    ${names}[0]
                """, MAKER), "Example");
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {
            "('ExampleKeyword one,missing'.split(','))[0]",
            "({'a': 'missing'} | {'a': 'ExampleKeyword one'})['a']",
            "['missing', 'ExampleKeyword one'][::-1][0]",
            "['missing', 'ExampleKeyword one'][2 // 2]",
            "'xExampleKeyword one'.removeprefix('x')"
    })
    void boundedLiteralOperationsCanSelectAKeyword(String expression) throws Exception {
        resolved(build("Example\n    ${name}    Evaluate    " + expression + "\n    Run Keyword    ${name}\n", MAKER), "Example");
    }

    @Test void constructedVariableAndModeledListAppendCanDispatch() throws Exception {
        resolved(build("""
                Example
                    @{names}    Create List
                    Call Method    ${names}    append    ExampleKeyword one
                    ${part}    Set Variable    TARGET
                    Set Local Variable    ${${part}}    ${names}[0]
                    Run Keyword    ${TARGET}
                """, MAKER), "Example");
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {
            "'{name}'.format_map({'name':'ExampleKeyword one'})",
            "(lambda x: x.strip())(' ExampleKeyword one ')",
            "list(filter(lambda x: x.startswith('Example'), ['Wrong', 'ExampleKeyword one']))[0]",
            "'ExampleKeyword one'.center(24).strip()",
            "re.sub('missing', 'one', 'ExampleKeyword missing')    modules=re",
            "operator.add('ExampleKeyword ', 'one')    modules=operator",
            "base64.b64decode('RXhhbXBsZUtleXdvcmQgb25l').decode()    modules=base64",
            "str(b'ExampleKeyword one', 'utf8')",
            "max(['Wrong', 'ExampleKeyword one'], key=len)",
            "list(map(lambda x: x.strip(), [' ExampleKeyword one ']))[0]",
            "re.match('(ExampleKeyword .*)', 'ExampleKeyword one').group(1)    modules=re",
            "next(x for x in ['Wrong', 'ExampleKeyword one'] if x.startswith('Example'))",
            "dict(zip(['key'], ['ExampleKeyword one']))['key']",
            "'%s %s' % ('ExampleKeyword', 'one')",
            "pathlib.PurePosixPath('/test/ExampleKeyword one').name    modules=pathlib",
            "'ExampleKeyword one' if isinstance(7, int) else 'Wrong'",
            "unicodedata.normalize('NFKC', 'ExampleKeyword one')    modules=unicodedata",
            "sorted(['Wrong', 'ExampleKeyword one'], key=len)[1]",
            "'ExampleKeyword_one'.translate(str.maketrans('_', ' '))",
            "''.join(x for x in ['ExampleKeyword', ' one'])",
            "[x for i,x in enumerate(['Wrong', 'ExampleKeyword one']) if i == 1][0]",
            "getattr(' ExampleKeyword one ', 'strip')()"
    })
    void boundedPythonOperationsCanSelectKnownTargets(String expression) throws Exception {
        resolved(build("Example\n    ${name}    Evaluate    " + expression + "\n    Run Keyword    ${name}\n", MAKER), "Example");
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {
            "Get Lines Matching Pattern    ExampleKeyword one\\nWrong    Example*",
            "Get Lines Matching Regexp    ExampleKeyword one\\nWrong    ^Example.*",
            "Get Line    ${text}    0",
            "Split To Lines    ExampleKeyword one\\nWrong",
            "Get Regexp Matches    ExampleKeyword one    Example.*",
            "Remove String Using Regexp    xxxxExampleKeyword one    ^x+",
            "Decode Bytes To String    ${bytes}    UTF-8"
    })
    void boundedStringKeywordsCanSelectKnownTargets(String operation) throws Exception {
        String projection = operation.startsWith("Split To Lines") || operation.startsWith("Get Regexp Matches") ? "[0]" : "";
        resolved(build("Example\n    ${text}    Set Variable    ExampleKeyword one\\nWrong\n"
                + "    ${bytes}    Encode String To Bytes    ExampleKeyword one    UTF-8\n"
                + "    ${target}    " + operation + "\n    Run Keyword    ${target}" + projection + "\n",
                COLLECTIONS_AND_STRING), "Example");
    }

    @Test void dictionaryMutationsPreserveKnownEntriesAndRemovePoppedKeys() throws Exception {
        BuildResult result = build("""
                Example
                    &{routes}    Create Dictionary    keep=ExampleKeyword one    discard=Wrong
                    Keep In Dictionary    ${routes}    keep
                    Run Keyword    ${routes}[keep]
                    ${popped}    Pop From Dictionary    ${routes}    keep
                    Run Keyword    ${popped}
                    ${after}    Get From Dictionary    ${routes}    keep    Missing After Pop
                    Run Keyword    ${after}
                """, COLLECTIONS_AND_STRING);
        var calls = size(result, "Example").getUnresolvedCalls();
        assertEquals(1, calls.size());
        assertEquals("keyword_not_found", calls.get(0).getResolutionReason());
        assertEquals(List.of("Missing After Pop"), calls.get(0).getResolvedKeywords());
    }

    @Test void builtinGetCountSuppliesAnIntegerIndex() throws Exception {
        resolved(build("""
                Example
                    @{items}    Create List    x    x
                    ${index}    Get Count    ${items}    x
                    @{targets}    Create List    Wrong    Wrong    ExampleKeyword one
                    Run Keyword    ${targets}[${index}]
                """, MAKER), "Example");
    }

    @Test void arbitraryPythonFunctionsAndRegexesRemainUnresolved() throws Exception {
        BuildResult result = build("""
                Example
                    ${target}    Evaluate    re.sub('(x+)+$', '', 'ExampleKeyword one')    modules=re
                    Run Keyword    ${target}
                """, MAKER);
        unknown(result);
    }

    @Test void robotVariablesAreUnavailableInsideLambdaBodies() throws Exception {
        unknown(build("""
                Example
                    ${characters}    Set Variable    !
                    ${target}    Evaluate    (lambda x: x.strip($characters))('ExampleKeyword one!')
                    Run Keyword    ${target}
                """, MAKER));
    }

    @Test void analysisWorkBudgetCanBeOverriddenWithoutChangingTheDefault() throws Exception {
        var result = build("Example\n    ${target}    Set Variable    ExampleKeyword one\n"
                + "    No Operation\n    Run Keyword    ${target}\n", MAKER);
        String property = "ikora.analysis.workBudget";
        String previous = System.getProperty(property);
        try {
            System.setProperty(property, "1");
            assertEquals("budget_exhausted", size(result, "Example").getUnresolvedCalls().get(0).getDynamicOrigin());
        } finally {
            if(previous == null) System.clearProperty(property);
            else System.setProperty(property, previous);
        }
        resolved(result, "Example");
    }

    @Test void nestedVariablesInReplaceArgumentsMayContainPunctuationOrBeEmpty() throws Exception {
        resolved(build("""
                Example
                    ${fragment}    Set Variable    !
                    Run Keyword    Check ${type} Something ${raw.replace('${fragment}', '')}
                    ${fragment}    Set Variable    ${EMPTY}
                    Run Keyword    Check ${type} Something ${raw.replace('${fragment}', '')}
                """, """
                Check System Something ${cleaned_args}
                    Run Keyword    ${cleaned_args}
                !ExampleKeyword one
                    No Operation
                *** Variables ***
                ${type}    System
                ${raw}    !ExampleKeyword one
                """), "Example");
    }

    @Test void configuredWorkDirectoryCombinesWithScriptNameFromNestedResourceYaml() throws Exception {
        Files.writeString(root.resolve("outer.resource"), "*** Settings ***\nResource    inner.resource\n");
        Files.writeString(root.resolve("inner.resource"), "*** Settings ***\nVariables    scripts.yaml\n");
        Files.writeString(root.resolve("scripts.yaml"), "script_name: example.sh\n");
        Files.writeString(root.resolve("suite.robot"), """
                *** Settings ***
                Resource    outer.resource
                *** Test Cases ***
                Example
                    ${WORKDIR}/${script_name}
                """);
        BuildConfiguration config = new BuildConfiguration();
        config.setImportVariables(Map.of("WORKDIR", "tools"));
        var calls = size(Builder.build(root.resolve("suite.robot").toFile(), config, true), "Example").getUnresolvedCalls();
        assertEquals(1, calls.size());
        assertEquals("keyword_not_found", calls.get(0).getResolutionReason());
        assertEquals(List.of("tools/example.sh"), new ArrayList<>(calls.get(0).getResolvedKeywords()));
    }

    @Test void literalExpressionsResolveBothInlineAndAssignedDispatch() throws Exception {
        resolved(build("""
                Example
                    ${target}    Evaluate    ('Wrong', 'ExampleKeyword one')[1]
                    Run Keyword    ${target}
                    Run Keyword    ${{'ExampleKeyword ' + 'two'}}
                    ${formatted}    Evaluate    f'ExampleKeyword {"one"}'
                    ${json}    Evaluate    json.loads('[\\"ExampleKeyword two\\"]')[0]    modules=json
                    Run Keyword    ${formatted}
                    Run Keyword    ${json}
                """, MAKER), "Example");
    }

    @Test void aConditionalWrapperCanExpandItsKeywordAndArgumentsFromAList() throws Exception {
        resolved(build("""
                Example
                    @{args}    Create List    Relay    ExampleKeyword one
                    Run Keyword If    True    @{args}
                """, """
                Relay
                    [Arguments]    ${name}
                    Run Keyword    ${name}
                """), "Example");
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {
            "(lambda item: item)('ExampleKeyword one')",
            "{key:value for key,value in [('name','ExampleKeyword one')]}['name']",
            "[item.upper() for item in ['examplekeyword one']][0].title()"
    })
    void purePythonLiteralSelectionsResolveTargets(String expression) throws Exception {
        resolved(build("Example\n    ${target}    Evaluate    " + expression + "\n    Run Keyword    ${target}\n",
                MAKER), "Example");
    }

    @Test void unknownInterpolationIntoPythonSourceKeepsTheDiagnostic() throws Exception {
        unknown(build("""
                Example
                    &{table}    Create Dictionary    one=ExampleKeyword one
                    ${suffix}    Get Environment Variable    IKORA_TEST_UNSET_49103
                    ${copy}    Evaluate    {k.replace('TOKEN', '${suffix}'): v for k, v in $table.items()}
                    Run Keyword    ${copy}[one]
                """, MAKER + "*** Settings ***\nLibrary    OperatingSystem\n"));
    }

    @Test void knownEnvironmentValueCanBeReadAndInterpolatedIntoAComprehension() throws Exception {
        resolved(build("""
                Example
                    &{table}    Create Dictionary    TOKEN=ExampleKeyword one
                    Set Environment Variable    IKORA_FIXTURE_ROUTE    one
                    ${suffix}    Get Environment Variable    IKORA_FIXTURE_ROUTE
                    ${copy}    Evaluate    {k.replace('TOKEN', '${suffix}'): v for k, v in $table.items()}
                    Run Keyword    ${copy}[one]
                """, MAKER + "*** Settings ***\nLibrary    OperatingSystem\n"), "Example");
    }

    @Test void absentHostEnvironmentDoesNotGuaranteeTheRobotDefault() throws Exception {
        unknown(build("""
                Example
                    ${target}    Get Environment Variable    IKORA_TEST_UNSET_49103    default=ExampleKeyword one
                    Run Keyword    ${target}
                """, MAKER + "*** Settings ***\nLibrary    OperatingSystem\n"));
    }

    @Test void libraryStringResultAndExpandedCatenateKeepTheKeywordName() throws Exception {
        resolved(build("""
                Example
                    @{parts}    Split String    ExampleKeyword one    ${SPACE}
                    ${target}    Catenate    SEPARATOR=${SPACE}    @{parts}
                    Run Keyword    ${target}
                """, COLLECTIONS_AND_STRING), "Example");
    }

    @Test void modeledCollectionMutationsUpdateKeywordTargets() throws Exception {
        resolved(build("""
                Example
                    @{names}    Create List    Wrong    ExampleKeyword one
                    Remove From List    ${names}    0
                    Insert Into List    ${names}    1    ExampleKeyword two
                    Reverse List    ${names}
                    Run Keyword    ${names}[0]
                    &{target}    Create Dictionary    route=Wrong
                    &{updates}    Create Dictionary    route=ExampleKeyword one
                    Set To Dictionary    ${target}    &{updates}
                    Run Keyword    ${target}[route]
                """, COLLECTIONS_AND_STRING), "Example");
    }

    @Test void explicitZipModeAndFillKeepKnownRows() throws Exception {
        resolved(build("""
                Example
                    @{routes}    Create List    ExampleKeyword one    ExampleKeyword two
                    @{labels}    Create List    first
                    FOR    ${route}    ${label}    IN ZIP    ${routes}    ${labels}    mode=LONGEST    fill=second
                        Run Keyword    ${route}
                    END
                """, COLLECTIONS_AND_STRING), "Example");
    }

    @Test void forwardedKwargsKeepKnownNamedValues() throws Exception {
        resolved(build("""
                Example
                    &{routes}    Create Dictionary    name=ExampleKeyword one
                    Forward    &{routes}
                    Forward    name=ExampleKeyword two
                """, """
                Forward
                    [Arguments]    &{kwargs}
                    Run Keyword    ${kwargs}[name]
                """), "Example");
    }

    @Test void literalImportExpressionsAndContainerItemsFindResources() throws Exception {
        Files.writeString(root.resolve("a.resource"), "*** Keywords ***\nPick Alpha\n    No Operation\n");
        Files.writeString(root.resolve("b.resource"), "*** Keywords ***\nPick Beta\n    No Operation\n");
        Files.writeString(root.resolve("suite.robot"), """
                *** Settings ***
                Resource    ${{'a' + '.resource'}}
                Resource    ${paths}[second]
                *** Variables ***
                &{paths}    second=b.resource
                *** Test Cases ***
                Example
                    Pick Alpha
                    Pick Beta
                """);
        resolved(Builder.build(root.toFile(), new BuildConfiguration(), true), "Example");
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"${\\n}", "\\n"})
    void lineMatchingExpandsRobotNewlines(String newline) throws Exception {
        resolved(build("""
                Example
                    ${target}=    Get Lines Matching Pattern    ExampleKeyword one%signored    Example*
                    Run Keyword    ${target}
                """.formatted(newline), COLLECTIONS_AND_STRING), "Example");
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {true, false})
    void dictionaryItemsDispatchUsesFlatKeyValuePairsInRobotOrder(boolean sorted) throws Exception {
        String first = sorted ? "ExampleKeyword one" : "ExampleKeyword two";
        BuildResult result = build("""
                Example
                    &{mapping}=    Create Dictionary    \uD800\uDC00=ExampleKeyword two    \uE000=ExampleKeyword one
                    @{items}=    Get Dictionary Items    ${mapping}    sort_keys=${%s}
                    Run Keyword    ${items}[1]
                """.formatted(sorted ? "True" : "False"), COLLECTIONS_AND_STRING);
        assertTrue(result.getErrors().isEmpty(), () -> result.getErrors().getSourceErrors().toString());
        var test = result.getProjects().iterator().next().getTestCases().iterator().next();
        var selected = new HashSet<String>();
        var output = new TestSizeCalculator().calculate(test, (call, keyword) -> {
            if(keyword instanceof UserKeyword) selected.add(keyword.getName());
        });
        assertEquals(0, output.getUnresolvedCallCount());
        assertEquals(Set.of(first), selected);
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"($n - 1) % 2 == 1", "-2 ** (2 ** ($n + 1)) == -4"})
    void knownArithmeticAvoidsExploringBothArmsOfDeepLoops(String condition) throws Exception {
        StringBuilder helpers = new StringBuilder();
        for(int i = 0; i < 12; i++) {
            helpers.append("""
                    Node %d
                        [Arguments]    ${target}    ${arm}
                        ${n}=    Set Variable    ${0}
                        WHILE    $n < 1
                            IF    CONDITION
                                Node %d    ${target}    selected
                            ELSE
                                Node %d    Missing Target    other
                            END
                            ${n}=    Evaluate    $n + 1
                        END
                    """.formatted(i, i + 1, i + 1).replace("CONDITION", condition));
        }
        helpers.append("Node 12\n    [Arguments]    ${target}    ${arm}\n    Run Keyword    ${target}\n");
        resolved(build("""
                Example
                    ${target}=    Set Variable    ExampleKeyword one
                    ${i}=    Set Variable    ${0}
                    WHILE    $i < 2
                        Node 0    ${target}    start
                        ${i}=    Evaluate    $i + 1
                    END
                    Run Keyword    ${target}
                """, helpers.toString()), "Example");
    }

    @Test void overflowingPowerLeavesBothTargetsVisible() throws Exception {
        BuildResult result = build("""
                Example
                    IF    2 ** 100 > 0
                        ${target}=    Set Variable    ExampleKeyword one
                    ELSE
                        ${target}=    Set Variable    ${UNKNOWN}
                    END
                    Run Keyword    ${target}
                """, MAKER);
        unknown(result);
    }

    @Test void escapedLiteralKeywordNamesAreNotVariableReferences() throws Exception {
        resolved(build("Example\n    Price \\${5}\n    Literal\\.Keyword\n",
                "Price \\${5}\n    No Operation\nLiteral\\.Keyword\n    No Operation\n"), "Example");
    }

    @Test void explicitSearchOrderSelectsAnAmbiguousResource() throws Exception {
        Files.writeString(root.resolve("first.resource"), "*** Keywords ***\nShared\n    Missing from first\n");
        Files.writeString(root.resolve("second.resource"), "*** Keywords ***\nShared\n    No Operation\n");
        Files.writeString(root.resolve("suite.robot"), """
                *** Settings ***
                Resource    first.resource
                Resource    second.resource
                Test Setup    Set Library Search Order    second    first
                *** Test Cases ***
                Example
                    Run Keyword    Shared
                """);
        assertEquals(0, size(Builder.build(root.toFile(), new BuildConfiguration(), true), "Example").getUnresolvedCallCount());
    }

    @Test void explicitEnvironmentWritesAndUnsetDefaultsResolveTargets() throws Exception {
        resolved(build("""
                Example
                    Run Keyword    %{IKORA_FIXTURE_FALLBACK_63157=ExampleKeyword one}
                    Set Environment Variable    IKORA_FIXTURE_ROUTE    ExampleKeyword two
                    Run Keyword    %{IKORA_FIXTURE_ROUTE}
                """, MAKER + "*** Settings ***\nLibrary    OperatingSystem\n"), "Example");
    }

    @Test void typedStringArgumentsAndLocalDictionaryAttributesCanDispatch() throws Exception {
        resolved(build("""
                Example
                    Dispatch    examplekeyword one
                    &{routes}    Create Dictionary    target=ExampleKeyword two
                    Run Keyword    ${routes.target}
                """, """
                Dispatch
                    [Arguments]    ${name: str}
                    Run Keyword    ${name.title()}
                """), "Example");
    }

    @Test void computedResourceImportsAndLoopImportsAreVisible() throws Exception {
        Files.writeString(root.resolve("first.resource"), "*** Keywords ***\nPick First\n    No Operation\n");
        Files.writeString(root.resolve("second.resource"), "*** Keywords ***\nPick Second\n    No Operation\n");
        Files.writeString(root.resolve("suite.robot"), """
                *** Test Cases ***
                Example
                    ${path}    Evaluate    'FIRST.resource'.replace('FIRST', 'first')
                    Import Resource    ${path}
                    FOR    ${file}    IN    second
                        Import Resource    ${file}.resource
                    END
                    Pick First
                    Pick Second
                """);
        assertEquals(0, size(Builder.build(root.toFile(), new BuildConfiguration(), true), "Example").getUnresolvedCallCount());
    }

    @Test void evaluateCanProjectNestedDataAndSplitResults() throws Exception {
        Files.writeString(root.resolve("probe.json"), "{\"TABLE\":{\"routes\":{\"blue\":[\"ExampleKeyword one;ignored\"]}}}");
        resolved(build("""
                Example
                    ${record}    Evaluate    $TABLE['routes']['blue'][0]
                    ${keyword}    Evaluate    $record.split(';', 1)[0]
                    Run Keyword    ${keyword}
                    ${label}    Set Variable    ExampleKeyword_two ignored
                    ${decoded}    Evaluate    $label.split()[0].replace('_', ' ')
                    Run Keyword    ${decoded}
                """, MAKER + "*** Settings ***\nVariables    probe.json\n"), "Example");
    }

    @Test void rowFiltersCompareTypedValuesBeforeDispatch() throws Exception {
        Files.writeString(root.resolve("probe.json"), "{\"ROWS\":[[1,\"ExampleKeyword one\"],[2,\"Missing Keyword\"]]}");
        resolved(build("""
                Example
                    ${rows}    Evaluate    [r for r in $ROWS if r[0] == 1]
                    FOR    ${row}    IN    @{rows}
                        Run Keyword    ${row}[1]
                    END
                    ${rows}    Evaluate    [r for r in $ROWS if r[0] != 2]
                    Run Keyword    ${rows}[0][1]
                """, MAKER + "*** Settings ***\nVariables    probe.json\n"), "Example");
    }

    @Test void aConditionalEarlyExitCanBoundALargeRange() throws Exception {
        resolved(build("""
                Example
                    FOR    ${index}    IN RANGE    50000
                        IF    $index == 2
                            Run Keyword    At Row ${index}
                            BREAK
                        END
                    END
                """, "At Row 2\n    No Operation\n"), "Example");
    }

    @Test void nestedEarlyExitsDoNotMultiplySpeculativeLoopLimits() throws Exception {
        StringBuilder body = new StringBuilder("Example\n");
        for(int index = 0; index < 4; index++) {
            String indent = "    ".repeat(1 + index * 2);
            body.append(indent).append("FOR    ${row").append(index).append("}    IN RANGE    50000\n");
            body.append(indent).append("    IF    $row").append(index).append(" == 1\n");
        }
        body.append("    ".repeat(9)).append("Run Keyword    Choose ${row3}\n");
        for(int index = 3; index >= 0; index--) {
            String indent = "    ".repeat(1 + index * 2);
            body.append(indent).append("        BREAK\n").append(indent).append("    END\n").append(indent).append("END\n");
        }
        resolved(build(body.toString(), "Choose 1\n    No Operation\n"), "Example");
    }

    @Test void embeddedRegexMatchesUnicodeDigitsInShortUtf8Sources() throws Exception {
        resolved(build("Example\n    Add \u0662 Items\n", "Add ${number:\\d+} Items\n    No Operation\n"), "Example");
    }

    @Test void longEmbeddedArgumentAlternationDoesNotOverflowTheMatcher() throws Exception {
        String word = "ab".repeat(4096);
        resolved(build("Example\n    Check " + word + " Value\n", "Check ${word:(a|b)+} Value\n    No Operation\n"), "Example");
        assertTimeoutPreemptively(java.time.Duration.ofSeconds(2), () -> assertFalse(
                lu.uni.serval.ikora.core.analytics.resolver.ValueResolver.matches(
                        "Alias ${part:(a+)+b} Value", "Alias " + "a".repeat(16000) + "c Value")));
    }

    @Test void longRepeatedTokensResolveAlongsideAnotherEmbeddedArgument() throws Exception {
        String word = "abxyz".repeat(1500);
        resolved(build("Example\n    Check " + word + " Item 12\n",
                "Check ${word:(ab|xyz)+} Item ${number:[0-9]{2}}\n    No Operation\n"), "Example");
    }

    @Test void duplicatedCallsInUnknownEffectSummariesHaveABoundedCost() throws Exception {
        StringBuilder helpers = new StringBuilder();
        for(int depth = 0; depth < 19; depth++) {
            helpers.append("Helper ").append(depth).append('\n');
            helpers.append("    Helper ").append(depth + 1).append("\n    Helper ").append(depth + 1).append('\n');
        }
        helpers.append("Helper 19\n    Evaluate    random.choice([1])    modules=random\n");
        var result = assertTimeoutPreemptively(java.time.Duration.ofSeconds(10), () -> size(build(
                "Example\n    ${name}    Set Variable    ExampleKeyword one\n    Helper 0\n    Run Keyword    ${name}\n",
                helpers.toString()), "Example"));
        assertTrue(result.getUnresolvedCalls().stream().allMatch(call -> "budget_exhausted".equals(call.getDynamicOrigin())));
    }

    @Test void aNamedFailMessageReachesTheMatchingHandler() throws Exception {
        resolved(build("Example\n    TRY\n        Fail    msg=ExampleKeyword one\n"
                + "    EXCEPT    ExampleKeyword one    AS    ${name}\n        Run Keyword    ${name}\n    END\n", MAKER), "Example");
    }

    @Test void anExplicitLiteralExceptionTypeSelectsTheMatchingHandler() throws Exception {
        resolved(build("Example\n    TRY\n        Fail    ExampleKeyword one\n"
                + "    EXCEPT    ExampleKeyword one    type=LITERAL    AS    ${name}\n"
                + "        Run Keyword    ${name}\n    END\n", MAKER), "Example");
    }

    @Test void anEscapedEqualsRemainsPartOfThePositionalFailureMessage() throws Exception {
        resolved(build("Example\n    ${message}    Set Variable    msg\\=ExampleKeyword one\n"
                + "    ${unreachable}    Get Time\n    TRY\n        Fail    ${message}\n"
                + "    EXCEPT    ExampleKeyword one\n        Run Keyword    ${unreachable}\n"
                + "    EXCEPT    msg=ExampleKeyword one\n        Run Keyword    ExampleKeyword one\n    END\n", MAKER), "Example");
    }

    @Test void anExceptionPrefixSelectsTheHandlerAndPreservesTheFullMessage() throws Exception {
        resolved(build("Example\n    TRY\n        Fail    route:ExampleKeyword one\n"
                + "    EXCEPT    route:    type=START    AS    ${name}\n"
                + "        Run Keyword    ${name.replace('route:', '')}\n    END\n", MAKER), "Example");
    }

    @Test void aUserKeywordWithTheSameNameKeepsItsOwnBehavior() throws Exception {
        BuildResult result = build("Example\n    ${name}    Get From Dictionary    ${lookup}    alpha\n    Run Keyword    ${name}\n",
                "Get From Dictionary\n    [Arguments]    ${table}    ${key}\n    RETURN    Missing User Result\n"
                + "*** Settings ***\nLibrary    Collections\n*** Variables ***\n&{lookup}    alpha=ExampleKeyword one\n");
        var calls = size(result, "Example").getUnresolvedCalls();
        assertEquals(1, calls.size());
        assertEquals(List.of("Missing User Result"), calls.get(0).getResolvedKeywords());
    }

    @Test void wrappersKeepConstantsOnlyWhenTheirNestedCallsAreReadOnly() throws Exception {
        StringBuilder tests = new StringBuilder();
        List<String> wrappers = List.of("Run Keywords    ${name}    AND    ${name}", "Run Keyword If    True    ${name}    ELSE    ${name}",
                "Run Keyword Unless    False    ${name}", "Repeat Keyword    2 times    ${name}",
                "Wait Until Keyword Succeeds    1 sec    0 sec    ${name}", "Run Keyword And Ignore Error    ${name}",
                "Run Keyword And Return Status    ${name}", "Run Keyword And Continue On Failure    ${name}",
                "Run Keyword And Warn On Failure    ${name}", "Run Keyword And Expect Error    *    ${name}");
        for(int i = 0; i < wrappers.size(); i++) tests.append("Case" + i + "\n    ${name}    Set Variable    ExampleKeyword one\n    "
                + wrappers.get(i) + "\n    Run Keyword    ${name}\n");
        BuildResult result = build(tests.toString(), MAKER);
        for(int i = 0; i < wrappers.size(); i++) resolved(result, "Case" + i);
        BuildResult written = build("Example\n    ${name}    Set Variable    ExampleKeyword one\n"
                + "    Run Keyword And Ignore Error    Set Local Variable    $name    Missing Target\n"
                + "    Run Keyword    ${name}\n", MAKER);
        var calls = size(written, "Example").getUnresolvedCalls();
        assertEquals(1, calls.size());
        assertEquals("keyword_not_found", calls.get(0).getResolutionReason());
        assertEquals(List.of("Missing Target"), calls.get(0).getResolvedKeywords());
        unknown(build("Example\n    ${name}    Set Variable    ExampleKeyword one\n    ${opaque}    Get Time\n"
                + "    Run Keyword And Ignore Error    Set Local Variable    $name    ${opaque}\n"
                + "    Run Keyword    ${name}\n", MAKER));
    }

    @Test void branchDependentReturnsAndUnknownLibraryResultsRemainUnknown() throws Exception {
        for(String body : List.of("    ${name}    Get Time\n    RETURN    ${name}\n",
                "    ${condition}    Get Time\n    IF    $condition\n        RETURN    ExampleKeyword one\n"
                        + "    END\n    RETURN    ExampleKeyword two\n",
                "    RETURN    ExampleKeyword one    ExampleKeyword two\n",
                "    Evaluate    unknown_function()\n    RETURN    ExampleKeyword one\n"))
            unknown(build("Example\n    ${name}    Make Name\n    Run Keyword    ${name}\n", "Make Name\n" + body));
    }

    @Test void scalarReturnsFollowControlFlowAndFinally() throws Exception {
        String dispatch = "Example\n    ${name}    Run Keyword    Pick Target\n    Run Keyword    ${name}\n";
        for(String body : List.of(
                "    IF    True\n        RETURN    ExampleKeyword one\n    END\n    RETURN    Missing Target\n",
                "    TRY\n        RETURN    ExampleKeyword one\n    FINALLY\n        No Operation\n    END\n",
                "    FOR    ${name}    IN    ExampleKeyword one\n        RETURN    ${name}\n    END\n",
                "    WHILE    True    limit=2\n        RETURN    ExampleKeyword one\n    END\n",
                "    GROUP    choose\n        VAR    ${name}    ExampleKeyword one\n        RETURN    ${name}\n    END\n",
                "    Return From Keyword If    True    ExampleKeyword one\n    RETURN    Missing Target\n",
                "    IF    False\n        No Operation\n    END\n    [Return]    ExampleKeyword one\n"))
            resolved(build(dispatch, "Pick Target\n" + body), "Example");
    }

    @Test void wrappersKeepSelectedConstructorAndLookupValues() throws Exception {
        resolved(build("Example\n"
                + "    ${row}    Run Keyword If    False    Create Dictionary    name=Missing Target\n"
                + "    ...    ELSE    Create Dictionary    name=ExampleKeyword one\n"
                + "    ${rows}    Run Keyword    Create List    ${row}\n"
                + "    ${selected}    Set Variable If    True    ${rows}\n"
                + "    Run Keyword    ${selected[0]['name']}\n"
                + "    ${name}    Run Keyword    Get From Dictionary    ${selected}[0]    name\n"
                + "    Run Keyword    ${name}\n"
                + "    ${calculated}    Run Keyword    Evaluate    'ExampleKeyword ' + 'two'\n"
                + "    Run Keyword    ${calculated}\n", COLLECTIONS_AND_STRING), "Example");
    }

    @Test void assignmentsUnpackKnownSequencesAndStatusResults() throws Exception {
        resolved(build("Example\n"
                + "    ${first}    @{tail}    Set Variable    ExampleKeyword one    ExampleKeyword two\n"
                + "    Run Keyword    ${first}\n    Run Keyword    ${tail}[0]\n"
                + "    ${status}    ${name}    Run Keyword And Ignore Error    Set Variable    ${first}\n"
                + "    Run Keyword    ${name}\n"
                + "    ${ok}    Run Keyword And Return Status    No Operation\n"
                + "    ${chosen}    Set Variable If    ${ok}    ExampleKeyword two    Missing Target\n"
                + "    Run Keyword    ${chosen}\n", MAKER), "Example");
        unknown(build("Example\n    ${status}    ${name}    Run Keyword And Ignore Error    Get Time\n"
                + "    Run Keyword    ${name}\n", MAKER));
        unknown(build("Example\n    ${status}    ${name}    Run Keyword And Ignore Error    Pick Target\n"
                + "    Run Keyword    ${name}\n",
                "Pick Target\n    Run Keyword If    1 / 0    No Operation\n    RETURN    ExampleKeyword one\n"));
    }

    @Test void explicitReturnWrappersOverrideTheUnreachableFallback() throws Exception {
        String dispatch = "Example\n    ${name}    Pick Target\n    Run Keyword    ${name}\n";
        for(String body : List.of(
                "    Run Keyword And Return    Set Variable    ExampleKeyword one\n",
                "    Run Keyword If    True    Return From Keyword    ExampleKeyword one\n",
                "    Run Keyword Unless    False    Run Keyword And Return If    True    Set Variable    ExampleKeyword one\n",
                "    Run Keywords    No Operation    AND    Return From Keyword    ExampleKeyword one\n",
                "    Run Keyword And Ignore Error    Return From Keyword    ExampleKeyword one\n"))
            resolved(build(dispatch, "Pick Target\n" + body + "    RETURN    Missing Target\n"), "Example");
    }

    @Test void variableLookupAndShallowCopiesPreserveTheOriginalCollection() throws Exception {
        resolved(build("Example\n"
                + "    ${row}    Create Dictionary    name=ExampleKeyword one\n"
                + "    ${original}    Get Variable Value    $row\n"
                + "    ${copy}    Copy Dictionary    ${original}\n"
                + "    Set To Dictionary    ${copy}    name=Missing Target\n"
                + "    ${empty}    Create Dictionary\n"
                + "    ${picked}    Get From Dictionary    ${empty}    missing    default=${row}\n"
                + "    Run Keyword    ${picked}[name]\n"
                + "    ${list}    Create List    ExampleKeyword two\n"
                + "    ${list_copy}    Copy List    ${list}\n"
                + "    Set List Value    ${list_copy}    0    Missing Target\n"
                + "    Run Keyword    ${list}[0]\n"
                + "    ${fallback}    Get Variable Value    $not_defined    ExampleKeyword two\n"
                + "    Run Keyword    ${fallback}\n", COLLECTIONS_AND_STRING), "Example");
        unknown(build("Example\n    ${value}    Get Time\n"
                + "    ${name}    Get Variable Value    $value    ExampleKeyword one\n    Run Keyword    ${name}\n", MAKER));
    }

    @Test void aShadowingUserKeywordDoesNotBecomeALegacyReturn() throws Exception {
        resolved(build("Example\n    ${name}    Pick Target\n    Run Keyword    ${name}\n",
                "Pick Target\n    Return From Keyword    Missing Target\n    RETURN    ExampleKeyword one\n"
                        + "Return From Keyword\n    [Arguments]    ${ignored}\n    No Operation\n"), "Example");
    }

    @Test void deepCopiesIsolateTheSourceAndPreserveAliasesWithinTheCopy() throws Exception {
        resolved(build("Example\n"
                + "    ${row}    Create Dictionary    route=Missing Target\n"
                + "    ${source}    Create Dictionary    left=${row}    right=${row}\n"
                + "    ${table_copy}    Copy Dictionary    ${source}    deepcopy=${True}\n"
                + "    ${reference}    Set Variable    $table_copy\n"
                + "    ${copy}    Get Variable Value    ${reference}\n"
                + "    ${left}    Get From Dictionary    ${copy}    left\n"
                + "    Set To Dictionary    ${left}    route=ExampleKeyword one\n"
                + "    Set To Dictionary    ${row}    route=Wrong Target\n"
                + "    Run Keyword    ${copy['right']['route']}\n", COLLECTIONS_AND_STRING), "Example");
    }

    @Test void nestedHelpersPublishScopedContainersAcrossControlFlow() throws Exception {
        resolved(build("Example\n"
                + "    ${opaque}    Get Time    epoch\n    Prepare Route    ${opaque}\n"
                + "    FOR    ${row}    IN    @{published}\n        Run Keyword    ${row}[name]\n    END\n",
                "Prepare Route\n    [Arguments]    ${condition}\n    Log    ${condition}\n"
                        + "    Run Keywords    No Operation    AND    Publish Route\n"
                        + "Publish Route\n    [Setup]    No Operation\n    [Teardown]    No Operation\n"
                        + "    ${row}    Create Dictionary    name=ExampleKeyword one\n"
                        + "    TRY\n        No Operation\n    FINALLY\n"
                        + "        VAR    @{published}    ${row}    scope=TEST\n    END\n"), "Example");
    }

    @Test void assigningAHelperResultAlsoAppliesItsScopeEffects() throws Exception {
        resolved(build("Example\n    ${answer}    Prepare Route\n"
                + "    Run Keyword    ${answer}\n    Run Keyword    ${published}\n",
                "Prepare Route\n    ${local}    Run Keyword    Select Route\n    RETURN    ${local}\n"
                        + "Select Route\n    ${data}    Create Dictionary    target=ExampleKeyword one\n"
                        + "    ${name}    Run Keyword    Get From Dictionary    ${data}    target\n"
                        + "    Set Test Variable    $published    ${name}\n    RETURN    ExampleKeyword two\n"
                        + "*** Settings ***\nLibrary    Collections\n"), "Example");
    }

    @Test void runtimeVariableFileArgumentsAreResolvedAndCachedPerInvocation() throws Exception {
        Files.writeString(root.resolve("routes.py"), "def get_variables(suffix):\n    return {'ROUTE': 'ExampleKeyword ' + suffix}\n");
        BuildResult result = build("Example\n"
                + "    ${mode}    Set Variable    one\n"
                + "    Run Keyword If    True    Import Variables    ${CURDIR}/routes.py    ${mode}\n"
                + "    Run Keyword    ${ROUTE}\n"
                + "    Import Variables    ${CURDIR}/routes.py    suffix=missing\n"
                + "    Run Keyword And Return Status    ${ROUTE}\n", MAKER);
        var calls = size(result, "Example").getUnresolvedCalls();
        assertEquals(1, calls.size());
        assertEquals("keyword_not_found", calls.get(0).getResolutionReason());
        assertEquals(List.of("ExampleKeyword missing"), calls.get(0).getResolvedKeywords());
    }

    @Test void knownStringsSelectNamesByMembershipInBothConditionalForms() throws Exception {
        resolved(build("Example\n    ${response}    Set Variable    code=\"VOLUME_NOT_FOUND\" in request\n"
                + "    ${name}    Run Keyword If    \"VOLUME_NOT_FOUND\" in \"\"\"${response}\"\"\""
                + "    Set Variable    ExampleKeyword one    ELSE    Set Variable    Missing Target\n"
                + "    Run Keyword    ${name}\n"
                + "    ${name}    Set Variable If    'error' not in $response    ExampleKeyword two    Missing Target\n"
                + "    Run Keyword    ${name}\n", MAKER), "Example");
    }

    @Test void runtimeVariableFilesReceiveKnownPrimitiveTypes() throws Exception {
        Files.writeString(root.resolve("routes.py"), "def get_variables(code, enabled):\n"
                + "    return {'ROUTE': 'ExampleKeyword one' if type(code) is int and code == 42 and enabled is True"
                + " else 'Missing Target'}\n");
        resolved(build("Example\n    ${enabled}    Run Keyword And Return Status    No Operation\n"
                + "    Import Variables    ${CURDIR}/routes.py    ${42}    ${enabled}\n"
                + "    Run Keyword    ${ROUTE}\n", MAKER), "Example");
    }

    @Test void branchCreatedContainersKeepAgreedProjectionsUntilARelevantMutation() throws Exception {
        String table = "Example\n    ${condition}    Get Time    epoch\n    IF    $condition\n"
                + "        ${row}    Create Dictionary    route=ExampleKeyword one    source=first\n"
                + "        ${rows}    Create List    ${row}\n    ELSE\n"
                + "        ${row}    Create Dictionary    route=ExampleKeyword one    source=second\n"
                + "        ${rows}    Create List    ${row}\n    END\n";
        resolved(build(table + "    Run Keyword    ${rows}[0][route]\n"
                + "    ${name}    Get From Dictionary    ${row}    route\n    Run Keyword    ${name}\n",
                COLLECTIONS_AND_STRING), "Example");
        unknown(build(table + "    Evaluate    $row.update(route=str(123))\n    Run Keyword    ${row}[route]\n",
                COLLECTIONS_AND_STRING));
    }

    @Test void nestedVariableNamesResolveBeforeReadingTheSelectedValue() throws Exception {
        Files.writeString(root.resolve("routes.json"), "{\"blue_ROUTE\":{\"name\":\"ExampleKeyword one\"}}");
        resolved(build("Example\n    ${color}    Set Variable    blue\n"
                + "    ${alias}    Set Variable    color\n    ${name}    Pick Route    ${${alias}}\n"
                + "    Run Keyword    ${name}\n",
                "Pick Route\n    [Arguments]    ${color}\n"
                        + "    IF    True\n        RETURN    ${${color}_ROUTE}[name]\n    END\n"
                        + "*** Settings ***\nVariables    routes.json\n"), "Example");
        unknown(build("Example\n    ${name}    Get Time\n    Run Keyword    ${${name}}\n", MAKER));
    }

    @Test void fullyKnownLoopRowsUseTheCollectionBudgetAndHonorEarlyExit() throws Exception {
        String items = "    one    two".repeat(12);
        resolved(build("Example\n    FOR    ${part}    IN" + items + "\n"
                + "        ${name}    Catenate    ExampleKeyword    ${part}\n    END\n    Run Keyword    ${name}\n"
                + "    FOR    ${target}    IN    ExampleKeyword one" + "    Missing Target".repeat(23)
                + "\n        Run Keyword    ${target}\n        BREAK\n    END\n", MAKER), "Example");
    }

    @Test void setupsAndTeardownsDoNotGetSilentlyIgnored() throws Exception {
        for(String phase : List.of("Setup", "Teardown"))
            unknown(build("Example\n    ${name}    Make Name\n    Run Keyword    ${name}\n",
                    "Make Name\n    [" + phase + "]    Evaluate    runtime_call()\n    RETURN    ExampleKeyword one\n"));
    }

    @Test void returnSequencesExpandInOrderAndKnownFixturesAreApplied() throws Exception {
        resolved(build("Example\n    ${first}    @{tail}    Pick Target\n"
                + "    Run Keyword    ${first}\n    Run Keyword    ${tail}[0]\n",
                "Pick Target\n    [Setup]    Set Local Variable    $first    ExampleKeyword one\n"
                        + "    [Teardown]    No Operation\n    ${rest}    Create List    ExampleKeyword two\n"
                        + "    RETURN    ${first}    @{rest}\n"), "Example");
        unknown(build("Example\n    ${name}    Pick Target\n    Run Keyword    ${name}\n",
                "Pick Target\n    ${source}    Get Time    epoch\n    IF    $source\n        RETURN    ExampleKeyword one\n    END\n"));
    }

    @Test void recursiveReturnBuildersTerminateWithoutInventingAValue() throws Exception {
        BuildResult result = build("Example\n    ${name}    Make Name\n    Run Keyword    ${name}\n",
                "Make Name\n    ${name}    Make Name\n    RETURN    ${name}\n");
        assertTimeoutPreemptively(java.time.Duration.ofSeconds(5), () -> unknown(result));
    }

    @Test void missingReturnedNameIsReportedAsMissingRatherThanDynamic() throws Exception {
        BuildResult result = build("Example\n    ${name}    Make Name\n    Run Keyword    ${name}\n",
                "Make Name\n    RETURN    Missing Keyword\n");
        var calls = size(result, "Example").getUnresolvedCalls();
        assertEquals(1, calls.size());
        assertEquals("keyword_not_found", calls.get(0).getResolutionReason());
        assertEquals(List.of("Missing Keyword"), calls.get(0).getResolvedKeywords());
    }

    @Test void unknownConditionalExpressionsInvalidateThePreviousValue() throws Exception {
        unknown(build("Example\n    ${name}    Set Variable    ExampleKeyword one\n"
                + "    Run Keyword If    unknown_expression()    No Operation\n    Run Keyword    ${name}\n", MAKER));
    }
}
