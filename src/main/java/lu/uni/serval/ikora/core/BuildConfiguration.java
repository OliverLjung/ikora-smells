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
package lu.uni.serval.ikora.core;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.LinkedHashMap;
import java.io.File;

/**
 * Configuration file used for parsing Robot Framework files
 */
public class BuildConfiguration {
    private List<String> extensions = java.util.Arrays.asList("robot", "robot.md");
    private List<String> ignorePath = Collections.emptyList();
    private Map<String, String> importVariables = Collections.emptyMap();
    private File executionDirectory;
    private List<File> importSearchPaths = Collections.emptyList();
    private List<File> libdocSourcePaths = Collections.emptyList();
    /** Source trees whose Python helper modules are available to Libdoc. */
    public List<File> getLibdocSourcePaths() { return Collections.unmodifiableList(libdocSourcePaths); }
    public void setLibdocSourcePaths(List<File> paths) { libdocSourcePaths = new java.util.ArrayList<>(paths); }
    private String libdocPython = setting("python", "python");
    private File libdocCacheDirectory = new File(setting("cache", new File(System.getProperty("user.home"), ".ikora/libdoc-cache/v1").toString()));
    private int libdocTimeoutSeconds = Integer.parseInt(setting("timeout", "30"));
    private boolean libdocRefresh = Boolean.parseBoolean(setting("refresh", "false"));
    private File libdocReport = setting("report", "").isEmpty() ? null : new File(setting("report", ""));
    private List<File> libdocDependencyPaths;
    private String libdocDependencyEnvironmentKey;
    private File libraryCatalogsDirectory;

    public File getLibraryCatalogsDirectory() { return libraryCatalogsDirectory; }
    public void setLibraryCatalogsDirectory(File directory) { libraryCatalogsDirectory = directory; }

    private static String setting(String key, String fallback) {
        return System.getProperty("ikora.libdoc." + key, System.getenv().getOrDefault("IKORA_LIBDOC_" + key.toUpperCase(java.util.Locale.ROOT), fallback));
    }

    /** Library metadata discovery is mandatory for linked builds. */
    public final boolean isAutoLibraryMetadata() { return true; }
    public String getLibdocPython() { return libdocPython; }
    public void setLibdocPython(String executable) { libdocPython = java.util.Objects.requireNonNull(executable); }
    public File getLibdocCacheDirectory() { return libdocCacheDirectory; }
    public void setLibdocCacheDirectory(File directory) { libdocCacheDirectory = java.util.Objects.requireNonNull(directory); }
    public int getLibdocTimeoutSeconds() { return libdocTimeoutSeconds; }
    public void setLibdocTimeoutSeconds(int seconds) {
        if(seconds < 1) throw new IllegalArgumentException("Libdoc timeout must be positive");
        libdocTimeoutSeconds = seconds;
    }
    public boolean isLibdocRefresh() { return libdocRefresh; }
    public void setLibdocRefresh(boolean refresh) { libdocRefresh = refresh; }
    public File getLibdocReport() { return libdocReport; }
    public void setLibdocReport(File file) { libdocReport = file; }
    /** Null uses the configured interpreter's packages; a list isolates project dependencies. */
    public List<File> getLibdocDependencyPaths() {
        return libdocDependencyPaths == null ? null : Collections.unmodifiableList(libdocDependencyPaths);
    }
    public void setLibdocDependencyPaths(List<File> paths) {
        libdocDependencyPaths = paths == null ? null : new java.util.ArrayList<>(paths);
        libdocDependencyEnvironmentKey = null;
    }

    /** Artifact identity supplied by the workflow after preparing a managed dependency environment. */
    public String getLibdocDependencyEnvironmentKey() { return libdocDependencyEnvironmentKey; }
    public void setLibdocDependencyEnvironmentKey(String key) { libdocDependencyEnvironmentKey = key; }

    public BuildConfiguration() {
        setLibdocTimeoutSeconds(libdocTimeoutSeconds);
        String paths = System.getProperty("ikora.importSearchPaths", System.getenv().getOrDefault("IKORA_IMPORT_PATH", ""));
        List<File> configured = new java.util.ArrayList<>();
        for(String path : paths.split(java.util.regex.Pattern.quote(File.pathSeparator)))
            if(!path.isEmpty()) configured.add(new File(path));
        importSearchPaths = configured;
    }

    /** Additional filesystem locations, in order, like Robot's --pythonpath. */
    public List<File> getImportSearchPaths() {
        return Collections.unmodifiableList(importSearchPaths);
    }

    public void setImportSearchPaths(List<File> paths) {
        this.importSearchPaths = new java.util.ArrayList<>(paths);
    }

    /** Static scalar values supplied by the analysis caller, like Robot's --variable. */
    public Map<String, String> getImportVariables() {
        return Collections.unmodifiableMap(importVariables);
    }

    public void setImportVariables(Map<String, String> variables) {
        this.importVariables = new LinkedHashMap<>(variables);
    }

    /** Directory for EXECDIR; defaults to the analyzed project root. */
    public File getExecutionDirectory() {
        return executionDirectory;
    }

    public void setExecutionDirectory(File directory) {
        this.executionDirectory = directory;
    }

    /**
     * Get file extensions to be analyzed when parsing a project.
     * The name of the extensions does not contain the leading dot e.g. robot and not .robot.
     * @return A list of file extensions to be considered
     */
    public List<String> getExtensions() {
        return extensions;
    }

    /**
     * Set file extensions to be analyzed when parsing a project.
     * The name of the extensions does not contain the leading dot e.g. robot and not .robot.
     * @param extensions A list of file extensions to be considered
     */
    public void setExtensions(List<String> extensions) {
        this.extensions = extensions;
    }

    /**
     * Get folders to ignore when parsing a project.
     * The path is relative to the root of the project.
     * @return A list of relative paths
     */
    public List<String> getIgnorePath() {
        return ignorePath;
    }

    /**
     * Set folders to ignore when parsing a project.
     * The path is relative to the root of the project.
     * @param ignorePath A list of relative paths
     */
    public void setIgnorePath(List<String> ignorePath) {
        this.ignorePath = ignorePath;
    }
}
