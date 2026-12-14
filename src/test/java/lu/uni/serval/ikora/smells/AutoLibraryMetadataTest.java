package lu.uni.serval.ikora.smells;

/*-
 * #%L
 * Ikora Smells
 * %%
 * Copyright (C) 2020 - 2021 University of Luxembourg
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

import com.fasterxml.jackson.databind.*;
import lu.uni.serval.ikora.core.BuildConfiguration;
import lu.uni.serval.ikora.core.builder.*;
import lu.uni.serval.ikora.core.analytics.TestSizeCalculator;
import lu.uni.serval.ikora.core.model.*;
import org.junit.jupiter.api.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.*;

class AutoLibraryMetadataTest {
    private Path directory, source;
    private String python;
    private final ObjectMapper json = new ObjectMapper();
    @BeforeEach void setup() throws Exception {
        python = System.getProperty("ikora.testPython");
        assumeTrue(python != null, "Set -Dikora.testPython to a Python environment with Robot Framework 7+");
        python = Path.of(python).toAbsolutePath().toString();
        Path base = Path.of(System.getProperty("java.io.tmpdir"), "ikora-auto-libdoc-tests").toAbsolutePath();
        Files.createDirectories(base); directory = Files.createTempDirectory(base, "case-");
        source = Files.createDirectories(directory.resolve("source"));
    }
    @AfterEach void cleanup() throws Exception {
        if(directory == null) return;
        assertTrue(directory.startsWith(Path.of(System.getProperty("java.io.tmpdir"), "ikora-auto-libdoc-tests").toAbsolutePath()));
        try(var paths = Files.walk(directory)) {
            for(Path path : paths.sorted(Comparator.reverseOrder()).collect(java.util.stream.Collectors.toList())) Files.deleteIfExists(path);
        }
    }
    @Test void singleDecoratedClassWithDifferentModuleNameExportsKeywords() throws Exception {
        write("different_module.py", "from robot.api.deco import library, keyword\n@library(auto_keywords=False)\nclass DifferentClass:\n    @keyword('Visible Keyword')\n    def hidden_python_name(self): pass\n");
        Path input=suite("Library    different_module.py\n", "    Visible Keyword\n");
        healthy(build(input,config()));
        assertEquals(1,report().get(0).get("keywords").asInt());
        healthy(build(input,config()));
        assertEquals("cache_hit",report().get(0).get("status").asText());
    }

    @Test void emptyLibraryWarnsOnGenerationAndCacheHitWithoutBuildError() throws Exception {
        write("Empty.py", "VALUE = 1\n");
        Path input=suite("Library    Empty.py\n", "    No Operation\n");
        for(int index=0;index<2;index++) {
            healthy(build(input,config()));
            assertEquals(0,report().get(0).get("keywords").asInt());
            assertEquals("library_has_no_keywords",report().get(0).get("warnings").get(0).asText());
        }
    }

    @Test void unusableCacheDoesNotPreventReadingLibrariesOrVariableFiles() throws Exception {
        write("Keywords.py", "def resolved_action(): pass\n");
        write("values.py", "def get_variables(fragment):\n    return {'TARGET': fragment + ' Action'}\n");
        Path input = suite("Library    Keywords.py\nVariables    values.py    Resolved\n",
                "    Run Keyword    ${TARGET}\n    Resolved Action\n");
        Path blockedCache = Files.writeString(directory.resolve("blocked-cache"), "ordinary file");
        BuildConfiguration configuration = config();
        configuration.setLibdocCacheDirectory(blockedCache.toFile());

        healthy(build(input, configuration));
        assertEquals("generated_uncached", report().get(0).get("status").asText());
        assertEquals("ordinary file", Files.readString(blockedCache));

        configuration.setLibdocReport(null);
        healthy(build(input, configuration));
    }

    private Path write(String name, String contents) throws Exception {
        Path path = source.resolve(name); Files.createDirectories(path.getParent()); Files.writeString(path, contents); return path;
    }
    private Path suite(String settings, String body) throws Exception {
        return write("suite.robot", "*** Settings ***\n" + settings + "*** Test Cases ***\nExample\n" + body);
    }
    private BuildConfiguration config() {
        BuildConfiguration config = new BuildConfiguration();
        config.setLibdocPython(python); config.setLibdocCacheDirectory(directory.resolve("cache").toFile());
        config.setLibdocReport(directory.resolve("report.json").toFile()); config.setLibdocTimeoutSeconds(20);
        return config;
    }
    private BuildResult build(Path path, BuildConfiguration config) { return Builder.build(path.toFile(), config, true); }
    private void healthy(BuildResult result) {
        assertTrue(result.getErrors().isEmpty(), () -> {
            String detail = result.getErrors().getLibraryErrors().stream().map(error -> error.getMessage())
                    .collect(java.util.stream.Collectors.joining("; "));
            for(var errors : result.getErrors().getSourceErrors().values()) for(var error : errors.getAll()) detail += error.getMessage() + "; ";
            try { if(Files.exists(source.resolve("typed-values.txt"))) detail += Files.readString(source.resolve("typed-values.txt")); }
            catch(Exception ignored) { }
            return detail;
        });
        for(Project project : result.getProjects()) for(TestCase test : project.getTestCases())
            assertEquals(0, new TestSizeCalculator().calculate(test).getUnresolvedCallCount());
    }
    private JsonNode report() throws Exception { return json.readTree(directory.resolve("report.json").toFile()).get("libraries"); }
    private int initializations() throws Exception {
        Path marker = source.resolve("initializations.txt"); return Files.exists(marker) ? Files.readAllLines(marker).size() : 0;
    }
    private void dynamic() throws Exception {
        write("Dynamic.py", "from pathlib import Path\nclass Dynamic:\n"
                + "    def __init__(self, mode='Work'):\n"
                + "        with (Path(__file__).parent/'initializations.txt').open('a') as stream: stream.write('init\\n')\n"
                + "        self.mode=mode\n"
                + "    def get_keyword_names(self): return [self.mode]\n"
                + "    def get_keyword_arguments(self, name): return ['value']\n"
                + "    def run_keyword(self, name, args): raise RuntimeError('keywords must never run')\n");
    }

    @Test void automaticLoadingCannotBeDisabled() throws Exception {
        String previous = System.getProperty("ikora.libdoc.auto");
        System.setProperty("ikora.libdoc.auto", "false");
        try {
            dynamic(); Path suite = suite("Library    Dynamic.py\n", "    Work    hello\n");
            BuildConfiguration config = config();
            assertTrue(config.isAutoLibraryMetadata());
            assertThrows(NoSuchMethodException.class, () -> BuildConfiguration.class.getMethod("setAutoLibraryMetadata", boolean.class));
            assertTrue(java.lang.reflect.Modifier.isFinal(BuildConfiguration.class.getMethod("isAutoLibraryMetadata").getModifiers()));
            healthy(build(suite, config)); assertEquals(1, initializations());
            assertEquals("generated", report().get(0).get("status").asText());
        } finally {
            if(previous == null) System.clearProperty("ikora.libdoc.auto"); else System.setProperty("ikora.libdoc.auto", previous);
        }
    }
    @Test void realLibdocExportResolvesCallsWithoutExecutingKeywords() throws Exception {
        dynamic(); Path suite = suite("Library    ${CURDIR}/Dynamic.py\n", "    Work    hello\n");
        byte[] before = Files.readAllBytes(suite);
        healthy(build(suite, config())); assertEquals(1, initializations());
        assertEquals("generated", report().get(0).get("status").asText());
        assertArrayEquals(before, Files.readAllBytes(suite));
        assertFalse(Files.exists(source.resolve("__pycache__")));
    }
    @Test void typedSignaturesDoNotRequireTypeDocumentationBuilders() throws Exception {
        write("Annotated.py", "from typing import Optional\nclass Annotated:\n"
                + "    def transform(self, value: int, /, suffix: Optional[str] = None, *, strict: bool = False) -> str:\n"
                + "        raise RuntimeError('keywords must never run')\n");
        Path suite = suite("Library    Annotated.py\n",
                "    ${value}=    Transform    42    suffix=end    strict=True\n");
        healthy(build(suite, config()));
        assertEquals("generated", report().get(0).get("status").asText());
        Files.writeString(suite, "*** Settings ***\nLibrary    Annotated.py\n*** Test Cases ***\nExample\n    Transform\n");
        assertFalse(build(suite, config()).getErrors().isEmpty(), "Required arguments must still be checked");
        Files.writeString(suite, "*** Settings ***\nLibrary    Annotated.py\n*** Test Cases ***\nExample\n    Transform    42    end    True\n");
        assertFalse(build(suite, config()).getErrors().isEmpty(), "Named-only arguments cannot be positional");
    }
    @Test void installedPublicLibrariesResolveThroughIsolatedDependencyPaths() throws Exception {
        String site = System.getProperty("ikora.testPublicLibrarySite");
        assumeTrue(site != null, "Set -Dikora.testPublicLibrarySite to RequestsLibrary, JSONLibrary and HttpxLibrary site-packages");
        Path suite = suite("Library    JSONLibrary\nLibrary    RequestsLibrary\nLibrary    HttpxLibrary\nLibrary    String\n",
                "    ${json}=    Convert String To Json    {}\n"
                + "    Get Value From JSON    ${json}    $\n"
                + "    RequestsLibrary.Create Session    requests    https://example.invalid\n"
                + "    HttpxLibrary.Create Session    httpx    https://example.invalid\n"
                + "    Format String    Hello {}    world\n");
        BuildConfiguration config = config();
        config.setLibdocDependencyPaths(Collections.singletonList(Path.of(site).toAbsolutePath().toFile()));
        config.setLibdocTimeoutSeconds(90);
        String previous = System.getProperty("ikora.libraryMetadata");
        System.clearProperty("ikora.libraryMetadata");
        try {
            healthy(build(suite, config));
            assertEquals(4, report().size());
            for(JsonNode row : report()) assertEquals("generated", row.get("status").asText());
        } finally {
            if(previous != null) System.setProperty("ikora.libraryMetadata", previous);
        }
    }

    @Test void jsonLibraryResolvesADispatchKeyFromGetFile() throws Exception {
        String site = System.getProperty("ikora.testPublicLibrarySite");
        assumeTrue(site != null, "JSONLibrary is required");
        write("data/dispatch.json", "{\"group\":{\"smoke\":\"From JSON\"}}");
        Path input = suite("Library    OperatingSystem\nLibrary    JSONLibrary    AS    Json\n",
                "    ${text}    Get File    ${EXECDIR}${/}dispatch.json\n"
                + "    ${alias}    Set Variable    ${text}\n"
                + "    ${data}    Json.Convert String To Json    ${alias}\n"
                + "    ${result}    Json.Get Value From Json    ${data}    $.group.smoke\n"
                + "    Run Keyword    ${result}[0]\n*** Keywords ***\nFrom JSON\n    No Operation\n");
        BuildConfiguration config = config();
        config.setExecutionDirectory(source.resolve("data").toFile());
        config.setLibdocDependencyPaths(List.of(Path.of(site).toAbsolutePath().toFile()));
        BuildResult result = build(input, config);
        healthy(result);
        var test = result.getProjects().iterator().next().getTestCases().iterator().next();
        assertEquals(0, new TestSizeCalculator().calculate(test).getUnresolvedCallCount());
    }

    @Test void jsonLibraryLoadsKnownKeysAndArrayItemsDirectly() throws Exception {
        String site = System.getProperty("ikora.testPublicLibrarySite");
        assumeTrue(site != null, "JSONLibrary is required");
        write("dispatch.json", "{\"smoke\":\"From JSON\",\"test-group\":[{\"keyword\":\"From JSON\"}]}");
        write("dispatch-list.json", "[\"Missing Name\",\"From JSON\"]");
        write("dispatch-records.json", "[{\"keyword\":\"From JSON\"}]");
        write("unicode.json", "{\"smoke\":\"Från JSON\"}");
        Files.writeString(directory.resolve("external.json"), "{\"smoke\":\"From JSON\"}");
        write("malformed.json", "{\"smoke\":\"From JSON\"} trailing");
        Path input = suite("Library    JSONLibrary    AS    Json\nLibrary    Collections\n",
                "    ${file}    Set Variable    ${CURDIR}${/}dispatch.json\n"
                + "    ${data}    Json.Load JSON From File    file_name=${file}\n"
                + "    ${key}    Set Variable    smoke\n"
                + "    ${name}    Get From Dictionary    ${data}    ${key}\n    Run Keyword    ${name}\n"
                + "    ${values}    Json.Get Value From JSON    ${data}    $['test-group'][0].keyword    fail_on_empty=${True}\n"
                + "    Run Keyword    ${values}[0]\n    Run Keyword    ${data}[test-group][0][keyword]\n"
                + "Array\n    ${data}    Json.Load JSON From File    dispatch-list.json\n"
                + "    ${name}    Get From List    ${data}    -1\n    Run Keyword    ${name}\n"
                + "    ${values}    Json.Get Value From JSON    ${data}    $[1]\n    Run Keyword    ${values}[0]\n"
                + "Records\n    ${data}    Json.Load JSON From File    dispatch-records.json\n"
                + "    ${values}    Json.Get Value From JSON    ${data}    $[0]\n"
                + "    Run Keyword    ${values}[0][keyword]\n"
                + "Unicode\n    ${data}    Json.Load JSON From File    unicode.json    encoding=UTF-8\n"
                + "    Run Keyword    ${data}[smoke]\n"
                + "Literal JSON\n    ${data}    Json.Convert String To JSON    {\"smoke\":\"From JSON\"}\n"
                + "    Run Keyword    ${data}[smoke]\n"
                + "Default Encoding\n    ${data}    Json.Load JSON From File    unicode.json\n    Run Keyword    ${data}[smoke]\n"
                + "External\n    ${data}    Json.Load JSON From File    ${CURDIR}${/}..${/}external.json\n"
                + "    Run Keyword    ${data}[smoke]\n"
                + "Unknown Key\n    ${data}    Json.Load JSON From File    dispatch.json\n"
                + "    Run Keyword    ${data}[${unknown}]\n"
                + "Malformed\n    ${data}    Json.Load JSON From File    malformed.json\n    Run Keyword    ${data}[smoke]\n"
                + "*** Keywords ***\nFrom JSON\n    No Operation\nFrån JSON\n    No Operation\n");
        BuildConfiguration config = config();
        config.setLibdocDependencyPaths(List.of(Path.of(site).toAbsolutePath().toFile()));
        BuildResult result = build(input, config);
        assertTrue(result.getErrors().isEmpty(), () -> result.getErrors().getSourceErrors().toString());
        var expected = Set.of("Default Encoding", "External", "Unknown Key", "Malformed");
        var tests = result.getProjects().iterator().next().getTestCases();
        assertEquals(9, tests.size());
        for(TestCase test : tests) {
            var calls = new TestSizeCalculator().calculate(test).getUnresolvedCalls();
            assertEquals(expected.contains(test.getName()) ? 1 : 0, calls.size(), test.getName());
            for(var call : calls) assertEquals("dynamic_target", call.getResolutionReason(), test.getName());
        }
    }
    @Test void isolatedDependenciesCannotUseHostInstallerPackages() throws Exception {
        Path suite = suite("Library    pip\n", "    No Operation\n");
        BuildConfiguration config = config(); config.setLibdocDependencyPaths(Collections.emptyList());
        assertFalse(build(suite, config).getErrors().isEmpty());
        assertEquals("failed", report().get(0).get("status").asText());
        assertTrue(report().get(0).get("error").asText().contains("missing_module"));
    }
    @Test void metadataInitializationHookDoesNotRequireRuntimeConfiguration() throws Exception {
        write("MetadataOnly.py", "import os\nclass MetadataOnly:\n"
                + "    def __init__(self):\n"
                + "        if os.environ.get('INIT_FOR_LIBDOC_ONLY') != '1': raise RuntimeError('runtime configuration unavailable')\n"
                + "    def work(self): raise RuntimeError('keywords must never run')\n");
        String before = System.getenv("INIT_FOR_LIBDOC_ONLY");
        healthy(build(suite("Library    MetadataOnly.py\n", "    Work\n"), config()));
        assertEquals(before, System.getenv("INIT_FOR_LIBDOC_ONLY"));
    }
    @Test void publicKubernetesLibraryExportsWithoutClusterConfiguration() throws Exception {
        String site = System.getProperty("ikora.testKubeSite");
        assumeTrue(site != null, "Set -Dikora.testKubeSite to KubeLibrary and Kubernetes client site-packages");
        BuildConfiguration config = config();
        config.setLibdocDependencyPaths(Collections.singletonList(Path.of(site).toAbsolutePath().toFile()));
        config.setLibdocTimeoutSeconds(90);
        String previous = System.getProperty("ikora.libraryMetadata");
        System.clearProperty("ikora.libraryMetadata");
        try {
            healthy(build(suite("Library    KubeLibrary\n", "    Get Pod Names In Namespace    .*    default\n"), config));
            assertEquals("generated", report().get(0).get("status").asText());
        } finally {
            if(previous != null) System.setProperty("ikora.libraryMetadata", previous);
        }
    }
    @Test void isolatedDependenciesRetainRobotToolingAndLocalLibraries() throws Exception {
        dynamic(); Path suite = suite("Library    Dynamic.py\nLibrary    Collections\n",
                "    Work    one\n    ${values}=    Create List    one\n    Collections.Get From List    ${values}    0\n");
        BuildConfiguration config = config(); config.setLibdocDependencyPaths(Collections.emptyList());
        String previous = System.getProperty("ikora.libraryMetadata");
        System.clearProperty("ikora.libraryMetadata");
        try {
            healthy(build(suite, config));
            assertEquals(2, report().size());
            for(JsonNode row : report()) assertEquals("generated", row.get("status").asText());
        } finally {
            if(previous != null) System.setProperty("ikora.libraryMetadata", previous);
        }
    }
    @Test void constructorVariantsAndAliasesStayIsolated() throws Exception {
        dynamic(); Path suite = suite("Library    Dynamic.py    Alpha    AS    First\nLibrary    Dynamic.py    Beta    WITH NAME    Second\n",
                "    First.Alpha    one\n    Second.Beta    two\n");
        healthy(build(suite, config())); assertEquals(2, initializations());
        assertNotEquals(report().get(0).get("cacheKey"), report().get(1).get("cacheKey"));
        Files.writeString(suite, "*** Settings ***\nLibrary    Dynamic.py    Alpha    AS    First\nLibrary    Dynamic.py    Beta    AS    Second\n*** Test Cases ***\nExample\n    First.Beta    wrong\n");
        assertFalse(build(suite, config()).getErrors().isEmpty()); assertEquals(2, initializations());
    }
    @Test void typedVariablesNamedArgumentsEscapesAndDoubleColonsKeepRobotSemantics() throws Exception {
        write("Typed.py", "from pathlib import Path\nclass Typed:\n"
                + "    def __init__(self, mode, flag, path, escaped):\n"
                + "        (Path(__file__).parent/'typed-values.txt').write_text(repr((mode,flag,path,escaped)))\n"
                + "        assert mode == 'prefix:: with space' and flag is False\n"
                + "        assert path == str(Path(__file__).parent) + '/data' and escaped == 'literal=value'\n"
                + "    def work(self, value): raise RuntimeError('must not execute')\n");
        Path suite = write("suite.robot", "*** Settings ***\nLibrary    Typed.py    mode=prefix:: with space    flag=${FLAG}    path=${CURDIR}/data    escaped=literal\\=value    AS    ${ALIAS}\n*** Variables ***\n${FLAG}    ${False}\n${ALIAS}    Scoped\n*** Test Cases ***\nExample\n    Scoped.Work    value\n");
        healthy(build(suite, config()));
    }
    @Test void cacheIsReusedAndInvalidatedBySourceArgumentsAndRefresh() throws Exception {
        dynamic(); Path suite = suite("Library    Dynamic.py    Alpha\n", "    Alpha    hello\n");
        BuildConfiguration config = config(); healthy(build(suite, config)); healthy(build(suite, config));
        assertEquals(1, initializations()); assertEquals("cache_hit", report().get(0).get("status").asText());
        Files.writeString(source.resolve("Dynamic.py"), "\n# changed implementation\n", StandardOpenOption.APPEND);
        healthy(build(suite, config)); assertEquals(2, initializations());
        suite("Library    Dynamic.py    Beta\n", "    Beta    hello\n"); healthy(build(suite, config)); assertEquals(3, initializations());
        config.setLibdocRefresh(true); healthy(build(suite, config)); assertEquals(4, initializations());
    }
    @Test void corruptCacheIsRegenerated() throws Exception {
        dynamic(); Path suite = suite("Library    Dynamic.py\n", "    Work    hello\n");
        healthy(build(suite, config()));
        try(var files = Files.list(directory.resolve("cache/specs"))) { Files.writeString(files.findFirst().orElseThrow(), "<broken>"); }
        healthy(build(suite, config())); assertEquals(2, initializations()); assertTrue(report().get(0).get("cacheRebuilt").asBoolean());
    }
    @Test void missingModuleReportsFailureWithoutLeakingArguments() throws Exception {
        Path suite = suite("Library    ikora_missing_module_12345    password=privatevalue\n", "    No Operation\n");
        BuildResult result = build(suite, config()); assertFalse(result.getErrors().isEmpty());
        assertEquals("failed", report().get(0).get("status").asText());
        assertTrue(report().get(0).get("error").asText().contains("missing_module"));
        assertEquals("missing_module", report().get(0).path("importFailure").path("category").asText());
        assertEquals("ikora_missing_module_12345", report().get(0).path("importFailure").path("module").asText());
        assertFalse(Files.readString(directory.resolve("report.json")).contains("privatevalue"));
    }
    @Test void missingExportIdentifiesDependencyApiWithoutLeakingPathsOrArguments() throws Exception {
        write("OwnedDependency.py", "Existing = True\n");
        write("MissingExport.py", "from OwnedDependency import PublicType\n");
        Path suite = suite("Library    MissingExport.py    password=privatevalue\n", "    No Operation\n");
        assertFalse(build(suite, config()).getErrors().isEmpty());
        JsonNode failure = report().get(0).path("importFailure");
        assertEquals("missing_symbol", failure.path("category").asText());
        assertEquals("OwnedDependency", failure.path("module").asText());
        assertEquals("PublicType", failure.path("symbol").asText());
        assertTrue(report().get(0).path("error").asText().contains("module=OwnedDependency"));
        assertFalse(Files.readString(directory.resolve("report.json")).contains("privatevalue"));
    }
    @Test void nativeImportFailureHasSafeActionableCategory() throws Exception {
        write("NativeFailure.py", "raise ImportError('/private/libowned.so: cannot open shared object file; secretvalue')\n");
        Path suite = suite("Library    NativeFailure.py\n", "    No Operation\n");
        assertFalse(build(suite, config()).getErrors().isEmpty());
        assertEquals("native_dependency", report().get(0).path("importFailure").path("category").asText());
        assertFalse(Files.readString(directory.resolve("report.json")).contains("secretvalue"));
        assertFalse(Files.readString(directory.resolve("report.json")).contains("libowned.so"));
    }
    @Test void unavailablePythonIsAReportedBuildError() throws Exception {
        dynamic(); Path suite = suite("Library    Dynamic.py\n", "    No Operation\n");
        BuildConfiguration config = config(); config.setLibdocPython(directory.resolve("missing-python.exe").toString());
        assertFalse(build(suite, config).getErrors().isEmpty()); assertEquals("failed", report().get(0).get("status").asText());
        assertEquals("spawn_failed", report().get(0).path("importFailure").path("category").asText());
        assertFalse(report().get(0).path("error").asText().contains("missing-python.exe"));
    }
    @Test void failingInitializationDoesNotPreventOtherImports() throws Exception {
        dynamic(); write("Broken.py", "class Broken:\n    def __init__(self): raise RuntimeError('private initialization data')\n    def wrong(self): pass\n");
        Path suite = suite("Library    Broken.py\nLibrary    Dynamic.py\n", "    Work    value\n");
        BuildResult result = build(suite, config()); assertFalse(result.getErrors().isEmpty());
        assertEquals(1, initializations());
        assertEquals(0, new TestSizeCalculator().calculate(result.getProjects().iterator().next().getTestCases().iterator().next()).getUnresolvedCallCount());
    }
    @Test void abruptPythonExitIsReportedAsNoResponse() throws Exception {
        write("Abrupt.py", "import os\nos._exit(17)\n");
        Path suite = suite("Library    Abrupt.py\n", "    No Operation\n");
        assertFalse(build(suite, config()).getErrors().isEmpty());
        assertEquals("no_response", report().get(0).path("importFailure").path("category").asText());
        assertTrue(report().get(0).path("error").asText().contains("exit 17"));
    }
    @Test void timeoutTerminatesLibraryAndChildProcess() throws Exception {
        write("Slow.py", "import subprocess,sys,time\nfrom pathlib import Path\nclass Slow:\n    def __init__(self):\n        child=subprocess.Popen([sys.executable,'-c','import time;time.sleep(20)'])\n        (Path(__file__).parent/'child.txt').write_text(str(child.pid))\n        time.sleep(20)\n    def work(self): pass\n");
        Path suite = suite("Library    Slow.py\n", "    No Operation\n");
        BuildConfiguration config = config(); config.setLibdocTimeoutSeconds(2);
        long start = System.nanoTime(); assertFalse(build(suite, config).getErrors().isEmpty());
        assertTrue(TimeUnit.NANOSECONDS.toSeconds(System.nanoTime()-start) < 10);
        assertTrue(report().get(0).get("error").asText().contains("timed out"));
        assertEquals("timeout", report().get(0).path("importFailure").path("category").asText());
        Path pidFile = source.resolve("child.txt");
        if(Files.exists(pidFile)) {
            long pid = Long.parseLong(Files.readString(pidFile));
            for(int i=0;i<20 && ProcessHandle.of(pid).map(ProcessHandle::isAlive).orElse(false);i++) Thread.sleep(50);
            assertFalse(ProcessHandle.of(pid).map(ProcessHandle::isAlive).orElse(false));
        }
    }
    @Test void recursiveResourcesAndInitializationFilesAreDiscovered() throws Exception {
        dynamic(); write("shared.resource", "*** Settings ***\nLibrary    Dynamic.py\nResource    cycle.resource\n");
        write("cycle.resource", "*** Settings ***\nResource    shared.resource\n");
        write("__init__.robot", "*** Settings ***\nLibrary    Collections\n");
        suite("Resource    shared.resource\n", "    Work    value\n");
        healthy(build(source, config())); assertEquals(2, report().size()); assertEquals(1, initializations());
    }
    @Test void unimportedResourcesAreNotInitialized() throws Exception {
        write("Broken.py", "from pathlib import Path\nclass Broken:\n    def __init__(self):\n        (Path(__file__).parent/'bad.txt').write_text('executed')\n        raise RuntimeError('do not initialize')\n");
        write("unimported.robot", "*** Settings ***\nLibrary    Broken.py\n");
        suite("", "    No Operation\n"); BuildConfiguration config = config(); config.setLibdocPython("missing-python.exe");
        healthy(build(source, config)); assertFalse(Files.exists(source.resolve("bad.txt"))); assertEquals(0, report().size());
    }
    @Test void unresolvedConstructorVariablesAreReportedWithoutImporting() throws Exception {
        dynamic(); Path suite = suite("Library    Dynamic.py    ${runtime_only}\n", "    No Operation\n");
        assertFalse(build(suite, config()).getErrors().isEmpty()); assertEquals(0, initializations());
        assertEquals("unresolved_arguments", report().get(0).get("status").asText());
    }
    @Test void parseOnlyNeverInitializesLibraries() throws Exception {
        dynamic(); Path suite = suite("Library    Dynamic.py\n", "    No Operation\n");
        BuildConfiguration config = config(); config.setLibdocPython("missing-python.exe");
        assertTrue(Builder.build(suite.toFile(), config, false).getErrors().isEmpty()); assertEquals(0, initializations());
    }
    @Test void installedDistributionVersionInvalidatesCache() throws Exception {
        dynamic(); Path suite = suite("Library    Dynamic.py\n", "    Work    value\n");
        write("fake_autodoc-1.0.dist-info/METADATA", "Metadata-Version: 2.1\nName: fake-autodoc\nVersion: 1.0\n");
        healthy(build(suite, config()));
        write("fake_autodoc-1.0.dist-info/METADATA", "Metadata-Version: 2.1\nName: fake-autodoc\nVersion: 2.0\n");
        healthy(build(suite, config())); assertEquals(2, initializations());
    }
    @Test void managedEnvironmentReplacementInvalidatesTransitiveLibraryMetadata() throws Exception {
        Path site = Files.createDirectories(directory.resolve("site"));
        Path library = Files.createDirectories(site.resolve("FixtureLibrary"));
        Files.writeString(library.resolve("__init__.py"), """
                from fixture_transitive import NAME
                from robot.api.deco import keyword
                @keyword(NAME)
                def exported(): pass
                """);
        Path helper = site.resolve("fixture_transitive.py");
        Files.writeString(helper, "NAME = 'Before Version'\n");
        Path suite = suite("Library    FixtureLibrary\n", "    Before Version\n");
        BuildConfiguration config = config();
        config.setLibdocDependencyPaths(List.of(site.toFile()));
        config.setLibdocDependencyEnvironmentKey("first-wheel-set");
        healthy(build(suite, config));
        String firstKey = report().get(0).path("cacheKey").asText();

        healthy(build(suite, config));
        assertEquals("cache_hit", report().get(0).path("status").asText());
        Files.writeString(helper, "NAME = 'After Version'\n");
        suite("Library    FixtureLibrary\n", "    After Version\n");
        config.setLibdocDependencyEnvironmentKey("second-wheel-set");
        healthy(build(suite, config));
        assertNotEquals(firstKey, report().get(0).path("cacheKey").asText());
        assertEquals("generated", report().get(0).path("status").asText());
    }

    @Test void libraryOutputDoesNotInterfereWithTheMetadataProtocol() throws Exception {
        write("Noisy.py", """
                import os
                os.write(1, b'partial output')
                os.write(2, b'private diagnostic')
                def noisy_keyword(): pass
                """);
        healthy(build(suite("Library    Noisy.py\n", "    Noisy Keyword\n"), config()));
        assertEquals("generated", report().get(0).path("status").asText());
        assertFalse(Files.readString(directory.resolve("report.json")).contains("private diagnostic"));
    }
    @Test void parallelBuildsPublishCompleteCacheFiles() throws Exception {
        dynamic(); Path suite = suite("Library    Dynamic.py\n", "    Work    value\n");
        BuildConfiguration first = config(), second = config();
        first.setLibdocReport(directory.resolve("first.json").toFile()); second.setLibdocReport(directory.resolve("second.json").toFile());
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            for(Future<BuildResult> result : pool.invokeAll(List.<Callable<BuildResult>>of(() -> build(suite, first), () -> build(suite, second)))) healthy(result.get());
        } finally { pool.shutdownNow(); }
        healthy(build(suite, config())); assertEquals("cache_hit", report().get(0).get("status").asText());
    }
    @Test void namedAsArgumentIsNotMistakenForAnAlias() throws Exception {
        write("Named.py", "class Named:\n    def __init__(self, **options): assert options == {'AS':'one','key':'two'}\n    def work(self): raise RuntimeError('must not run')\n");
        Path suite = suite("Library    Named.py    AS=one    key=two\n", "    Named.Work\n");
        healthy(build(suite, config()));
    }
    @Test void invalidAliasDoesNotPreventOtherImports() throws Exception {
        dynamic(); Path suite = suite("Library    Dynamic.py    Invalid    AS    ${None}\nLibrary    Dynamic.py\n", "    Work    value\n");
        BuildResult result = build(suite, config()); assertFalse(result.getErrors().isEmpty());
        assertEquals(1, initializations());
        assertEquals(0, new TestSizeCalculator().calculate(result.getProjects().iterator().next().getTestCases().iterator().next()).getUnresolvedCallCount());
    }

    @Test void constructorInputFileChangesInvalidateCache() throws Exception {
        Path data = directory.resolve("api.txt"); Files.writeString(data, "Alpha");
        write("Configured.py", "from pathlib import Path\nclass Configured:\n    def __init__(self, path): self.name=Path(path).read_text()\n    def get_keyword_names(self): return [self.name]\n    def get_keyword_arguments(self, name): return []\n    def run_keyword(self, name, args): raise RuntimeError('must not run')\n");
        Path suite = suite("Library    Configured.py    ${CURDIR}/../api.txt\n", "    Alpha\n");
        healthy(build(suite, config())); String key = report().get(0).get("cacheKey").asText();
        Files.writeString(data, "Beta"); suite("Library    Configured.py    ${CURDIR}/../api.txt\n", "    Beta\n");
        healthy(build(suite, config())); assertNotEquals(key, report().get(0).get("cacheKey").asText());
    }
    @Test void successfulMetadataExportAlsoCleansUpChildProcesses() throws Exception {
        write("Daemon.py", "import subprocess,sys\nfrom pathlib import Path\nclass Daemon:\n    def __init__(self):\n        child=subprocess.Popen([sys.executable,'-c','import time;time.sleep(20)'])\n        (Path(__file__).parent/'child.txt').write_text(str(child.pid))\n    def work(self): raise RuntimeError('must not run')\n");
        Path suite = suite("Library    Daemon.py\n", "    Work\n"); healthy(build(suite, config()));
        long pid = Long.parseLong(Files.readString(source.resolve("child.txt")));
        for(int i=0;i<20 && ProcessHandle.of(pid).map(ProcessHandle::isAlive).orElse(false);i++) Thread.sleep(50);
        assertFalse(ProcessHandle.of(pid).map(ProcessHandle::isAlive).orElse(false));
    }

    @Test void explicitMetadataOverridesGenerationWithoutPython() throws Exception {
        dynamic(); Path suite = suite("Library    Dynamic.py    ${runtime_only}\n", "    Work    value\n");
        Path catalog = directory.resolve("provided.json");
        json.writeValue(catalog.toFile(), Map.of("name", source.resolve("Dynamic.py").toString(), "keywords", List.of(Map.of("name", "Work", "args", List.of("value")))));
        String previous = System.getProperty("ikora.libraryMetadata");
        try {
            System.setProperty("ikora.libraryMetadata", catalog.toString());
            BuildConfiguration config = config(); config.setLibdocPython("missing-python.exe");
            healthy(build(suite, config)); assertEquals(0, initializations());
            assertEquals("explicit_metadata", report().get(0).get("status").asText());
            assertFalse(Files.exists(directory.resolve("cache")));
        } finally {
            if(previous == null) System.clearProperty("ikora.libraryMetadata"); else System.setProperty("ikora.libraryMetadata", previous);
        }
    }

}
