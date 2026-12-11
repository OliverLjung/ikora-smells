package lu.uni.serval.ikora.smells.utils;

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

import lu.uni.serval.ikora.core.analytics.KeywordStatistics;
import lu.uni.serval.ikora.core.model.TestCase;

import java.util.Collections;
import java.util.WeakHashMap;
import java.util.Map;

public class StatementCounter {
    private static final Map<TestCase, Integer> cache = Collections.synchronizedMap(new WeakHashMap<>());

    private StatementCounter() {}

    public static int getCount(TestCase testCase){
        return cache.computeIfAbsent(testCase, KeywordStatistics::getStatementCount);
    }
}
