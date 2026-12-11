package lu.uni.serval.ikora.smells;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;
import java.util.stream.Stream;
import lu.uni.serval.ikora.core.BuildConfiguration;
import lu.uni.serval.ikora.core.analytics.TestSizeCalculator;
import lu.uni.serval.ikora.core.builder.Builder;
import lu.uni.serval.ikora.core.model.UserKeyword;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.*;

class WrapperReturnsTest {
    @TempDir Path directory;

    @ParameterizedTest
    @ValueSource(strings = {
            "Run Keyword And Expect Error    STARTS: Ex    Fail    msg=Expected",
            "Wait Until Keyword Succeeds    3 times    0.1 seconds    Set Variable    Expected",
            "Run Keyword And Continue On Failure    Set Variable    Expected",
            "Evaluate    '{1} {0}'.format(*('Target', 'Expected'))",
            "Evaluate    ''.join(__import__('itertools').chain('Expected', [' Target']))",
            "Evaluate    list(filter(None, ['', 0, False, 'Expected Target']))[0]",
            "Evaluate    __import__('base64').urlsafe_b64decode('QT8_RXhwZWN0ZWQgVGFyZ2V0').decode().replace('A??', '')"
    })
    void dispatchesToTheActualDefinition(String expression) {
        String selection = expression.startsWith("Evaluate") ? "${target}" : "${target} Target";
        assertSelection(robot("${target}    " + expression + "\nRun Keyword    " + selection));
    }

    @Test
    void carriesRetriedValueThroughTestSetup() {
        assertSelection(robot("[Setup]    Choose\nRun Keyword    ${target}")
                + "Choose\n    ${name}    Wait Until Keyword Succeeds    1x    0s    Set Variable    Expected Target\n"
                + "    Set Test Variable    \\${target}    ${name}\n");
    }

    static Stream<Arguments> imports() {
        return Stream.of(
                Arguments.of("retry resource", "Wait Until Keyword Succeeds    1x    0s    Set Variable    chosen.resource",
                        "Import Resource    ${CURDIR}/${name}\nMarker"),
                Arguments.of("continue resource", "Run Keyword And Continue On Failure    Set Variable    chosen.resource",
                        "Import Resource    ${CURDIR}/${name}\nMarker"),
                Arguments.of("expected error resource", "Run Keyword And Expect Error    *.resource    Fail    chosen.resource",
                        "Import Resource    ${CURDIR}/${name}\nMarker"),
                Arguments.of("retry library", "Wait Until Keyword Succeeds    1x    0s    Set Variable    Tool.py",
                        "Import Library    ${CURDIR}/${name}\nLaunch"),
                Arguments.of("continue alias", "Run Keyword And Continue On Failure    Set Variable    Chosen",
                        "Import Library    ${CURDIR}/Tool.py    AS    ${name}\nChosen.Launch"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("imports")
    void resolvesComputedImport(String label, String operation, String steps) throws Exception {
        Files.writeString(directory.resolve("chosen.resource"), "*** Keywords ***\nMarker\n    No Operation\n");
        Files.writeString(directory.resolve("Tool.py"), "def launch(): pass\n");
        var suite = Files.writeString(directory.resolve("suite.robot"), robot("${name}    " + operation + "\n" + steps));
        var result = Builder.build(suite.toFile(), new BuildConfiguration(), true);
        var test = result.getProjects().iterator().next().getTestCases().iterator().next();
        assertEquals(0, new TestSizeCalculator().calculate(test).getUnresolvedCallCount());
        assertTrue(result.getErrors().isEmpty());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "${scratch}    Wait Until Keyword Succeeds    1x    0s    Set Variable    sample",
            "${status}    ${scratch}    Run Keyword And Ignore Error    Set Variable    sample",
            "${scratch}    Call Method    sample    upper",
            "${scratch}    Convert To Upper Case    sample"
    })
    void resolvesInvariantLoopUnderTheDefaultBudget(String statement) {
        String repeated = ("        " + statement + "\n").repeat(24);
        assertSelection(robot("${target}    Set Variable    Expected Target\nFOR    ${outer}    IN RANGE    32\n"
                + "    FOR    ${inner}    IN RANGE    32\n" + repeated + "        Run Keyword    ${target}\n    END\nEND"));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "Run Keyword And Expect Error    Elsewhere*    Fail    Expected Target",
            "Wait Until Keyword Succeeds    0x    0s    Set Variable    Expected Target",
            "Run Keyword And Continue On Failure    Set Variable    ${UNKNOWN}",
            "Evaluate    '{} {1}'.format('Expected', 'Target')"
    })
    void leavesUnsupportedWrapperOutcomesUnresolved(String expression) {
        var test = Builder.build(robot("${target}    " + expression + "\nRun Keyword    ${target}"), true)
                .getProjects().iterator().next().getTestCases().iterator().next();
        var calls = new TestSizeCalculator().calculate(test).getUnresolvedCalls();
        assertEquals(1, calls.size());
        assertEquals("dynamic_target", calls.get(0).getResolutionReason());
    }

    private static void assertSelection(String robot) {
        var test = Builder.build(robot, true).getProjects().iterator().next().getTestCases().iterator().next();
        var selected = new HashSet<String>();
        var result = new TestSizeCalculator().calculate(test, (call, keyword) -> {
            if(keyword instanceof UserKeyword user && call.getDefinitionToken().getText().contains("${target}"))
                selected.add(user.getName());
        });
        assertEquals(0, result.getUnresolvedCallCount());
        assertEquals(Set.of("Expected Target"), selected);
    }

    private static String robot(String body) {
        return "*** Settings ***\nLibrary    String\n*** Test Cases ***\nExample\n    "
                + body.strip().replace("\n", "\n    ") + "\n*** Keywords ***\nExpected Target\n    No Operation\n"
                + "Wrong Target\n    Fail\n";
    }
}
