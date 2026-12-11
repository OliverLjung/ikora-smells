package lu.uni.serval.ikora.smells;

/* SPDX-License-Identifier: Apache-2.0 */

import com.fasterxml.jackson.databind.*;
import lu.uni.serval.ikora.core.builder.*;
import lu.uni.serval.ikora.core.model.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.*;
import java.io.*;
import java.util.*;
import java.util.stream.*;
import static org.junit.jupiter.api.Assertions.*;

class BuiltInCatalogTest {
    static Stream<Arguments> contracts() throws IOException {
        try(InputStream input = BuiltInCatalogTest.class.getResourceAsStream("/builtin-contract-cases.json")) {
            List<Arguments> cases = new ArrayList<>();
            for(JsonNode test : new ObjectMapper().readTree(input).path("cases")) {
                cases.add(Arguments.of(test.path("keyword").asText(), test.path("form").asText(), test, false));
                if(test.path("valid").asBoolean())
                    cases.add(Arguments.of(test.path("keyword").asText(), test.path("form").asText(), test, true));
            }
            return cases.stream();
        }
    }

    @ParameterizedTest(name="{0}: {1}, qualified={3}") @MethodSource("contracts")
    void robotVerifiedArgumentContracts(String name, String form, JsonNode contract, boolean qualified) {
        List<String> cells = new ArrayList<>();
        cells.add((qualified ? "BuiltIn." : "") + name);
        contract.path("args").forEach(arg -> cells.add(arg.asText()));
        BuildResult result = build("    " + String.join("    ", cells) + "\n");
        String errors = result.getErrors().inMemory().getAll().stream()
                .map(error -> error.getMessage()).collect(Collectors.joining("\n"));
        if(contract.path("valid").asBoolean()) assertTrue(result.getErrors().isEmpty(), errors);
        else {
            assertFalse(result.getErrors().inMemory().getSyntaxErrors().isEmpty(), name + " accepted invalid " + form);
            assertTrue(result.getErrors().inMemory().getUnhandledErrors().isEmpty(), errors);
        }
    }

    private BuildResult build(String body) {
        return Builder.build("*** Variables ***\n${audit}    value\n*** Test Cases ***\nAudit\n" + body +
                "*** Keywords ***\nAudit Keyword\n    [Arguments]    @{args}    &{kwargs}\n    No Operation\n", true);
    }

    @Test void runKeywordsWithoutAndLinksEachKeywordIndependently() {
        BuildResult result = build("    Run Keywords    No Operation    Audit Keyword\n");
        assertTrue(result.getErrors().isEmpty());
        KeywordCall call = result.getProjects().iterator().next().getTestCases().iterator().next()
                .getStep(0).getKeywordCall().orElseThrow();
        assertEquals(2, call.getArgumentList().size());
        assertTrue(call.getArgumentList().stream().allMatch(Argument::isKeywordCall));
    }

    @Test void runKeywordsReportsMissingKeywordAtAndSeparators() {
        assertFalse(build("    Run Keywords    AND    No Operation\n").getErrors().isEmpty());
        assertFalse(build("    Run Keywords    No Operation    AND\n").getErrors().isEmpty());
    }

    @Test void localVariablesResolveInsideTheDeclaringKeywordOnly() {
        BuildResult result = Builder.build("*** Test Cases ***\nAudit\n    Define Local\n    Other Keyword\n" +
                "*** Keywords ***\nDefine Local\n    Set Local Variable    ${local}    value\n    Log    ${local}\n" +
                "Other Keyword\n    Log    ${local}\n", true);
        assertTrue(result.getErrors().isEmpty());
        SourceFile file = result.getProjects().iterator().next().getSourceFiles().get(0);
        UserKeyword declaring = file.findUserKeyword("", Token.fromString("Define Local")).iterator().next();
        UserKeyword other = file.findUserKeyword("", Token.fromString("Other Keyword")).iterator().next();
        Variable inside = (Variable) declaring.getStep(1).getKeywordCall().orElseThrow().getArgumentList().get(0).getDefinition();
        Variable outside = (Variable) other.getStep(0).getKeywordCall().orElseThrow().getArgumentList().get(0).getDefinition();
        assertFalse(inside.getDefinition(Link.Import.BOTH).isEmpty());
        assertTrue(outside.getDefinition(Link.Import.BOTH).isEmpty());
    }

    @ParameterizedTest @ValueSource(strings={"Set Local Variable", "Set Test Variable", "Set Task Variable", "Set Suite Variable", "Set Global Variable"})
    void scopeSettersAcceptRobotNameFormsAndExistingVariablePromotion(String keyword) {
        for(String name : List.of("${audit}", "\\${audit}", "$audit")) {
            assertTrue(build("    " + keyword + "    " + name + "    one    two\n").getErrors().isEmpty(), name);
            BuildResult promotion = build("    " + keyword + "    " + name + "\n");
            assertTrue(promotion.getErrors().isEmpty(), () -> name + ": " + promotion.getErrors().inMemory().getAll().stream()
                    .map(e -> e.getMessage()).collect(Collectors.joining("; ")));
        }
        assertFalse(build("    " + keyword + "    $unknown\n").getErrors().isEmpty());
    }

    @Test void lowerCaseAndIsAnOrdinaryKeywordName() {
        BuildResult result = Builder.build("*** Test Cases ***\nAudit\n    Run Keywords    and    No Operation\n" +
                "*** Keywords ***\nand\n    No Operation\n", true);
        assertTrue(result.getErrors().isEmpty());
    }

    @Test void passExecutionIfConditionUsesTheExistingConditionExclusion() {
        BuildResult result = build("    Pass Execution If    True    message    tag1    tag2\n");
        assertTrue(result.getErrors().isEmpty());
        TestCase test = result.getProjects().iterator().next().getTestCases().iterator().next();
        lu.uni.serval.ikora.smells.visitors.HardCodedValuesVisitor visitor =
                new lu.uni.serval.ikora.smells.visitors.HardCodedValuesVisitor();
        visitor.visit(test, new lu.uni.serval.ikora.core.analytics.visitor.PathMemory());
        assertEquals(3, visitor.getNumberHardcodedValues()); // message and tags, excluding condition.
        assertEquals(4, visitor.getTotalArguments());
    }
}
