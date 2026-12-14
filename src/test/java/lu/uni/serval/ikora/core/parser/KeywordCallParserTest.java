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
package lu.uni.serval.ikora.core.parser;

import lu.uni.serval.ikora.core.Helpers;
import lu.uni.serval.ikora.core.error.ErrorManager;
import lu.uni.serval.ikora.core.model.Gherkin;
import lu.uni.serval.ikora.core.model.KeywordCall;
import lu.uni.serval.ikora.core.model.Literal;
import lu.uni.serval.ikora.core.model.Token;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.Iterator;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class KeywordCallParserTest {
    @Test
    void testSimpleCallNoArgs() throws IOException {
        final String text = "    Sleep";
        final ErrorManager errorManager = new ErrorManager();
        final KeywordCall call = createKeywordCall(text, errorManager, false);

        assertEquals("Sleep", call.getName());
        assertFalse(call.hasParameters());
    }

    @Test
    void testSimpleCallArgs() throws IOException {
        final String text = "    Log    Hello there";
        final ErrorManager errorManager = new ErrorManager();
        final KeywordCall call = createKeywordCall(text, errorManager, false);

        assertEquals("Log", call.getName());
        assertTrue(call.hasParameters());
    }

    @Test
    void testQuotedArgumentPreservesItsEmbeddedVariable() throws IOException {
        var call = createKeywordCall("    Log    '${value}'", new ErrorManager(), false);
        var literal = assertInstanceOf(Literal.class, call.getArgumentList().get(0).getDefinition());

        assertEquals("'${value}'", literal.getName());
        assertEquals(1, literal.getVariables().size());
        assertEquals("${value}", literal.getVariables().get(0).getDefinitionToken().getText());
    }

    @Test
    void testAdjacentVariableReferencesStayInOneInterpolatedArgument() throws IOException {
        var call = createKeywordCall("    Log    ${term}#${index}", new ErrorManager(), false);
        var literal = assertInstanceOf(Literal.class, call.getArgumentList().get(0).getDefinition());

        assertEquals("${term}#${index}", literal.getName());
        assertEquals(2, literal.getVariables().size());
        assertEquals("${term}", literal.getVariables().get(0).getDefinitionToken().getText());
        assertEquals("${index}", literal.getVariables().get(1).getDefinitionToken().getText());
    }

    @Test
    void testTemplateArgumentPreservesBothVariableReferences() {
        var call = TemplateCallParser.parse(Token.fromString("${base}/${path}"), List.<Token>of().iterator());
        var literal = assertInstanceOf(Literal.class, call.getArgumentList().get(0).getDefinition());

        assertEquals(2, literal.getVariables().size());
        assertEquals("${base}", literal.getVariables().get(0).getName());
        assertEquals("${path}", literal.getVariables().get(1).getName());
    }

    @Test
    void testGherkinWithAccept() throws IOException {
        final String text = "    Given Log    Hello there";
        final ErrorManager errorManager = new ErrorManager();
        final KeywordCall call = createKeywordCall(text, errorManager, true);

        assertEquals("Log", call.getName());
        assertTrue(call.hasParameters());
        assertEquals(Gherkin.Type.GIVEN, call.getGherkin().getType());
    }

    @Test
    void testGherkinWithNoAccept() throws IOException {
        final String text = "    Given Log    Hello there";
        final ErrorManager errorManager = new ErrorManager();
        final KeywordCall call = createKeywordCall(text, errorManager, false);

        assertEquals("Given Log", call.getName());
        assertTrue(call.hasParameters());
        assertEquals(Gherkin.Type.NONE, call.getGherkin().getType());
    }

    @Test
    void testContinuationToken() throws IOException {
        final String text = "    Given Log    \n...    Hello there";
        final ErrorManager errorManager = new ErrorManager();
        final KeywordCall call = createKeywordCall(text, errorManager, false);

        assertEquals("Given Log", call.getName());
        assertTrue(call.hasParameters());
        assertEquals("Hello there", call.getArgumentList().get(0).getName());
        assertEquals(Gherkin.Type.NONE, call.getGherkin().getType());
    }

    private KeywordCall createKeywordCall(String text, ErrorManager errors, boolean allowGherkin) throws IOException {
        final LineReader reader = Helpers.getLineReader(text);
        final Iterator<Token> tokenIterator = TokenScanner.from(LexerUtils.tokenize(reader))
                .skipTypes(Token.Type.CONTINUATION)
                .skipIndent(true)
                .iterator();

        return KeywordCallParser.parse(reader, tokenIterator.next(), tokenIterator, allowGherkin, errors);
    }
}
