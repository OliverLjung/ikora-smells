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
import lu.uni.serval.ikora.core.model.*;

import java.io.IOException;
import java.util.Iterator;
import java.util.ArrayList;
import java.util.List;

class StepParser {
    static final ThreadLocal<Boolean> templateRows = ThreadLocal.withInitial(() -> false);
    private StepParser() {}

    public static Step parse(int indent, LineReader reader, Token first, Iterator<Token> tokenIterator, boolean allowGherkin, ErrorManager errors) throws IOException {
        Step step;
        List<Token> tokens = new ArrayList<>();
        tokenIterator.forEachRemaining(tokens::add);
        if(ControlBlockParser.isStart(first)) tokens.removeIf(Token::isComment);
        tokenIterator = tokens.iterator();
        if(ControlBlockParser.isStart(first)) return ControlBlockParser.parse(indent, reader, first, tokens, errors);
        if(templateRows.get()) return TemplateCallParser.parse(first, tokenIterator);
        if(isAssignmentTarget(first)) {
            int inline = 0;
            while(inline < tokens.size() && !tokens.get(inline).getText().equals("IF")) inline++;
            if(inline < tokens.size() && tokens.subList(0, inline).stream().allMatch(t ->
                    VariableParser.parse(lu.uni.serval.ikora.core.utils.TokenUtils.trimRightEquals(t)).isPresent())) {
                List<Token> assignment = new ArrayList<>();
                assignment.add(first);
                assignment.addAll(tokens.subList(0, inline));
                return ControlBlockParser.parseIf(indent, reader, tokens.get(inline), tokens.subList(inline + 1, tokens.size()), assignment, errors);
            }
        }

        if(first.isForLoop()) {
            step = ForLoopParser.parse(indent, reader, first, tokenIterator, errors);
        }
        else if (isAssignmentTarget(first)){
            step = AssignmentParser.parse(reader, first, tokenIterator, errors);
        }
        else {
            step=KeywordCallParser.parse(reader,first,tokenIterator,allowGherkin,errors);
        }

        if(step == null){
            step = new InvalidStep(first);
        }

        return step;
    }

    private static boolean isAssignmentTarget(Token token) {
        String text = token.getText();
        if(!text.matches("^[$@&]\\{.*")) return false;
        int depth = 0;
        for(int index = 1; index < text.length(); index++) {
            char character = text.charAt(index);
            if(character == '\\') { index++; continue; }
            if(character == '{') depth++;
            if(character == '}' && --depth == 0) {
                String suffix = text.substring(index + 1);
                return suffix.matches("(?U)\\s*=?") || suffix.matches("(?U)(?:\\[.+])+(?:\\s*=)?");
            }
        }
        return false;
    }
}
