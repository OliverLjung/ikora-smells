/*
 *
 *     Copyright © 2019 - 2022 University of Luxembourg
 *
 *     Licensed under the Apache License, Version 2.0 (the "License")
 *     you may not use this file except in compliance with the License.
 *     You may obtain a copy of the License at
 *
 *         http://www.apache.org/licenses/LICENSE-2.0
 *
 *     Unless required by applicable law or agreed to in writing, software
 *     distributed under the License is distributed on an "AS IS" BASIS,
 *     WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 *     See the License for the specific language governing permissions and
 *     limitations under the License.
 */
package lu.uni.serval.ikora.core.analytics.resolver;

import lu.uni.serval.ikora.core.builder.BuildResult;
import lu.uni.serval.ikora.core.builder.Builder;
import lu.uni.serval.ikora.core.model.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class ValueResolverTest {
    @ParameterizedTest
    @CsvSource({
            "Input password, Input password",
            "input password, INPUT PASSWORD",
            "${password}, ${password_field}"
    })
    void testMatchTrue(String lefText, String rightText){
        Token left = Token.fromString(lefText);
        Token right = Token.fromString(rightText);

        assertTrue(ValueResolver.matches(left, right));
    }

    @Test
    void testVariableMatch(){
        Token left = Token.fromString("Login \"${user}\" with password \"${password}\"");
        Token right = Token.fromString("Login \"admin\" with password \"1234\"");

        assertTrue(ValueResolver.matches(left, right));

        left = Token.fromString("Cancel of withdraw of <${amount}> in USD : creditor <${name_creditor}> account # <${acount_number_creditor}> - beneficiary <${name_beneficiary}> account # <${account_number_beneficiary}>");
        right = Token.fromString("Cancel of withdraw of <2.500,00> in USD : creditor <John> account # <LU00 1234 5678 9123 0000> - beneficiary <Jane> account # <LU22 4321 8765 3219 0000>");

        assertTrue(ValueResolver.matches(left, right));

        left = Token.fromString("N° Compte: <${account_number}>");
        right = Token.fromString("N° Compte: <LU00 1234 5678 9123 0000>");

        assertTrue(ValueResolver.matches(left, right));
    }

    @Test
    void testFindVariables(){
        Token raw = Token.fromString("Login \"@{user}\" with password \"${password}\" with options \"&{options}\"");
        List<Token> variables = ValueResolver.findVariables(raw);

        assertEquals(3, variables.size());
        assertEquals("@{user}", variables.get(0).getText());
        assertEquals("${password}", variables.get(1).getText());
        assertEquals("&{options}", variables.get(2).getText());
    }

    @Test
    void testIsVariable() {
        Token scalar = Token.fromString("${ScalarVariable}");
        assertTrue(ValueResolver.isVariable(scalar));

        Token list = Token.fromString("@{ListVariable}");
        assertTrue(ValueResolver.isVariable(list));

        Token dict = Token.fromString("&{DictVariable}");
        assertTrue(ValueResolver.isVariable(dict));

        Token regularString = Token.fromString("String");
        assertFalse(ValueResolver.isVariable(regularString));
    }

    @Test
    void testHasVariable() {
        Token scalar = Token.fromString("Some text \"${ScalarVariable}\" More text");
        assertTrue(ValueResolver.hasVariable(scalar));

        Token list = Token.fromString("Some text \"@{ListVariable}\" More text");
        assertTrue(ValueResolver.hasVariable(list));

        Token dict = Token.fromString("Some text \"&{DictVariable}\" More text");
        assertTrue(ValueResolver.hasVariable(dict));

        Token regularString = Token.fromString("String with some text");
        assertFalse(ValueResolver.hasVariable(regularString));
    }

    @Test
    void testScalarBareNameExtraction(){
        String scalar = "${scalar}";
        String bareScalar = ValueResolver.getBareVariableName(scalar);
        assertEquals("scalar", bareScalar);
    }

    @Test
    void testListBareNameExtraction(){
        String list = "@{list}";
        String bareList = ValueResolver.getBareVariableName(list);
        assertEquals("list", bareList);
    }

    @Test
    void testDictionaryBareNameExtraction(){
        String dictionary = "${dictionary}";
        String bareDictionary = ValueResolver.getBareVariableName(dictionary);
        assertEquals("dictionary", bareDictionary);
    }

    @Test
    void testVariableWithSpaceToGeneric(){
        String variable = "this is a variable with space";
        String generic = ValueResolver.getGenericVariableName(variable);
        assertEquals("thisisavariablewithspace", generic);
    }

    @Test
    void testVariableWithUnderscoreToGeneric(){
        String variable = "this_is_a_variable_with_underscore";
        String generic = ValueResolver.getGenericVariableName(variable);
        assertEquals("thisisavariablewithunderscore", generic);
    }

    @Test
    void testCompositeBareNameExtraction(){
        String composite = "${ENV-${env}}";
        String bareComposite = ValueResolver.getBareVariableName(composite);
        assertEquals("ENV-${env}", bareComposite);
    }

    @Test
    void testEscapeParenthesis(){
        String simple = "${simple}";
        String parenthesis = "${test(with_parenthesis)}";

        assertEquals("\\$\\{simple\\}", ValueResolver.escape(simple));
        assertEquals("\\$\\{test\\(with_parenthesis\\)\\}", ValueResolver.escape(parenthesis));
    }

    @Test
    void testEscapeDash(){
        String dash = "${30-0931-450-32}";
        assertEquals("\\$\\{30\\-0931\\-450\\-32\\}", ValueResolver.escape(dash));
    }

    @Test
    void testGetValuesFromVariableTable() {
       final String code =
               "*** Keywords ***\n" +
               "From direct assignment\n" +
               "    Log  ${variable}\n" +
               "\n" +
               "*** Variables ***\n" +
               " ${variable}  Some variable";

        final BuildResult result = Builder.build(code, true);

        final Project project = result.getProjects().iterator().next();

        final Set<UserKeyword> ofInterest = project.findUserKeyword(Token.fromString("From direct assignment"));
        final UserKeyword keyword = ofInterest.iterator().next();

        final KeywordCall call = (KeywordCall)keyword.getStep(0);
        final Argument argument = call.getArgumentList().get(0);

        final SourceNode value = argument.getDefinition();

        final Set<Dependable> definitions = ((Variable) value).getDefinition(Link.Import.BOTH);
        final Node definition = definitions.iterator().next();

        assertTrue(definition instanceof VariableAssignment);
    }

    @Test
    void testGetValuesFromKeywordParameters() {
        final String code =
                "*** Test Cases ***\n" +
                "Simple call\n" +
                "    From parameter assignment    the value\n" +
                "\n" +
                "*** Keywords ***\n" +
                "From parameter assignment\n" +
                "    [Arguments]    ${local}\n" +
                "    Log    ${local}\n" +
                "\n" +
                "*** Variables ***\n" +
                " ${variable}  Some variable";

        final BuildResult result = Builder.build(code, true);

        final Project project = result.getProjects().iterator().next();

        final Set<UserKeyword> ofInterest = project.findUserKeyword(Token.fromString("From parameter assignment"));
        final UserKeyword keyword = ofInterest.iterator().next();

        final KeywordCall call = (KeywordCall)keyword.getStep(0);
        final Argument argument = call.getArgumentList().get(0);

        final SourceNode value = argument.getDefinition();

        final Set<Dependable> definitions = ((Variable) value).getDefinition(Link.Import.BOTH);
        final Node definition = definitions.iterator().next();

        assertTrue(definition instanceof UserKeyword);
    }

    @Test
    void testGetValuesFromKeywordAssignment() {
        final String code =
                "*** Keywords ***\n" +
                "\n" +
                "Test with a simple test case to see how assignment works\n" +
                "    [Arguments]  ${user}    ${pwd}\n" +
                "    ${EtatRun}=    Run Keyword And Return Status    Connexion to the service    ${user}    ${pwd}\n" +
                "    Log    ${EtatRun}\n" +
                "\n" +
                "Connexion to the service\n" +
                "    [Arguments]  ${user}    ${pwd}\n" +
                "    Log    Connecting to service with ${user} and ${pwd}";

        final BuildResult result = Builder.build(code, true);

        final Project project = result.getProjects().iterator().next();

        final Set<UserKeyword> ofInterest = project.findUserKeyword(Token.fromString("Test with a simple test case to see how assignment works"));
        final UserKeyword keyword = ofInterest.iterator().next();

        final KeywordCall call = (KeywordCall)keyword.getStep(1);
        final Argument argument = call.getArgumentList().get(0);

        final SourceNode value = argument.getDefinition();

        final Set<Dependable> definitions = ((Variable) value).getDefinition(Link.Import.BOTH);
        final Node definition = definitions.iterator().next();

        assertTrue(definition instanceof Assignment);
    }
    @Test
    void normalizesAsciiAndUnicodeNamesLikeTheResolverPattern() {
        for(String name : java.util.List.of("Already Normalized", "$" + "{A_B}", "x_y z",
                " x\tY\nZ\f", "\u0001 HELLO \u0002", "Ö: \u00a0Α_Σ", "😀a b", "")) {
            String expected = java.util.regex.Pattern.compile("(?U)[\\s_]").matcher(name)
                    .replaceAll("").toLowerCase(java.util.Locale.ROOT).trim();
            org.junit.jupiter.api.Assertions.assertEquals(expected, ValueResolver.getGenericVariableName(name), name);
        }
    }

    @Test
    void variableSpansAgreeWithTheOriginalMatcher() {
        var random = new java.util.Random(417);
        String[] parts = {"$", "@", "&", "%", "{", "}", "a", " ", "\\", "\n", "\r", "\u0085", "\u2028", "\u2029"};
        var pattern = java.util.regex.Pattern.compile("(([@$&])\\{)(.*?)(})");
        for(int sample = 0; sample < 3000; sample++) {
            var text = new StringBuilder();
            for(int i = random.nextInt(40); i > 0; i--) text.append(parts[random.nextInt(parts.length)]);
            String raw = text.toString();
            Token token = Token.fromString(raw);
            var expected = new java.util.ArrayList<Token>();
            var matcher = pattern.matcher(raw);
            while(matcher.find()) {
                int before = matcher.start() - 1;
                while(before >= 0 && raw.charAt(before) == '\\') before--;
                if((matcher.start() - before - 1) % 2 == 0) expected.add(token.extract(matcher.start(), matcher.end()));
            }
            org.junit.jupiter.api.Assertions.assertEquals(expected, ValueResolver.findVariables(token), raw);
            if(!raw.contains("%{")) org.junit.jupiter.api.Assertions.assertEquals(!expected.isEmpty(), ValueResolver.hasVariable(token), raw);
        }
    }
}
