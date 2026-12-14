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

import lu.uni.serval.ikora.core.analytics.difference.Edit;
import lu.uni.serval.ikora.core.analytics.visitor.NodeVisitor;
import lu.uni.serval.ikora.core.analytics.visitor.VisitorMemory;

import java.util.List;

/** A control token between branches of a Run Keyword If call. */
public final class BranchSeparator extends SourceNode {
    private final Token token;

    public BranchSeparator(Token token) {
        this.token = token;
        addToken(token);
    }

    @Override
    public Token getDefinitionToken() {
        return token;
    }

    @Override
    public boolean matches(Token name) {
        return token.matches(name);
    }

    @Override
    public void accept(NodeVisitor visitor, VisitorMemory memory) {
        visitor.visit(this, memory);
    }

    @Override
    public List<Edit> differences(SourceNode other) {
        if(other == null) return List.of(Edit.removeElement(getClass(), this));
        if(!(other instanceof BranchSeparator)) return List.of(Edit.changeValueType(this, other));
        if(!getName().equals(other.getName())) return List.of(Edit.changeValueName(this, other));
        return List.of();
    }
}
