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
package lu.uni.serval.ikora.core.parser;

import lu.uni.serval.ikora.core.analytics.resolver.DynamicImports;
import lu.uni.serval.ikora.core.exception.InvalidArgumentException;
import lu.uni.serval.ikora.core.BuildConfiguration;
import lu.uni.serval.ikora.core.error.ErrorManager;
import org.apache.commons.io.FileUtils;
import lu.uni.serval.ikora.core.model.Project;
import lu.uni.serval.ikora.core.model.Source;
import lu.uni.serval.ikora.core.model.SourceFile;

import java.io.*;

import java.util.*;

public class ProjectParser {
    private ProjectParser(){}

    public static Project parse(File file, BuildConfiguration configuration, DynamicImports dynamicImports, ErrorManager errors) throws InvalidArgumentException {
        return parse(file, configuration, dynamicImports, errors, false);
    }

    public static Project parse(File file, BuildConfiguration configuration, DynamicImports dynamicImports, ErrorManager errors,
                                boolean pythonVariables) throws InvalidArgumentException {
        // Suite folder construction and CURDIR must share one absolute path basis.
        file = file.getAbsoluteFile().toPath().normalize().toFile();
        Source source = new Source(file);
        Project project = new Project(source, configuration.getExecutionDirectory());
        project.setPythonInterpreter(configuration.getLibdocPython());
        project.setImportVariables(configuration.getImportVariables());

        if(file.isDirectory()){
            source = addRobotFiles(file, project, configuration);
        }

        parseFiles(source, project, dynamicImports, errors, configuration, pythonVariables);

        return project;
    }

    public static Project parse(String string, DynamicImports dynamicImports, ErrorManager errors){
        Source source = new Source(string);

        Project project = new Project(source);
        SourceFileParser.parse(source, project, dynamicImports, errors);

        return project;
    }

    public static void addRuntimeResources(Project project, Collection<java.nio.file.Path> paths,
                                           BuildConfiguration configuration, ErrorManager errors) {
        for(var path : paths) project.addFile(new Source(path.toFile()));
        try {
            Source source = getNextNotParsedFile(project);
            if(source != null) parseFiles(source, project, new DynamicImports(), errors, configuration, true);
        } catch(InvalidArgumentException invalid) {
            errors.registerIOError(project.getRootFolder(), invalid.getMessage());
        }
    }

    private static Source addRobotFiles(File directory, Project project, BuildConfiguration configuration) throws InvalidArgumentException {
        String[] extensions = configuration.getExtensions().toArray(new String[0]);
        String[] suffixes = java.util.Arrays.stream(extensions).map(extension -> "." + extension).toArray(String[]::new);
        List<File> robots = (List<File>) FileUtils.listFiles(directory,
                new org.apache.commons.io.filefilter.SuffixFileFilter(suffixes, org.apache.commons.io.IOCase.INSENSITIVE),
                org.apache.commons.io.filefilter.TrueFileFilter.INSTANCE);

        List<File> ignoreList = getIgnoreList(project, configuration.getIgnorePath());

        for(File robot: robots){
            if(!isIgnored(robot, ignoreList)){
                project.addFile(new Source(robot));
            }
        }

        return getNextNotParsedFile(project);
    }

    private static void parseFiles(Source source, Project project, DynamicImports dynamicImports,
                                   ErrorManager errors, BuildConfiguration configuration, boolean pythonVariables) throws InvalidArgumentException {
        ImportPathResolver resolver = new ImportPathResolver(configuration, pythonVariables);
        project.setRuntimeVariableLoader(resolver::readRuntimeVariables);
        boolean changed;
        int passesWithoutParsing = 0;
        do {
            boolean parsed = false;
            while(source != null) {
                SourceFileParser.parse(source, project, dynamicImports, errors, configuration);
                parsed = true;
                source = getNextNotParsedFile(project);
            }
            changed = false;
            // A resource can supply static variables for further imports. Only revisit
            // import metadata: registering a SourceFile twice would inflate LOC.
            for(SourceFile file : project.getSourceFiles()) {
                if(file == null) continue;
                changed |= resolver.resolve(file, errors, false);
                if(pythonVariables) for(File resource : resolver.runtimeResourceFiles(file)) project.addFile(new Source(resource));
                for(lu.uni.serval.ikora.core.model.Resources resource : file.getSettings().getResources()) {
                    if(resource.isPathResolved()) project.addFile(new Source(resource.getFile()));
                }
            }
            source = getNextNotParsedFile(project);
            passesWithoutParsing = parsed ? 0 : passesWithoutParsing + 1;
            if(changed && passesWithoutParsing > project.getFiles().size() + 1) {
                errors.registerIOError(project.getRootFolder(), "Static import resolution did not converge");
                break;
            }
        } while(source != null || changed);
        for(SourceFile file : project.getSourceFiles()) {
            if(file != null) resolver.resolve(file, errors, true);
        }
    }

    private static Source getNextNotParsedFile(Project project) throws InvalidArgumentException {
        for (Map.Entry<String, SourceFile> file: project.getFiles().entrySet()){
            if(file.getValue() == null){
                return new Source(project.getRootFolder(), file.getKey());
            }
        }

        return null;
    }

    private static List<File> getIgnoreList(Project project, List<String> ignorePaths){
        List<File> ignoreList = new ArrayList<>();

        for(String path: ignorePaths){
            ignoreList.add(new File(project.getRootFolder().asFile(), path));
        }

        return ignoreList;
    }

    private static boolean isIgnored(File file, List<File> ignoreList) {
        for(File ignoreFolder: ignoreList){
            if(lu.uni.serval.ikora.core.utils.FileUtils.isSubDirectory(ignoreFolder, file)){
                return true;
            }
        }

        return false;
    }
}
