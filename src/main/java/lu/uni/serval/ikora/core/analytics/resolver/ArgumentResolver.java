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
import lu.uni.serval.ikora.core.model.*;
import lu.uni.serval.ikora.core.types.*;
import lu.uni.serval.ikora.core.error.ErrorManager;

import java.util.ArrayList;
import java.util.List;
import lu.uni.serval.ikora.core.libraries.LibraryKeywordInfo;
import lu.uni.serval.ikora.core.libraries.builtin.keywords.*;

public class ArgumentResolver {
    private ArgumentResolver() {}

    public static void resolve(StaticScope scope, Argument argument) {
        final List<Variable> variables = new ArrayList<>();

        if(argument.isVariable()){
            variables.add((Variable)argument.getDefinition());
        }
        else if(argument.isLiteral()){
            variables.addAll(((Literal)argument.getDefinition()).getVariables());
        }

        variables.forEach(v -> VariableResolver.resolve(scope, v));
    }

    public static void resolve(StaticScope scope, KeywordCall call, ErrorManager errors) {
        for(Argument argument: call.getArgumentList()){
            resolve(scope, argument);
        }

        Token original = call.getOriginalKeywordToken();
        if(original != null && call.getDefinitionToken().getText().equals(InvocationArguments.firstListItem(original.getText())))
            return; // The expanded tail is bound in the invocation, after the build.

        call.getKeyword().ifPresent(k -> resolveTypes(call, k, scope, errors));

        updateScope(call, scope, errors);
    }

    private static void resolveTypes(KeywordCall call, Keyword keyword, StaticScope scope, ErrorManager errors){
        final NodeList<Argument> argumentList = call.getArgumentList();
        final BaseTypeList argumentTypes = keyword.getArgumentTypes();
        if(argumentList.stream().anyMatch(Argument::isKeywordCall)) return;
        java.util.Optional<lu.uni.serval.ikora.core.libraries.SignatureKeyword> builtIn =
                lu.uni.serval.ikora.core.libraries.BuiltInSignatures.find(keyword);
        if(builtIn.isPresent()) {
            // Wrapper/Import Library cells are forwarded to another keyword or
            // constructor. A cell named 'name=value' must not rebind the wrapper's name.
            boolean forwarded = keyword instanceof ImportLibrary || keyword instanceof ImportVariables
                    || argumentTypes.stream().anyMatch(t -> t instanceof KeywordType || t instanceof KeywordListType);
            resolveSignature(call, builtIn.get(), scope, errors, forwarded);
            // Retain the original classes for nested-call linking and scope updates.
            if(argumentTypes.stream().noneMatch(t -> t instanceof KeywordType || t instanceof KeywordListType)) return;
        }
        if(keyword instanceof RunKeywordIf && argumentList.stream().noneMatch(Argument::isKeywordCall)){
            resolveConditionalCall(call, errors, nested -> CallResolver.resolve(scope, nested, errors));
            return;
        }

        if(keyword instanceof lu.uni.serval.ikora.core.libraries.SignatureKeyword){
            resolveSignature(call, (lu.uni.serval.ikora.core.libraries.SignatureKeyword) keyword, scope, errors);
            return;
        }
        // Legacy catalogs record argument roles, not complete arity/variadic
        // signatures. Only SignatureKeyword can safely enforce their limits.
        if(keyword instanceof LibraryKeywordInfo){
            for(int i = 0; i < argumentList.size(); i++)
                argumentList.get(i).setType(i < argumentTypes.size()
                        ? argumentTypes.get(i) : UnresolvedType.get());
            return;
        }
        if(keyword instanceof UserKeyword && resolveVariadicUserCall(call, (UserKeyword) keyword, scope, errors)){
            return;
        }
        boolean canResolve = true;
        int position = 0;
        for(; position < argumentList.size() && canResolve; ++position){
            final Argument argument = argumentList.get(position);

            if(position >= argumentTypes.size()){
                errors.registerSyntaxError(
                        call.getSource(),
                        String.format("%s: expected %d but got %d", ErrorMessages.TOO_MANY_KEYWORD_ARGUMENTS, argumentTypes.size(), argumentList.size()),
                        Range.fromToken(call.getDefinitionToken())
                );

                while (position < argumentList.size()){
                    argumentList.get(position++).setType(UnresolvedType.get());
                }

                break;
            }

            final BaseType type = argumentTypes.get(position);

            if(argument.isListVariable() && type instanceof KeywordType
                    && InvocationArguments.firstListItem(argument.getName()) != null) {
                position = assignKeywordType(type, call, argumentList, position, argumentList.size(), scope, errors);
            }
            else if(argument.isListVariable()){
                canResolve = assignType(type, ListType.class, argument);
            }
            else if(argument.isDictionaryVariable()){
                canResolve = assignType(type, DictionaryType.class, argument);
            }
            else if(KeywordType.class.isAssignableFrom(type.getClass())){
                position = assignKeywordType(type, call, argumentList, position, argumentList.size(), scope, errors);
            }
            else if(KeywordListType.class.isAssignableFrom(type.getClass())){
                position = assignKeywordListType(type, call, argumentList, position, scope, errors);
            }
            else {
                argument.setType(type);
            }
        }
    }

    private static void resolveSignature(KeywordCall call, lu.uni.serval.ikora.core.libraries.SignatureKeyword keyword, StaticScope scope, ErrorManager errors){
        resolveSignature(call, keyword, scope, errors, false);
    }

    private static void resolveSignature(KeywordCall call, lu.uni.serval.ikora.core.libraries.SignatureKeyword keyword, StaticScope scope, ErrorManager errors, boolean forwarded){
        BaseTypeList types = keyword.getArgumentTypes();
        java.util.Set<Integer> used = new java.util.HashSet<>();
        int positional = 0;
        boolean expanded = false;
        boolean namedSeen = false;
        for(Argument argument: call.getArgumentList()){
            if(argument.isListVariable() || argument.isDictionaryVariable()){
                expanded = true;
                argument.setType(UnresolvedType.get());
                continue;
            }
            String text = argument.getName();
            int equals = text.indexOf('=');
            int parameter = -1;
            if(!forwarded && equals > 0 && text.charAt(equals - 1) != '\\'){
                for(int i = 0; i < types.size(); i++)
                    if(i != keyword.variadic && i != keyword.kwargs && !keyword.positionalOnly.contains(i)
                            && types.get(i).getName().equals(text.substring(0, equals))) parameter = i;
                if(parameter < 0 && keyword.kwargs >= 0) parameter = keyword.kwargs;
            }
            if(parameter >= 0) namedSeen = true;
            else if(namedSeen) {
                errors.registerSyntaxError(call.getSource(), "Positional argument follows named arguments", call.getRange());
                argument.setType(UnresolvedType.get());
                continue;
            }
            if(parameter < 0){
                while(positional < types.size() && (keyword.namedOnly.contains(positional) || positional == keyword.kwargs)) positional++;
                if(keyword.variadic >= 0 && positional >= keyword.variadic) parameter = keyword.variadic;
                else if(positional < types.size()) parameter = positional++;
            }
            if(parameter < 0 || parameter >= types.size()){
                errors.registerSyntaxError(call.getSource(), ErrorMessages.TOO_MANY_KEYWORD_ARGUMENTS, call.getRange());
                argument.setType(UnresolvedType.get());
            } else {
                if(parameter != keyword.variadic && parameter != keyword.kwargs && !used.add(parameter))
                    errors.registerSyntaxError(call.getSource(), "Argument supplied more than once: " + types.get(parameter).getName(), call.getRange());
                argument.setType(types.get(parameter));
            }
        }
        if(!expanded) for(int i = 0; i < types.size(); i++)
            if(i != keyword.variadic && i != keyword.kwargs && !types.get(i).hasDefaultValue() && !used.contains(i))
                errors.registerSyntaxError(call.getSource(), "Missing required argument: " + types.get(i).getName(), call.getRange());
    }

    private static void resolveConditionalCall(KeywordCall call, ErrorManager errors,
                                               java.util.function.Consumer<KeywordCall> resolve){
        NodeList<Argument> original = call.getArgumentList();
        NodeList<Argument> resolved = new NodeList<>();
        if(original.size() < 2){
            errors.registerSyntaxError(call.getSource(), "Run Keyword If requires a condition and keyword", call.getRange());
            return;
        }
        original.get(0).setType(new ConditionType("condition"));
        resolved.add(original.get(0));
        int start = 1;
        boolean seenElse = false;
        while(start < original.size()){
            int end = start;
            while(end < original.size() && !original.get(end).getName().equals("ELSE") && !original.get(end).getName().equals("ELSE IF")) end++;
            if(start == end){
                errors.registerSyntaxError(call.getSource(), "Conditional branch requires a keyword", call.getRange());
                break;
            }
            KeywordCall nested = createKeywordArgument(original.subList(start, end), true);
            resolved.add(new Argument(nested, new KeywordType("keyword"), resolved.size()));
            // Attach before resolving so variables and imports use the enclosing source scope.
            call.setArgumentList(resolved);
            resolve.accept(nested);
            if(end == original.size()) return;
            Token marker = original.get(end++).getDefinitionToken();
            resolved.add(new Argument(new BranchSeparator(marker), new StringType("branch"), resolved.size()));
            if(seenElse) errors.registerSyntaxError(call.getSource(), "ELSE must be the last branch", call.getRange());
            seenElse |= marker.getText().equals("ELSE");
            if(marker.getText().equals("ELSE IF")){
                if(end >= original.size()){
                    errors.registerSyntaxError(call.getSource(), "ELSE IF requires a condition and keyword", call.getRange());
                    break;
                }
                original.get(end).setType(new ConditionType("condition"));
                resolved.add(original.get(end++));
            }
            start = end;
            if(start == original.size()) errors.registerSyntaxError(call.getSource(), "Conditional branch requires a keyword", call.getRange());
        }
        call.setArgumentList(resolved);
    }

    private static boolean resolveVariadicUserCall(KeywordCall call, UserKeyword keyword, StaticScope scope, ErrorManager errors){
        NodeList<Argument> parameters = keyword.getArguments();
        int list = -1, dictionary = -1, namedOnlySeparator = -1;
        for(int i = 0; i < parameters.size(); i++){
            if(parameters.get(i).getName().equals("@{}")) namedOnlySeparator = i;
            else if(parameters.get(i).isListVariable()) list = i;
            if(parameters.get(i).isDictionaryVariable()) dictionary = i;
        }
        if(list < 0 && dictionary < 0 && namedOnlySeparator < 0) return false;

        int positionalLimit = list >= 0 ? list : namedOnlySeparator >= 0 ? namedOnlySeparator : dictionary;
        int positional = 0;
        for(Argument argument: call.getArgumentList()){
            String text = argument.getDefinitionToken().getText();
            int equals = text.indexOf('=');
            Argument named = null;
            if(equals > 0 && text.charAt(equals - 1) != '\\'){
                String name = text.substring(0, equals);
                for(Argument parameter: parameters){
                    if(parameter.isScalarVariable() && ValueResolver.getBareVariableName(parameter.getName()).equals(name)){
                        named = parameter;
                        break;
                    }
                }
            }
            if(named != null){
                argument.setType(named.getType());
            }
            else if((equals > 0 && text.charAt(equals - 1) != '\\' || argument.isDictionaryVariable()) && dictionary >= 0){
                argument.setType(parameters.get(dictionary).getType());
            }
            else if(positional < positionalLimit){
                argument.setType(parameters.get(positional++).getType());
            }
            else if(list >= 0){
                argument.setType(parameters.get(list).getType());
            }
            else{
                errors.registerSyntaxError(call.getSource(), ErrorMessages.TOO_MANY_KEYWORD_ARGUMENTS,
                        Range.fromToken(call.getDefinitionToken()));
                argument.setType(UnresolvedType.get());
            }
        }
        return true;
    }

    private static int assignKeywordListType(BaseType type, KeywordCall call, NodeList<Argument> argumentList, int position, StaticScope scope, ErrorManager errors){
        return assignKeywordListType(type,call,argumentList,position, scope, errors,nested -> CallResolver.resolve(scope, nested, errors));
    }

    private static int assignKeywordListType(BaseType type, KeywordCall call, NodeList<Argument> argumentList, int position,
                                             StaticScope scope, ErrorManager errors, java.util.function.Consumer<KeywordCall> resolve){
        NodeList<Argument> expanded = new NodeList<>(argumentList.subList(0, position));
        call.setArgumentList(expanded);
        int index = position;
        for(List<Argument> segment : InvocationArguments.splitRunKeywords(argumentList.subList(position,argumentList.size()))) {
            if(segment.isEmpty()) {
                errors.registerSyntaxError(call.getSource(), "Run Keywords requires a keyword between AND separators", call.getRange());
            } else if(segment.size() == 1 && segment.get(0).isListVariable()) {
                expanded.add(segment.get(0));
            } else {
                KeywordCall nested = createKeywordArgument(segment);
                expanded.add(new Argument(nested,new KeywordType(type.getName()),index));
                resolve.accept(nested);
            }
            index += segment.size() + 1;
        }
        return argumentList.size();
    }

    public static void normalizeWrapperForAnalysis(StaticScope scope, KeywordCall call, Keyword keyword, ErrorManager errors) {
        if(call.getArgumentList().stream().anyMatch(Argument::isKeywordCall)) return;
        if(keyword instanceof RunKeywordIf) {
            resolveConditionalCall(call, errors, nested -> CallResolver.resolveFixtureForAnalysis(scope, nested, errors));
            return;
        }
        BaseTypeList types = keyword.getArgumentTypes();
        for(int i=0; i<types.size() && i<call.getArgumentList().size(); i++) {
            if(types.get(i) instanceof KeywordListType) {
                assignKeywordListType(types.get(i),call,call.getArgumentList(),i, scope, errors,
                        nested -> CallResolver.resolveFixtureForAnalysis(scope, nested, errors));
                return;
            }
            if(types.get(i) instanceof KeywordType) {
                NodeList<Argument> args=call.getArgumentList();
                if(keyword instanceof RunKeywordUnless) args.get(0).setType(types.get(0));
                KeywordCall nested=createKeywordArgument(args.subList(i,args.size()), true);
                NodeList<Argument> expanded=new NodeList<>(args.subList(0,i));
                expanded.add(new Argument(nested,types.get(i),i));
                call.setArgumentList(expanded);
                CallResolver.resolveFixtureForAnalysis(scope, nested, errors);
                return;
            }
        }
    }

    private static int assignKeywordType(BaseType type, KeywordCall call, NodeList<Argument> argumentList, int start, int end, StaticScope scope, ErrorManager errors){
        final List<Argument> argumentsToProcess = argumentList.subList(start, end);
        final KeywordCall callArgument = createKeywordArgument(argumentsToProcess, true);
        final NodeList<Argument> newArgumentList = new NodeList<>(argumentList.subList(0, start));

        newArgumentList.add(new Argument(callArgument, type, start));
        call.setArgumentList(newArgumentList);

        CallResolver.resolve(scope, callArgument, errors);

        return end;
    }

    private static boolean assignType(BaseType type, Class<? extends BaseType> expected, Argument argument){
        boolean canResolve = true;

        if(type.getClass().isAssignableFrom(expected)){
            argument.setType(type);
        }
        else {
            argument.setType(UnresolvedType.get());
            canResolve = false;
        }

        return canResolve;
    }

    private static KeywordCall createKeywordArgument(List<Argument> arguments) {
        return createKeywordArgument(arguments, false);
    }

    private static KeywordCall createKeywordArgument(List<Argument> arguments, boolean expandFirst) {
        final Argument keywordName = arguments.get(0);
        final Token name = keywordName.getDefinitionToken();
        final String first = expandFirst ? InvocationArguments.firstListItem(name.getText()) : null;
        final KeywordCall call = new KeywordCall(first == null ? name
                : new Token(first, name.getLine(), name.getStartOffset(), name.getEndOffset(), name.getType()));
        final NodeList<Argument> argumentList = new NodeList<>();
        if(first != null) {
            call.setOriginalKeywordToken(name);
            // Keep the slice so the invocation can bind any known tail values.
            Token tail = new Token(name.getText() + "[1:]", name.getLine(), name.getStartOffset(), name.getEndOffset(), name.getType());
            argumentList.add(new Argument(new ListVariable(tail), UnresolvedType.get(), 0));
        }
        if(arguments.size() > 1){
            argumentList.addAll(arguments.subList(1, arguments.size()));
        }

        call.setArgumentList(argumentList);

        return call;
    }

    private static void updateScope(KeywordCall call, StaticScope scope, ErrorManager errors) {
        for(Keyword keyword: call.getAllPotentialKeywords(Link.Import.BOTH)){
            if(keyword instanceof ScopeModifier){
                ((ScopeModifier)keyword).modifyScope(scope, call, errors);
            }
        }
    }
}
