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

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class VariableFile extends SourceNode {
    private final Token label;
    private final Token filePath;
    private final NodeList<Value> arguments;
    private String resolvedName;
    private String loadedName, loadingError;
    private java.util.Map<String, Object> staticValues = java.util.Collections.emptyMap();

    public String getLoadedName() { return loadedName; }
    public String getLoadingError() { return loadingError; }
    public java.util.Map<String, Object> getStaticValues() { return staticValues; }
    public void setStaticValues(String name, java.util.Map<String, Object> values, String error) {
        loadedName = name;
        staticValues = java.util.Collections.unmodifiableMap(new java.util.LinkedHashMap<>(values));
        loadingError = error;
    }

    public void setResolvedName(String name) {
        if(!java.util.Objects.equals(resolvedName, name)) setStaticValues(null, java.util.Collections.emptyMap(), null);
        resolvedName = name;
    }

    /** Resolved import identifier; imported values are stored outside the Robot AST. */
    public String getResolvedName() {
        return resolvedName;
    }

    public VariableFile(Token label, Token path, NodeList<Value> arguments) {
        this.label = label;
        this.filePath = path;
        this.arguments = arguments;
    }

    public Token getLabel() {
        return label;
    }

    @Override
    public String getName() {
        return this.filePath.getText();
    }

    @Override
    public Token getDefinitionToken() {
        return this.filePath;
    }

    @Override
    public List<Edit> differences(SourceNode other) {
        if(other == null) return Collections.singletonList(Edit.addElement(VariableFile.class, this));
        if(other == this) return Collections.emptyList();
        if(this.getClass() != other.getClass()) return Collections.singletonList(Edit.changeType(other, this));

        final VariableFile that = (VariableFile) other;
        final List<Edit> differenceList = new ArrayList<>();

        if(!this.label.matches(that.label)){
            differenceList.add(Edit.changeLabel(this, that));
        }

        if(!this.filePath.matches(that.filePath)){
            differenceList.add(Edit.changeName(this, that));
        }

        this.arguments.differences(that.arguments);

        return differenceList;
    }

    @Override
    public boolean matches(Token name) {
        return this.filePath.matches(name);
    }

    @Override
    public void accept(NodeVisitor visitor, VisitorMemory memory) {
        visitor.visit(this, memory);
    }


    public NodeList<Value> getArguments() {
        return arguments;
    }
}
