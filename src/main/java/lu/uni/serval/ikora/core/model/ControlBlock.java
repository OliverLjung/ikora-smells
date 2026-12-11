package lu.uni.serval.ikora.core.model;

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

import lu.uni.serval.ikora.core.analytics.difference.Edit;
import lu.uni.serval.ikora.core.analytics.visitor.*;
import lu.uni.serval.ikora.core.utils.LevenshteinDistance;
import java.util.*;
import java.util.stream.Stream;
import java.util.stream.Collectors;

/** Native syntax is structural, never an unresolved library keyword. */
public class ControlBlock extends Step implements ScopeNode, Dependable {
    public enum Kind { FOR, IF, ELSE_IF, ELSE, WHILE, TRY, EXCEPT, FINALLY, GROUP, VAR, RETURN, BREAK, CONTINUE }
    private final Kind kind;
    private final NodeList<Argument> arguments = new NodeList<>();
    private final NodeList<Variable> iterators = new NodeList<>();
    private final NodeList<Step> steps = new NodeList<>();
    private final Set<SourceNode> dependencies = new HashSet<>();
    private String loopMode = "";
    private VariableAssignment declaration;
    private String variableScope = "LOCAL", valueSeparator = " ";
    private String declarationSyntax = "";
    public void setDeclarationSyntax(String value) { declarationSyntax = value; }
    public VariableAssignment getDeclaration() { return declaration; }
    public void setDeclaration(VariableAssignment value) { declaration = value; addAstChild(value); addTokens(value.getTokens()); }
    public String getVariableScope() { return variableScope; }
    public void setVariableScope(String value) { variableScope = value; }
    public String getValueSeparator() { return valueSeparator; }
    public void setValueSeparator(String value) { valueSeparator = value; }

    public ControlBlock(Token token, Kind kind) {
        super(token);
        this.kind = kind;
        addToken(token);
        addAstChild(arguments);
        addAstChild(iterators);
        addAstChild(steps);
    }
    public Kind getKind() { return kind; }
    public String getLoopMode() { return loopMode; }
    public void setLoopMode(Token token) { loopMode = token.getText(); addToken(token); }
    public NodeList<Variable> getIterators() { return iterators; }
    public void addIterator(Variable variable) { iterators.add(variable); addTokens(variable.getTokens()); }
    public void addArgument(Argument argument) { arguments.add(argument); addTokens(argument.getTokens()); }
    public void addStep(Step step) { steps.add(step); addTokens(step.getTokens()); }
    @Override public NodeList<Step> getSteps() { return steps; }
    @Override public NodeList<Argument> getArgumentList() { return declaration == null ? arguments : declaration.getValues(); }
    @Override public boolean hasParameters() { return !getArgumentList().isEmpty(); }
    @Override public Optional<KeywordCall> getKeywordCall() { return Optional.empty(); }
    @Override public void accept(NodeVisitor visitor, VisitorMemory memory) { visitor.visit(this, memory); }
    @Override public void setTemplate(KeywordCall template) {
        super.setTemplate(template);
        steps.forEach(s -> s.setTemplate(template));
    }
    public static Stream<Step> descendants(Step step) {
        return Stream.concat(Stream.of(step), step.getSteps().stream().flatMap(ControlBlock::descendants));
    }
    @Override public List<Dependable> findDefinition(Variable variable) {
        List<Dependable> result = new ArrayList<>();
        if(iterators.stream().anyMatch(v -> v != variable && v.matches(variable.getDefinitionToken()))) result.add(this);
        steps.stream().flatMap(ControlBlock::descendants).filter(Assignment.class::isInstance)
                .map(Assignment.class::cast).filter(a -> a.isDefinition(variable)).forEach(result::add);
        return result;
    }
    @Override public void addDependency(SourceNode node) { if(node != null) dependencies.add(node); }
    @Override public void removeDependency(SourceNode node) { dependencies.remove(node); }
    @Override public Set<SourceNode> getDependencies() { return dependencies; }
    @Override public List<Edit> differences(SourceNode other) {
        if(other == null) return Collections.singletonList(Edit.removeElement(getClass(), this));
        if(!(other instanceof ControlBlock) || ((ControlBlock) other).kind != kind)
            return Collections.singletonList(Edit.changeStep(this, other));
        ControlBlock that = (ControlBlock) other;
        List<Edit> result = new ArrayList<>(LevenshteinDistance.getDifferences(getArgumentList(), that.getArgumentList()));
        result.addAll(LevenshteinDistance.getDifferences(iterators, that.iterators));
        result.addAll(LevenshteinDistance.getDifferences(steps, that.steps));
        if(!loopMode.equals(that.loopMode)) result.add(Edit.changeName(this, other));
        if(!variableScope.equals(that.variableScope) || !valueSeparator.equals(that.valueSeparator)
                || !declarationSyntax.equals(that.declarationSyntax)) result.add(Edit.changeName(this, other));
        return result;
    }
    @Override public String toString() {
        return kind + " " + loopMode + " " + iterators.stream().map(Variable::getName).collect(Collectors.joining(" "))
                + " " + (declarationSyntax.isEmpty() ? "" : declarationSyntax + " ") + getArgumentList().stream().map(Argument::getName).collect(Collectors.joining(" "));
    }
}
