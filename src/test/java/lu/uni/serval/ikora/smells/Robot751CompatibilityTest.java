package lu.uni.serval.ikora.smells;

import com.fasterxml.jackson.databind.*;
import java.nio.file.*;
import java.util.*;
import java.util.stream.*;
import lu.uni.serval.ikora.core.*;
import lu.uni.serval.ikora.core.builder.*;
import lu.uni.serval.ikora.core.model.*;
import lu.uni.serval.ikora.core.analytics.TestSizeCalculator;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class Robot751CompatibilityTest {
    @TempDir Path root;
    private BuildResult build(Path file) {
        BuildResult result=Builder.build(file.toFile(),new BuildConfiguration(),true);
        assertTrue(result.getErrors().isEmpty(),()->result.getErrors().getSourceErrors().values().stream().flatMap(e->e.getAll().stream()).map(e->e.getMessage()).collect(Collectors.joining("; ")));
        for(Project project:result.getProjects()) for(TestCase test:project.getTestCases())
            assertEquals(0,new TestSizeCalculator().calculate(test).getUnresolvedCallCount(),test.getName());
        return result;
    }
    private Path write(String name,String text) throws Exception {
        Path file=root.resolve(name);Files.writeString(file,text);return file;
    }
    private TestCase single(BuildResult result) { return result.getProjects().iterator().next().getTestCases().iterator().next(); }

    @Test void testAndTaskMetadataAreDataNotKeywordCalls() throws Exception {
        for(String section:List.of("Test Cases","Tasks")) {
            TestCase test=single(build(write("metadata.robot","*** "+section+" ***\nExample\n    [Metadata]    Issue    4409\n    ...    multiple    cells\n    [Metadata]    Empty\n    No Operation\n")));
            assertEquals(2,test.getMetadata().size());assertEquals(1,test.getStepCount());
            assertEquals("Issue",test.getMetadata().get(0).getName());
        }
    }
    @Test void markdownPreservesPhysicalLinesAndColumnsAcrossIndentedFences() throws Exception {
        String data="# Description\n\n  ```robotframework\n  *** Test Cases ***\n  Example\n      No Operation\n  ```\n\n~~~robot\n*** Keywords ***\nHelper\n    No Operation\n~~~~\n";
        Path file=write("suite.robot.md",data);TestCase test=single(build(root));
        assertEquals(5,test.getDefinitionToken().getLine());assertEquals(2,test.getDefinitionToken().getStartOffset());
        assertEquals(6,test.getStep(0).getDefinitionToken().getLine());assertEquals(6,test.getStep(0).getDefinitionToken().getStartOffset());
        assertEquals(data,Files.readString(file));
    }
    @Test void explicitMarkdownResourceAndMultipleFencesAreParsed() throws Exception {
        write("helper.resource.md","Prose is ignored\n```robot\n*** Keywords ***\nHelper\n    No Operation\n```\n```python\n*** Test Cases ***\nNot Robot\n```\n");
        Path suite=write("suite.robot.md","```robotframework\n*** Settings ***\nResource    ${CURDIR}/helper.resource.md\n```\nMore prose\n~~~ROBOT start=3\n*** Test Cases ***\nExample\n    Helper\n~~~\n");
        assertEquals(1,build(suite).getProjects().iterator().next().getTestCases().size());
    }
    @Test void ordinaryMarkdownDocumentationIsNotDiscoveredByDefault() throws Exception {
        write("README.md","```robot\n*** Test Cases ***\nDocumentation Example\n    Unknown Keyword\n```\n");
        write("suite.robot","*** Test Cases ***\nActual Test\n    No Operation\n");
        assertEquals("Actual Test",single(build(root)).getName());
    }
    @Test void secretTypedVariablesAndOlderTypedSyntaxRemainParseable() throws Exception {
        build(write("typed.robot","*** Variables ***\n${TOKEN: Secret}    %{=fictional-token}\n@{NUMBERS: int}    1    2\n*** Test Cases ***\nExample\n    VAR    ${another: Secret}    %{=other-fictional-token}\n    Log Many    ${TOKEN}    ${another}    @{NUMBERS}\n"));
    }
    @Test void literalPrefixedNamesAreFallbacksWhenThereIsNoSuffix() throws Exception {
        TestCase test=single(build(write("bdd.robot","language: fi\n*** Test Cases ***\nExample\n    Given Exact\n    Oletetaan Exact\n    ${result}=    Oletetaan Exact\n    Run Keyword    Given Exact\n    Run Keyword    Given No Operation\n*** Keywords ***\nGiven Exact\n    No Operation\nOletetaan Exact\n    No Operation\n")));
        try(SuiteAnalysisContext frame=SuiteAnalysisContext.forTest(test)) {
            assertEquals("Given Exact",((KeywordCall)test.getStep(0)).getKeyword().orElseThrow().getName());
            assertEquals("Oletetaan Exact",((KeywordCall)test.getStep(1)).getKeyword().orElseThrow().getName());
            assertEquals("Oletetaan Exact",((Assignment)test.getStep(2)).getKeywordCall().orElseThrow().getKeyword().orElseThrow().getName());
        }
    }
    @Test void localizedPrefixesRequireTheFilesOwnLanguageDeclaration() throws Exception {
        TestCase test=single(build(write("literal.robot","*** Test Cases ***\nExample\n    Kun Literal\n*** Keywords ***\nKun Literal\n    No Operation\n")));
        assertEquals("Kun Literal",test.getStep(0).getDefinitionToken().getText());
    }

    @Test void legacyColonForLoopSyntaxStillWorks() throws Exception {
        build(write("legacy.robot","*** Test Cases ***\nExample\n    :FOR    ${value}    IN    one    two\n    \\    Log    ${value}\n"));
    }

    @Test void assignmentSignsAllowInternalEqualsAndMultipleInlineIfTargets() throws Exception {
        TestCase test = single(build(write("assignment.robot", """
                *** Variables ***
                ${=}=    =
                *** Test Cases ***
                Example
                    ${first}    ${second} =    IF    True    Create List    one    two
                    Log    ${=}
                """)));
        assertEquals(ControlBlock.Kind.IF, ((ControlBlock) test.getStep(0)).getKind());
    }

    @Test void validSuffixTakesPriorityOverAmbiguousLiteralPrefixedNames() throws Exception {
        write("a.resource","*** Keywords ***\nGiven Exact\n    No Operation\n");
        write("b.resource","*** Keywords ***\nGiven Exact\n    No Operation\n");
        Path input=write("ambiguous.robot","*** Settings ***\nResource    a.resource\nResource    b.resource\n*** Test Cases ***\nExample\n    Given Exact\n*** Keywords ***\nExact\n    No Operation\n");
        TestCase test=single(Builder.build(input.toFile(),new BuildConfiguration(),true));
        var size=new TestSizeCalculator().calculate(test);assertEquals(0,size.getUnresolvedCallCount());
    }

    @Test void unicodeMarkdownIndentationAndLocalizedBddSeparatorsPreserveCoordinates() throws Exception {
        Path file=write("unicode.robot.md","\u00a0```robot\nlanguage: fi\n\u00a0*** Test Cases ***\n\u00a0Example\n\u00a0    Kun\u00a0No Operation\n\u00a0```\n");
        TestCase test=single(build(file));
        assertEquals(9,test.getStep(0).getDefinitionToken().getStartOffset());
        assertEquals("WHEN",((KeywordCall)test.getStep(0)).getGherkin().getType().name());
    }

    @Test void metadataDoesNotChangeAnyOfTheNineteenSmellMetrics() throws Exception {
        Path file=write("metrics.robot","*** Test Cases ***\nExample\n    Should Be Equal    one    one\n");
        BuildResult before=build(file);TestCase original=single(before);
        SmellConfiguration first=new SmellConfiguration();
        first.setClones(lu.uni.serval.ikora.core.analytics.clones.KeywordCloneDetection.findClones(before.getProjects()));
        Map<SmellMetric.Type,SmellResult> expected=new HashMap<>();
        for(var metric:SmellDetector.all().computeMetrics(original,first)) expected.put(metric.getType(),metric);
        write("metrics.robot","*** Test Cases ***\nExample\n    [Metadata]    Issue    4409\n    Should Be Equal    one    one\n");
        BuildResult after=build(file);SmellConfiguration second=new SmellConfiguration();
        second.setClones(lu.uni.serval.ikora.core.analytics.clones.KeywordCloneDetection.findClones(after.getProjects()));
        for(var metric:SmellDetector.all().computeMetrics(single(after),second)) {
            assertEquals(expected.get(metric.getType()).getRawValue(),metric.getRawValue(),metric.getType().name());
            assertEquals(expected.get(metric.getType()).getNormalizedValue(),metric.getNormalizedValue(),metric.getType().name());
        }
    }

    @Test void directoryDiscoveryIncludesUppercaseRobotAndCompoundMarkdownExtensions() throws Exception {
        write("upper.ROBOT","*** Test Cases ***\nUpper\n    No Operation\n");
        write("mixed.ROBOT.MD","```robot\n*** Test Cases ***\nMarkdown Upper\n    No Operation\n```\n");
        assertEquals(2,build(root).getProjects().iterator().next().getTestCases().size());
    }

    @Test void ambiguousBddSuffixCannotBeHiddenByALiteralPrefixedName() throws Exception {
        write("a.resource","*** Keywords ***\nExact\n    No Operation\n");
        write("b.resource","*** Keywords ***\nExact\n    No Operation\n");
        Path input=write("ambiguous.robot","*** Settings ***\nResource    a.resource\nResource    b.resource\n*** Test Cases ***\nExample\n    Given Exact\n*** Keywords ***\nGiven Exact\n    No Operation\n");
        TestCase test=single(Builder.build(input.toFile(),new BuildConfiguration(),true));
        assertEquals(1,new TestSizeCalculator().calculate(test).getUnresolvedCallCount());
    }
    @Test void rangeCanGroupMultipleVariablesAndAcceptExpandedBounds() throws Exception {
        build(write("range.robot","*** Variables ***\n@{bounds}    0    4\n*** Test Cases ***\nExample\n    FOR    ${a}    ${b}    IN RANGE    @{bounds}\n        No Operation\n    END\n"));
    }

    @Test void trailingMultilineMetadataRetainsItsPhysicalSourceRange() throws Exception {
        TestCase test=single(build(write("trailing.robot","*** Test Cases ***\nExample\n    No Operation\n    [Metadata]    Issue    first\n    ...    second\n")));
        var size=new TestSizeCalculator().calculate(test);
        assertEquals(4,size.getTestLoc());assertEquals(4,size.getTestSloc());
        assertEquals(5,test.getMetadata().get(0).getRange().getEnd().getLine());
    }

    @Test void translatedSettingsDoNotRenameLiteralNamesOrArgumentValues() throws Exception {
        TestCase test=single(build(write("literal.robot","language: fi\n*** Testit ***\n[Dokumentaatio]\n    Log    [Argumentit]\n    Run Keyword    [Argumentit]\n*** Avainsanat ***\n[Argumentit]\n    No Operation\n")));
        assertEquals("[Dokumentaatio]",test.getName());
    }
    @Test void translatedInlineDefinitionSettingsMatchOrdinarySettings() throws Exception {
        build(write("inline.robot","language: fi\n*** Testit ***\nExample    [Dokumentaatio]    Inline docs\n    Helper    value\n*** Avainsanat ***\nHelper    [Argumentit]    ${value}\n    Log    ${value}\n"));
    }

    @TestFactory Stream<DynamicTest> everyBuiltInLanguageHasHeadersSettingsAndBddSupport() throws Exception {
        JsonNode catalog=new ObjectMapper().readTree(getClass().getResourceAsStream("/robot-languages.json"));
        List<DynamicTest> tests=new ArrayList<>();
        for(JsonNode language:catalog.get("languages")) {
            String code=language.get("code").asText();
            tests.add(DynamicTest.dynamicTest(code,()->{
                String header="",settingsHeader="",doc="",prefix="";
                for(Iterator<Map.Entry<String,JsonNode>> i=language.get("headers").fields();i.hasNext();) { var e=i.next();if(e.getValue().asText().equals("Test Cases")) {header=e.getKey();break;} }
                for(Iterator<Map.Entry<String,JsonNode>> i=language.get("settings").fields();i.hasNext();) { var e=i.next();if(e.getValue().asText().equals("Documentation")) {doc=e.getKey();break;} }
                for(Iterator<Map.Entry<String,JsonNode>> i=language.get("prefixTypes").fields();i.hasNext();) { var e=i.next();if(e.getValue().asText().equals("GIVEN")) {prefix=e.getKey();break;} }
                for(Iterator<Map.Entry<String,JsonNode>> i=language.get("headers").fields();i.hasNext();) { var e=i.next();if(e.getValue().asText().equals("Settings")) {settingsHeader=e.getKey();break;} }
                Path file=write(code+".robot","language: "+code+"\n*** "+settingsHeader+" ***\n"+doc+"    Suite docs\n*** "+header+" ***\nExample\n    ["+doc+"]    A test\n    "+prefix+" No Operation\n");
                TestCase test=single(build(file));assertEquals(1,test.getStepCount());
                assertEquals(4+prefix.length()+1,test.getStep(0).getDefinitionToken().getStartOffset());
                assertEquals("GIVEN",((KeywordCall)test.getStep(0)).getGherkin().getType().name());
            }));
        }
        return tests.stream();
    }

    private BuildResult healthy(String source, int count) {
        BuildResult result = Builder.build(source, true);
        assertTrue(result.getErrors().isEmpty(), () -> result.getErrors().inMemory().getAll().stream().map(error -> error.getMessage()).toList().toString());
        var tests = result.getProjects().iterator().next().getTestCases();
        assertEquals(count, tests.size());
        for(TestCase test : tests) assertEquals(0, new TestSizeCalculator().calculate(test).getUnresolvedCallCount());
        return result;
    }

    @Test void sectionHeadersAllowAdditionalCells() {
        healthy("*** Settings ***    ignored header\nDocumentation    Example\n*** Test Cases ***    INPUT    OUTPUT\nExample\n    No Operation\n", 1);
    }
    @Test void legacySectionHeadersAllowAdditionalCells() {
        healthy("*Settings*    *Value*\nDocumentation    Example\n* Test Cases    name\nExample\n    No Operation\n", 1);
    }
    @Test void inlineTestStepsAndKeywordSettingsAreRetained() {
        healthy("*** Test Cases ***\nExample    Helper    value\n*** Keywords ***\nHelper    [Arguments]    ${argument}\n    Should Be Equal    ${argument}    value\n", 1);
    }
    @Test void inlineDocumentationAndInlineKeywordBodiesWork() {
        healthy("*** Test Cases ***\nExample    [Documentation]    Inline documentation\n    Helper\n*** Keywords ***\nHelper    No Operation\n", 1);
    }
    @Test void unicodeWhitespaceUsesRobotCellSeparators() {
        for(String space : new String[]{"\u00a0", "\u1680", "\u2003", "\u3000"})
            healthy("*** Test Cases ***\nExample\n" + space + space + "No Operation\n", 1);
    }
    @Test void emptyAndNoneFixturesAreValid() {
        healthy("*** Settings ***\nSuite Setup\nTest Teardown    ${NONE}\n*** Test Cases ***\nExample\n    [Setup]\n    [Teardown]    NONE\n    Helper\n*** Keywords ***\nHelper\n    [Setup]    ${None}\n    No Operation\n", 1);
    }
    @Test void fixtureNamesMayBeVariables() {
        healthy("*** Variables ***\n${setup}    No Operation\n*** Settings ***\nSuite Setup    ${setup}\n*** Test Cases ***\nExample\n    [Setup]    ${setup}\n    No Operation\n", 1);
    }
    @Test void metadataAllowsMultipleCellsAndEmptyValues() {
        healthy("*** Settings ***\nMetadata    Name    Value in    multiple    columns\nMetadata    Empty\n*** Test Cases ***\nExample\n    No Operation\n", 1);
    }
    @Test void lateSuiteTemplateRetainsAllRowArguments() {
        var result = Builder.build("""
                *** Test Cases ***
                Example
                    Target    Action
                *** Settings ***
                Test Template    Invoke With Prefix
                *** Keywords ***
                Invoke With Prefix
                    [Arguments]    ${prefix}    ${suffix}
                    Run Keyword    ${prefix} ${suffix}
                Target Action
                    No Operation
                """, true);
        var test = result.getProjects().iterator().next().getTestCases().iterator().next();
        var selected = new java.util.HashSet<String>();
        var size = new lu.uni.serval.ikora.core.analytics.TestSizeCalculator().calculate(test, (call, keyword) -> {
            if(keyword instanceof lu.uni.serval.ikora.core.model.UserKeyword) selected.add(keyword.getName());
        });
        assertEquals(java.util.Set.of("Invoke With Prefix", "Target Action"), selected);
        assertEquals(0, size.getUnresolvedCallCount());
    }

    @Test void suiteTemplatesAcceptVariableFirstCellsAndCanBeDisabled() {
        healthy("*** Settings ***\nTest Template    Log\n*** Variables ***\n${value}    one\n*** Test Cases ***\nTemplated\n    ${value}\nNormal\n    [Template]    NONE\n    No Operation\n", 2);
    }
    @Test void unicodePipeCellsAndControlSeparatorsAreRecognized() {
        healthy("*** Test Cases ***\nExample\n|\u00a0|\u00a0No Operation\u00a0|\n    FOR    ${i}    IN\u00a0RANGE    1\n        No Operation\n    END\n    IF    False\n        No Operation\n    ELSE\u3000IF    True\n        No Operation\n    END\n", 1);
    }
    @Test void namesStartingAndEndingWithVariablesAreNotAssignments() {
        healthy("*** Variables ***\n${first}    one\n${second}    two\n*** Test Cases ***\nExample\n    ${first} matches ${second}\n*** Keywords ***\n${left} matches ${right}\n    No Operation\n", 1);
    }
}
