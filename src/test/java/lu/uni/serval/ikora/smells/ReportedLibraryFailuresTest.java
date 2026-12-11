package lu.uni.serval.ikora.smells;

import java.nio.file.*;
import java.util.*;
import lu.uni.serval.ikora.core.BuildConfiguration;
import lu.uni.serval.ikora.core.analytics.TestSizeCalculator;
import lu.uni.serval.ikora.core.builder.*;
import lu.uni.serval.ikora.core.model.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class ReportedLibraryFailuresTest {
    @TempDir Path root;
    Path write(String name, String body) throws Exception {
        Path file=root.resolve(name); Files.createDirectories(file.getParent()); Files.writeString(file,body); return file;
    }
    BuildConfiguration config() {
        BuildConfiguration config=new BuildConfiguration();
        config.setLibdocPython(System.getProperty("ikora.testPython", "python"));
        config.setLibdocCacheDirectory(root.resolve(".cache").toFile());
        config.setLibdocReport(root.resolve("libraries.json").toFile());
        config.setImportVariables(Map.of("GLOBAL_KEYWORDS_DIR", root.resolve("keywords").toString()));
        return config;
    }
    BuildResult build(String settings,String steps,BuildConfiguration config) throws Exception {
        return Builder.build(write("suite.robot","*** Settings ***\n"+settings+"*** Test Cases ***\nExample\n"+steps).toFile(),config,true);
    }
    int unresolved(BuildResult result) {
        return new TestSizeCalculator().calculate(result.getProjects().iterator().next().getTestCases().iterator().next()).getUnresolvedCallCount();
    }
    void complete(BuildResult result) {
        assertTrue(result.getErrors().isEmpty(),()->result.getErrors().getSourceErrors().values().stream()
            .flatMap(errors->errors.getAll().stream()).map(error->error.getMessage()).collect(java.util.stream.Collectors.joining("; ")));
        assertEquals(0,unresolved(result));
    }
    @Test void crossDirectorySourceHelpersBeatInstalledCollisionAndCacheTracksTheirContents() throws Exception {
        write("dependency/decorators/__init__.py","UNRELATED_API=True\n");
        write("keywords/utils/lib/decorators.py","def deco_a(function): return function\n");
        write("keywords/other/lib/LocalUtils.py","def helper(): pass\n");
        write("keywords/cli/lib/CliLibB.py","from decorators import deco_a\n@deco_a\ndef second(): pass\n");
        write("keywords/cli/lib/CliLibA.py","from CliLibB import second\nfrom LocalUtils import helper\nfrom decorators import deco_a\n@deco_a\ndef first(): pass\n");
        BuildConfiguration config=config(); config.setLibdocDependencyPaths(List.of(root.resolve("dependency").toFile()));
        String settings="Library    ${GLOBAL_KEYWORDS_DIR}/cli/lib/CliLibA.py\n";
        complete(build(settings,"    CliLibA.First\n    CliLibA.Second\n",config));
        String cold=Files.readString(root.resolve("libraries.json"));
        complete(build(settings,"    CliLibA.First\n",config));
        assertTrue(Files.readString(root.resolve("libraries.json")).contains("cache_hit"));
        write("keywords/utils/lib/decorators.py","def deco_a(function): return function\n# changed helper\n");
        complete(build(settings,"    CliLibA.First\n",config));
        assertNotEquals(cold,Files.readString(root.resolve("libraries.json")));
        assertFalse(Files.readString(root.resolve("libraries.json")).contains("cache_hit"));
    }
    @Test void unknownConstructorArgumentUsesStaticDeclarationsWithoutInvokingConstructor() throws Exception {
        write("Static.py","class Static:\n    def __init__(self, configuration): raise RuntimeError('constructor must not execute')\n"
            +"    def get(self, kind, name=None): raise RuntimeError('keyword must not execute')\n");
        complete(build("Library    Static.py    ${RUNTIME_CONFIG}    AS    Loaded\n","    Loaded.Get    Pod\n",config()));
        assertTrue(Files.readString(root.resolve("libraries.json")).contains("static_declarations_without_constructor"));
        complete(build("Library    Static.py    ${RUNTIME_CONFIG}    AS    Loaded\n","    Loaded.Get    Pod\n",config()));
        assertTrue(Files.readString(root.resolve("libraries.json")).contains("cache_hit"));
    }
    @Test void dynamicApiIsNotBorrowedFromAnotherConfiguredInstance() throws Exception {
        write("Dynamic.py","class Dynamic:\n    def __init__(self, name='Known'): self.name=name\n"
            +"    def get_keyword_names(self): return [self.name]\n    def get_keyword_arguments(self,name): return []\n"
            +"    def run_keyword(self,name,args,kwargs=None): pass\n");
        BuildResult result=build("Library    Dynamic.py    AS    Concrete\nLibrary    Dynamic.py    ${RUNTIME_NAME}    AS    Unknown\n",
            "    Concrete.Known\n    Unknown.Known\n",config());
        assertEquals(1,unresolved(result));
        assertTrue(Files.readString(root.resolve("libraries.json")).contains("argument_dependent_api"));
    }
    @Test void concreteAndDeclarationOnlyImportsOfTheSameStaticApiAreNotAmbiguous() throws Exception {
        write("Static.py","class Static:\n    def __init__(self, configuration=None): pass\n    def get(self): pass\n");
        complete(build("Library    Static.py\nLibrary    Static.py    ${RUNTIME_CONFIG}\n","    Static.Get\n",config()));
        BuildResult aliases=build("Library    Static.py    AS    One\nLibrary    Static.py    ${RUNTIME_CONFIG}    AS    Two\n",
            "    One.Get\n    Two.Get\n    Get\n",config());
        assertEquals(1,unresolved(aliases),"Distinct aliases must still require qualification");
    }
    @Test void actualKubeUnknownConfigurationHasTheSameStaticApiAsAConcreteImport() throws Exception {
        String site=System.getProperty("ikora.testKubeSite");
        org.junit.jupiter.api.Assumptions.assumeTrue(site!=null && Files.isDirectory(Path.of(site)));
        BuildConfiguration config=config(); config.setLibdocDependencyPaths(List.of(Path.of(site).toFile()));
        config.setLibdocTimeoutSeconds(90);
        complete(build("Library    KubeLibrary\nLibrary    KubeLibrary    ${RUNTIME_KUBECONFIG}\n","    KubeLibrary.Get    v1    Pod\n",config));
        assertTrue(Files.readString(root.resolve("libraries.json")).contains("static_declarations_without_constructor"));
        var rows=new com.fasterxml.jackson.databind.ObjectMapper().readTree(root.resolve("libraries.json").toFile()).path("libraries");
        assertEquals(rows.get(0).path("keywords"),rows.get(1).path("keywords"));
        assertNotEquals(rows.get(0).path("cacheKey"),rows.get(1).path("cacheKey"));
    }
    @Test void sourceRootsExposePythonPackagesAndExplicitDirectoryImports() throws Exception {
        write("keywords/utils/lib/decorators.py","def deco_a(function): return function\n");
        write("keywords/nested/SharedPkg/__init__.py","from decorators import deco_a\nclass SharedPkg:\n    @deco_a\n    def get(self): pass\n");
        complete(build("Library    SharedPkg\n","    SharedPkg.Get\n",config()));
        complete(build("Library    ${GLOBAL_KEYWORDS_DIR}/nested/SharedPkg\n","    SharedPkg.Get\n",config()));
        complete(build("Library    ${GLOBAL_KEYWORDS_DIR}/nested/SharedPkg\n","    SharedPkg.Get\n",config()));
        assertTrue(Files.readString(root.resolve("libraries.json")).contains("cache_hit"));
    }
}
