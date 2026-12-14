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

import lu.uni.serval.ikora.core.exception.MalformedVariableException;
import lu.uni.serval.ikora.core.error.ErrorManager;
import lu.uni.serval.ikora.core.error.ErrorMessages;
import lu.uni.serval.ikora.core.model.*;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

public class ForLoopParser {
    private ForLoopParser() {}

    public static ForLoop parse(int indent, LineReader reader, Token forToken, Iterator<Token> tokenIterator, ErrorManager errors) throws IOException {
        if(forToken == null || forToken.isEmpty()){
            errors.registerInternalError(
                    reader.getSource(),
                    ErrorMessages.FAILED_TO_PARSE_FORLOOP,
                    Range.fromLine(reader.getCurrent())
            );
        }

        Variable iterator = extractIterator(reader, tokenIterator, errors);
        Interval interval = extractInterval(reader, tokenIterator, errors);

        List<Step> steps = new ArrayList<>();

        while (reader.getCurrent().isValid() && !LexerUtils.isBlock(reader.getCurrent().getText())){
            if(reader.getCurrent().ignore()) {
                reader.readLine();
                continue;
            }

            if(indent + 1 != LexerUtils.peek(reader.getCurrent()).getIndentSize()){
                break;
            }

            final Tokens contentTokens = LexerUtils.tokenize(reader);
            final Iterator<Token> contentTokenIterator = TokenScanner.from(contentTokens)
                    .skipTypes(Token.Type.CONTINUATION)
                    .skipIndent(true)
                    .iterator();

            if(!contentTokenIterator.hasNext()){
                continue;
            }

            final Step step = StepParser.parse(contentTokens.getIndentSize(), reader, contentTokenIterator.next(), contentTokenIterator, false, errors);
            steps.add(step);
        }

        return new ForLoop(forToken, interval.in, iterator, interval.range, steps);
    }

    private static Variable extractIterator(LineReader reader, Iterator<Token> tokenIterator, ErrorManager errors) {
        Variable variable = Variable.invalid();

        if(!tokenIterator.hasNext()){
            errors.registerInternalError(
                    reader.getSource(),
                    ErrorMessages.FAILED_TO_LOCATE_ITERATOR_IN_FOR_LOOP,
                    Range.fromLine(reader.getCurrent())
            );
        }
        else{
            final Token token = tokenIterator.next();

            try {
                variable = Variable.create(token);
            } catch (MalformedVariableException e) {
                errors.registerInternalError(
                        reader.getSource(),
                        ErrorMessages.FAILED_TO_CREATE_ITERATOR_IN_FOR_LOOP,
                        Range.fromToken(token)
                );
            }
        }

        return variable;
    }

    private static Interval extractInterval(LineReader reader, Iterator<Token> tokenIterator, ErrorManager errors) {
        if(!tokenIterator.hasNext()) {
            errors.registerSyntaxError(reader.getSource(), "FOR loop requires an iteration mode and values", Range.fromLine(reader.getCurrent()));
            return new Interval(Token.empty(), new Literal(Token.empty()));
        }
        Token mode = tokenIterator.next();
        String name = mode.getText().replaceAll("(?U)\\s+", " ").toUpperCase(java.util.Locale.ROOT);
        if(!java.util.Arrays.asList("IN", "IN RANGE", "IN ENUMERATE", "IN ZIP").contains(name))
            errors.registerSyntaxError(reader.getSource(), "Invalid FOR iteration mode", Range.fromToken(mode));
        NodeList<SourceNode> values = new NodeList<>();
        while(tokenIterator.hasNext()) {
            Token token = tokenIterator.next();
            if(token.isComment()) continue;
            values.add(VariableParser.parse(token).map(SourceNode.class::cast).orElseGet(() -> new Literal(token)));
        }
        if(values.isEmpty())
            errors.registerSyntaxError(reader.getSource(), "FOR loop requires iteration values", Range.fromToken(mode));
        // Loop header cells are data, never keyword calls. Retain every value
        // and its position so dependency and literal visitors see the header.
        SourceNode interval = values.size() == 1 ? values.get(0) : values;
        return new Interval(mode, interval);
    }

    private static class Interval {
        Token in;
        SourceNode range;

        public Interval(Token in, SourceNode range) {
            this.in = in;
            this.range = range;
        }
    }
}
