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

import java.util.Iterator;
import java.util.Optional;

public class VariableAssignmentParser {
    private VariableAssignmentParser(){ }

    public static Optional<VariableAssignment> parse(LineReader reader, Iterator<Token> tokenIterator, ErrorManager errors) {
        if(!tokenIterator.hasNext()){
            errors.registerInternalError(
                    reader.getSource(),
                    ErrorMessages.EMPTY_TOKEN_NOT_EXPECTED,
                    Range.fromLine(reader.getCurrent())
            );

            return Optional.empty();
        }

        final Token variableToken = tokenIterator.next();
        final Optional<Variable> optional = VariableAssignmentParser.parseName(variableToken);

        if(!optional.isPresent()){
            errors.registerSyntaxError(
                    reader.getSource(),
                    String.format("Invalid variable: %s", variableToken.getText()),
                    Range.fromToken(variableToken)
            );

            return Optional.empty();
        }

        final Token equalSign = TokenUtils.extractEqualSign(variableToken);

        final VariableAssignment variable = new VariableAssignment(optional.get(), equalSign);
        parseValues(variable, tokenIterator, reader, errors);

        return Optional.of(variable);
    }

    public static Optional<Variable> parseName(final Token name) {
        Token withoutEquals = TokenUtils.trimRightEquals(name);
        String stripped = withoutEquals.getText().replaceFirst("(?U)\\s+$", "");
        final Token cleanName = declarationName(withoutEquals.extract(0, stripped.length()));
        Optional<Variable> variable = VariableParser.parse(cleanName);
        if(!cleanName.getText().equals(TokenUtils.trimRightEquals(name).getText())) variable.ifPresent(value -> value.addToken(name));
        return variable;
    }

    public static Token declarationName(Token token) {
        String text = token.getText();
        if(text.matches("^[$@&]\\{.+: .+}$")) {
            int type = text.indexOf(": ");
            String name = text.substring(0, type) + "}";
            return token.replace(token.getStartOffset(), token.getEndOffset(), name);
        }
        return token;
    }

    public static void parseValues(final VariableAssignment variable, Iterator<Token> tokenIterator, LineReader reader, ErrorManager errors){
        if(!tokenIterator.hasNext()){
            if(variable.getVariable() instanceof ScalarVariable){
                Token name = variable.getDefinitionToken();
                variable.addValue(new Literal(name.extract(name.length())));
            }
        }

        while (tokenIterator.hasNext()){
            final Token value = tokenIterator.next();
            variable.addValue(ValueParser.parseValue(value));
        }
    }
}
