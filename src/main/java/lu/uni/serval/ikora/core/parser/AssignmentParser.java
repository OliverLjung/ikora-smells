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

import lu.uni.serval.ikora.core.error.ErrorManager;
import lu.uni.serval.ikora.core.error.ErrorMessages;
import lu.uni.serval.ikora.core.model.*;
import lu.uni.serval.ikora.core.utils.TokenUtils;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Optional;

public class AssignmentParser {
    private AssignmentParser(){}

    private static Optional<Variable> parseName(Token token) {
        Token clean = TokenUtils.trimRightEquals(token);
        String text = clean.getText();
        int depth = 0, end = -1;
        for(int i = 1; i < text.length(); i++) {
            if(text.charAt(i) == '{') depth++;
            if(text.charAt(i) == '}' && --depth == 0) { end = i + 1; break; }
        }
        if(end > 0 && end < text.length() && text.charAt(end) == '[')
            clean = clean.extract(0, end);
        Optional<Variable> variable = VariableAssignmentParser.parseName(clean);
        variable.ifPresent(value -> value.addToken(token));
        return variable;
    }


    public static Assignment parse(LineReader reader, Token first, Iterator<Token> tokenIterator, ErrorManager errors) {
        final List<Variable> returnValues = new ArrayList<>();

        Token current = first;
        Optional<Variable> variable = parseName(current);
        Token equalSign = TokenUtils.extractEqualSign(current);
        KeywordCall expression = null;

        if(!variable.isPresent()){
            errors.registerInternalError(
                    reader.getSource(),
                    ErrorMessages.ASSIGNMENT_SHOULD_START_WITH_VARIABLE,
                    Range.fromToken(current)
            );

            return null;
        }

        returnValues.add(variable.get());

        while(tokenIterator.hasNext()){
            current = tokenIterator.next();
            variable = parseName(current);

            if(variable.isPresent() && equalSign.isEmpty()){
                returnValues.add(variable.get());
                equalSign = TokenUtils.extractEqualSign(current);
            }
            else {
                expression = KeywordCallParser.parse(reader, current, tokenIterator, false, errors);
            }
        }

        final Token name = expression != null ? expression.getDefinitionToken() : Token.empty();
        final Assignment assignment = new Assignment(name, returnValues, expression, equalSign);

        if(!assignment.getKeywordCall().isPresent()){
            errors.registerSyntaxError(
                    reader.getSource(),
                    ErrorMessages.ASSIGNMENT_SHOULD_HAVE_LEFT_HAND_OPERAND,
                    Range.fromTokens(assignment.getTokens())
            );
        }

        return assignment;
    }
}
