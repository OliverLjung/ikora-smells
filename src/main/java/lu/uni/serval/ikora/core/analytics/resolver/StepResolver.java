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

import lu.uni.serval.ikora.core.model.*;
import lu.uni.serval.ikora.core.error.ErrorManager;

public class StepResolver {
    private StepResolver() {}

    public static void resolve(StaticScope scope, Step step, ErrorManager errors){
        if(step instanceof ControlBlock) {
            ControlBlock block = (ControlBlock) step;
            SourceNode parent = block.getAstParent();
            boolean keyword = false, loop = false;
            while(parent != null) {
                if(parent instanceof UserKeyword) keyword = true;
                if(parent instanceof ForLoop || parent instanceof ControlBlock &&
                        (((ControlBlock) parent).getKind() == ControlBlock.Kind.FOR || ((ControlBlock) parent).getKind() == ControlBlock.Kind.WHILE)) loop = true;
                parent = parent.getAstParent();
            }
            if(block.getKind() == ControlBlock.Kind.RETURN && !keyword)
                errors.registerSyntaxError(block.getSource(), "RETURN is only valid in a user keyword", block.getRange());
            if((block.getKind() == ControlBlock.Kind.BREAK || block.getKind() == ControlBlock.Kind.CONTINUE) && !loop)
                errors.registerSyntaxError(block.getSource(), block.getName() + " is only valid in a loop", block.getRange());
            block.getArgumentList().forEach(a -> ArgumentResolver.resolve(scope, a));
            if(block.getDeclaration() != null) {
                VariableAssignment definition = block.getDeclaration();
                SourceNode owner = block.getAstParent();
                while(owner != null && !(owner instanceof KeywordDefinition)) owner = owner.getAstParent();
                if(owner instanceof KeywordDefinition) ((KeywordDefinition) owner).registerLocalDefinition(definition);
                Variable variable = definition.getVariable();
                if(block.getVariableScope().equals("GLOBAL")) scope.addToGlobalScope(variable);
                if(block.getVariableScope().equals("TEST") || block.getVariableScope().equals("TASK")) {
                    lu.uni.serval.ikora.core.analytics.visitor.FindTestCaseVisitor visitor = new lu.uni.serval.ikora.core.analytics.visitor.FindTestCaseVisitor();
                    block.accept(visitor, new lu.uni.serval.ikora.core.analytics.visitor.PathMemory());
                    visitor.getTestCases().forEach(test -> scope.addToTestScope(test, variable));
                }
                if(block.getVariableScope().equals("SUITE") || block.getVariableScope().equals("SUITES")) {
                    lu.uni.serval.ikora.core.analytics.visitor.FindSuiteVisitor visitor = new lu.uni.serval.ikora.core.analytics.visitor.FindSuiteVisitor();
                    block.accept(visitor, new lu.uni.serval.ikora.core.analytics.visitor.PathMemory());
                    visitor.getSuites().forEach(suite -> scope.addToSuiteScope(suite, variable));
                }
            }
        }
        step.getKeywordCall().ifPresent(c -> CallResolver.resolve(scope, c, errors));

        for (Step childStep: step.getSteps()) {
            resolve(scope, childStep, errors);
        }
    }
}
