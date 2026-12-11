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
import lu.uni.serval.ikora.core.parser.TokenScanner;
import lu.uni.serval.ikora.core.analytics.resolver.ValueResolver;
import lu.uni.serval.ikora.core.analytics.resolver.StaticScope;
import lu.uni.serval.ikora.core.model.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import java.util.*;
import java.util.stream.Collectors;
import static org.junit.jupiter.api.Assertions.*;

class CoreCompatibilityTest {
    @Test void linkedTestsReuseTheStaticDeclarationSearchWithinEachSource() {
        var source = new Source("definitions");
        var project = new Project(source);
        var scans = new java.util.concurrent.atomic.AtomicInteger();
        var files = new ArrayList<SourceFile>();
        for(int i = 0; i < 2; i++) files.add(new SourceFile(project, new Source("source " + i)) {
            @Override public List<VariableAssignment> getVariables() {
                scans.incrementAndGet();
                return super.getVariables();
            }
        });
        project.finishRuntimeKeywordLinking();
        for(int i = 0; i < 20; i++) for(SourceFile file : files)
            assertNull(StaticVariableLookup.find(file, "${missing}"));
        assertEquals(2, scans.get());
    }

    @Test void linkedTestsReuseTheStaticScopeWriteCheck() {
        var source = new Source("scope");
        var project = new Project(source);
        var file = new SourceFile(project, source);
        var definitions = new SourceNodeTable<UserKeyword>();
        var keyword = new UserKeyword(Token.fromString("Shared"));
        definitions.add(keyword);
        file.setKeywordTable(definitions);
        var tests = new SourceNodeTable<TestCase>();
        tests.add(new TestCase(Token.fromString("First")));
        tests.add(new TestCase(Token.fromString("Second")));
        file.setTestCaseTable(tests);
        var scans = new java.util.concurrent.atomic.AtomicInteger();
        project.finishRuntimeKeywordLinking();
        for(TestCase test : tests) try(var context = SuiteAnalysisContext.forTest(test)) {
            assertTrue(SuiteAnalysisContext.mayWriteScope(keyword, () -> scans.incrementAndGet() > 0));
        }
        assertEquals(1, scans.get());
    }

    @Test void distinctLiteralKeywordNamesDoNotScanTheOtherDefinitions() {
        var source = new Source("definitions");
        var file = new SourceFile(new Project(source), source);
        var definitions = new SourceNodeTable<UserKeyword>();
        var comparisons = new java.util.concurrent.atomic.AtomicInteger();
        List<UserKeyword> indexed = new ArrayList<>();
        for(int i = 0; i < 2_000; i++) {
            var keyword = new UserKeyword(Token.fromString("Select item " + i)) {
                @Override public boolean matches(Token name) {
                    comparisons.incrementAndGet();
                    return super.matches(name);
                }
            };
            indexed.add(keyword);
            definitions.add(keyword);
        }
        file.setKeywordTable(definitions);
        var scope = new StaticScope(new LibraryResources(), List.of(file), null);
        for(int i = 0; i < 300; i++)
            assertEquals(Set.of(indexed.get(i)), scope.findUserKeywords(file, "", Token.fromString("SELECT_ITEM_" + i)));
        assertEquals(0, comparisons.get());
    }

    private BuildResult build(String body, String keywords) {
        return Builder.build("*** Test Cases ***\nExample\n" + body + "\n*** Keywords ***\n" + keywords, true);
    }
    private void noErrors(BuildResult result) {
        assertTrue(result.getErrors().isEmpty(), () -> result.getErrors().inMemory().getAll().stream()
                .map(e -> e.getClass().getSimpleName() + ": " + e.getMessage()).collect(Collectors.joining("\n")));
    }
    @Test void defaultDeclarationsRetainNameAndSource() {
        BuildResult result = build("    Config\n", "Config\n    [Arguments]    ${debug}=False    ${timeout}=10m    ${text}=a=b\n    Log    ${debug}\n");
        noErrors(result);
        UserKeyword keyword = result.getProjects().iterator().next().findUserKeyword("<IN_MEMORY>", "Config").iterator().next();
        assertEquals(3, keyword.getArguments().size());
        assertEquals("${debug}", keyword.getArguments().get(0).getDefinitionToken().getText());
        assertTrue(keyword.getArguments().get(0).getTokens().asList().stream().anyMatch(t -> t.getText().equals("${debug}=False")));
    }
    @Test void emptyScalarHasEmptyLiteralAndPosition() {
        BuildResult result = Builder.build("*** Variables ***\n${empty}\n*** Test Cases ***\nExample\n    Log    ${empty}\n", true);
        noErrors(result);
        SourceFile file = result.getProjects().iterator().next().getFiles().values().iterator().next();
        VariableAssignment assignment = file.findVariable(Token.fromString("${empty}")).iterator().next();
        assertEquals(1, assignment.getValues().size());
        assertTrue(assignment.getValues().get(0).isLiteral());
        Token token = assignment.getValues().get(0).getDefinitionToken();
        assertEquals("", token.getText());
        assertEquals(assignment.getDefinitionToken().getLine(), token.getLine());
    }
    @ParameterizedTest @ValueSource(strings={"    ", ""})
    void documentationContinuesFromKeywordAndTestNames(String indent) {
        BuildResult result = Builder.build("*** Test Cases ***\nExample\n" + indent
                + "...    [Documentation]    Test docs\n    Helper\n*** Keywords ***\nHelper\n" + indent
                + "...    [Documentation]    Keyword docs\n    No Operation\n", true);
        noErrors(result);
        Project project = result.getProjects().iterator().next();
        TestCase test = project.getTestCases().iterator().next();
        UserKeyword helper = project.getUserKeywords().iterator().next();
        assertEquals("Test docs", test.getDocumentation().getText());
        assertEquals("Keyword docs", helper.getDocumentation().getText());
        assertEquals(1, test.getSteps().size());
        assertEquals(1, helper.getSteps().size());
    }
    @ParameterizedTest @ValueSource(strings={"@{items}", "&{options}", "${first}    @{items}", "${first}    &{options}", "@{items}    &{options}"})
    void variadicUserKeywords(String parameters) {
        String args = parameters.startsWith("${first}") ? "    first" : "";
        args += parameters.contains("@{items}") ? "    one    two    three" : "    a=one    b=two    c=three";
        noErrors(build("    Collect" + args + "\n", "Collect\n    [Arguments]    " + parameters + "\n    No Operation\n"));
    }
    @Test void kwargsRejectPositionalValues() {
        BuildResult result = build("    Collect    one\n", "Collect\n    [Arguments]    &{options}\n    No Operation\n");
        assertFalse(result.getErrors().inMemory().getSyntaxErrors().isEmpty());
    }
    @Test void fixedArgumentsStillRejectExcess() {
        BuildResult result = build("    Fixed    one    two\n", "Fixed\n    [Arguments]    ${one}\n    No Operation\n");
        assertFalse(result.getErrors().inMemory().getSyntaxErrors().isEmpty());
    }
    @Test void variadicBuiltIn() { noErrors(build("    Log Many    one    two    three\n", "")); }
    @ParameterizedTest @ValueSource(strings={"Test", "Suite", "Global"})
    void scopePromotion(String scope) {
        noErrors(build("    ${existing}=    Set Variable    value\n    Set " + scope + " Variable    ${existing}\n", ""));
    }
    @ParameterizedTest @ValueSource(strings={"Test", "Suite", "Global"})
    void unknownPromotionRemainsError(String scope) {
        assertFalse(build("    Set " + scope + " Variable    ${unknown}\n", "").getErrors().isEmpty());
        assertFalse(build("    Set " + scope + " Variable\n", "").getErrors().isEmpty());
    }
    @Test void ordinaryNamesAreNormalized() {
        noErrors(build("    nO_oPeRaTiOn\n    my_keyword\n", "My Keyword\n    No Operation\n"));
        assertFalse(ValueResolver.matches("My Keyword", "Other Keyword"));
        assertTrue(ValueResolver.matches("Select ${item}", "Select a_b"));
        assertFalse(ValueResolver.matches("Select ${item}", "Select_a_b"));
    }
    @Test void documentationEndingWithEmptyContinuation() {
        TestCase test = Helpers.getTestCase("*** Test Cases ***\nExample\n    [Documentation]    Text\n    ...\n    No Operation\n", "Example");
        assertEquals("Text", test.getDocumentation().getText());
    }
    @Test void scannerCanSkipTrailingTokens() {
        Tokens tokens = new Tokens();
        tokens.add(Token.fromString("text"));
        tokens.add(Token.fromString("...").setType(Token.Type.CONTINUATION));
        Iterator<Token> iterator = TokenScanner.from(tokens).skipTypes(Token.Type.CONTINUATION).iterator();
        assertTrue(iterator.hasNext());
        assertEquals("text", iterator.next().getText());
        assertFalse(iterator.hasNext());
        assertFalse(iterator.hasNext());
        assertThrows(NoSuchElementException.class, iterator::next);
    }
    @ParameterizedTest @ValueSource(strings={"*Keywords", "** Keywords ***", "**** Keywords ****"})
    void variableLengthSectionHeaders(String header) {
        noErrors(Builder.build("*** Variables ***\n${empty}\n" + header
                + "\nMy Keyword\n    No Operation\n*** Test Cases ***\nExample\n    My Keyword\n", true));
    }
    @Test void unknownExternalSignaturesDoNotImplyZeroArguments() {
        noErrors(Builder.build("*** Settings ***\nLibrary    OperatingSystem\n*** Test Cases ***\nExample\n    Remove Files    one    two\n", true));
    }
    @Test void fixedBuiltInStillRejectsExcess() {
        assertFalse(build("    No Operation    one\n", "").getErrors().inMemory().getSyntaxErrors().isEmpty());
    }

    @ParameterizedTest @ValueSource(strings={"Log Many", "Create List", "Set Variable"})
    void verifiedVariadicBuiltIns(String name) {
        noErrors(build("    " + name + "    one    two    three\n", ""));
    }
    @ParameterizedTest @ValueSource(strings={"Test", "Suite", "Global"})
    void scopeSettersAcceptMultipleValues(String scope) {
        noErrors(build("    Set " + scope + " Variable    ${items}    one    two    three\n", ""));
    }
    @Test void fixedListParameterDoesNotBecomeVariadic() {
        assertFalse(build("    Should Not Be Empty    one    two    three    four\n", "").getErrors().inMemory().getSyntaxErrors().isEmpty());
    }
    @Test void emptyCollectionsHaveNoElements() {
        BuildResult result = Builder.build("*** Variables ***\n@{items}\n&{options}\n", false);
        noErrors(result);
        SourceFile file = result.getProjects().iterator().next().getFiles().values().iterator().next();
        assertTrue(file.findVariable(Token.fromString("@{items}")).iterator().next().getValues().isEmpty());
        assertTrue(file.findVariable(Token.fromString("&{options}")).iterator().next().getValues().isEmpty());
    }
    @Test void variadicsWithNamedOnlyParameter() {
        noErrors(build("    Collect    one    two    flag=yes    other=value\n",
                "Collect\n    [Arguments]    @{items}    ${flag}=no    &{options}\n    No Operation\n"));
    }

    @Test void unresolvedCallsIdentifyTheKeyword() {
        BuildResult result = build("    Company Keyword That Is Missing\n", "");
        assertTrue(result.getErrors().inMemory().getSymbolErrors().stream()
                .anyMatch(e -> e.getMessage().contains("Company Keyword That Is Missing")));
    }
    @Test void malformedParametersAreStillReported() {
        assertFalse(build("    Broken\n", "Broken\n    [Arguments]    not-a-variable=False\n    No Operation\n")
                .getErrors().inMemory().getSyntaxErrors().isEmpty());
    }

}
