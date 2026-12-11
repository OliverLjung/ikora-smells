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

import java.io.IOException;
import java.util.Iterator;
import lu.uni.serval.ikora.core.error.ErrorManager;
import lu.uni.serval.ikora.core.model.*;
import lu.uni.serval.ikora.core.types.UnresolvedType;

/** Preserve the original name for fallback when the BDD-stripped name is absent. */
public class KeywordCallParser {
    public static KeywordCall parse(LineReader reader,Token first,Iterator<Token> values,boolean allowGherkin,ErrorManager errors) {
        if(first==null || first.isEmpty()) {
            errors.registerInternalError(reader.getSource(),"Empty token should be a keyword call",Range.fromLine(reader.getCurrent()));
            return null;
        }
        Token localized=reader.localizedBddName(first);
        Token name=localized!=first?localized:allowGherkin?Gherkin.getCleanName(first):first;
        Gherkin gherkin=localized!=first?reader.localizedGherkin(first,localized):allowGherkin?new Gherkin(first):Gherkin.none();
        KeywordCall call=new KeywordCall(name);call.setGherkin(gherkin);call.setOriginalKeywordToken(first);
        if(name!=first) call.addToken(first);
        NodeList<Argument> arguments=new NodeList<>();int index=0;
        while(values.hasNext()) {
            Token token=values.next();
            SourceNode value=VariableParser.parse(token).map(SourceNode.class::cast).orElseGet(()->new Literal(token));
            arguments.add(new Argument(value,UnresolvedType.get(),index++));
        }
        call.setArgumentList(arguments);return call;
    }
}
