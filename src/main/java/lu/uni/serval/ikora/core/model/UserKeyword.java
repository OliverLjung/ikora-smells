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
package lu.uni.serval.ikora.core.model;


import lu.uni.serval.ikora.core.analytics.visitor.NodeVisitor;
import lu.uni.serval.ikora.core.analytics.visitor.VisitorMemory;
import lu.uni.serval.ikora.core.types.BaseTypeList;

import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

public class UserKeyword extends KeywordDefinition {
    private NodeList<Argument> arguments;
    private NodeList<Value> returnVariables;

    private TestProcessing tearDown;
    private TestProcessing setup;
    public Optional<TestProcessing> getSetup() { return Optional.ofNullable(setup); }
    public void setSetup(TestProcessing value) { setup = value; addAstChild(value); addTokens(value.getTokens()); }

    public UserKeyword(Token name) {
        super(name);

        this.arguments = new NodeList<>(Token.empty());
        this.addAstChild(this.arguments);

        this.returnVariables = new NodeList<>(Token.empty());
        this.addAstChild(this.returnVariables);
    }

    public NodeList<Argument> getArguments() {
        return arguments;
    }

    public Optional<TestProcessing> getTearDown() {
        return Optional.ofNullable(tearDown);
    }

    public Optional<Argument> getParameterByName(Token name) {
        return arguments.stream().filter(a -> a.matches(name)).findFirst();
    }

    public void setArguments(NodeList<Argument> arguments){
        this.arguments = arguments;
        this.addAstChild(this.arguments);
        addTokens(arguments.getTokens());
    }

    public void setReturnVariables(NodeList<Value> returnVariables){
        this.returnVariables = returnVariables;
        this.addAstChild(this.returnVariables);
        addTokens(returnVariables.getTokens());
    }

    public void setTearDown(TestProcessing tearDown) {
        this.tearDown = tearDown;
        this.addAstChild(this.tearDown);
    }

    @Override
    public void addStep(Step step) {
        super.addStep(step);

        if(Assignment.class.isAssignableFrom(step.getClass())){
            addLocalVariables(((Assignment) step).getLeftHandOperand());
        }
    }

    public NodeList<Value> getReturnValues() {
        boolean nativeReturn = getSteps().stream().flatMap(ControlBlock::descendants)
                .anyMatch(s -> s instanceof ControlBlock && ((ControlBlock) s).getKind() == ControlBlock.Kind.RETURN);
        if(!nativeReturn) return returnVariables;
        NodeList<Value> values = new NodeList<>();
        // Return metadata is a conservative union; each native RETURN keeps its own AST values.
        returnVariables.forEach(v -> values.add(
                lu.uni.serval.ikora.core.parser.ValueParser.parseValue(v.getDefinitionToken().copy())));
        getSteps().stream().flatMap(ControlBlock::descendants).filter(ControlBlock.class::isInstance)
                .map(ControlBlock.class::cast).filter(b -> b.getKind() == ControlBlock.Kind.RETURN)
                .flatMap(b -> b.getArgumentList().stream()).forEach(a -> values.add(
                        lu.uni.serval.ikora.core.parser.VariableParser.parse(a.getDefinitionToken().copy())
                                .map(Value.class::cast).orElseGet(() -> new Literal(a.getDefinitionToken().copy()))));
        return values;
    }

    /** Values from the legacy setting, used only when execution falls through the body. */
    public NodeList<Value> getDeclaredReturnValues() {
        return returnVariables;
    }

    @Override
    public BaseTypeList getArgumentTypes() {
        return new BaseTypeList(
                arguments.stream()
                .map(Argument::getType)
                .collect(Collectors.toList())
        );
    }

    @Override
    public void accept(NodeVisitor visitor, VisitorMemory memory){
        visitor.visit(this, memory);
    }

    @Override
    public List<Dependable> findDefinition(Variable variable) {
        final List<Dependable> definitions = super.findDefinition(variable);

        if(arguments.stream().anyMatch(v -> v.getDefinition() != variable && v.matches(variable.getDefinitionToken()))){
            definitions.add(this);
        }

        return definitions;
    }

    public Optional<Argument> findArgument(Token name) {
        for(Argument current: arguments){
            if(current.matches(name)){
                return Optional.of(current);
            }
        }

        return Optional.empty();
    }
}
