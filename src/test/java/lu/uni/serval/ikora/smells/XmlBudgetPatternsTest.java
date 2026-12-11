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
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.*;

class XmlBudgetPatternsTest {
    @TempDir Path directory;

    static Stream<Arguments> dispatches() {
        return Stream.of(
                Arguments.of("base64", "${target}    Evaluate    __import__('base64').b64decode('RXhwZWN0ZWQ=').decode()"),
                Arguments.of("base85", "${target}    Evaluate    __import__('base64').b85decode('MR;&!V{~O?').decode()"),
                Arguments.of("HTML character reference", "${target}    Evaluate    __import__('html').unescape('Expe&#x63;ted')"),
                Arguments.of("percent decoding", "${target}    Evaluate    __import__('urllib.parse', fromlist=['unquote']).unquote('%45xpected')"),
                Arguments.of("percent decoding with a truthy fromlist", "${target}    Evaluate    __import__('urllib.parse', fromlist=['']).unquote('%45xpected')"),
                Arguments.of("Unicode name", "${target}    Evaluate    __import__('unicodedata').lookup('LATIN CAPITAL LETTER E') + 'xpected'"),
                Arguments.of("XPath attribute filter", "${target}    Get Element Text    <r><p id='a'>Wrong</p><p id='b'>Expected</p></r>    ./p[@id='b']"),
                Arguments.of("last split", "@{pieces}    Split String From Right    extra:prefix:Expected    :    1\n${target}    Set Variable    ${pieces}[1]"),
                Arguments.of("compiled match", "${pattern}    Evaluate    __import__('re').compile('Target (.*)')\n"
                        + "${match}    Call Method    ${pattern}    match    Target Expected\n${target}    Call Method    ${match}    group    ${1}"),
                Arguments.of("quoted shell words", "${target}    Evaluate    __import__('shlex').split('Wrong \"Expected\"')[1]"),
                Arguments.of("scalar literal", "${target}    Evaluate    __import__('ast').literal_eval(\"'Expected'\")"),
                Arguments.of("string template", "${target}    Evaluate    __import__('string').Template('Ex' + chr(36) + 'word').substitute(word='pected')"),
                Arguments.of("child result", "${doc}    Parse XML    <root><child>Expected</child></root>\n"
                        + "${child}    Get Element    ${doc}    child\n${target}    Get Element Text    ${child}"),
                Arguments.of("unique leaf below repeated parents", "${target}    Get Element Text    <r><p/><p><name>Expected</name></p></r>    p/name"),
                Arguments.of("XML attribute", "${doc}    Parse XML    <root><child selected=\"Expected\"/></root>\n"
                        + "${target}    Get Element Attribute    ${doc}    selected    child"),
                Arguments.of("XML descendant text", "${doc}    Parse XML    <root>Ex<child>pec</child>ted</root>\n"
                        + "${target}    Get Element Text    ${doc}"),
                Arguments.of("substring line filter", "${target}    Get Lines Containing String    Wrong\\nExpected    pec"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("dispatches")
    void selectsTheActualDefinition(String label, String statements) {
        assertSelection(robot(statements + "\nRun Keyword    ${target}"));
    }

    static Stream<Arguments> imports() {
        String resource = "\nImport Resource    ${CURDIR}/${name}\nMarker";
        return Stream.of(
                Arguments.of("XML resource", "${xml}    Parse XML    <config><name>chosen.resource</name></config>\n"
                        + "${name}    Get Element Text    ${xml}    name" + resource),
                Arguments.of("XML library", "${name}    Get Element Attribute    <config name=\"Tool.py\"/>    name\n"
                        + "Import Library    ${CURDIR}/${name}\nLaunch"),
                Arguments.of("XML alias", "${alias}    Get Element Attribute    <config name=\"Chosen\"/>    name\n"
                        + "Import Library    ${CURDIR}/Tool.py    AS    ${alias}\nChosen.Launch"),
                Arguments.of("base64 resource", "${name}    Evaluate    __import__('base64').b64decode('Y2hvc2VuLnJlc291cmNl').decode()" + resource),
                Arguments.of("ROT13 resource", "${name}    Evaluate    __import__('codecs').decode('pubfra.erfbhepr', 'rot_13')" + resource),
                Arguments.of("dictionary pop resource", "${paths}    Create Dictionary    key=chosen.resource\n"
                        + "${name}    Call Method    ${paths}    pop    key" + resource),
                Arguments.of("HTML resource", "${name}    Evaluate    __import__('html').unescape('chosen&#46;resource')" + resource));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("imports")
    void resolvesRuntimeImports(String label, String body) throws Exception {
        Files.writeString(directory.resolve("chosen.resource"), "*** Keywords ***\nMarker\n    No Operation\n");
        Files.writeString(directory.resolve("Tool.py"), "def launch(): pass\n");
        var suite = Files.writeString(directory.resolve("suite.robot"), robot(body));
        var result = Builder.build(suite.toFile(), new BuildConfiguration(), true);
        var test = result.getProjects().iterator().next().getTestCases().iterator().next();
        assertEquals(0, new TestSizeCalculator().calculate(test).getUnresolvedCallCount());
        assertTrue(result.getErrors().isEmpty());
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void resolvesInvariantLoopUnderTheDefaultBudget(boolean evaluate) {
        String repeated = evaluate ? "        ${scratch}    Evaluate    2 - 1\n"
                : "        Should Be Equal    ${target}    Expected\n";
        String body = "${target}    Set Variable    Expected\nFOR    ${outer}    IN RANGE    32\n"
                + "    FOR    ${inner}    IN RANGE    32\n" + repeated.repeat(24) + "        Run Keyword    ${target}\n    END\nEND";
        assertSelection(robot(body));
    }

    @ParameterizedTest
    @ValueSource(strings = {"abs($n) == 0", "$n in {0: 'yes'}", "($n << 1) == 0"})
    void selectsTheReachableBranchForBoundedPrimitiveConditions(String condition) {
        assertSelection(robot("${n}=    Set Variable    ${0}\nIF    " + condition
                + "\n    Expected\nELSE\n    Wrong\nEND"));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "FOR    ${i}    IN RANGE    1025\n    Run Keyword    ${target}\nEND",
            "${i}=    Set Variable    ${0}\nWHILE    $i < 20\n    ${target}=    Set Variable    Expected\n"
                    + "    ${i}=    Evaluate    $i + 1\nEND\nRun Keyword    ${target}"
    })
    void preservesExactSelectionAcrossBoundedAndInvariantLoops(String statements) {
        assertSelection(robot("${target}=    Set Variable    Expected\n" + statements));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "${doc}    Parse XML    <root><child>Wrong</child></root>\n${child}    Get Element    ${doc}    child\nSet Element Text    ${child}    Expected",
            "${doc}    Parse XML    <!DOCTYPE root [<!ENTITY dynamic 'Expected'>]><root>&dynamic;</root>",
            "${doc}    Parse XML    <root>Wrong</root>\n${alias}    Set Variable    ${doc}\nSet Element Text    ${alias}    Expected"
    })
    void doesNotSelectATargetFromUnsupportedOrMutatedXml(String statements) {
        var test = Builder.build(robot(statements + "\n${target}    Get Element Text    ${doc}\nRun Keyword    ${target}"), true)
                .getProjects().iterator().next().getTestCases().iterator().next();
        var calls = new TestSizeCalculator().calculate(test).getUnresolvedCalls();
        assertEquals(1, calls.size());
        assertEquals("dynamic_target", calls.get(0).getResolutionReason());
    }

    private static void assertSelection(String robot) {
        var test = Builder.build(robot, true).getProjects().iterator().next().getTestCases().iterator().next();
        var selected = new HashSet<String>();
        var result = new TestSizeCalculator().calculate(test, (call, keyword) -> {
            if(keyword instanceof UserKeyword user) selected.add(user.getName());
        });
        assertEquals(0, result.getUnresolvedCallCount(), () -> result.getUnresolvedCalls().toString());
        assertEquals(Set.of("Expected"), selected);
    }

    private static String robot(String body) {
        return "*** Settings ***\nLibrary    XML\nLibrary    String\n*** Test Cases ***\nExample\n    "
                + body.strip().replace("\n", "\n    ") + "\n*** Keywords ***\nExpected\n    No Operation\nWrong\n    Fail\n";
    }
}
