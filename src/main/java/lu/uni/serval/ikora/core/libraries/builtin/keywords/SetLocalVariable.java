package lu.uni.serval.ikora.core.libraries.builtin.keywords;
/* SPDX-License-Identifier: Apache-2.0 */
import lu.uni.serval.ikora.core.libraries.LibraryKeyword;
import lu.uni.serval.ikora.core.analytics.resolver.StaticScope;
import lu.uni.serval.ikora.core.error.ErrorManager;
import lu.uni.serval.ikora.core.libraries.builtin.ScopeVariableNames;
import lu.uni.serval.ikora.core.model.*;
import lu.uni.serval.ikora.core.runner.Runtime;
import lu.uni.serval.ikora.core.types.*;

public class SetLocalVariable extends LibraryKeyword implements ScopeModifier {
    public SetLocalVariable() { super(Type.SET, new StringType("name"), new ListType("values")); }
    @Override public void execute(Runtime runtime) { throw new UnsupportedOperationException(); }
    @Override public void modifyScope(ScopeManager manager, KeywordCall call, ErrorManager errors) {
        if(!(manager instanceof StaticScope scope)) return;
        if(call.getArgumentList().isEmpty()) return; // Signature validation reports the missing name.
        try {
            Argument argument = call.getArgumentList().get(0);
            Variable variable = ScopeVariableNames.create(argument.getDefinitionToken());
            if(call.getArgumentList().size() == 1) {
                if(!ScopeVariableNames.resolve(variable, call, scope)) {
                    errors.registerSyntaxError(call.getSource(), "Cannot promote unknown local variable", call.getRange());
                    return;
                }
                return; // The existing lexical definition remains visible.
            }
            SourceNode owner = call.getAstParent();
            while(owner != null && !(owner instanceof KeywordDefinition)) owner = owner.getAstParent();
            if(owner instanceof KeywordDefinition) {
                VariableAssignment definition = new VariableAssignment(variable);
                for(int i = 1; i < call.getArgumentList().size(); i++) {
                    Argument value = call.getArgumentList().get(i);
                    if(value.isVariable()) {
                        Variable copy = Variable.create(value.getDefinitionToken().copy());
                        for(Dependable target : ((Variable) value.getDefinition()).getDefinition(Link.Import.BOTH))
                            copy.linkToDefinition(target, Link.Import.STATIC);
                        definition.addValue(copy);
                    } else definition.addValue(new Literal(value.getDefinitionToken().copy()));
                }
                ((KeywordDefinition) owner).addLocalDefinition(definition);
            }
        } catch(Exception error) {
            errors.registerSyntaxError(call.getSource(), "Malformed local variable name", call.getRange());
        }
    }
}
