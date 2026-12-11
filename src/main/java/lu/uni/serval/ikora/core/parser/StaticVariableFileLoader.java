package lu.uni.serval.ikora.core.parser;

import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.core.JsonParseException;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.core.json.JsonReadFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import lu.uni.serval.ikora.core.error.ErrorManager;
import lu.uni.serval.ikora.core.model.*;
import org.yaml.snakeyaml.*;
import org.yaml.snakeyaml.constructor.SafeConstructor;
import org.yaml.snakeyaml.error.YAMLException;

/** Data-only YAML/JSON and bounded Python-variable imports for linked builds. */
public final class StaticVariableFileLoader {
    private final lu.uni.serval.ikora.core.BuildConfiguration configuration;
    private final boolean pythonVariables;
    StaticVariableFileLoader(lu.uni.serval.ikora.core.BuildConfiguration configuration, boolean pythonVariables) {
        this.configuration = configuration; this.pythonVariables = pythonVariables;
    }
    private static final long MAX_BYTES = 8 * 1024 * 1024;
    private static final int VALUE_DEPTH = 50;
    private static final int VALUE_ITEMS = 65_536;
    private static final int YAML_DEPTH = 64;
    private static final int YAML_ALIASES = 64;
    private static final JsonFactory JSON = JsonFactory.builder()
            .enable(JsonReadFeature.ALLOW_NON_NUMERIC_NUMBERS).build();
    private final Map<String, Loaded> cache = new java.util.concurrent.ConcurrentHashMap<>();
    private record RuntimeImport(File directory, Path path, List<Object> arguments) {}
    private final Map<RuntimeImport, Loaded> runtimeImports = new java.util.concurrent.ConcurrentHashMap<>();
    private static final Object UNSUPPORTED = new Object();

    boolean load(VariableFile file, ErrorManager errors, boolean report) {
        String name = file.getResolvedName();
        if(name == null) return false;
        String extension = name.toLowerCase(Locale.ROOT);
        boolean json = extension.endsWith(".json");
        if(pythonVariables && (extension.endsWith(".py") || !json && !extension.endsWith(".yaml") && !extension.endsWith(".yml")
                && name.matches("[A-Za-z_]\\w*(?:\\.[A-Za-z_]\\w*)*"))) return loadPython(file, errors, report);
        if(!json && !extension.endsWith(".yaml") && !extension.endsWith(".yml")) return false;
        boolean changed = !name.equals(file.getLoadedName());
        if(changed) {
            Loaded loaded = file.getArguments().isEmpty() ? cache.computeIfAbsent(name, key -> read(key, json))
                    : new Loaded(Collections.emptyMap(), "arguments_not_supported");
            file.setStaticValues(name, loaded.values, loaded.error);
        }
        if(report && file.getLoadingError() != null)
            errors.registerIOError(file.getSource(), "Cannot load static variable file: " + name + " (" + file.getLoadingError() + ")");
        return changed;
    }

    private boolean loadPython(VariableFile file, ErrorManager errors, boolean report) {
        Map<String, Object> arguments;
        try { arguments = ImportPathResolver.variableArguments(file, configuration); }
        catch(IllegalArgumentException error) {
            if(report) errors.registerIOError(file.getSource(), "Cannot resolve Python variable-file arguments: " + file.getName());
            return false;
        }
        String key;
        try {
            byte[] digest = java.security.MessageDigest.getInstance("SHA-256").digest(new ObjectMapper().writeValueAsBytes(arguments));
            Path directory = file.getSourceFile().getSource().asFile().toPath().toAbsolutePath().normalize().getParent();
            key = directory + "\u0000" + file.getResolvedName() + "#" + java.util.HexFormat.of().formatHex(digest);
        } catch(java.security.NoSuchAlgorithmException | IOException error) { throw new IllegalStateException(error); }
        boolean changed = !key.equals(file.getLoadedName());
        if(changed) {
            Loaded loaded = cache.computeIfAbsent(key, ignored -> readPython(file.getSourceFile(), file.getResolvedName(), arguments));
            file.setStaticValues(key, loaded.values, loaded.error);
        }
        if(report && file.getLoadingError() != null) errors.registerIOError(file.getSource(), file.getLoadingError());
        return changed;
    }

    Map<String, Object> readRuntime(SourceFile source, Path path, List<Object> arguments) {
        if(!path.toString().toLowerCase(Locale.ROOT).endsWith(".py")) return arguments.isEmpty() ? readData(path) : Map.of();
        if(!pythonVariables) return Map.of();
        var key = new RuntimeImport(source.getSource().asFile().getAbsoluteFile().getParentFile(), path, List.copyOf(arguments));
        return runtimeImports.computeIfAbsent(key, request -> readPython(source, request.path().toString(),
                Map.of("arguments", request.arguments().stream().map(value -> Map.of("value", value)).toList()))).values;
    }

    private Loaded readPython(SourceFile source, String path, Map<String, Object> arguments) {
        try {
            var data = lu.uni.serval.ikora.core.builder.AutoLibraryMetadata.readVariableFile(source, path, configuration, arguments);
            Map<String, Object> values = new LinkedHashMap<>();
            for(var entry : data) {
                String name = lu.uni.serval.ikora.core.analytics.resolver.ValueResolver.getGenericVariableName(entry.path("name").asText());
                Object value = entry.path("known").asBoolean() ? new ObjectMapper().convertValue(entry.get("value"), Object.class) : UNSUPPORTED;
                if(entry.path("attributes").isObject()) {
                    Map<String, String> attributes = new LinkedHashMap<>();
                    entry.get("attributes").fields().forEachRemaining(field -> {
                        if(field.getValue().isTextual()) attributes.put(field.getKey(), field.getValue().asText());
                    });
                    value = new StaticVariableLookup.Attributes(attributes);
                }
                if(!values.containsKey(name)) values.put(name, value);
            }
            return new Loaded(Collections.unmodifiableMap(values), null);
        } catch(IOException error) {
            return new Loaded(Collections.emptyMap(), "python_variable_file_failed: " + error.getMessage());
        }
    }

    public static Map<String, Object> readData(Path path) {
        String name = path.toString().toLowerCase(Locale.ROOT);
        if(!name.endsWith(".json") && !name.endsWith(".yaml") && !name.endsWith(".yml")) return Map.of();
        return read(path.toString(), name.endsWith(".json")).values;
    }

    private static Loaded read(String name, boolean json) {
        String failure = "invalid_" + (json ? "json" : "yaml");
        try {
            Path path = Paths.get(name);
            if(!Files.isRegularFile(path)) return new Loaded(Collections.emptyMap(), "file_not_found");
            if(Files.size(path) > MAX_BYTES) return new Loaded(Collections.emptyMap(), "file_size_limit");
            Map<?, ?> data;
            try(Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
                if(json) data = readJson(reader);
                else {
                    LoaderOptions options = new LoaderOptions();
                    options.setCodePointLimit((int)MAX_BYTES);
                    options.setNestingDepthLimit(YAML_DEPTH);
                    options.setMaxAliasesForCollections(YAML_ALIASES);
                    options.setAllowDuplicateKeys(true); // Same last-exact-key-wins parsing as PyYAML/json.load.
                    options.setWarnOnDuplicateKeys(false);
                    Object decoded = new Yaml(new SafeConstructor(options)).load(reader);
                    data = decoded instanceof Map<?, ?> map ? map : null;
                }
            }
            if(data == null) return new Loaded(Collections.emptyMap(), "mapping_required");
            Map<String, Object> values = new LinkedHashMap<>();
            int[] remaining = {VALUE_ITEMS};
            for(Map.Entry<?, ?> entry : data.entrySet()) {
                if(!(entry.getKey() instanceof String)) return new Loaded(Collections.emptyMap(), "string_variable_names_required");
                String key = lu.uni.serval.ikora.core.analytics.resolver.ValueResolver.getGenericVariableName((String)entry.getKey());
                // Robot variable-file keys are undecorated names, unlike variable-table syntax.
                if(!values.containsKey(key)) values.put(key, json ? entry.getValue()
                        : freeze(entry.getValue(), Collections.newSetFromMap(new IdentityHashMap<>()), 0, remaining));
            }
            return new Loaded(values, null);
        } catch(IOException error) {
            return new Loaded(Collections.emptyMap(), json ? failure : "read_failed");
        } catch(YAMLException error) {
            String message = error.getMessage();
            if(message != null && message.startsWith("Nesting Depth exceeded max")) failure = "yaml_nesting_limit";
            if(message != null && message.startsWith("Number of aliases for non-scalar nodes exceeds")) failure = "yaml_alias_limit";
            return new Loaded(Collections.emptyMap(), failure);
        } catch(RuntimeException error) {
            return new Loaded(Collections.emptyMap(), failure);
        }
    }

    private static Map<?, ?> readJson(Reader reader) throws IOException {
        try(JsonParser parser = JSON.createParser(reader)) {
            JsonToken root = parser.nextToken();
            if(root == null) throw new JsonParseException(parser, "Expected variable-file data");
            if(root != JsonToken.START_OBJECT) {
                parser.skipChildren();
                if(parser.nextToken() != null) throw new JsonParseException(parser, "Trailing variable-file data");
                return null;
            }
            Map<String, Object> result = new LinkedHashMap<>();
            int[] remaining = {VALUE_ITEMS};
            for(String name; (name = parser.nextFieldName()) != null;) {
                parser.nextToken();
                result.put(name, readJsonValue(parser, 0, remaining));
            }
            if(parser.nextToken() != null) throw new JsonParseException(parser, "Trailing variable-file data");
            return result;
        }
    }

    private static Object readJsonValue(JsonParser parser, int depth, int[] remaining) throws IOException {
        JsonToken token = parser.currentToken();
        if((depth > 0 && remaining[0]-- <= 0) || (token.isStructStart() && depth > VALUE_DEPTH)) {
            parser.skipChildren();
            return UNSUPPORTED;
        }
        return switch(token) {
            case START_OBJECT -> {
                Map<String, Object> object = new LinkedHashMap<>();
                for(String name; (name = parser.nextFieldName()) != null;) {
                    parser.nextToken();
                    if(remaining[0] <= 0) {
                        // The current object is incomplete. Consume the remaining fields
                        // without retaining them, so the next top-level variable can load.
                        parser.skipChildren();
                        while(parser.nextFieldName() != null) {
                            parser.nextToken();
                            parser.skipChildren();
                        }
                        yield UNSUPPORTED;
                    }
                    object.put(name, readJsonValue(parser, depth + 1, remaining));
                }
                yield Collections.unmodifiableMap(object);
            }
            case START_ARRAY -> {
                List<Object> list = new ArrayList<>();
                while(parser.nextToken() != JsonToken.END_ARRAY) {
                    if(remaining[0] <= 0) {
                        do { parser.skipChildren(); }
                        while(parser.nextToken() != JsonToken.END_ARRAY);
                        yield UNSUPPORTED;
                    }
                    list.add(readJsonValue(parser, depth + 1, remaining));
                }
                yield Collections.unmodifiableList(list);
            }
            case VALUE_STRING -> parser.getText();
            case VALUE_NUMBER_INT -> parser.getNumberValue();
            case VALUE_NUMBER_FLOAT -> {
                if(parser.isNaN() && !Set.of("NaN", "Infinity", "-Infinity").contains(parser.getText()))
                    throw new JsonParseException(parser, "Unsupported non-finite number spelling");
                yield finiteValue(parser.getNumberValue());
            }
            case VALUE_TRUE -> true;
            case VALUE_FALSE -> false;
            case VALUE_NULL -> null;
            default -> throw new JsonParseException(parser, "Expected variable value");
        };
    }

    private static Object finiteValue(Object value) {
        return value instanceof Double number && !Double.isFinite(number) ? UNSUPPORTED : value;
    }

    private static Object freeze(Object value, Set<Object> active, int depth, int[] remaining) {
        if(depth > 0 && remaining[0]-- <= 0) return UNSUPPORTED;
        if(value == null || value instanceof String || value instanceof Boolean || value instanceof Number) return finiteValue(value);
        if(depth > VALUE_DEPTH) return UNSUPPORTED;
        if(!active.add(value)) throw new IllegalArgumentException("Recursive variable data");
        try {
            if(value instanceof Map) {
                if(((Map<?, ?>)value).size() > remaining[0]) return UNSUPPORTED;
                Map<Object, Object> result = new LinkedHashMap<>();
                for(Map.Entry<?, ?> entry : ((Map<?, ?>)value).entrySet()) {
                    Object key = entry.getKey();
                    if(key != null && !(key instanceof String) && !(key instanceof Number) && !(key instanceof Boolean))
                        throw new IllegalArgumentException("Unsupported mapping key");
                    result.put(key, freeze(entry.getValue(), active, depth + 1, remaining));
                }
                return Collections.unmodifiableMap(result);
            }
            if(value instanceof List) {
                if(((List<?>)value).size() > remaining[0]) return UNSUPPORTED;
                List<Object> result = new ArrayList<>();
                for(Object item : (List<?>)value) result.add(freeze(item, active, depth + 1, remaining));
                return Collections.unmodifiableList(result);
            }
            return UNSUPPORTED;
        } finally { active.remove(value); }
    }

    private static final class Loaded {
        final Map<String, Object> values;
        final String error;
        Loaded(Map<String, Object> values, String error) { this.values = values; this.error = error; }
    }
}
