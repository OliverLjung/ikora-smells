package lu.uni.serval.ikora.core.libraries;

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

import com.fasterxml.jackson.databind.*;
import lu.uni.serval.ikora.core.analytics.resolver.ValueResolver;
import lu.uni.serval.ikora.core.model.*;
import lu.uni.serval.ikora.core.types.*;
import org.w3c.dom.*;
import javax.xml.parsers.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Reads Robot Libdoc JSON/XML and legacy Ikora catalogs without loading library code. */
public final class LibraryMetadataReader {
    private final LibraryResources libraries;
    private final Map<String, Keyword.Type> reviewedTypes;
    private final ObjectMapper mapper = new ObjectMapper();

    public LibraryMetadataReader(LibraryResources libraries) { this(libraries, Map.of()); }

    public LibraryMetadataReader(LibraryResources libraries, Map<String, Keyword.Type> reviewedTypes) {
        this.libraries = libraries;
        this.reviewedTypes = reviewedTypes;
    }

    public List<LibraryInfo> read(InputStream input) throws IOException {
        byte[] bytes = input.readAllBytes();
        String text = new String(bytes, StandardCharsets.UTF_8).replaceFirst("^\\uFEFF", "").trim();
        try {
            if(text.startsWith("<")) return Collections.singletonList(xml(bytes));
            JsonNode data = mapper.readTree(text);
            if(data.isArray()) {
                List<LibraryInfo> result = new ArrayList<>();
                for(JsonNode library : data) result.add(json(library));
                return result;
            }
            return Collections.singletonList(json(data));
        } catch(Exception exception) {
            throw new IOException("Invalid library metadata: " + exception.getMessage(), exception);
        }
    }

    private LibraryInfo json(JsonNode data) throws IOException {
        if(data == null || !data.hasNonNull("name") || !data.path("keywords").isArray())
            throw new IOException("Expected a named library with keywords");
        String library = data.get("name").asText();
        Set<LibraryKeywordInfo> keywords = new LinkedHashSet<>();
        for(JsonNode keyword : data.get("keywords")) {
            if(keyword.has("arguments")) {
                keywords.add(mapper.treeToValue(keyword, LibraryKeywordInfo.class));
                continue;
            }
            if(!keyword.hasNonNull("name") || !keyword.path("args").isArray())
                throw new IOException("Libdoc keyword is missing its name or argument specification");
            List<Parameter> parameters = new ArrayList<>();
            for(JsonNode argument : keyword.get("args")) {
                if(argument.isTextual()) parameters.add(Parameter.text(argument.asText()));
                else {
                    String name = argument.path("name").asText();
                    if(name.isEmpty()) throw new IOException("Libdoc argument is missing its name");
                    String kind = argument.path("kind").asText("POSITIONAL_OR_NAMED");
                    String value = argument.path("required").asBoolean(!argument.hasNonNull("defaultValue"))
                            ? null : argument.path("defaultValue").asText("");
                    parameters.add(new Parameter(name, kind, value));
                }
            }
            keywords.add(signature(library, keyword.get("name").asText(), parameters));
        }
        return library(library, keywords);
    }

    private LibraryInfo xml(byte[] data) throws Exception {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
        factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
        factory.setXIncludeAware(false);
        factory.setExpandEntityReferences(false);
        DocumentBuilder builder = factory.newDocumentBuilder();
        builder.setErrorHandler(new org.xml.sax.helpers.DefaultHandler() {
            @Override public void error(org.xml.sax.SAXParseException exception) throws org.xml.sax.SAXException { throw exception; }
            @Override public void fatalError(org.xml.sax.SAXParseException exception) throws org.xml.sax.SAXException { throw exception; }
        });
        Document document = builder.parse(new ByteArrayInputStream(data));
        Element root = document.getDocumentElement();
        if(!root.getTagName().equals("keywordspec") || root.getAttribute("name").isEmpty())
            throw new IOException("Expected a named Libdoc keywordspec");
        String library = root.getAttribute("name");
        Set<LibraryKeywordInfo> keywords = new LinkedHashSet<>();
        // Initializers are not keywords: only direct <kw> children are imported.
        List<Element> entries = new ArrayList<>(children(root, "kw"));
        for(Element container : children(root, "keywords")) entries.addAll(children(container, "kw"));
        for(Element keyword : entries) {
            if(keyword.getAttribute("name").isEmpty()) throw new IOException("Libdoc keyword has no name");
            List<Parameter> parameters = new ArrayList<>();
            List<Element> arguments = children(keyword, "arguments");
            if(arguments.isEmpty()) throw new IOException("Libdoc keyword has no argument specification");
            for(Element argument : children(arguments.get(0), "arg")) {
                List<Element> names = children(argument, "name");
                String kind = argument.getAttribute("kind");
                if(kind.equals("NAMED_ONLY_MARKER")) parameters.add(Parameter.text("*"));
                else if(kind.equals("POSITIONAL_ONLY_MARKER")) parameters.add(Parameter.text("/"));
                else if(names.isEmpty()) parameters.add(Parameter.text(argument.getTextContent()));
                else {
                    List<Element> defaults = children(argument, "default");
                    parameters.add(new Parameter(names.get(0).getTextContent(), kind.isEmpty() ? "POSITIONAL_OR_NAMED" : kind,
                            defaults.isEmpty() ? null : defaults.get(0).getTextContent()));
                }
            }
            LibraryKeywordInfo signature = signature(library, keyword.getAttribute("name"), parameters);
            List<Element> literalReturn = children(keyword, "literal-return");
            if(!literalReturn.isEmpty()) {
                Element value = literalReturn.get(0);
                SignatureKeyword typed = (SignatureKeyword)signature;
                switch(value.getAttribute("type")) {
                    case "import-string" -> typed.setImportLiteralReturn(value.getTextContent());
                    case "boolean" -> typed.setLiteralReturn(Boolean.valueOf(value.getTextContent()));
                    case "json" -> typed.setLiteralReturn(mapper.readValue(value.getTextContent(), Object.class));
                    case "generator" -> typed.setLiteralYields(Arrays.asList(mapper.readValue(value.getTextContent(), String[].class)));
                    default -> typed.setLiteralReturn(value.getTextContent());
                }
            }
            List<Element> runtimeImport = children(keyword, "runtime-library-import");
            if(!runtimeImport.isEmpty()) ((SignatureKeyword)signature).setRuntimeLibraryImport(mapper.readTree(runtimeImport.get(0).getTextContent()));
            List<Element> embedded = children(keyword, "embedded");
            if(!embedded.isEmpty()) {
                try { ((SignatureKeyword)signature).setEmbeddedPattern(embedded.get(0).getTextContent()); }
                catch(java.util.regex.PatternSyntaxException error) { throw new IOException("Unsupported embedded library keyword pattern", error); }
            }
            keywords.add(signature);
        }
        LibraryInfo result = library(library, keywords);
        for(Element invalid : children(root, "invalid-keyword"))
            ((CompleteLibraryInfo)result).invalidKeywords.add(invalid.getAttribute("name"));
        return result;
    }

    private static List<Element> children(Element parent, String tag) {
        List<Element> result = new ArrayList<>();
        for(org.w3c.dom.Node node = parent.getFirstChild(); node != null; node = node.getNextSibling())
            if(node instanceof Element && ((Element)node).getTagName().equals(tag)) result.add((Element)node);
        return result;
    }

    private LibraryKeywordInfo signature(String library, String name, List<Parameter> parameters) throws IOException {
        Optional<Keyword> known = libraries.findKeyword(library, Token.fromString(name));
        Keyword.Type type = reviewedTypes.getOrDefault(ValueResolver.getGenericVariableName(name),
                known.map(Keyword::getType).orElse(Keyword.Type.UNKNOWN));
        BaseTypeList arguments = new BaseTypeList();
        int varargs = -1, kwargs = -1;
        Set<Integer> namedOnly = new HashSet<>(), positionalOnly = new HashSet<>();
        boolean named = false;
        for(Parameter parameter : parameters) {
            if(parameter.name.equals("*")) { named = true; continue; }
            if(parameter.name.equals("/")) {
                for(int i = 0; i < arguments.size(); i++) positionalOnly.add(i);
                continue;
            }
            int index = arguments.size();
            BaseType argument = new ObjectType(parameter.name);
            if(known.isPresent()) for(BaseType previous : known.get().getArgumentTypes()) {
                if(previous.getName().equals(parameter.name)) {
                    try { argument = previous.getClass().getConstructor(String.class)
                            .newInstance(parameter.name); }
                    catch(ReflectiveOperationException ignored) { /* Preserve the verified signature even without a role. */ }
                }
            }
            switch(parameter.kind) {
                case "VAR_POSITIONAL": argument = new ListType(parameter.name); varargs = index; named = true; break;
                case "VAR_NAMED": argument = new DictionaryType(parameter.name); kwargs = index; break;
                case "NAMED_ONLY": namedOnly.add(index); break;
                case "POSITIONAL_ONLY": positionalOnly.add(index); break;
                case "POSITIONAL_OR_NAMED": if(named) namedOnly.add(index); break;
                default: throw new IOException("Unsupported Libdoc argument kind: " + parameter.kind);
            }
            arguments.add(argument.withSignatureDefault(parameter.value));
        }
        return new SignatureKeyword(type, name, arguments, varargs, kwargs, namedOnly, positionalOnly);
    }

    private static LibraryInfo library(String name, Set<LibraryKeywordInfo> keywords) {
        LibraryInfo result = new CompleteLibraryInfo(); result.setName(name); result.setKeywords(keywords); return result;
    }

    /** Libdoc describes one complete version, rather than a partial Ikora supplement. */
    public static final class CompleteLibraryInfo extends LibraryInfo {
        public final List<String> invalidKeywords = new ArrayList<>();
    }

    private static final class Parameter {
        final String name, kind, value;
        Parameter(String name, String kind, String value) { this.name = name; this.kind = kind; this.value = value; }
        static Parameter text(String text) {
            int equals = text.indexOf('=');
            String name = equals < 0 ? text : text.substring(0, equals);
            String kind = name.startsWith("**") ? "VAR_NAMED" : name.startsWith("*") && !name.equals("*") ? "VAR_POSITIONAL" : "POSITIONAL_OR_NAMED";
            return new Parameter(name.equals("*") ? name : name.replaceFirst("^\\*{1,2}", ""), kind,
                    equals < 0 ? null : text.substring(equals + 1));
        }
    }
}
