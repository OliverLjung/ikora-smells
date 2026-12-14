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

import lu.uni.serval.ikora.core.BuildConfiguration;
import lu.uni.serval.ikora.core.analytics.resolver.DynamicImports;
import lu.uni.serval.ikora.core.error.ErrorManager;
import lu.uni.serval.ikora.core.model.*;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.util.Optional;

class SourceFileParser {
    private SourceFileParser() {}

    public static void parse(Source source, Project project, DynamicImports dynamicImports, ErrorManager errors) {
        parse(source, project, dynamicImports, errors, new BuildConfiguration());
    }

    public static void parse(Source source, Project project, DynamicImports dynamicImports, ErrorManager errors,
                             BuildConfiguration configuration) {
        LineReader reader = null;
        SourceFile sourceFile = null;

        try {
            sourceFile = new SourceFile(project, source);
            readSettings(source, sourceFile.getSettings(), errors);
            boolean suiteTemplate = Optional.ofNullable(sourceFile.getSettings().getTestTemplate())
                    .flatMap(TestProcessing::getCall).isPresent();
            reader = new LineReader(sourceFile);
            reader.readLine();

            while(reader.getCurrent().isValid()){
                if(reader.getCurrent().ignore()){
                    reader.readLine();
                    continue;
                }

                Tokens tokens = LexerUtils.tokenize(reader);
                if(!tokens.isEmpty() && tokens.first().isBlock())
                    tokens = new Tokens(tokens.first());

                String header = tokens.toString();
                if(isSettings(header)){
                    while(reader.getCurrent().isValid() && !LexerUtils.isBlock(reader.getCurrent().getText()))
                        reader.readLine();
                }
                else if(isTestCases(header)){
                    boolean previousTemplate = StepParser.templateRows.get();
                    StepParser.templateRows.set(suiteTemplate);
                    try {
                        final SourceNodeTable<TestCase> testCaseTable = TestCaseTableParser.parse(reader, tokens, dynamicImports, errors);
                        sourceFile.setTestCaseTable(merge(sourceFile.getTestCases(), testCaseTable));
                    } finally { StepParser.templateRows.set(previousTemplate); }
                }
                else if(isKeywords(header)){
                    final SourceNodeTable<UserKeyword> nodeTable = KeywordTableParser.parse(reader, tokens, dynamicImports, errors);
                    sourceFile.setKeywordTable(merge(sourceFile.getUserKeywords(), nodeTable));
                }
                else if(isVariable(header)){
                    final SourceNodeTable<VariableAssignment> variableTable = VariableTableParser.parse(reader, tokens, errors);
                    sourceFile.setVariableTable(merge(sourceFile.getVariables(), variableTable));
                }
            }
        } catch (FileNotFoundException e) {
            errors.registerIOError(source, "File not found");
        } catch (IOException e) {
            errors.registerIOError(source, "Failed to read line");
        } finally {
            if(sourceFile != null && !source.isInMemory()) {
                new ImportPathResolver(configuration).resolve(sourceFile, errors, false);
            }
            project.addSourceFile(sourceFile);

            if(reader != null){
                try {
                    reader.close();
                } catch (IOException e) {
                    errors.registerIOError(source,"Failed to properly close reader for file %s");
                }
            }
        }
    }

    private static void readSettings(Source source, Settings settings, ErrorManager errors) throws IOException {
        // Settings apply to every test table regardless of their position in the file.
        try(LineReader reader = new LineReader(source, null)) {
            reader.readLine();
            while(reader.getCurrent().isValid()) {
                var line = reader.getCurrent();
                if(!line.ignore() && LexerUtils.isBlock(line.getText())) {
                    var header = reader.canonicalize(LexerUtils.peek(line));
                    if(!header.isEmpty() && isSettings(header.first().getText())) {
                        SettingsTableParser.parse(reader, LexerUtils.tokenize(reader), errors, settings);
                        continue;
                    }
                }
                reader.readLine();
            }
        }
    }

    private static <T extends SourceNode> SourceNodeTable<T> merge(java.util.List<T> previous, SourceNodeTable<T> current) {
        if(previous.isEmpty()) return current;
        SourceNodeTable<T> merged = new SourceNodeTable<>();
        merged.setHeader(current.getHeader());
        previous.forEach(merged::add);
        current.forEach(merged::add);
        return merged;
    }

    static boolean isSettings(String block){
        return LexerUtils.isBlock(block, "setting(s?)");
    }

    static boolean isTestCases(String block){
        return LexerUtils.isBlock(block, "(?:test case(s?)|task(s?))");
    }

    static boolean isKeywords(String block){
        return LexerUtils.isBlock(block, "keyword(s?)");
    }

    static boolean isVariable(String block){
        return LexerUtils.isBlock(block, "variable(s?)");
    }
}
