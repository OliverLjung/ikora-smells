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

import lu.uni.serval.ikora.core.libraries.LibraryKeyword;
import lu.uni.serval.ikora.core.libraries.LibraryKeywordInfo;
import lu.uni.serval.ikora.core.libraries.SignatureKeyword;
import lu.uni.serval.ikora.core.analytics.resolver.ValueResolver;

import java.lang.reflect.InvocationTargetException;
import java.util.*;

public class LibraryResources {
    private final Map<String, KeywordObject> builtInKeywords;
    private final List<LibraryVariable> builtInVariables;
    private final Map<String, Map<String, LibraryKeywordInfo>> externalKeywords;
    private record ImportKeywords(Map<String, LibraryKeywordInfo> exact, List<SignatureKeyword> embedded) {}

    private final Map<Library, ImportKeywords> importKeywords = new IdentityHashMap<>();
    private final Set<String> explicitLibraries = new HashSet<>();
    private final Map<List<Object>, LibraryKeywordInfo> equivalentImportKeywords = new HashMap<>();

    public void markExplicitMetadata(String name) { explicitLibraries.add(name.toLowerCase(Locale.ROOT)); }
    public boolean hasExplicitMetadata(String name) { return name != null && explicitLibraries.contains(name.toLowerCase(Locale.ROOT)); }
    public int getKeywordCount(String name) { return externalKeywords.getOrDefault(name.toLowerCase(Locale.ROOT), Collections.emptyMap()).size(); }

    public void bindMetadata(Library library, LibraryInfo metadata) {
        Map<String, LibraryKeywordInfo> keywords = new HashMap<>();
        for(LibraryKeywordInfo keyword : metadata.getKeywords()) {
            keyword.setLibrary(metadata);
            List<Object> contract = new ArrayList<>();
            contract.add(library.getResolvedName());
            contract.add(library.getImportAlias() == null ? null : ValueResolver.getGenericVariableName(library.getImportAlias()));
            contract.add(keyword.getName()); contract.add(keyword.getType());
            for(lu.uni.serval.ikora.core.types.BaseType argument : keyword.getArgumentTypes())
                contract.add(Arrays.asList(argument.getClass(), argument.getName(), argument.getDefaultValue()));
            if(keyword instanceof lu.uni.serval.ikora.core.libraries.SignatureKeyword) {
                var signature = (lu.uni.serval.ikora.core.libraries.SignatureKeyword)keyword;
                contract.add(Arrays.asList(signature.variadic, signature.kwargs, signature.namedOnly, signature.positionalOnly));
                if(signature.getRuntimeLibraryImport() != null) {
                    contract.add(signature.getRuntimeLibraryImport());
                    for(int i = 0; i < library.getArguments().size(); i++) contract.add(library.getArgumentText(i));
                }
            }
            // Repeated imports of one namespace/API are not competing definitions.
            // Distinct aliases or differing signatures must remain separate.
            LibraryKeywordInfo existing = equivalentImportKeywords.putIfAbsent(contract, keyword);
            if(existing != null) keyword = existing;
            boolean embedded = keyword instanceof SignatureKeyword signature && signature.hasEmbeddedArguments();
            keywords.put(embedded ? "\u0000embedded:" + keyword.getName() : keyword.getNormalizedName(), keyword);
        }
        var embedded = keywords.values().stream().filter(SignatureKeyword.class::isInstance)
                .map(SignatureKeyword.class::cast).filter(SignatureKeyword::hasEmbeddedArguments).toList();
        importKeywords.put(library, new ImportKeywords(keywords, embedded));
    }

    public LibraryResources() {
        this.builtInKeywords = new HashMap<>();
        this.builtInVariables = new ArrayList<>();
        this.externalKeywords = new HashMap<>();
    }

    public void registerVariable(LibraryVariable libraryVariable){
        builtInVariables.add(libraryVariable);
    }

    public void registerKeyword(Class<? extends LibraryKeyword> libraryKeyword){
        final String keyword = LibraryKeyword.toKeyword(libraryKeyword);
        builtInKeywords.put(ValueResolver.getGenericVariableName(keyword), new KeywordObject(libraryKeyword));
    }

    public Optional<Keyword> findKeyword(String library, Token nameToken) {
        library = library != null ? library.toLowerCase(Locale.ROOT) : "";
        String name = ValueResolver.getGenericVariableName(nameToken.getText());

        LibraryKeyword keyword = null;

        // Built-in classes also implement linking/scope behavior. Libdoc must
        // not replace those implementations with signature-only objects.
        if(library.isEmpty() || library.equals(Library.BUILTIN)){
            final KeywordObject object = builtInKeywords.get(name);

            if(object != null){
                try {
                    keyword = object.getKeyword();
                } catch (Exception e) {
                    //failed to retrieve information from libraries, so it is ignored.
                }
            }
        }

        if(keyword == null){
            String catalog = library.isEmpty() ? Library.BUILTIN : library;
            keyword = externalKeywords.getOrDefault(catalog, Collections.emptyMap()).get(name);
        }

        return Optional.ofNullable(keyword);
    }

    public Optional<Keyword> findKeyword(Library library, Token name){
        library = library.metadataImport();
        ImportKeywords keywords = importKeywords.get(library);
        if(keywords != null) {
            LibraryKeywordInfo exact = keywords.exact.get(ValueResolver.getGenericVariableName(name.getText()));
            if(exact != null && (!(exact instanceof SignatureKeyword signature) || !signature.hasEmbeddedArguments()))
                return Optional.of(exact);
            SignatureKeyword match = null;
            boolean ambiguous = false;
            for(SignatureKeyword candidate : keywords.embedded)
                if(candidate.matchesEmbedded(name.getText())) {
                    ambiguous |= match != null;
                    match = candidate;
                }
            return ambiguous ? Optional.empty() : Optional.ofNullable(match);
        }
        String identifier = library.getResolvedName();
        if(identifier == null) return Optional.empty();
        if(identifier.endsWith(".py") && library.getSourceFile() != null && !library.getSource().isInMemory()){
            java.nio.file.Path path = java.nio.file.Path.of(identifier);
            if(!path.isAbsolute()) path = java.nio.file.Path.of(library.getSource().getAbsolutePath()).getParent().resolve(path);
            Optional<Keyword> exact = findKeyword(path.normalize().toAbsolutePath().toString(), name);
            if(exact.isPresent()) return exact;
        }
        return findKeyword(identifier, name);
    }

    public Optional<LibraryVariable> findVariable(Token name) {
        for(LibraryVariable variable: builtInVariables){
            if(variable.matches(name)){
                return Optional.of(variable);
            }
        }

        return Optional.empty();
    }

    public void addExternalLibraries(List<LibraryInfo> librariesInfo) {
        for(LibraryInfo library: librariesInfo){
            if(library instanceof lu.uni.serval.ikora.core.libraries.LibraryMetadataReader.CompleteLibraryInfo)
                externalKeywords.remove(library.getName().toLowerCase(Locale.ROOT));
            for(LibraryKeywordInfo keyword: library.getKeywords()){
                keyword.setLibrary(library);
                this.externalKeywords.putIfAbsent(library.getName().toLowerCase(Locale.ROOT), new HashMap<>());
                this.externalKeywords.get(library.getName().toLowerCase(Locale.ROOT)).put(keyword.getNormalizedName(), keyword);
            }
        }
    }

    protected static class KeywordObject {
        private final Class<? extends LibraryKeyword> itemClass;
        private LibraryKeyword itemObject;

        KeywordObject(Class<? extends LibraryKeyword> libraryClass) {
            this.itemClass = libraryClass;
            this.itemObject = null;
        }

        public synchronized LibraryKeyword getKeyword() throws IllegalAccessException, InstantiationException, NoSuchMethodException, InvocationTargetException {
            if(itemObject == null) {
                itemObject = itemClass.getConstructor().newInstance();
            }

            return itemObject;
        }
    }
}
