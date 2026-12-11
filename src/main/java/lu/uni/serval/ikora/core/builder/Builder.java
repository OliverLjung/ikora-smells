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
package lu.uni.serval.ikora.core.builder;

import lu.uni.serval.ikora.core.parser.ProjectParser;
import lu.uni.serval.ikora.core.analytics.resolver.DynamicImports;
import lu.uni.serval.ikora.core.analytics.resolver.SymbolResolver;
import lu.uni.serval.ikora.core.exception.InvalidArgumentException;
import lu.uni.serval.ikora.core.BuildConfiguration;
import lu.uni.serval.ikora.core.error.ErrorManager;
import lu.uni.serval.ikora.core.model.*;
import lu.uni.serval.ikora.core.analytics.resolver.StaticScope;
import lu.uni.serval.ikora.core.analytics.resolver.CallResolver;
import lu.uni.serval.ikora.core.utils.FileUtils;

import java.io.File;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;
import java.util.List;

/**
 * Entry point to construct the call graph and AST of a Robot Framework project
 */
public class Builder {
    private Builder(){}

    /**
     * Build a project indicating specifically which files and folders to analyze.
     * Note that if a relative path to another file is present, it will be included in the analysis as well.
     * @param files List File or Folder containing the files to analyze
     * @param configuration Configuration file
     * @param resolve If set to truth, resolve symbols otherwise just parse the files
     * @return Results containing the graph, statistics about the build and eventual errors
     */
    public static BuildResult build(Set<File> files, BuildConfiguration configuration, boolean resolve){
        BuildResult result = new BuildResult();
        ErrorManager errors = new ErrorManager();

        Projects projects = new Projects();

        Instant start = Instant.now();

        DynamicImports dynamicImports = new DynamicImports();
        for(File file: files) {
            Project project = parse(file, configuration, dynamicImports, errors, resolve);
            projects.addProject(project);
        }

        long parsingTime = Duration.between(start, Instant.now()).toMillis();
        result.setParsingTime(parsingTime);

        Instant startDependencies = Instant.now();
        resolveDependencies(projects);
        result.setDependencyResolutionTime(Duration.between(startDependencies, Instant.now()).toMillis());

        Instant startResolving = Instant.now();

        try(AutoLibraryMetadata automatic = new AutoLibraryMetadata(configuration, errors)) {
            for(Project project: projects) {
                resolve(project, errors, resolve, automatic, configuration);
            }
        }

        result.setResolveTime(Duration.between(startResolving, Instant.now()).toMillis());
        result.setBuildTime(Duration.between(start, Instant.now()).toMillis());

        result.setErrors(errors);
        result.setProjects(projects);

        return result;
    }

    /**
     * Build a project from a folder or from a single file.
     * Note that if a relative path to another file is present, it will be included in the analysis as well.
     * @param file File or Folder containing the files to analyze
     * @param configuration Configuration file
     * @param link If set to truth, resolve symbols otherwise just parse the files
     * @return Results containing the graph, statistics about the build and eventual errors
     */
    public static BuildResult build(File file, BuildConfiguration configuration, boolean link) {
        final ErrorManager errors = new ErrorManager();
        final Instant start = Instant.now();
        final DynamicImports dynamicImports = new DynamicImports();
        final Project project = parse(file, configuration, dynamicImports, errors, link);

        return build(project, start, link, errors, configuration);
    }

    /**
     * Build a project from a folder or from a single file.
     * Note that if a relative path to another file is present, it will be included in the analysis as well.
     * @param code String containing the code to be analazed
     * @param link If set to truth, resolve symbols otherwise just parse the files
     * @return Results containing the graph, statistics about the build and eventual errors
     */
    public static BuildResult build(String code, boolean link) {
        final ErrorManager errors = new ErrorManager();
        final Instant start = Instant.now();
        final DynamicImports dynamicImports = new DynamicImports();
        final Project project = parse(code, dynamicImports, errors);

        return build(project, start, link, errors, new BuildConfiguration());
    }

    private static BuildResult build(Project project, Instant start, boolean link, ErrorManager errors, BuildConfiguration configuration){
        BuildResult result = new BuildResult();
        result.setParsingTime(Duration.between(start, Instant.now()).toMillis());

        Instant startLinking = Instant.now();
        try(AutoLibraryMetadata automatic = new AutoLibraryMetadata(configuration, errors)) {
            resolve(project, errors, link, automatic, configuration);
        }
        result.setResolveTime(Duration.between(startLinking, Instant.now()).toMillis());

        result.setBuildTime(Duration.between(start, Instant.now()).toMillis());

        result.setErrors(errors);
        result.setProjects(new Projects(project));

        return result;
    }

    private static void resolveDependencies(Projects projects) {
        for(Project project: projects){
            if(project.getRootFolder().isInMemory()){
                continue;
            }

            Set<Resources> externals =  project.getExternalResources();

            for(Resources external: externals) {
                for(Project dependency: projects) {
                    File base = dependency.getRootFolder().asFile();

                    if(FileUtils.isSubDirectory(base, external.getFile())){
                        updateDependencies(project, dependency);
                        break;
                    }
                }
            }
        }
    }

    private static void updateDependencies(Project project, Project dependency) {
        project.addDependency(dependency);
    }

    private static void resolve(Project project, ErrorManager errors, boolean link, AutoLibraryMetadata automatic,
                                BuildConfiguration configuration) {
        LibraryResources libraries = LibraryLoader.load(errors);
        if(!link) return;
        RuntimeLibraryImports imports = new RuntimeLibraryImports(project, configuration, libraries);
        project.setFixedImportEffects(imports::fixedScalarImportEffect);
        automatic.enrich(project, libraries, imports);

        StaticScope scope = new StaticScope(libraries, project.getSourceFiles(), imports);
        List<Library> initiallyKnown = imports.libraries().stream().filter(library -> library.getResolvedName() != null).toList();
        boolean discoverRuntimeImports = imports.needsContextualDiscovery();
        scope.deferMissingCallDiagnostics();
        SymbolResolver.resolve(project, scope, errors);
        // Suite setups can invalidate constants without contributing metric edges.
        for(SourceFile file : project.getSourceFiles()) {
            TestProcessing setup = file.getSettings().getSuiteSetup();
            if(setup != null) setup.getCall().ifPresent(call -> CallResolver.resolveFixtureForAnalysis(scope, call, errors));
        }
        project.finishKeywordLinking();
        if(discoverRuntimeImports) {
            imports.discoverComputedPaths(project);
            List<Library> discovered = new ArrayList<>(imports.libraries().stream()
                    .filter(library -> !initiallyKnown.contains(library)).toList());
            List<SourceFile> newFiles = List.of();
            if(!imports.computedResources().isEmpty()) {
                var knownFiles = new HashSet<>(project.getSourceFiles());
                ProjectParser.addRuntimeResources(project, imports.computedResources(), configuration, errors);
                newFiles = project.getSourceFiles().stream().filter(file -> file != null && !knownFiles.contains(file)).toList();
                imports.registerComputedResources(project);
                scope.addRuntimeSourceFiles(newFiles);
                for(SourceFile file : newFiles) discovered.addAll(file.getSettings().getLibraries());
            }
            automatic.enrich(project, libraries, discovered);
            for(SourceFile file : newFiles) SymbolResolver.resolve(file, scope, errors);
        }
        project.finishRuntimeKeywordLinking();
        lu.uni.serval.ikora.core.analytics.resolver.StaticScalarValues.capturePrecedingSuiteGlobals(project);
        scope.finishMissingCallDiagnostics(errors);
    }

    private static Project parse(File file, BuildConfiguration configuration, DynamicImports dynamicImports, ErrorManager errors, boolean pythonVariables) {
        try {
            return ProjectParser.parse(file, configuration, dynamicImports, errors, pythonVariables);
        } catch (InvalidArgumentException e) {
            errors.registerUnhandledError(null, e.getMessage(), e);
            return null;
        }
    }

    private static Project parse(String string, DynamicImports dynamicImports, ErrorManager errors) {
            return ProjectParser.parse(string, dynamicImports, errors);
    }
}
