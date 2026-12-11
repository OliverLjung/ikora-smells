package lu.uni.serval.ikora.smells;

import java.nio.file.*;
import java.util.*;
import lu.uni.serval.ikora.core.BuildConfiguration;
import lu.uni.serval.ikora.core.analytics.TestSizeCalculator;
import lu.uni.serval.ikora.core.builder.*;
import lu.uni.serval.ikora.core.model.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class DataVariableFilesTest {
    @TempDir Path root;
    private Path write(String name, String text) throws Exception {
        Path path = root.resolve(name); Files.createDirectories(path.getParent()); Files.writeString(path, text); return path;
    }
    private BuildResult build(String settings, String body) throws Exception {
        Path suite = write("suite.robot", "*** Settings ***\n" + settings + "*** Test Cases ***\nExample\n" + body
                + "*** Keywords ***\nExampleKeyword/one\n    No Operation\nExampleKeyword/two\n    No Operation\n");
        return Builder.build(suite.toFile(), new BuildConfiguration(), true);
    }
    private TestSizeCalculator.Result size(BuildResult build) {
        return new TestSizeCalculator().calculate(build.getProjects().iterator().next().getTestCases().iterator().next());
    }
    private void resolved(BuildResult build) {
        assertTrue(build.getErrors().isEmpty(), () -> build.getErrors().getSourceErrors().toString());
        assertEquals(0, size(build).getUnresolvedCallCount());
    }
    private void dynamic(BuildResult build) {
        assertEquals(1, size(build).getUnresolvedCallCount());
        assertEquals("dynamic_target", size(build).getUnresolvedCalls().get(0).getResolutionReason());
    }

    @Test void yamlAndJsonScalarsResolveTheReportedStatusWrapperCase() throws Exception {
        for(String format : List.of("yaml", "yml", "YAML", "json", "JSON")) {
            write("vars." + format, format.equalsIgnoreCase("json") ? "{\"WORKDIR\":\"ExampleKeyword\",\"something\":\"one\"}"
                    : "WORKDIR: ExampleKeyword\nsomething: one\n");
            resolved(build("Variables    vars." + format + "\n", "    Run Keyword And Return Status    ${WORKDIR}/${something}\n"));
        }
    }
    @Test void variablesAreAvailableThroughNestedAndSiblingResourcesWithCycles() throws Exception {
        write("config/vars.yaml", "WORKDIR: ExampleKeyword\nsomething: one\n");
        write("resources/nested.resource", "*** Settings ***\nVariables    ../config/vars.yaml\nResource    dispatcher.resource\n");
        write("resources/dispatcher.resource", "*** Settings ***\nResource    nested.resource\n*** Keywords ***\nDispatch\n"
                + "    Run Keyword And Return Status    ${WORKDIR}/${something}\n");
        resolved(build("Resource    resources/dispatcher.resource\n", "    Dispatch\n"));
        write("resources/dispatcher.resource", "*** Keywords ***\nDispatch\n    Run Keyword    ${WORKDIR}/${something}\n");
        resolved(build("Resource    resources/dispatcher.resource\nResource    resources/nested.resource\n", "    Dispatch\n"));
    }
    @Test void dataValuesCanResolveFurtherResourceAndVariableImports() throws Exception {
        write("config/paths.yaml", "RESOURCE: resources/target.resource\nNEXT: config/names.json\n");
        write("config/names.json", "{\"NAME\":\"From Resource\"}");
        write("resources/target.resource", "*** Keywords ***\nFrom Resource\n    No Operation\n");
        resolved(build("Variables    config/paths.yaml\nVariables    ${NEXT}\nResource    ${RESOURCE}\n", "    Run Keyword    ${NAME}\n"));
    }
    @Test void importedDataPathsAreRelativeToTheResourceContainingTheImport() throws Exception {
        write("common/config.yaml", "NAME: From Resource\nRESOURCE: target.resource\n");
        write("common/target.resource", "*** Keywords ***\nFrom Resource\n    No Operation\n");
        write("common/importer.resource", "*** Settings ***\nVariables    ${CURDIR}/config.yaml\nResource    ${RESOURCE}\n");
        resolved(build("Resource    common/importer.resource\n", "    Run Keyword    ${NAME}\n"));
    }
    @Test void sourceTablesAndFirstImportWinWithoutDiscardingUnknownContainers() throws Exception {
        write("first.yaml", "NAME: ExampleKeyword/one\n");
        write("second.json", "{\"NAME\":\"Not Defined\"}");
        write("resource.resource", "*** Variables ***\n${NAME}    Not Defined\n");
        resolved(build("Variables    first.yaml\nVariables    second.json\nResource    resource.resource\n", "    Run Keyword    ${NAME}\n"));
        var missing = build("Resource    resource.resource\nVariables    first.yaml\n", "    Run Keyword    ${NAME}\n");
        assertEquals("keyword_not_found", size(missing).getUnresolvedCalls().get(0).getResolutionReason());
        resolved(build("Variables    second.json\n", "    Run Keyword    ${NAME}\n*** Variables ***\n${NAME}    ExampleKeyword/one\n"));
        write("first.yaml", "NAME: [ExampleKeyword/one]\n");
        dynamic(build("Variables    first.yaml\nVariables    second.json\n", "    Run Keyword    ${NAME}\n"));
    }
    @Test void dataKeysUseRobotNormalizationAndNestedMapKeysRemainCaseSensitive() throws Exception {
        write("vars.yaml", "work_dir: ExampleKeyword\nSOME THING: one\nconfig:\n  NAME: ExampleKeyword/one\n");
        resolved(build("Variables    vars.yaml\n", "    Run Keyword    ${WORK DIR}/${something}\n    Run Keyword    ${config.NAME}\n"));
        dynamic(build("Variables    vars.yaml\n", "    Run Keyword    ${config.name}\n"));
    }
    @Test void literalDataItemsCanSupplyPartsOfAKeywordPath() throws Exception {
        for(String format : List.of("yaml", "json")) {
            write("vars." + format, format.equals("json")
                    ? "{\"WORKDIR\":\"ExampleKeyword\",\"SCRIPTS\":{\"smoke\":[\"ignored\",\"one\"]}}"
                    : "WORKDIR: ExampleKeyword\nSCRIPTS:\n  smoke: [ignored, one]\n");
            String settings = "Variables    vars." + format + "\n";
            resolved(build(settings, "    Run Keyword And Return Status    ${WORKDIR}/${SCRIPTS}[smoke][-1]\n"));
            resolved(build(settings, "    ${selection}    Set Variable    smoke\n"
                    + "    Run Keyword And Return Status    ${WORKDIR}/${SCRIPTS}[${selection}][-1]\n"));
            for(String item : List.of("[Smoke][-1]", "[smoke][9]", "[${selection}][0]", "[smoke][0:1]"))
                dynamic(build(settings, "    Run Keyword And Return Status    ${WORKDIR}/${SCRIPTS}" + item + "\n"));
        }
    }
    @Test void aKnownScriptPathStillNeedsAKeywordDefinition() throws Exception {
        write("vars.json", "{\"WORKDIR\":\"scripts\",\"FILES\":{\"smoke\":\"script.py\"}}");
        write("scripts/script.py", "raise RuntimeError('This file must not be executed')\n");
        BuildResult result = build("Variables    vars.json\n", "    Run Keyword And Return Status    ${WORKDIR}/${FILES}[smoke]\n");
        var calls = size(result).getUnresolvedCalls();
        assertEquals(1, calls.size());
        assertEquals("keyword_not_found", calls.get(0).getResolutionReason());
        assertEquals(List.of("scripts/script.py"), calls.get(0).getResolvedKeywords());
    }
    @Test void yamlAnchorsMergesAndBlockStringsAreParsedAsData() throws Exception {
        write("vars.yaml", "base: &base\n  NAME: ExampleKeyword/one\nconfig:\n  <<: *base\nNAME: |-\n  ExampleKeyword/one\n");
        resolved(build("Variables    vars.yaml\n", "    Run Keyword    ${NAME}\n    Run Keyword    ${config.NAME}\n"));
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"${1}", "${True}", "${1.5}", "${None}"})
    void yamlMappingLookupPreservesTheKeyType(String key) throws Exception {
        write("vars.yaml", """
                targets:
                  true: ExampleKeyword/one
                  1.5: ExampleKeyword/one
                  null: ExampleKeyword/one
                  '1': Missing Keyword
                  'True': Missing Keyword
                  '1.5': Missing Keyword
                  'None': Missing Keyword
                """);
        resolved(build("Variables    vars.yaml\n", "    Run Keyword    ${targets}[" + key + "]\n"));
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"BOX.name", "BOX.target", "SIMPLE.name", "RECORD.name"})
    void pythonVariableFilesExposePlainAndConstantAttributes(String attribute) throws Exception {
        String python = System.getProperty("ikora.testPython");
        org.junit.jupiter.api.Assumptions.assumeTrue(python != null, "Configure the Robot Framework test interpreter");
        write("vars.py", """
                from collections import namedtuple
                from types import SimpleNamespace
                class Box:
                    def __init__(self):
                        self.name = "ExampleKeyword/one"
                    @property
                    def target(self):
                        return "ExampleKeyword/one"
                BOX = Box()
                SIMPLE = SimpleNamespace(name="ExampleKeyword/one")
                RECORD = namedtuple("Record", "name")("ExampleKeyword/one")
                """);
        var config = new BuildConfiguration();
        config.setLibdocPython(python);
        var suite = write("suite.robot", "*** Settings ***\nVariables    vars.py\n*** Test Cases ***\nExample\n"
                + "    Run Keyword    ${" + attribute + "}\n*** Keywords ***\nExampleKeyword/one\n    No Operation\n");
        resolved(Builder.build(suite.toFile(), config, true));
    }

    @Test void dottedPythonVariableModulesAreLoadedInEachSuiteDirectory() throws Exception {
        String python = System.getProperty("ikora.testPython");
        org.junit.jupiter.api.Assumptions.assumeTrue(python != null, "Configure the Robot Framework test interpreter");
        for(String name : List.of("Red", "Blue")) {
            write(name + "/unique_vars.py", "TARGET = '" + name + " Keyword'\n");
            write(name + "/suite.robot", "*** Settings ***\nVariables    unique_vars\n*** Test Cases ***\n" + name
                    + "\n    Run Keyword    ${TARGET}\n*** Keywords ***\n" + name + " Keyword\n    No Operation\n");
        }
        var config = new BuildConfiguration();
        config.setLibdocPython(python);
        var tests = Builder.build(root.toFile(), config, true).getProjects().iterator().next().getTestCases();
        assertEquals(2, tests.size());
        for(var test : tests) {
            var targets = new java.util.HashSet<String>();
            var size = new TestSizeCalculator().calculate(test, (call, keyword) -> {
                if(keyword instanceof lu.uni.serval.ikora.core.model.UserKeyword) targets.add(keyword.getName());
            });
            assertEquals(java.util.Set.of(test.getName() + " Keyword"), targets);
            assertEquals(0, size.getUnresolvedCallCount());
        }
    }

    @Test void pythonVariableImportDoesNotExecutePropertyCode() throws Exception {
        String python = System.getProperty("ikora.testPython");
        org.junit.jupiter.api.Assumptions.assumeTrue(python != null, "Configure the Robot Framework test interpreter");
        write("vars.py", """
                from pathlib import Path
                class Box:
                    @property
                    def target(self):
                        Path(__file__).with_suffix(".executed").touch()
                        return "No Operation"
                BOX = Box()
                """);
        var config = new BuildConfiguration();
        config.setLibdocPython(python);
        var suite = write("suite.robot", "*** Settings ***\nVariables    vars.py\n*** Test Cases ***\nExample\n"
                + "    Run Keyword    ${BOX.target}\n");
        dynamic(Builder.build(suite.toFile(), config, true));
        assertFalse(Files.exists(root.resolve("vars.executed")));
    }
    @Test void deepDataDoesNotHideShallowValuesInTheSameFile() throws Exception {
        write("vars.json", "{\"payload\":{\"deep\":" + "{\"next\":".repeat(1200) + "\"Wrong Keyword\""
                + "}".repeat(1200) + ",\"kept\":\"No Operation\"},\"target\":\"ExampleKeyword/one\"}");
        write("vars.yaml", "payload: {deep: " + "{next: ".repeat(53) + "Wrong Keyword" + "}".repeat(53)
                + ", kept: No Operation}\ntarget: ExampleKeyword/one\n");
        for(String file : List.of("vars.json", "vars.yaml")) {
            var result = build("Variables    " + file + "\n",
                    "    Run Keyword    ${TARGET}\n    Run Keyword    ${payload}[kept]\n"
                            + "    Run Keyword    ${payload}[deep]" + "[next]".repeat(53) + "\n");
            assertTrue(result.getErrors().isEmpty());
            dynamic(result);
            assertTrue(size(result).getUnresolvedCalls().get(0).getKeyword().startsWith("${payload}[deep]"));
        }
    }

    @Test void moderateYamlAliasesAreUsableAndTheHardLimitStillApplies() throws Exception {
        String start = "base: &item {name: ExampleKeyword/one}\nchoices: [";
        write("vars.yaml", start + "*item, ".repeat(50) + "*item]\n");
        resolved(build("Variables    vars.yaml\n", "    Run Keyword    ${choices}[50][name]\n"));

        write("vars.yaml", start + "*item, ".repeat(64) + "*item]\n");
        var limited = build("Variables    vars.yaml\n", "    Run Keyword    ${choices}[50][name]\n");
        assertTrue(limited.getErrors().getSourceErrors().values().stream()
                .flatMap(errors -> errors.getIoErrors().stream())
                .anyMatch(error -> error.getMessage().contains("yaml_alias_limit")));
        dynamic(limited);
    }

    @Test void jsonNonFiniteValuesAreUnknownWithoutHidingOtherVariables() throws Exception {
        write("vars.json", "{\"values\":[NaN,Infinity,-Infinity,1e400,\"ExampleKeyword/one\"],\"target\":\"No Operation\"}");
        var result = build("Variables    vars.json\n", "    Run Keyword    ${target}\n"
                + "    Run Keyword    ${values}[4]\n    Run Keyword    ${values}[0]\n");
        assertTrue(result.getErrors().isEmpty());
        dynamic(result);
        assertEquals("${values}[0]", size(result).getUnresolvedCalls().get(0).getKeyword());
    }

    @Test void exhaustedJsonContainerBudgetPreservesFollowingScalarAndRejectsTrailingData() throws Exception {
        String data = "{\"large\":{\"items\":[" + "0,".repeat(65_540) + "0],\"ignored\":{\"extra\":0}},"
                + "\"target\":\"ExampleKeyword/one\"}";
        write("vars.json", data);
        resolved(build("Variables    vars.json\n", "    Run Keyword    ${target}\n"));
        write("vars.json", data + " {}");
        var malformed = build("Variables    vars.json\n", "    Run Keyword    ${target}\n");
        assertFalse(malformed.getErrors().isEmpty());
        dynamic(malformed);
    }
    @Test void primitiveTypesAreNotFlattenedIntoContainerElements() throws Exception {
        write("vars.json", "{\"SUFFIX\":1,\"FLAG\":true,\"NOTHING\":null,\"LIST\":[\"No Operation\"]}");
        resolved(build("Variables    vars.json\n", "    Run Keyword    Number ${SUFFIX}\n    Run Keyword    Boolean ${FLAG}\n"
                + "    Run Keyword    Null ${NOTHING}\n*** Keywords ***\nNumber 1\n    No Operation\nBoolean True\n    No Operation\nNull None\n    No Operation\n"));
        dynamic(build("Variables    vars.json\n", "    Run Keyword    ${LIST}\n"));
    }
    @Test void dataStringsAreNotTreatedAsRobotVariableExpressions() throws Exception {
        write("vars.yaml", "NAME: '${OTHER}'\nOTHER: ExampleKeyword/one\n");
        dynamic(build("Variables    vars.yaml\n", "    Run Keyword    ${NAME}\n"));
        write("vars.yaml", "NAME: '${CURDIR}/hidden.resource'\n");
        BuildResult result = build("Variables    vars.yaml\nResource    ${NAME}\n", "    No Operation\n");
        assertFalse(result.getErrors().isEmpty());
        assertTrue(result.getProjects().iterator().next().getSourceFiles().stream()
                .noneMatch(f -> f.getSource().getAbsolutePath().contains("hidden.resource")));
    }
    @Test void malformedMissingAndNonMappingFilesProduceDiagnosticsWithoutCrashes() throws Exception {
        for(String name : List.of("bad.yaml", "bad.json")) {
            for(String content : List.of("[not_a_mapping]", "{broken", "null")) {
                write(name, content);
                BuildResult result = build("Variables    " + name + "\n", "    No Operation\n");
                assertFalse(result.getErrors().isEmpty());
                assertEquals(0, size(result).getUnresolvedCallCount());
            }
        }
        assertFalse(build("Variables    missing.yaml\n", "    No Operation\n").getErrors().isEmpty());
    }
    @Test void dataFilesRejectArgumentsAndExecutableTagsWithoutExecutingAnything() throws Exception {
        write("vars.yaml", "NAME: No Operation\n");
        assertFalse(build("Variables    vars.yaml    unexpected\n", "    No Operation\n").getErrors().isEmpty());
        write("vars.yaml", "NAME: !!java.net.URL ['https://example.invalid']\n");
        assertFalse(build("Variables    vars.yaml\n", "    No Operation\n").getErrors().isEmpty());
        write("vars.yaml", "loop: &loop [*loop]\n");
        assertFalse(build("Variables    vars.yaml\n", "    No Operation\n").getErrors().isEmpty());
    }
    @Test void loadingDataDoesNotCreateRobotSourceFilesOrArtificialLines() throws Exception {
        write("vars.yaml", "NAME: No Operation\n");
        BuildResult result = build("Variables    vars.yaml\n", "    Run Keyword    ${NAME}\n");
        resolved(result);
        assertEquals(1, result.getProjects().iterator().next().getSourceFiles().size());
        assertEquals(2, size(result).getTestSloc());
        assertEquals(2, size(result).getInclusiveSloc());
    }
    @Test void changedFilesAreReloadedInANewBuild() throws Exception {
        write("vars.yaml", "NAME: No Operation\n");
        resolved(build("Variables    vars.yaml\n", "    Run Keyword    ${NAME}\n"));
        write("vars.yaml", "NAME: Not Defined\n");
        assertEquals("keyword_not_found", size(build("Variables    vars.yaml\n", "    Run Keyword    ${NAME}\n"))
                .getUnresolvedCalls().get(0).getResolutionReason());
    }
    @Test void parserOnlyBuildsDoNotExecutePythonVariableFiles() throws Exception {
        Path sentinel = root.resolve("executed.txt");
        write("vars.py", "from pathlib import Path\nPath(r'" + sentinel + "').write_text('executed')\nNAME='No Operation'\n");
        Path suite = write("suite.robot", "*** Settings ***\nVariables    vars.py\n*** Test Cases ***\nExample\n    No Operation\n");
        Builder.build(suite.toFile(), new BuildConfiguration(), false);
        assertFalse(Files.exists(sentinel));
    }
    @Test void unresolvedMapAttributesAndItemsAreNotGuessedAsScalarValues() throws Exception {
        write("vars.yaml", "config:\n  items: No Operation\n  _private: No Operation\n  NAME: No Operation\n");
        for(String expression : List.of("${config.items}", "${config._private}", "${config}[missing]"))
            dynamic(build("Variables    vars.yaml\n", "    Run Keyword    " + expression + "\n"));
        dynamic(build("Variables    vars.yaml\n", "    ${config}    Set Variable    opaque\n    Run Keyword    ${config.NAME}\n"));
        dynamic(build("Variables    vars.yaml\n", "    Dispatch    opaque\n*** Keywords ***\nDispatch\n"
                + "    [Arguments]    ${config}\n    Run Keyword    ${config.NAME}\n"));
    }
    @Test void wholeTypedVariablesAreNotMistakenForStringKeywordNames() throws Exception {
        write("vars.json", "{\"NUMBER\":1,\"BOOL\":true,\"NULL\":null}");
        for(String variable : List.of("NUMBER", "BOOL", "NULL"))
            dynamic(build("Variables    vars.json\n", "    Run Keyword    ${" + variable + "}\n"
                    + "*** Keywords ***\n1\n    No Operation\nTrue\n    No Operation\nNone\n    No Operation\n"));
    }
    @Test void fixturesCannotLeaveStaleDataFileValuesInTheAnalysis() throws Exception {
        write("vars.yaml", "NAME: ExampleKeyword/one\n");
        var changed = build("Variables    vars.yaml\nSuite Setup    Set Global Variable    $NAME    changed\n",
                "    Run Keyword    ${NAME}\n");
        var calls = size(changed).getUnresolvedCalls();
        assertEquals(1, calls.size());
        assertEquals("keyword_not_found", calls.get(0).getResolutionReason());
        assertEquals(List.of("changed"), calls.get(0).getResolvedKeywords());
        var changedInTest = size(build("Variables    vars.yaml\nTest Setup    Set Test Variable    $NAME    changed\n",
                "    Run Keyword    ${NAME}\n")).getUnresolvedCalls();
        assertEquals(1, changedInTest.size());
        assertEquals("keyword_not_found", changedInTest.get(0).getResolutionReason());
        assertEquals(List.of("changed"), changedInTest.get(0).getResolvedKeywords());
        dynamic(build("Variables    vars.yaml\n", "    Dispatch\n*** Keywords ***\nDispatch\n"
                + "    [Setup]    Set Local Variable    $NAME    changed\n    Run Keyword    ${NAME}\n"));
        resolved(build("Variables    vars.yaml\nSuite Setup    Log    Ready\nTest Setup    No Operation\n",
                "    Run Keyword    ${NAME}\n"));
    }
}
