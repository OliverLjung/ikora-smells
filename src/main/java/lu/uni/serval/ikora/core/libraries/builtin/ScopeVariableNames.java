package lu.uni.serval.ikora.core.libraries.builtin;
/* SPDX-License-Identifier: Apache-2.0 */

import lu.uni.serval.ikora.core.model.*;
import lu.uni.serval.ikora.core.analytics.resolver.StaticScope;
import lu.uni.serval.ikora.core.error.ErrorManager;
import lu.uni.serval.ikora.core.exception.MalformedVariableException;
import lu.uni.serval.ikora.core.utils.Ast;
import java.util.*;

/** Names accepted by Robot's variable-setting keywords, without evaluating Python. */
public final class ScopeVariableNames {
    private ScopeVariableNames() {}
    public static Variable create(Token token) throws MalformedVariableException {
        String text = token.getText();
        if(text.matches("^\\\\[$@&].*")) text = text.substring(1);
        if(text.matches("^[$@&][^{].*")) text = text.substring(0, 1) + "{" + text.substring(1) + "}";
        return Variable.create(token.replace(token.getStartOffset(), token.getEndOffset(), text));
    }

    public static boolean resolve(Variable variable, KeywordCall call, StaticScope staticScope) {
        Set<Dependable> definitions = new HashSet<>();
        Optional<ScopeNode> scope = Ast.getParentByType(call, ScopeNode.class);
        while(scope.isPresent()) {
            definitions.addAll(scope.get().findDefinition(variable));
            if(!definitions.isEmpty()) break;
            scope = Ast.getParentByType(scope.get(), ScopeNode.class);
        }
        if(definitions.isEmpty()) definitions.addAll(call.getSourceFile().findVariable(variable.getDefinitionToken()));
        if(definitions.isEmpty()) staticScope.findLibraryVariable(variable).ifPresent(definitions::add);
        definitions.forEach(d -> variable.linkToDefinition(d, Link.Import.STATIC));
        return !definitions.isEmpty();
    }

    public static Optional<Variable> forScope(ScopeManager manager, KeywordCall call, ErrorManager errors, String scope)
            throws MalformedVariableException {
        List<Argument> arguments = call.getArgumentList();
        if(arguments.isEmpty() || arguments.size() == 1 && !(manager instanceof StaticScope)) {
            String message = scope.equals("global") && !(manager instanceof StaticScope)
                    ? "not enough arguments found. Need 2!" : "no argument found.";
            errors.registerInternalError(call.getSource(), "Failed to update " + scope + " scope: " + message, call.getRange());
            return Optional.empty();
        }

        Token name = arguments.get(0).getDefinitionToken();
        if(!(manager instanceof StaticScope staticScope)) return Optional.of(Variable.create(name));
        Variable variable = create(name);
        if(arguments.size() == 1 && !resolve(variable, call, staticScope)) {
            errors.registerInternalError(call.getSource(), "Failed to promote unresolved variable: " + variable.getName(),
                    call.getRange());
            return Optional.empty();
        }
        return Optional.of(variable);
    }
}
