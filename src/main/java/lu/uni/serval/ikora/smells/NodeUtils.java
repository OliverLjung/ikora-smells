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

import lu.uni.serval.ikora.core.model.*;

import java.util.*;

public class NodeUtils {
    private NodeUtils() {}

    public static boolean isCallType(SourceNode sourceNode, Keyword.Type type, boolean allowIndirectCall){
        return sourceNode instanceof KeywordCall call && isType(call, type, allowIndirectCall);
    }

    public static boolean isSingleAction(UserKeyword keyword, Set<Keyword.Type> types){
        return keyword.getSteps().stream()
                .flatMap(step -> step.getKeywordCall().stream())
                .flatMap(call -> call.getKeyword().stream())
                .map(Keyword::getType)
                .filter(t -> t != Keyword.Type.LOG)
                .filter(types::contains)
                .count() == 1;
    }

    public static boolean isType(KeywordCall call, Keyword.Type type, boolean allowIndirectCall){
        Keyword keyword = call.getKeyword().orElse(null);
        if(keyword == null) return false;
        return keyword.getType() == type || allowIndirectCall && keyword instanceof UserKeyword user
                && isSingleAction(user, Collections.singleton(type));
    }
}
