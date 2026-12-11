package lu.uni.serval.ikora.core.libraries;

/* SPDX-License-Identifier: Apache-2.0 */

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lu.uni.serval.ikora.core.analytics.resolver.ValueResolver;
import lu.uni.serval.ikora.core.model.*;
import lu.uni.serval.ikora.core.types.*;
import java.io.*;
import java.util.*;

/** Complete call signatures without replacing built-in linking/scope implementations. */
public final class BuiltInSignatures {
    private static final Map<String, JsonNode> SIGNATURES = load();
    private BuiltInSignatures() {}

    private static Map<String, JsonNode> load() {
        try(InputStream input = BuiltInSignatures.class.getResourceAsStream("/builtin-signatures.json")) {
            if(input == null) throw new IOException("Missing builtin-signatures.json");
            Map<String, JsonNode> result = new HashMap<>();
            new ObjectMapper().readTree(input).path("signatures").fields().forEachRemaining(entry ->
                    result.put(ValueResolver.getGenericVariableName(entry.getKey()), entry.getValue()));
            return result;
        } catch(IOException error) { throw new IllegalStateException("Cannot read BuiltIn signatures", error); }
    }

    public static Optional<SignatureKeyword> find(Keyword keyword) {
        if(!keyword.getClass().getPackageName().equals("lu.uni.serval.ikora.core.libraries.builtin.keywords"))
            return Optional.empty();
        JsonNode parameters = SIGNATURES.get(ValueResolver.getGenericVariableName(keyword.getName()));
        if(parameters == null) return Optional.empty(); // Retain removed historical keywords.
        BaseTypeList types = new BaseTypeList();
        Set<Integer> namedOnly = new HashSet<>(), positionalOnly = new HashSet<>();
        int variadic = -1, kwargs = -1;
        for(JsonNode parameter : parameters) {
            String name = parameter.path("name").asText(), kind = parameter.path("kind").asText();
            String defaultValue = parameter.has("default") ? parameter.get("default").asText() : null;
            int index = types.size();
            if(kind.equals("VAR_POSITIONAL")) variadic = index;
            if(kind.equals("VAR_NAMED")) kwargs = index;
            if(kind.equals("NAMED_ONLY")) namedOnly.add(index);
            if(kind.equals("POSITIONAL_ONLY")) positionalOnly.add(index);
            types.add(role(keyword, name, kind, defaultValue));
        }
        return Optional.of(new SignatureKeyword(keyword.getType(), keyword.getName(), types,
                variadic, kwargs, namedOnly, positionalOnly));
    }

    private static BaseType role(Keyword keyword, String name, String kind, String value) {
        BaseTypeList legacy = keyword.getArgumentTypes();
        if(kind.equals("VAR_POSITIONAL")) {
            for(BaseType type : legacy) if(type instanceof KeywordListType) return type;
            return new ListType(name);
        }
        if(kind.equals("VAR_NAMED")) return new DictionaryType(name);
        String alias = name.equals("msg") ? "message" : name.equals("doc") ? "documentation" : name;
        for(BaseType type : legacy) {
            if(type.getName().equals(name) || type.getName().equals(alias)
                    || name.equals("name") && type instanceof KeywordType) {
                try {
                    BaseType role = type.getClass().getConstructor(String.class).newInstance(name);
                    return role.withSignatureDefault(value);
                } catch(ReflectiveOperationException error) {
                    throw new IllegalStateException("Cannot preserve BuiltIn argument role", error);
                }
            }
        }
        // These names were historically called string/prefix/suffix. Their
        // string roles are unchanged; new optional options are also literals.
        if(name.equals("condition") && keyword.getType() == Keyword.Type.BRANCHING) return new ConditionType(name).withSignatureDefault(value);
        if("False".equals(value) || "True".equals(value)) return new BooleanType(name, Boolean.parseBoolean(value)).withSignatureDefault(value);
        return new StringType(name, value).withSignatureDefault(value);
    }
}
