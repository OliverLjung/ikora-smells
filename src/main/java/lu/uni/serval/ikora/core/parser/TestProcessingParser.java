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
import lu.uni.serval.ikora.core.utils.StringUtils;

import java.io.IOException;
import java.util.Iterator;

public class TestProcessingParser {
    private TestProcessingParser() {}

    public static boolean is(Token label, Scope scope, TestProcessing.Phase phase){
        String scopeString;

        switch (scope){
            case TEST: scopeString = "test "; break;
            case SUITE: scopeString = "suite "; break;
            default: scopeString = ""; break;
        }

        String phaseString;

        switch (phase){
            case SETUP:  phaseString = "setup"; break;
            case TEARDOWN: phaseString = "teardown"; break;
            case TEMPLATE: phaseString = "template"; break;
            default: return false;
        }

        String expression = scopeString + phaseString;
        expression = scope == Scope.KEYWORD ? "\\[" + expression + "\\]" : expression;

        return StringUtils.matchesIgnoreCase(label, expression);
    }

    public static TestProcessing parse(TestProcessing.Phase phase, LineReader reader, Token label, Iterator<Token> tokenIterator, ErrorManager errors) {
        java.util.List<Token> arguments = new java.util.ArrayList<>();
        tokenIterator.forEachRemaining(token -> {
            if(!token.isContinuation() && !token.isComment() && !token.isDelimiter()) arguments.add(token);
        });
        if(arguments.isEmpty()) return new TestProcessing(phase, label, null);
        Token first = arguments.remove(0);
        if(phase == TestProcessing.Phase.TEMPLATE && !arguments.isEmpty()) {
            errors.registerSyntaxError(reader.getSource(), "Template accepts only one keyword name", Range.fromToken(label));
            return new TestProcessing(phase, label, null);
        }
        if(arguments.isEmpty() && (first.getText().equalsIgnoreCase("NONE") || first.getText().equalsIgnoreCase("${NONE}")))
            return new TestProcessing(phase, label, null);
        return new TestProcessing(phase, label, KeywordCallParser.parse(reader, first, arguments.iterator(), false, errors));
    }
}
