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

class BroadValueSourcesTest {
    @TempDir Path directory;

    static Stream<Arguments> values() {
        return Stream.of(
                Arguments.of("CSV column", "Evaluate    next(__import__('csv').reader(['Wrong,Expected']))[1]", "Expected"),
                Arguments.of("stream", "Evaluate    __import__('io').StringIO('Expected').read()", "Expected"),
                Arguments.of("base32 bytes", "Evaluate    __import__('base64').b32decode('J5FQ====').decode()", "OK"),
                Arguments.of("repeated query key", "Evaluate    __import__('urllib.parse', fromlist=['parse_qs']).parse_qs('k=&k=Wrong&k=Ex%70ected')['k'][1]", "Expected"),
                Arguments.of("enum member", "Evaluate    __import__('enum').Enum('Targets', {'pick':'Expected'}).pick.value", "Expected"),
                Arguments.of("namespace attribute", "Evaluate    __import__('operator').attrgetter('k')(__import__('types').SimpleNamespace(k='Expected'))", "Expected"),
                Arguments.of("method arguments inside list", "Evaluate    [operator.add('Ex','pected')][0]    modules=operator", "Expected"),
                Arguments.of("calendar addition", "Add Time To Date    2024-02-28    2 days    result_format=%Y-%m-%d", "2024-03-01"),
                Arguments.of("calendar subtraction", "Subtract Time From Date    2024-03-01    1 hour    result_format=%d.%m %H", "29.02 23"),
                Arguments.of("singleton choice", "Evaluate    __import__('random').Random(-3).choice(('Expected',))", "Expected"),
                Arguments.of("Python calendar", "Evaluate    __import__('datetime').datetime(2024,2,29,6,7).strftime('%Y-%m-%d %H:%M')", "2024-02-29 06:07"),
                Arguments.of("SHA-256", "Evaluate    __import__('hashlib').sha256(b'hello').hexdigest()",
                        "2cf24dba5fb0a30e26e83b2ac5b9e29e1b161e5c1fa7425e73043362938b9824"),
                Arguments.of("methodcaller", "Evaluate    __import__('operator').methodcaller('title')('expected')", "Expected"),
                Arguments.of("partial", "Evaluate    __import__('functools').partial(str.replace, 'Expec_ted')('_', '')", "Expected"),
                Arguments.of("Counter", "Evaluate    __import__('collections').Counter(['Wrong','Expected','Expected']).most_common(1)[0][0]", "Expected"),
                Arguments.of("dataclass", "Evaluate    __import__('dataclasses').asdict(__import__('dataclasses').make_dataclass('D', [('other', int), ('name', str)])(5, 'Expected'))['name']",
                        "Expected"),
                Arguments.of("Robot calendar", "Convert Date    2024-02-29    result_format=%d.%m.%Y", "29.02.2024"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("values")
    void selectsTheActualDefinition(String label, String operation, String expected) {
        assertSelection(robot("${target}    " + operation + "\nRun Keyword    ${target}", expected), expected);
    }

    @ParameterizedTest
    @ValueSource(strings = {"__import__('statistics').mean([0,2,2])", "__import__('decimal').Decimal('1.9')", "__import__('fractions').Fraction(-5, -3)"})
    void selectsTheNumericIndex(String expression) {
        String steps = "${index}    Evaluate    int(" + expression + ")\n@{names}    Create List    Wrong    Expected\n"
                + "Run Keyword    ${names}[${index}]";
        assertSelection(robot(steps, "Expected"), "Expected");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "@{items}    Create List    Wrong    Expected\n${i}    Get Index From List    ${items}    Expected\nRun Keyword    ${items}[${i}]",
            "&{data}    Create Dictionary    name=Expected\n${alias}    Set Variable    ${data}\n"
                    + "${target}    Call Method    ${data}    pop    name\nRun Keyword    ${target}\n"
                    + "${fallback}    Get From Dictionary    ${alias}    name    default=Expected\nRun Keyword    ${fallback}",
            "${parts}    Call Method    prefix:Expected    partition    :\nRun Keyword    ${parts}[2]",
            "&{map}    Create Dictionary    name=Expected\n${target}    Call Method    {name}    format_map    ${map}\nRun Keyword    ${target}"
    })
    void selectsTheResultOfBoundedCollectionOperations(String body) {
        assertSelection(robot(body, "Expected"), "Expected");
    }

    static Stream<Arguments> handlers() {
        return Stream.of(
                Arguments.of("regexp", "Expected", "^Exp.*    type=REGEXP", "Run Keyword    ${message}"),
                Arguments.of("glob", "Expected", "Exp*    type=GLOB", "Run Keyword    ${message}"),
                Arguments.of("split message", "prefix: Expected", "prefix: *    type=GLOB",
                        "${parts}    Split String    ${message}    :${SPACE}\n    Run Keyword    ${parts}[1]"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("handlers")
    void bindsTheSelectedHandlersMessage(String label, String message, String matcher, String steps) {
        String body = "TRY\n    Fail    " + message + "\nEXCEPT    " + matcher + "    AS    ${message}\n    " + steps + "\nEND";
        assertSelection(robot(body, "Expected"), "Expected");
    }

    static Stream<Arguments> imports() {
        return Stream.of(
                Arguments.of("CSV resource", "Evaluate    next(__import__('csv').reader(['wrong,2024']))[1]", "Import Resource    ${CURDIR}/${name}.resource\nMarker"),
                Arguments.of("form query alias", "Evaluate    __import__('urllib.parse', fromlist=['parse_qs']).parse_qs('a=Alias&b=skip')['a'][0]",
                        "Import Library    ${CURDIR}/Tool.py    AS    ${name}\nAlias.Launch"),
                Arguments.of("Robot date resource", "Convert Date    2024-02-29    result_format=%Y", "Import Resource    ${CURDIR}/${name}.resource\nMarker"),
                Arguments.of("Python date resource", "Evaluate    __import__('datetime').datetime(2024,2,29).strftime('%Y')",
                        "Import Resource    ${CURDIR}/${name}.resource\nMarker"),
                Arguments.of("singleton resource", "Evaluate    __import__('random').Random(7).choice(['2024'])",
                        "Import Resource    ${CURDIR}/${name}.resource\nMarker"),
                Arguments.of("methodcaller resource", "Evaluate    __import__('operator').methodcaller('replace', '_', '')('20_24')",
                        "Import Resource    ${CURDIR}/${name}.resource\nMarker"),
                Arguments.of("Counter library", "Evaluate    __import__('collections').Counter(['Tool.py']).most_common(1)[0][0]",
                        "Import Library    ${CURDIR}/${name}\nLaunch"),
                Arguments.of("Robot date alias", "Convert Date    2024-02-29    result_format=%Y",
                        "Import Library    ${CURDIR}/Tool.py    AS    Year${name}\nYear2024.Launch"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("imports")
    void resolvesComputedImport(String label, String operation, String steps) throws Exception {
        Files.writeString(directory.resolve("2024.resource"), "*** Keywords ***\nMarker\n    No Operation\n");
        Files.writeString(directory.resolve("Tool.py"), "def launch(): pass\n");
        var suite = Files.writeString(directory.resolve("suite.robot"), robot("${name}    " + operation + "\n" + steps, "Expected"));
        var result = Builder.build(suite.toFile(), new BuildConfiguration(), true);
        var test = result.getProjects().iterator().next().getTestCases().iterator().next();
        assertEquals(0, new TestSizeCalculator().calculate(test).getUnresolvedCallCount());
        assertTrue(result.getErrors().isEmpty());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "Convert Date    2024-02-29    result_format=%Y",
            "Evaluate    __import__('statistics').mean([0,2])",
            "Evaluate    next(__import__('csv').reader(['value']))[0]",
            "Parse XML    <root>value</root>",
            "Get From Dictionary    ${data}    x",
            "Evaluate    __import__('random').Random(7).choice(['value'])"
    })
    void resolvesInvariantLoopUnderTheDefaultBudget(String operation) {
        String repeated = ("        ${scratch}    " + operation + "\n").repeat(24);
        assertSelection(robot("${target}    Set Variable    Expected\n&{data}    Create Dictionary    x=value\n"
                + "FOR    ${outer}    IN RANGE    32\n    FOR    ${inner}    IN RANGE    32\n"
                + repeated + "        Run Keyword    ${target}\n    END\nEND", "Expected"), "Expected");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "Evaluate    __import__('random').Random(7).choice(['Wrong', 'Expected'])",
            "Evaluate    __import__('datetime').datetime(2024,2,29).strftime('%B')",
            "Evaluate    __import__('base64').b32decode('INVALID=').decode()",
            "Evaluate    __import__('statistics').mean([])",
            "Convert Date    2024-02-30    result_format=%Y"
    })
    void doesNotSelectFromUnsupportedValues(String operation) {
        var test = Builder.build(robot("${target}    " + operation + "\nRun Keyword    ${target}", "Expected"), true)
                .getProjects().iterator().next().getTestCases().iterator().next();
        var calls = new TestSizeCalculator().calculate(test).getUnresolvedCalls();
        assertEquals(1, calls.size());
        assertEquals("dynamic_target", calls.get(0).getResolutionReason());
    }

    @ParameterizedTest
    @ValueSource(strings = {"print('Expected')", "print(input())", "print('Expected')    stdout=output.txt"})
    void onlyInfersLiteralStdoutFromConfiguredInterpreter(String command) throws Exception {
        String body = "${result}    Run Process    ${PYTHON}    -c    " + command + "\nRun Keyword    ${result.stdout}";
        var config = new BuildConfiguration();
        var python = Path.of(System.getProperty("ikora.testPython", "python")).toAbsolutePath().toString();
        config.setLibdocPython(python);
        config.setImportVariables(java.util.Map.of("PYTHON", python));
        var suite = Files.writeString(directory.resolve("suite.robot"),
                robot(body, "Expected").replace("Library    XML", "Library    Process"));
        var test = Builder.build(suite.toFile(), config, true).getProjects().iterator().next().getTestCases().iterator().next();
        var selected = new HashSet<String>();
        var result = new TestSizeCalculator().calculate(test, (call, keyword) -> {
            if(keyword instanceof UserKeyword user) selected.add(user.getName());
        });
        boolean literal = command.equals("print('Expected')");
        assertEquals(literal ? 0 : 1, result.getUnresolvedCallCount());
        assertEquals(literal ? Set.of("Expected") : Set.of(), selected);
    }

    private static void assertSelection(String robot, String expected) {
        var test = Builder.build(robot, true).getProjects().iterator().next().getTestCases().iterator().next();
        var selected = new HashSet<String>();
        var result = new TestSizeCalculator().calculate(test, (call, keyword) -> {
            if(keyword instanceof UserKeyword user) selected.add(user.getName());
        });
        assertEquals(0, result.getUnresolvedCallCount());
        assertEquals(Set.of(expected), selected);
    }

    private static String robot(String body, String expected) {
        return "*** Settings ***\nLibrary    DateTime\nLibrary    XML\nLibrary    String\nLibrary    Collections\n"
                + "*** Test Cases ***\nExample\n    " + body.strip().replace("\n", "\n    ")
                + "\n*** Keywords ***\n" + expected + "\n    No Operation\nWrong\n    Fail\n";
    }
}
