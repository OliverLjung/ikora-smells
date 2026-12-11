package lu.uni.serval.ikora.core.builder;

/*-
 * #%L
 * Ikora Core
 * %%
 * Copyright (C) 2019 - 2021 University of Luxembourg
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

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import lu.uni.serval.ikora.core.analytics.resolver.ValueResolver;
import lu.uni.serval.ikora.core.model.Keyword;
import lu.uni.serval.ikora.core.model.Project;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

/** Reviewed semantic types for runtime Libdoc keywords, indexed by import identity. */
record ReviewedKeywordTypes(Map<String, Map<String, Keyword.Type>> libraries, Map<String, String> hashes) {
    static ReviewedKeywordTypes load(File directory) {
        if(directory == null) return new ReviewedKeywordTypes(Map.of(), Map.of());
        Map<String, Map<String, Keyword.Type>> libraries = new LinkedHashMap<>();
        Map<String, String> hashes = new LinkedHashMap<>();
        var reader = new ObjectMapper().enable(DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY)
                .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);
        try(var files = Files.list(directory.toPath())) {
            for(Path file : files.filter(Files::isRegularFile)
                    .filter(path -> path.getFileName().toString().endsWith("-catalog.json")).sorted().toList()) {
                try {
                    byte[] bytes = Files.readAllBytes(file);
                    var root = reader.readTree(bytes);
                    if(root == null || !root.isObject() || !root.path("library").isTextual()
                            || root.path("library").asText().isBlank() || !root.path("keywords").isObject())
                        throw new IllegalArgumentException("Expected a library identifier and a keyword type object");
                    String library = root.path("library").asText();
                    Map<String, Keyword.Type> types = new LinkedHashMap<>();
                    var keywords = root.path("keywords").fields();
                    while(keywords.hasNext()) {
                        var keyword = keywords.next();
                        String name = ValueResolver.getGenericVariableName(keyword.getKey());
                        if(name.isEmpty() || !keyword.getValue().isTextual())
                            throw new IllegalArgumentException("Expected a named keyword and type");
                        Keyword.Type type = Keyword.Type.valueOf(keyword.getValue().textValue());
                        if(types.putIfAbsent(name, type) != null)
                            throw new IllegalArgumentException("Duplicate normalized keyword: " + keyword.getKey());
                    }
                    if(libraries.putIfAbsent(library, Map.copyOf(types)) != null)
                        throw new IllegalArgumentException("Duplicate library identifier: " + library);
                    hashes.put(file.getFileName().toString(), AutoLibraryMetadata.hash(bytes));
                } catch(IOException | IllegalArgumentException error) {
                    throw new IllegalArgumentException("Invalid reviewed catalog " + file + ": " + error.getMessage(), error);
                }
            }
        } catch(IOException error) {
            throw new IllegalArgumentException("Cannot read reviewed catalog directory " + directory, error);
        }
        return new ReviewedKeywordTypes(Map.copyOf(libraries), java.util.Collections.unmodifiableMap(hashes));
    }

    Map<String, Keyword.Type> forLibrary(Project project, String importName) {
        if(libraries.isEmpty()) return Map.of();
        Path path = Path.of(importName);
        if(path.isAbsolute() && !project.getRootFolder().isInMemory()) {
            Path root = project.getRootFolder().asFile().toPath().toAbsolutePath().normalize();
            path = path.normalize();
            if(path.startsWith(root)) importName = root.relativize(path).toString().replace(File.separatorChar, '/');
        }
        return libraries.getOrDefault(importName, Map.of());
    }
}
