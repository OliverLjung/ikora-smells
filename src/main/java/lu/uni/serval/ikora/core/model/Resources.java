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

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

public class Resources extends SourceNode {
    private final Token label;
    private final Token filePath;
    private final NodeList<Value> arguments;
    private String resolvedPath;
    private boolean resolutionAttempted;
    private record Target(SourceFile owner, Optional<SourceFile> file) {}
    private volatile Target target;

    public void setResolvedPath(String path) {
        resolvedPath = path;
        resolutionAttempted = true;
        target = null;
    }

    public String getResolvedPath() {
        return resolutionAttempted ? resolvedPath : filePath.getText();
    }

    public boolean isPathResolved() {
        if(resolutionAttempted) return resolvedPath != null;
        String raw = filePath.getText();
        if(raw.contains("${") || raw.contains("%{") || raw.contains("@{") || raw.contains("&{")) return false;
        try { java.nio.file.Path.of(raw); return true; }
        catch(java.nio.file.InvalidPathException error) { return false; }
    }

    public Resources(Token label, Token filePath, NodeList<Value> arguments) {
        this.label = label;
        this.arguments = arguments;
        this.filePath = filePath;
    }

    public Token getLabel() {
        return this.label;
    }

    public boolean isValid(){
        if(this.filePath.isEmpty() || !isPathResolved()){
            return false;
        }

        return getFile().exists();
    }

    public File getFile() {
        final String path = resolvedPath == null ? this.filePath.getText() : resolvedPath;
        final File file = new File(path);

        if(file.isAbsolute()){
            return file;
        }

        return new File(new File(getSourceFile().getDirectory()), path).toPath().normalize().toFile();
    }

    public Optional<SourceFile> getTarget(){
        var owner = getSourceFile();
        var cached = target;
        if(cached != null && cached.owner == owner) return cached.file;
        if(!isPathResolved()) return Optional.empty();
        var project = getProject();
        var found = project.getSourceFile(getFile().toURI());
        if(project.hasCompleteStaticInputs() && found.isPresent()) target = new Target(owner, found);
        return found;
    }

    public Token getFilePath() {
        return this.filePath;
    }

    public NodeList<Value> getArguments() {
        return this.arguments;
    }

    @Override
    public Token getDefinitionToken() {
        return null;
    }

    @Override
    public List<Edit> differences(SourceNode other) {
        if(other == null) return Collections.singletonList(Edit.addElement(Resources.class, this));
        if(other == this) return Collections.emptyList();
        if(this.getClass() != other.getClass()) return Collections.singletonList(Edit.changeType(other, this));

        final Resources that = (Resources) other;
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
        return false;
    }

    @Override
    public void accept(NodeVisitor visitor, VisitorMemory memory) {
        visitor.visit(this, memory);
    }

}
