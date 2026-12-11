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
package lu.uni.serval.ikora.core.analytics.resolver;

import lu.uni.serval.ikora.core.error.ErrorMessages;
import lu.uni.serval.ikora.core.libraries.builtin.keywords.RunKeywordIf;
import lu.uni.serval.ikora.core.libraries.builtin.keywords.RunKeywordUnless;
import lu.uni.serval.ikora.core.model.*;
import lu.uni.serval.ikora.core.error.ErrorManager;
import org.apache.commons.lang3.tuple.Pair;

import java.util.HashSet;
import java.util.Set;

public class CallResolver {
    private CallResolver() {}

    /** Link fixture wrappers without executing scope modifiers or creating metric edges. */
    public static void resolveFixtureForAnalysis(StaticScope scope, KeywordCall call, ErrorManager errors) {
        attachResolvers(scope, call);
        scope.findKeywordForAnalysis(call.getSourceFile(),call.getSourceFile(),call.getDefinitionToken()).ifPresent(keyword -> {
            call.linkKeyword(keyword,Link.Import.STATIC);
            if(lu.uni.serval.ikora.core.builder.RuntimeLibraryImports.unconditionalWrapper(keyword)
                    || keyword instanceof RunKeywordIf || keyword instanceof RunKeywordUnless)
                ArgumentResolver.normalizeWrapperForAnalysis(scope, call, keyword, errors);
        });
    }

    public static void resolve(StaticScope scope, KeywordCall call, ErrorManager errors){
        boolean runtimeLibrary = scope.hasRuntimeLibraryCandidate(call.getDefinitionToken());
        // Library visibility depends on the importing suite, even for literal names.
        attachResolvers(scope, call);
        Token original=call.getOriginalKeywordToken()==null?call.getDefinitionToken():call.getOriginalKeywordToken();
        Token raw=resolveStaticName(original,call);
        Token resolvedName=original.getText().equals(call.getDefinitionToken().getText())?Gherkin.getCleanName(raw):resolveStaticName(call.getDefinitionToken(),call);
        Set<? super Keyword> keywords=findKeywords(scope,resolvedName,call.getSourceFile());
        if(keywords.isEmpty() && !resolvedName.getText().equals(raw.getText())) {
            Set<? super Keyword> fallback=findKeywords(scope,raw,call.getSourceFile());
            if(!fallback.isEmpty()) { keywords=fallback;resolvedName=raw; }
        }

        for(Object keyword: keywords) {
            call.linkKeyword((Keyword) keyword, Link.Import.STATIC);
        }
        if(!ValueResolver.hasVariable(resolvedName)) scope.bindSuiteKeywordTargets(call, resolvedName);

        if(keywords.isEmpty() && !ValueResolver.hasVariable(resolvedName) && !runtimeLibrary
                && (!call.hasSuiteKeywords() || call.hasUnresolvedSuiteKeywords())){
            scope.reportMissingCall(call, errors);
        }

        ArgumentResolver.resolve(scope, call, errors);
    }

    private static void attachResolvers(StaticScope scope, KeywordCall call) {
        call.setDynamicKeywordResolver(name -> scope.findKeywordForAnalysis(call, Token.fromString(name)));
        call.setStableKeywordResolver((suite, name) -> scope.findStableKeyword(call, suite, name));
    }

    public static String expandInvocationValue(KeywordCall call, String value) {
        return StaticScalarValues.expand(call, value);
    }

    private static Token resolveStaticName(Token token, KeywordCall call) {
        String value = StaticScalarValues.expand(call, token.getText());
        return value == null ? token : token.replace(token.getStartOffset(), token.getEndOffset(), value);
    }

    private static Set<? super Keyword> findKeywords(StaticScope scope, Token fullName, SourceFile sourceFile) {
        Set<? super Keyword> keywordsFound = findKeywords(scope, fullName, sourceFile, false);

        if(keywordsFound.isEmpty()){
            keywordsFound = findKeywords(scope, fullName, sourceFile, true);
        }

        return keywordsFound;
    }

    private static Set<? super Keyword> findKeywords(StaticScope scope, Token fullName, SourceFile sourceFile, boolean allowSplit) {
        String library = "";
        Token name = fullName;

        if(allowSplit){
            Pair<Token, Token> libraryAndName = fullName.splitLibrary();

            library = libraryAndName.getLeft().getText();
            name = libraryAndName.getRight();
        }

        final Set<? super Keyword> keywordsFound = new HashSet<>(scope.findUserKeywords(sourceFile, library, name));

        if(keywordsFound.isEmpty()) {
            keywordsFound.addAll(scope.findUserKeywordsInImportingSuites(sourceFile, library, name));
        }

        if(keywordsFound.isEmpty()){
            scope.findLibraryKeyword(scope.getVisibleLibraries(sourceFile), name, library).ifPresent(keywordsFound::add);
        }

        return keywordsFound;
    }
}
