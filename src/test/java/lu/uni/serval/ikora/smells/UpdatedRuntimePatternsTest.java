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

class UpdatedRuntimePatternsTest {
    @TempDir Path directory;

    static Stream<Arguments> dispatches() {
        return Stream.of(
                Arguments.of("hex bytes", "${target}    Evaluate    bytes.fromhex('45 78706563746564').decode()"),
                Arguments.of("deque", "${target}    Evaluate    __import__('collections').deque(['Wrong', 'Expected']).pop()"),
                Arguments.of("Unicode normalization", "${target}    Evaluate    __import__('unicodedata').normalize('NFKC', 'Ｅxpected')"),
                Arguments.of("nested comprehension", "${target}    Evaluate    [v for row in [[], ['Expected'], ['Wrong']] for v in row][0]"),
                Arguments.of("item getter", "${target}    Evaluate    __import__('operator').itemgetter('key')({'key': 'Expected'})"),
                Arguments.of("JSON object access", "${target}    Evaluate    __import__('json').loads('{\"key\":\"Expected\"}').get('key')"),
                Arguments.of("dictionary default and write", "&{names}    Create Dictionary\n"
                        + "${value}    Call Method    ${names}    setdefault    target    Expected\n"
                        + "${target}    Call Method    ${names}    setdefault    target    Wrong"),
                Arguments.of("list copy", "@{names}    Create List    Expected\n${copy}    Call Method    ${names}    copy\n"
                        + "Set List Value    ${names}    0    Wrong\n${target}    Set Variable    ${copy}[0]"),
                Arguments.of("assigned dictionary filter", "&{names}    Create Dictionary    target=Expected    other=Wrong\n"
                        + "${unused}    Keep In Dictionary    ${names}    target\n${target}    Set Variable    ${names}[target]"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("dispatches")
    void selectsTheComputedKeyword(String label, String statements) {
        assertSelection(robot(statements + "\nRun Keyword    ${target}"), "Expected");
    }

    static Stream<Arguments> imports() {
        return Stream.of(
                Arguments.of("hex resource", "${name}    Evaluate    bytes.fromhex('6d61726b65722e7265736f75726365').decode()\n"
                        + "Import Resource    ${CURDIR}/${name}\nMarker"),
                Arguments.of("deque resource", "${name}    Evaluate    __import__('collections').deque(['marker.resource']).pop()\n"
                        + "Import Resource    ${CURDIR}/${name}\nMarker"),
                Arguments.of("dictionary default resource", "&{names}    Create Dictionary\n"
                        + "${name}    Call Method    ${names}    setdefault    target    marker.resource\n"
                        + "Import Resource    ${CURDIR}/${name}\nMarker"),
                Arguments.of("hex library", "${name}    Evaluate    bytes.fromhex('546f6f6c2e7079').decode()\n"
                        + "Import Library    ${CURDIR}/${name}\nLaunch"),
                Arguments.of("regexp alias", "${alias}    Evaluate    __import__('re').match('(Library)(Alias)', 'LibraryAlias').expand(r'\\\\1\\\\2')\n"
                        + "Import Library    ${CURDIR}/Tool.py    AS    ${alias}\nLibraryAlias.Launch"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("imports")
    void resolvesComputedRuntimeImports(String label, String body) throws Exception {
        Files.writeString(directory.resolve("marker.resource"), "*** Keywords ***\nMarker\n    No Operation\n");
        Files.writeString(directory.resolve("Tool.py"), "def launch(): pass\n");
        Path suite = Files.writeString(directory.resolve("suite.robot"), robot(body));
        var result = Builder.build(suite.toFile(), new BuildConfiguration(), true);
        var test = result.getProjects().iterator().next().getTestCases().iterator().next();
        assertEquals(0, new TestSizeCalculator().calculate(test).getUnresolvedCallCount());
        assertTrue(result.getErrors().isEmpty());
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void repeatedInvariantWorkFitsTheDefaultBudget(boolean assignments) {
        String repeated = assignments ? "        ${copy}    Set Variable    ${target}\n" : "        Run Keyword If    $True    ${target}\n";
        String body = "${target}    Set Variable    Expected\nFOR    ${outer}    IN RANGE    32\n"
                + "    FOR    ${inner}    IN RANGE    32\n" + repeated.repeat(assignments ? 24 : 26)
                + "        Run Keyword    ${target}\n    END\nEND\n"
                + (assignments ? "Run Keyword    ${copy}" : "Run Keyword    ${target}");
        assertSelection(robot(body), "Expected");
    }

    @Test void iteratorDependentCallsKeepTheirDistinctTargets() {
        assertSelection(robot("""
                FOR    ${outer}    IN RANGE    16
                    FOR    ${inner}    IN RANGE    2
                        Run Keyword If    $outer == 0    Expected    ELSE    Wrong
                    END
                END"""), "Expected", "Wrong");
    }

    private static void assertSelection(String robot, String... expected) {
        var test = Builder.build(robot, true).getProjects().iterator().next().getTestCases().iterator().next();
        var selected = new HashSet<String>();
        var result = new TestSizeCalculator().calculate(test, (call, keyword) -> {
            if(keyword instanceof UserKeyword user) selected.add(user.getName());
        });
        assertEquals(0, result.getUnresolvedCallCount(), () -> result.getUnresolvedCalls().toString());
        assertEquals(Set.of(expected), selected);
    }

    private static String robot(String body) {
        return "*** Settings ***\nLibrary    Collections\n*** Test Cases ***\nExample\n    "
                + body.strip().replace("\n", "\n    ")
                + "\n*** Keywords ***\nExpected\n    No Operation\nWrong\n    No Operation\n";
    }
}
