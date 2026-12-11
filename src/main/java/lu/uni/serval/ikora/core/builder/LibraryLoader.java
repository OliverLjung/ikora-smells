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

import lu.uni.serval.ikora.core.libraries.LibraryKeyword;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lu.uni.serval.ikora.core.error.ErrorManager;
import lu.uni.serval.ikora.core.libraries.builtin.keywords.*;
import lu.uni.serval.ikora.core.libraries.builtin.keywords.BuiltInCompatibilityKeywords.*;
import lu.uni.serval.ikora.core.libraries.builtin.variables.*;
import lu.uni.serval.ikora.core.model.*;

import java.io.*;
import java.util.*;

public class LibraryLoader {
    private static final String CATALOG_FOLDER = "library-catalogs/";
    private static final Map<String, String> LEGACY_CATALOG_PATHS = Map.of(
            "library-signatures.json", "standard-libraries-catalog.json",
            "seleniumlibrary-catalog.json", "seleniumlibrary-catalog.json",
            "libdoc/KubeLibrary-0.8.9.json", "kubelibrary-0.8.9-catalog.json",
            "libdoc/SeleniumLibrary-6.9.0.json", "seleniumlibrary-6.9.0-catalog.json",
            "libdoc/SeleniumLibrary-java-3.141.59.26535.json", "seleniumlibrary-java-3.141.59.26535-catalog.json");

    private LibraryLoader() {}

    public static LibraryResources load(ErrorManager errors) {
        final LibraryResources libraries = new LibraryResources();

        registerBuiltInKeywords(libraries);
        registerBuiltInVariable(libraries);

        loadExternalLibrariesInfo(libraries, errors);
        loadSupplement(libraries, errors, bundledCatalog("standard-libraries-catalog.json"), "library-signatures.json");
        loadSupplement(libraries, errors, bundledCatalog("seleniumlibrary-catalog.json"), "seleniumlibrary-catalog.json");
        loadSupplement(libraries, errors, bundledCatalog("kubelibrary-0.8.9-catalog.json"), "KubeLibrary-0.8.9.json");
        String metadata = System.getProperty("ikora.libraryMetadata", System.getenv().getOrDefault("IKORA_LIBRARY_METADATA", ""));
        if(!metadata.isEmpty()){
            for(String path : metadata.split(java.util.regex.Pattern.quote(File.pathSeparator)))
                if(path.startsWith("@")) {
                    String resource = path.substring(1).replace('\\', '/');
                    String legacy = LEGACY_CATALOG_PATHS.get(resource);
                    InputStream input = legacy == null ? LibraryLoader.class.getResourceAsStream("/" + resource) : bundledCatalog(legacy);
                    if(input == null) errors.registerIOError(new Source(new File(path)), "Bundled library metadata not found: " + resource);
                    else loadSupplement(libraries, errors, input, resource, true);
                } else if(!path.isEmpty()) loadMetadataPath(libraries, errors, new File(path));
        }

        return libraries;
    }

    private static InputStream bundledCatalog(String name) {
        return LibraryLoader.class.getResourceAsStream("/" + CATALOG_FOLDER + name);
    }

    private static void loadMetadataPath(LibraryResources libraries, ErrorManager errors, File path) {
        try {
            if(path.isDirectory()) {
                try(java.util.stream.Stream<java.nio.file.Path> files = java.nio.file.Files.walk(path.toPath())) {
                    for(java.nio.file.Path file : files.filter(java.nio.file.Files::isRegularFile)
                            .filter(p -> p.toString().endsWith(".json") || p.toString().endsWith(".xml")
                                    || p.toString().endsWith(".libspec")).sorted().collect(java.util.stream.Collectors.toList()))
                        loadMetadataPath(libraries, errors, file.toFile());
                }
            } else {
                loadSupplement(libraries, errors, new FileInputStream(path), path.toString(), true);
            }
        } catch(IOException e) {
            errors.registerIOError(new Source(path), "Failed to read library metadata: " + e.getMessage());
        }
    }

    private static void loadSupplement(LibraryResources libraries, ErrorManager errors, InputStream input, String name){
        loadSupplement(libraries, errors, input, name, false);
    }

    private static void loadSupplement(LibraryResources libraries, ErrorManager errors, InputStream input, String name, boolean explicit){
        if(input == null) return;
        try(InputStream in = input){
            List<LibraryInfo> infos = new lu.uni.serval.ikora.core.libraries.LibraryMetadataReader(libraries).read(in);
            libraries.addExternalLibraries(infos);
            if(explicit) for(LibraryInfo info : infos) libraries.markExplicitMetadata(info.getName());
        } catch(IOException e){
            errors.registerIOError(new Source(new File(name)), "Invalid library metadata: " + e.getMessage());
        }
    }

    private static void registerBuiltInKeywords(LibraryResources libraries) {
        final Set<Class<? extends LibraryKeyword>> keywords = new HashSet<>();

        keywords.add(CallMethod.class);
        keywords.add(Catenate.class);
        keywords.add(Comment.class);
        keywords.add(ContinueForLoop.class);
        keywords.add(ContinueForLoopIf.class);
        keywords.add(ConvertToBinary.class);
        keywords.add(ConvertToBoolean.class);
        keywords.add(ConvertToBytes.class);
        keywords.add(ConvertToHex.class);
        keywords.add(ConvertToInteger.class);
        keywords.add(ConvertToNumber.class);
        keywords.add(ConvertToOctal.class);
        keywords.add(ConvertToString.class);
        keywords.add(CreateDictionary.class);
        keywords.add(CreateList.class);
        keywords.add(Evaluate.class);
        keywords.add(ExitForLoop.class);
        keywords.add(ExitForLoopIf.class);
        keywords.add(Fail.class);
        keywords.add(FatalError.class);
        keywords.add(GetCount.class);
        keywords.add(GetLength.class);
        keywords.add(GetLibraryInstance.class);
        keywords.add(GetTime.class);
        keywords.add(GetVariables.class);
        keywords.add(GetVariableValue.class);
        keywords.add(ImportLibrary.class);
        keywords.add(ImportResource.class);
        keywords.add(ImportVariables.class);
        keywords.add(KeywordShouldExist.class);
        keywords.add(LengthShouldBe.class);
        keywords.add(Log.class);
        keywords.add(LogMany.class);
        keywords.add(LogToConsole.class);
        keywords.add(LogVariables.class);
        keywords.add(ResetLogLevel.class);
        keywords.add(NoOperation.class);
        keywords.add(PassExecutionIf.class);
        keywords.add(PassExecution.class);
        keywords.add(Skip.class);
        keywords.add(SkipIf.class);
        keywords.add(RegexpEscape.class);
        keywords.add(ReloadLibrary.class);
        keywords.add(RemoveTags.class);
        keywords.add(RepeatKeyword.class);
        keywords.add(ReplaceVariables.class);
        keywords.add(ReturnFromKeyword.class);
        keywords.add(ReturnFromKeywordIf.class);
        keywords.add(RunKeyword.class);
        keywords.add(RunKeywordAndContinueOnFailure.class);
        keywords.add(RunKeywordAndWarnOnFailure.class);
        keywords.add(RunKeywordAndExpectError.class);
        keywords.add(RunKeywordAndIgnoreError.class);
        keywords.add(RunKeywordAndReturn.class);
        keywords.add(RunKeywordAndReturnIf.class);
        keywords.add(RunKeywordAndReturnStatus.class);
        keywords.add(RunKeywordIf.class);
        keywords.add(RunKeywordIfAllCriticalTestsPassed.class);
        keywords.add(RunKeywordIfAllTestsPassed.class);
        keywords.add(RunKeywordIfAnyCriticalTestsFailed.class);
        keywords.add(RunKeywordIfAnyTestFailed.class);
        keywords.add(RunKeywordIfAnyTestsFailed.class);
        keywords.add(RunKeywordIfTestFailed.class);
        keywords.add(RunKeywordIfTestPassed.class);
        keywords.add(RunKeywordIfTimeoutOccurred.class);
        keywords.add(RunKeywords.class);
        keywords.add(RunKeywordUnless.class);
        keywords.add(SetGlobalVariable.class);
        keywords.add(SetLocalVariable.class);
        keywords.add(SetLibrarySearchOrder.class);
        keywords.add(SetLogLevel.class);
        keywords.add(SetSuiteDocumentation.class);
        keywords.add(SetSuiteMetadata.class);
        keywords.add(SetSuiteVariable.class);
        keywords.add(SetTags.class);
        keywords.add(SetTestDocumentation.class);
        keywords.add(SetTestMessage.class);
        keywords.add(SetTestVariable.class);
        keywords.add(SetTaskVariable.class);
        keywords.add(SetTestMetadata.class);
        keywords.add(SetTaskMetadata.class);
        keywords.add(SetVariable.class);
        keywords.add(SetVariableIf.class);
        keywords.add(ShouldBeEmpty.class);
        keywords.add(ShouldBeEqual.class);
        keywords.add(ShouldBeEqualAsIntegers.class);
        keywords.add(ShouldBeEqualAsNumbers.class);
        keywords.add(ShouldBeEqualAsStrings.class);
        keywords.add(ShouldBeTrue.class);
        keywords.add(ShouldContain.class);
        keywords.add(ShouldContainAny.class);
        keywords.add(ShouldContainXTimes.class);
        keywords.add(ShouldEndWith.class);
        keywords.add(ShouldMatch.class);
        keywords.add(ShouldMatchRegexp.class);
        keywords.add(ShouldNotBeTrue.class);
        keywords.add(ShouldNotBeEmpty.class);
        keywords.add(ShouldNotBeEqual.class);
        keywords.add(ShouldNotBeEqualAsIntegers.class);
        keywords.add(ShouldNotBeEqualAsNumbers.class);
        keywords.add(ShouldNotBeEqualAsStrings.class);
        keywords.add(ShouldNotContain.class);
        keywords.add(ShouldNotContainAny.class);
        keywords.add(ShouldNotEndWith.class);
        keywords.add(ShouldNotMatch.class);
        keywords.add(ShouldNotMatchRegexp.class);
        keywords.add(ShouldNotStartWith.class);
        keywords.add(ShouldStartWith.class);
        keywords.add(Sleep.class);
        keywords.add(VariableShouldExist.class);
        keywords.add(VariableShouldNotExist.class);
        keywords.add(WaitUntilKeywordSucceeds.class);

        keywords.forEach(libraries::registerKeyword);
    }

    private static void registerBuiltInVariable(LibraryResources libraries) {
        final Set<LibraryVariable> variables = new HashSet<>();

        variables.add(new Curdir());
        variables.add(new DebugFile());
        variables.add(new ElementSeparator());
        variables.add(new Empty());
        variables.add(new Execdir());
        variables.add(new False());
        variables.add(new KeywordMessage());
        variables.add(new KeywordStatus());
        variables.add(new LineSeparator());
        variables.add(new LogFile());
        variables.add(new lu.uni.serval.ikora.core.libraries.builtin.variables.LogLevel());
        variables.add(new Null());
        variables.add(new OutputDir());
        variables.add(new OutputFile());
        variables.add(new PathSeparator());
        variables.add(new PreviousTestMessage());
        variables.add(new PreviousTestName());
        variables.add(new PreviousTestStatus());
        variables.add(new ReportFile());
        variables.add(new Space());
        variables.add(new SuiteDocumentation());
        variables.add(new SuiteMessage());
        variables.add(new SuiteMetadata());
        variables.add(new SuiteName());
        variables.add(new SuiteSource());
        variables.add(new SuiteStatus());
        variables.add(new Tempdir());
        variables.add(new TestDocumentation());
        variables.add(new TestMessage());
        variables.add(new TestName());
        variables.add(new TestStatus());
        variables.add(new TestTags());
        variables.add(new True());

        variables.forEach(libraries::registerVariable);
    }

    private static void loadExternalLibrariesInfo(LibraryResources libraries, ErrorManager errors){
        try {
            final InputStream in = LibraryLoader.class.getResourceAsStream("/libraries.json");
            final ObjectMapper mapper = new ObjectMapper();
            final List<LibraryInfo> libraryInfos = mapper.readValue(in, new TypeReference<List<LibraryInfo>>(){});

            libraries.addExternalLibraries(libraryInfos);
        } catch (IOException e) {
            errors.registerIOError(
                    new Source(new File("libraries.json")),
                    "Failed to load internal file libraries.json containing definitions for library keywords"
            );
        }
    }
}
