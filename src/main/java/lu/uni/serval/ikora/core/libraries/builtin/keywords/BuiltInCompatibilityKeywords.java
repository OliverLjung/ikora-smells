package lu.uni.serval.ikora.core.libraries.builtin.keywords;

/*-
 * #%L
 * Ikora Core
 * %%
 * Copyright (C) 2019 - 2021 University of Luxembourg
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

import lu.uni.serval.ikora.core.libraries.LibraryKeyword;
import lu.uni.serval.ikora.core.runner.Runtime;
import lu.uni.serval.ikora.core.types.*;

/** Additional BuiltIn names used by newer Robot suites. */
public final class BuiltInCompatibilityKeywords {
    private BuiltInCompatibilityKeywords() {}

    public static class PassExecution extends LibraryKeyword {
        public PassExecution() { super(Type.NONE, new StringType("message"), new ListType("tags")); }
        @Override public void execute(Runtime runtime) { throw new UnsupportedOperationException(); }
    }

    public static class ResetLogLevel extends SetLogLevel {}

    public static class RunKeywordAndWarnOnFailure extends RunKeywordAndContinueOnFailure {}

    public static class RunKeywordIfAnyTestsFailed extends RunKeywordIfAnyTestFailed {}

    public static class SetTestMetadata extends LibraryKeyword {
        public SetTestMetadata() { super(Type.SET, new StringType("name"), new StringType("value"),
                new BooleanType("append", false), new StringType("separator", " ")); }
        @Override public void execute(Runtime runtime) { throw new UnsupportedOperationException(); }
    }

    public static class SetTaskMetadata extends SetTestMetadata {}

    public static class SetTaskVariable extends SetTestVariable {}

    public static class Skip extends LibraryKeyword {
        public Skip() { super(Type.NONE, new StringType("msg", "Skipped with Skip keyword.")); }
        @Override public void execute(Runtime runtime) { throw new UnsupportedOperationException(); }
    }

    public static class SkipIf extends LibraryKeyword {
        public SkipIf() { super(Type.BRANCHING, new ConditionType("condition"), new StringType("message", "None")); }
        @Override public void execute(Runtime runtime) { throw new UnsupportedOperationException(); }
    }
}
