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

import lu.uni.serval.ikora.core.BuildConfiguration;
import lu.uni.serval.ikora.core.analytics.TestSizeCalculator;
import lu.uni.serval.ikora.core.builder.*;
import lu.uni.serval.ikora.core.model.*;
import lu.uni.serval.ikora.core.libraries.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class PublicRepositoryFixesTest {
    @TempDir Path directory;
    private static final String CALL = "*** Test Cases ***\nExample\n    Helper\n";
    private static final String HELPER = "*** Keywords ***\nHelper\n    No Operation\n";
    private Path write(String name, String text) throws Exception {
        Path file = directory.resolve(name); Files.createDirectories(file.getParent()); Files.writeString(file, text); return file;
    }
    private void healthy(BuildResult result) {
        assertTrue(result.getErrors().isEmpty(), () -> result.getErrors().getSourceErrors() + " " + result.getErrors().inMemory().getAll());
        for(Project project : result.getProjects()) for(TestCase test : project.getTestCases())
            assertEquals(0, new TestSizeCalculator().calculate(test).getUnresolvedCallCount());
    }
    private BuildResult code(String body) { return Builder.build("*** Test Cases ***\nExample\n" + body, true); }
    private BuildResult metadata(Path path, String code) {
        String previous = System.getProperty("ikora.libraryMetadata");
        System.setProperty("ikora.libraryMetadata", path.toString());
        try { return Builder.build(code, true); }
        finally { if(previous == null) System.clearProperty("ikora.libraryMetadata"); else System.setProperty("ikora.libraryMetadata", previous); }
    }

    @Test void publicBuiltInReproductionsAreClean() throws Exception {
        Path suite = write("builtins.robot", """
                *** Test Cases ***
                Multi Item Dictionary
                    &{mapping}=    Create Dictionary    first=one    second=two
                Dictionary Scope Promotion
                    &{mapping}=    Create Dictionary    first=one
                    Set Suite Variable    ${mapping}
                List Scope Promotion
                    @{items}=    Create List    one    two
                    Set Suite Variable    ${items}
                Scalar Scope Promotion Control
                    ${item}=    Set Variable    one
                    Set Suite Variable    ${item}
                Variadic Call Method
                    ${items}=    Create List
                    Call Method    ${items}    insert    ${0}    example
                    Should Be Equal    ${items[0]}    example
                """);
        healthy(Builder.build(suite.toFile(), new BuildConfiguration(), true));
    }
    @Test void dictionaryAliasMatchesOnlyTheSameDictionaryName() {
        Variable variable = new DictionaryVariable(Token.fromString("&{Test_Name}"));
        assertTrue(variable.matches(Token.fromString("${test name}")));
        assertTrue(variable.matches(Token.fromString("&{testname}")));
        assertFalse(variable.matches(Token.fromString("${other}")));
        assertFalse(variable.matches(Token.fromString("@{testname}")));
    }
    @Test void dictionaryPromotionWorksForAllThreeScopes() {
        for(String scope : List.of("Test", "Suite", "Global"))
            healthy(code("    &{mapping}=    Create Dictionary    one=1\n    Set " + scope + " Variable    ${mapping}\n"));
    }
    @Test void nonexistentDictionaryPromotionRemainsAnError() {
        assertFalse(code("    Set Suite Variable    ${missing}\n").getErrors().isEmpty());
    }
    @Test void fixedBuiltInsStillRejectExtraArguments() {
        assertFalse(code("    No Operation    extra\n").getErrors().isEmpty());
    }
    @Test void projectRootSearchResolvesPackageResources() throws Exception {
        Path suite = write("suites/example.robot", "*** Settings ***\nResource    package/shared.resource\n" + CALL);
        write("package/shared.resource", HELPER);
        healthy(Builder.build(directory.toFile(), new BuildConfiguration(), true));
        assertEquals("package/shared.resource", Builder.build(directory.toFile(), new BuildConfiguration(), true)
                .getSourceFile(suite.toUri()).getSettings().getResources().get(0).getFilePath().getText());
    }
    @Test void explicitSearchPathsResolveOutsideTheAnalyzedFolder() throws Exception {
        Path suite = write("suites/example.robot", "*** Settings ***\nResource    package/shared.resource\n" + CALL);
        write("dependencies/package/shared.resource", HELPER);
        BuildConfiguration config = new BuildConfiguration();
        config.setImportSearchPaths(List.of(directory.resolve("dependencies").toFile()));
        healthy(Builder.build(suite.toFile(), config, true));
        assertFalse(Builder.build(suite.toFile(), new BuildConfiguration(), true).getErrors().isEmpty());
    }
    @Test void localResourceWinsOverSearchPath() throws Exception {
        Path suite = write("suites/example.robot", "*** Settings ***\nResource    shared.resource\n" + CALL);
        write("suites/shared.resource", HELPER);
        write("dependencies/shared.resource", "*** Keywords ***\nUnrelated\n    No Operation\n");
        BuildConfiguration config = new BuildConfiguration(); config.setImportSearchPaths(List.of(directory.resolve("dependencies").toFile()));
        healthy(Builder.build(suite.toFile(), config, true));
    }
    @Test void searchPathsHonorOrderAndRelativeExecutionDirectory() throws Exception {
        Path suite = write("suites/example.robot", "*** Settings ***\nResource    shared.resource\n" + CALL);
        write("first/shared.resource", HELPER);
        write("second/shared.resource", "*** Keywords ***\nUnrelated\n    No Operation\n");
        BuildConfiguration config = new BuildConfiguration(); config.setExecutionDirectory(directory.toFile());
        config.setImportSearchPaths(List.of(new File("first"), new File("second")));
        healthy(Builder.build(suite.toFile(), config, true));
        config.setImportSearchPaths(List.of(new File("second"), new File("first")));
        assertFalse(Builder.build(suite.toFile(), config, true).getErrors().isEmpty());
    }
    @Test void searchPathsDoNotLeakUnimportedKeywords() throws Exception {
        Path suite = write("suites/example.robot", CALL);
        write("dependencies/shared.resource", HELPER);
        BuildConfiguration config = new BuildConfiguration(); config.setImportSearchPaths(List.of(directory.resolve("dependencies").toFile()));
        assertFalse(Builder.build(suite.toFile(), config, true).getErrors().isEmpty());
    }
    @Test void bundledSeleniumLibraryUsesExistingAssertionClassification() {
        healthy(metadata(Path.of("@seleniumlibrary-catalog.json"), "*** Settings ***\nLibrary    SeleniumLibrary\n*** Test Cases ***\nExample\n    Page Should Contain    example\n"));
        var libraries = lu.uni.serval.ikora.core.builder.LibraryLoader.load(new lu.uni.serval.ikora.core.error.ErrorManager());
        assertEquals(libraries.findKeyword("Selenium2Library", Token.fromString("Page Should Contain")).orElseThrow().getType(),
                libraries.findKeyword("SeleniumLibrary", Token.fromString("Page Should Contain")).orElseThrow().getType());
        assertTrue(libraries.findKeyword("SeleniumLibrary", Token.fromString("Invented Keyword")).isEmpty());
    }
    @Test void publishedKubernetesMetadataLoadsWithoutAClusterOrPython() {
        healthy(metadata(Path.of("@libdoc/KubeLibrary-0.8.9.json"), "*** Settings ***\nLibrary    KubeLibrary\n*** Test Cases ***\nExample\n    Assert Container Has Env Vars    object    {}\n"));
        assertFalse(metadata(Path.of("@libdoc/KubeLibrary-0.8.9.json"), "*** Settings ***\nLibrary    KubeLibrary\n*** Test Cases ***\nExample\n    Assert Container Has Env Vars\n").getErrors().isEmpty());
    }
    @Test void arbitraryLibdocJsonWorksWithAliasesAndNamedOnlyArguments() throws Exception {
        Path file = write("arbitrary.json", "{\"name\":\"ExampleCloudLibrary\",\"keywords\":[{\"name\":\"Work\",\"args\":[{\"name\":\"items\",\"kind\":\"VAR_POSITIONAL\"},{\"name\":\"namespace\",\"kind\":\"NAMED_ONLY\",\"required\":true},{\"name\":\"options\",\"kind\":\"VAR_NAMED\"}]}]}");
        String prefix = "*** Settings ***\nLibrary    ExampleCloudLibrary    WITH NAME    Cloud\n*** Test Cases ***\nExample\n";
        healthy(metadata(file, prefix + "    Cloud.Work    one    two    namespace=default    arbitrary=value\n"));
        assertFalse(metadata(file, prefix + "    Cloud.Work    one\n").getErrors().isEmpty());
    }
    @Test void oldLibdocXmlSupportsDefaultsAndVarargs() throws Exception {
        Path file = write("example.libspec", "<keywordspec name=\"Example\"><kw name=\"Work\"><arguments><arg>value</arg><arg>flag=False</arg><arg>*rest</arg></arguments></kw></keywordspec>");
        String prefix = "*** Settings ***\nLibrary    Example\n*** Test Cases ***\nExample\n";
        healthy(metadata(file, prefix + "    Work    first\n    Work    first    True    more    values\n"));
        assertFalse(metadata(file, prefix + "    Work\n").getErrors().isEmpty());
    }
    @Test void modernLibdocXmlSupportsPositionalOnlyAndKwargs() throws Exception {
        Path file = write("example.xml", "<keywordspec name=\"Example\"><kw name=\"Work\"><arguments><arg kind=\"POSITIONAL_ONLY\"><name>value</name></arg><arg kind=\"VAR_NAMED\"><name>options</name></arg></arguments></kw></keywordspec>");
        String prefix = "*** Settings ***\nLibrary    Example\n*** Test Cases ***\nExample\n";
        healthy(metadata(file, prefix + "    Work    first    option=value\n"));
        assertFalse(metadata(file, prefix + "    Work    value=first\n").getErrors().isEmpty());
    }
    @Test void exactVersionLibdocOverridesCommonCatalogWithoutLosingClassification() throws Exception {
        Path file = directory.resolve("selenium.json");
        try(InputStream in = getClass().getResourceAsStream("/library-catalogs/seleniumlibrary-6.9.0-catalog.json")) { Files.copy(in, file); }
        String prefix = "*** Settings ***\nLibrary    SeleniumLibrary\n*** Test Cases ***\nExample\n";
        healthy(metadata(file, prefix + "    Page Should Contain    text\n    Switch Window    locator\n"));
        assertFalse(metadata(file, prefix + "    Page Should Contain\n").getErrors().isEmpty());
    }
    @Test void metadataDirectoryLoadsMultipleLibraries() throws Exception {
        Path folder = directory.resolve("catalogs");
        write("catalogs/a.json", "{\"name\":\"First\",\"keywords\":[{\"name\":\"One\",\"args\":[]}]}");
        write("catalogs/b.xml", "<keywordspec name=\"Second\"><kw name=\"Two\"><arguments/></kw></keywordspec>");
        healthy(metadata(folder, "*** Settings ***\nLibrary    First\nLibrary    Second\n*** Test Cases ***\nExample\n    One\n    Two\n"));
    }
    @Test void malformedAndExternalEntityXmlRemainBuildErrors() throws Exception {
        Path file = write("bad.xml", "<!DOCTYPE x [<!ENTITY secret SYSTEM 'file:///does-not-exist'>]><keywordspec name=\"Example\"><kw name=\"&secret;\"><arguments/></kw></keywordspec>");
        assertFalse(metadata(file, "*** Test Cases ***\nExample\n    No Operation\n").getErrors().isEmpty());
        Files.writeString(file, "{\"name\":\"Bad\",\"keywords\":[{\"name\":\"Work\"}]}");
        assertFalse(metadata(file, "*** Test Cases ***\nExample\n    No Operation\n").getErrors().isEmpty());
    }
    @Test void completeLibdocProfileDoesNotKeepRemovedVersionKeywords() throws Exception {
        Path file = write("selenium-version.json", "{\"name\":\"SeleniumLibrary\",\"keywords\":[{\"name\":\"Page Should Contain\",\"args\":[\"text\"]}]}");
        String prefix = "*** Settings ***\nLibrary    SeleniumLibrary\n*** Test Cases ***\nExample\n";
        healthy(metadata(file, prefix + "    Page Should Contain    text\n"));
        assertFalse(metadata(file, prefix + "    Click Element    locator\n").getErrors().isEmpty());
    }

    @Test void bundledProfilesAcceptWindowsSeparators() {
        healthy(metadata(Path.of("@libdoc\\KubeLibrary-0.8.9.json"),
                "*** Settings ***\nLibrary    KubeLibrary\n*** Test Cases ***\nExample\n    Assert Container Has Env Vars    object    {}\n"));
    }

    @Test void bundledVersionProfilesCanBeSelectedWithoutExternalFiles() {
        healthy(metadata(Path.of("@libdoc/SeleniumLibrary-java-3.141.59.26535.json"),
                "*** Settings ***\nLibrary    SeleniumLibrary\n*** Test Cases ***\nExample\n    Xpath Should Match X Times    xpath=//a    2\n"));
        healthy(metadata(Path.of("@library-catalogs/seleniumlibrary-6.9.0-catalog.json"),
                "*** Settings ***\nLibrary    SeleniumLibrary\n*** Test Cases ***\nExample\n    Switch Window    locator\n"));
    }
    @Test void configuredSearchPathPropertyIsReadPerBuildAndCanBeOverridden() {
        String previous = System.getProperty("ikora.importSearchPaths");
        try {
            System.setProperty("ikora.importSearchPaths", directory.toString());
            BuildConfiguration first = new BuildConfiguration();
            System.setProperty("ikora.importSearchPaths", "");
            assertEquals(List.of(directory.toFile()), first.getImportSearchPaths());
            assertTrue(new BuildConfiguration().getImportSearchPaths().isEmpty());
            first.setImportSearchPaths(Collections.emptyList());
            assertTrue(first.getImportSearchPaths().isEmpty());
        } finally {
            if(previous == null) System.clearProperty("ikora.importSearchPaths"); else System.setProperty("ikora.importSearchPaths", previous);
        }
    }

    @Test void builtinLibdocDoesNotReplaceScopeModifierImplementations() throws Exception {
        LibraryResources libraries = new LibraryResources();
        libraries.registerKeyword(lu.uni.serval.ikora.core.libraries.builtin.keywords.SetSuiteVariable.class);
        String json = "{\"name\":\"BuiltIn\",\"keywords\":[{\"name\":\"Set Suite Variable\",\"args\":[\"name\",\"*values\"]},{\"name\":\"Additional Builtin\",\"args\":[]}]}";
        libraries.addExternalLibraries(new LibraryMetadataReader(libraries).read(new ByteArrayInputStream(json.getBytes(java.nio.charset.StandardCharsets.UTF_8))));
        assertTrue(libraries.findKeyword("BuiltIn", Token.fromString("Set Suite Variable")).orElseThrow()
                instanceof lu.uni.serval.ikora.core.libraries.builtin.keywords.SetSuiteVariable);
        assertTrue(libraries.findKeyword("", Token.fromString("Additional Builtin")).isPresent());
    }

    @Test void robot7XmlKeywordContainerIsLoaded() throws Exception {
        Path file = write("robot7.xml", "<keywordspec name=\"Example\" specversion=\"7\"><inits><init><arguments/></init></inits><keywords><kw name=\"Work\"><arguments><arg kind=\"POSITIONAL_OR_NAMED\" required=\"true\"><name>value</name></arg></arguments></kw></keywords></keywordspec>");
        healthy(metadata(file, "*** Settings ***\nLibrary    Example\n*** Test Cases ***\nExample\n    Work    value\n"));
    }
    @Test void robotXmlArgumentMarkersAreSeparatorsRatherThanParameters() throws Exception {
        String xml = "<keywordspec name=\"Example\"><keywords><kw name=\"Work\"><arguments>"
                + "<arg kind=\"POSITIONAL_ONLY\"><name>value</name></arg>"
                + "<arg kind=\"POSITIONAL_ONLY_MARKER\" repr=\"/\"/>"
                + "<arg kind=\"NAMED_ONLY_MARKER\" repr=\"*\"/>"
                + "<arg kind=\"NAMED_ONLY\"><name>strict</name><default>False</default></arg>"
                + "</arguments></kw></keywords></keywordspec>";
        LibraryResources libraries = new LibraryResources();
        libraries.addExternalLibraries(new LibraryMetadataReader(libraries).read(
                new ByteArrayInputStream(xml.getBytes(java.nio.charset.StandardCharsets.UTF_8))));
        SignatureKeyword keyword = (SignatureKeyword) libraries.findKeyword("Example", Token.fromString("Work")).orElseThrow();
        assertEquals(2, keyword.getArgumentTypes().size());
        assertEquals(Set.of(0), keyword.positionalOnly);
        assertEquals(Set.of(1), keyword.namedOnly);
    }

}
