package lu.uni.serval.ikora.core.libraries;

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

import lu.uni.serval.ikora.core.model.Keyword;
import lu.uni.serval.ikora.core.types.BaseTypeList;
import java.util.List;
import java.util.Set;

/** A complete signature supplied by an explicit static metadata catalog. */
public class SignatureKeyword extends LibraryKeywordInfo {
    private java.util.regex.Pattern embedded;
    private Object literalReturn;
    private String importLiteralReturn;
    private List<String> literalYields;
    private com.fasterxml.jackson.databind.JsonNode runtimeLibraryImport;
    public Object getLiteralReturn() { return literalReturn; }
    void setLiteralReturn(Object value) { literalReturn = value; }
    public String getImportLiteralReturn() { return importLiteralReturn; }
    void setImportLiteralReturn(String value) { importLiteralReturn = value; }
    public List<String> getLiteralYields() { return literalYields; }
    void setLiteralYields(List<String> values) { literalYields = List.copyOf(values); }
    public com.fasterxml.jackson.databind.JsonNode getRuntimeLibraryImport() { return runtimeLibraryImport; }
    void setRuntimeLibraryImport(com.fasterxml.jackson.databind.JsonNode effect) { runtimeLibraryImport = effect; }
    public void setEmbeddedPattern(String pattern) {
        embedded = java.util.regex.Pattern.compile(pattern.replace("(?P<", "(?<"),
                java.util.regex.Pattern.CASE_INSENSITIVE | java.util.regex.Pattern.UNICODE_CASE
                | java.util.regex.Pattern.UNICODE_CHARACTER_CLASS | java.util.regex.Pattern.DOTALL);
    }
    public boolean hasEmbeddedArguments() { return embedded != null; }
    public boolean matchesEmbedded(String name) {
        return embedded != null && embedded.matcher(name).matches();
    }
    public final int variadic;
    public final int kwargs;
    public final Set<Integer> namedOnly;
    public final Set<Integer> positionalOnly;
    public SignatureKeyword(Keyword.Type type, String name, BaseTypeList arguments, int variadic, int kwargs, Set<Integer> namedOnly){
        this(type, name, arguments, variadic, kwargs, namedOnly, java.util.Collections.emptySet());
    }
    public SignatureKeyword(Keyword.Type type, String name, BaseTypeList arguments, int variadic, int kwargs,
                            Set<Integer> namedOnly, Set<Integer> positionalOnly){
        super(type, name, arguments);
        this.variadic = variadic;
        this.kwargs = kwargs;
        this.namedOnly = namedOnly;
        this.positionalOnly = positionalOnly;
    }
}
