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

import static org.junit.jupiter.api.Assertions.*;

class RuntimeDataDispatchTest {
    @TempDir Path directory;

    static Stream<Arguments> expressions() {
        return Stream.of(
                Arguments.of("list unpacking", "${target}    Evaluate    [*['Wrong'], *['Expected']][-1]"),
                Arguments.of("JSON decoding", "${target}    Evaluate    __import__('json').loads('\"Expected\"')"),
                Arguments.of("byte sequence", "${target}    Evaluate    bytes([69,120,112,101,99,116,101,100]).decode()"),
                Arguments.of("regex search", "${target}    Evaluate    __import__('re').search(r'<(.+)>', '<Expected>').group(1)"),
                Arguments.of("dictionary pop", "&{names}    Create Dictionary    first=Wrong    last=Expected\n"
                        + "${pair}    Call Method    ${names}    popitem\n${target}    Set Variable    ${pair}[1]"),
                Arguments.of("list pop", "@{names}    Create List    Wrong    Expected\n${target}    Call Method    ${names}    pop"),
                Arguments.of("regex capture", "@{matches}    Get Regexp Matches    [Expected]    \\\\[(.*?)\\\\]    1\n"
                        + "${target}    Set Variable    ${matches}[0]"),
                Arguments.of("count in a slice", "@{names}    Create List    Wrong    Expected    Wrong\n"
                        + "${i}    Count Values In List    ${names}    Wrong    end=2\n${target}    Set Variable    ${names}[${i}]"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("expressions")
    void dispatchesToTheComputedDefinition(String label, String statements) {
        var result = Builder.build(suite(statements + "\nRun Keyword    ${target}"), true);
        var test = result.getProjects().iterator().next().getTestCases().iterator().next();
        var names = new HashSet<String>();
        var size = new TestSizeCalculator().calculate(test, (call, keyword) -> {
            if(keyword instanceof UserKeyword user) names.add(user.getName());
        });
        assertEquals(0, size.getUnresolvedCallCount(), () -> size.getUnresolvedCalls().toString());
        assertEquals(Set.of("Expected"), names);
    }

    static Stream<Arguments> fileImports() {
        return Stream.of(
                Arguments.of("plain text", "selected.resource", "${name}    Get File    ${CURDIR}/input.txt", false),
                Arguments.of("binary data", "selected.resource", "${bytes}    Get Binary File    ${CURDIR}/input.txt\n"
                        + "${name}    Decode Bytes To String    ${bytes}    UTF-8", false),
                Arguments.of("configuration", "resource=selected.resource\r\n", "${config}    Get File    ${CURDIR}/input.txt\n"
                        + "@{matches}    Get Regexp Matches    ${config}    (?<=resource=)[a-z.]+\n"
                        + "${name}    Set Variable    ${matches}[0]", false),
                Arguments.of("literal pathlib read", "selected.resource", "${name}    Evaluate    __import__(\"pathlib\").Path(r'''${CURDIR}''', 'input.txt').read_text()", false),
                Arguments.of("library name", " Selected.py\r\n", "${text}    Get File    ${CURDIR}/input.txt\n"
                        + "${name}    Strip String    ${text}", true));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("fileImports")
    void resolvesFileDrivenImports(String label, String content, String statements, boolean library) throws Exception {
        Files.writeString(directory.resolve("input.txt"), content);
        Files.writeString(directory.resolve("selected.resource"), "*** Keywords ***\nMarker\n    No Operation\n");
        Files.writeString(directory.resolve("Selected.py"), "def marker(): pass\n");
        Path file = Files.writeString(directory.resolve("suite.robot"), suite(statements + "\nImport "
                + (library ? "Library" : "Resource") + "    ${CURDIR}/${name}\nMarker"));
        var result = Builder.build(file.toFile(), new BuildConfiguration(), true);
        assertTrue(result.getErrors().isEmpty());
        var test = result.getProjects().iterator().next().getTestCases().iterator().next();
        assertEquals(0, new TestSizeCalculator().calculate(test).getUnresolvedCallCount());
    }

    @Test void cannotUseOutsideOrPotentiallyRewrittenFilesAsConstants() throws Exception {
        Path root = Files.createDirectory(directory.resolve("checkout"));
        Files.writeString(directory.resolve("outside.txt"), "Expected");
        Files.writeString(root.resolve("inside.txt"), "Expected");
        Path file = Files.writeString(root.resolve("suite.robot"), suite("""
                ${outside}    Get File    ${CURDIR}/../outside.txt
                Run Keyword    ${outside}
                Create File    ${CURDIR}/inside.txt    Wrong
                ${inside}    Get File    ${CURDIR}/inside.txt
                Run Keyword    ${inside}"""));
        var result = Builder.build(file.toFile(), new BuildConfiguration(), true);
        var test = result.getProjects().iterator().next().getTestCases().iterator().next();
        var calls = new TestSizeCalculator().calculate(test).getUnresolvedCalls();
        assertEquals(2, calls.size());
        assertTrue(calls.stream().allMatch(call -> call.getResolutionReason().equals("dynamic_target")));
    }

    private static String suite(String body) {
        return "*** Settings ***\nLibrary    OperatingSystem\nLibrary    String\nLibrary    Collections\n"
                + "*** Test Cases ***\nExample\n    " + body.strip().replace("\n", "\n    ")
                + "\n*** Keywords ***\nExpected\n    No Operation\nWrong\n    Fail\n";
    }
}
