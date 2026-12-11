package lu.uni.serval.ikora.core.parser;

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

import lu.uni.serval.ikora.core.BuildConfiguration;
import lu.uni.serval.ikora.core.analytics.resolver.InvocationArguments;
import lu.uni.serval.ikora.core.analytics.resolver.LiteralExpressions;
import lu.uni.serval.ikora.core.analytics.resolver.ValueResolver;
import lu.uni.serval.ikora.core.error.ErrorManager;
import lu.uni.serval.ikora.core.model.*;
import lu.uni.serval.ikora.core.utils.Ast;
import java.io.File;
import java.util.*;
import java.util.regex.*;

/** Import-path resolution without Robot expression evaluation. Python-variable imports require linked builds. */
public final class ImportPathResolver {
    private static final Pattern VARIABLE = Pattern.compile("([$%])\\{([^{}]+)\\}");
    private final BuildConfiguration configuration;
    private final StaticVariableFileLoader variableFiles;

    public ImportPathResolver(BuildConfiguration configuration) {
        this(configuration, false);
    }

    ImportPathResolver(BuildConfiguration configuration, boolean pythonVariables) {
        this.configuration = configuration;
        this.variableFiles = new StaticVariableFileLoader(configuration, pythonVariables);
    }

    Map<String, Object> readRuntimeVariables(SourceFile source, java.nio.file.Path path, List<Object> arguments) {
        return variableFiles.readRuntime(source, path, arguments);
    }

    public Set<File> runtimeResourceFiles(SourceFile source) {
        return runtimeResourceFiles(source, () -> {});
    }

    public Set<File> runtimeResourceFiles(SourceFile source, Runnable onComputedPath) {
        Set<File> files = new LinkedHashSet<>();
        Map<String, VariableAssignment> variables = new LinkedHashMap<>();
        Deque<SourceNode> pending = new ArrayDeque<>();
        pending.add(source);
        while(!pending.isEmpty()) {
            SourceNode node = pending.removeFirst();
            if(node instanceof KeywordCall call) {
                String name = ValueResolver.getGenericVariableName(call.getName()).replaceFirst("^builtin[.]", "");
                List<Argument> arguments = call.getArgumentList();
                if(name.equals("importresource") && !arguments.isEmpty())
                    addRuntimeResource(source, arguments.get(0), variables, files, onComputedPath);
                else if(name.startsWith("runkeyword"))
                    for(int i = 0; i + 1 < arguments.size(); i++)
                        if(ValueResolver.getGenericVariableName(arguments.get(i).getName()).replaceFirst("^builtin[.]", "")
                                .equals("importresource"))
                            addRuntimeResource(source, arguments.get(i + 1), variables, files, onComputedPath);
            }
            pending.addAll(node.getAstChildren());
        }
        return files;
    }

    private void addRuntimeResource(SourceFile source, Argument argument, Map<String, VariableAssignment> variables,
                                    Set<File> files, Runnable onComputedPath) {
        if(variables.isEmpty()) collect(source, variables, new HashSet<>());
        String text = expand(InvocationArguments.text(argument.getDefinition()), source, variables, new HashSet<>());
        if(text == null) {
            String computed = computedImportArgument(argument, source);
            if(computed != null) text = expand(computed, source, variables, new HashSet<>());
        }
        if(text == null) text = resourceFromVariableImport(argument, source, variables);
        File file = runtimeResourcePath(text, source);
        if(file != null) files.add(file);
        if(text != null) return;
        onComputedPath.run();
        var loop = Ast.getParentByType(argument, ControlBlock.class).orElse(null);
        if(loop == null || loop.getKind() != ControlBlock.Kind.FOR || !"IN".equals(loop.getLoopMode())
                || loop.getIterators().size() != 1 || loop.getArgumentList().size() > 64) return;
        String raw = InvocationArguments.text(argument.getDefinition());
        String iterator = loop.getIterators().get(0).getDefinitionToken().getText();
        if(!raw.contains(iterator)) return;
        for(Argument input : loop.getArgumentList()) {
            String item = InvocationArguments.text(input.getDefinition());
            if(item.contains("\\") || ValueResolver.hasVariable(Token.fromString(item))) return;
        }
        for(Argument input : loop.getArgumentList()) {
            String candidate = expand(raw.replace(iterator, InvocationArguments.text(input.getDefinition())), source,
                    variables, new HashSet<>());
            File resource = runtimeResourcePath(candidate, source);
            if(resource != null) files.add(resource);
        }
    }

    private String resourceFromVariableImport(Argument argument, SourceFile source, Map<String, VariableAssignment> variables) {
        var owner = Ast.getParentByType(argument, KeywordDefinition.class).orElse(null);
        if(owner == null) return null;
        List<Step> steps = owner.getSteps();
        for(int i = 1; i < steps.size(); i++) {
            KeywordCall consumer = steps.get(i).getKeywordCall().orElse(null);
            if(consumer == null || !consumer.getArgumentList().contains(argument)) continue;
            KeywordCall producer = steps.get(i - 1).getKeywordCall().orElse(null);
            if(producer == null) break;
            List<Argument> inputs = producer.getArgumentList();
            String name = importKeyword(source, producer.getDefinitionToken());
            if(name.equals("runkeyword") && !inputs.isEmpty()) {
                name = importKeyword(source, inputs.get(0).getDefinitionToken());
                inputs = inputs.subList(1, inputs.size());
            }
            if(!name.equals("importvariables") || inputs.isEmpty() || inputs.size() > 64) break;
            List<String> cells = new ArrayList<>();
            for(Argument input : inputs) {
                String raw = InvocationArguments.text(input.getDefinition());
                if(raw.contains("\\") || raw.startsWith("@{") || raw.startsWith("&{")) return null;
                String value = expand(raw, source, variables, new HashSet<>());
                if(value == null) return null;
                cells.add(value);
            }
            try {
                var path = java.nio.file.Path.of(resolveFile(cells.get(0), source)).toRealPath();
                var imported = source.getProject().readRuntimeVariables(source, path, new ArrayList<>(cells.subList(1, cells.size())));
                if(imported.isEmpty()) return null;
                return expand(InvocationArguments.text(argument.getDefinition()), source, variables, new HashSet<>(), imported);
            } catch(java.io.IOException | java.nio.file.InvalidPathException unavailable) { return null; }
        }
        return null;
    }

    private static String importKeyword(SourceFile source, Token token) {
        String name = ValueResolver.getGenericVariableName(token.getText());
        if(name.startsWith("builtin.")) return name.substring(8);
        return source.findUserKeyword("", token).isEmpty() ? name : "";
    }

    public static String computedImportArgument(Argument argument, SourceFile source) {
        String raw = InvocationArguments.text(argument.getDefinition());
        if(!raw.contains("${")) return null;
        var owner = Ast.getParentByType(argument, KeywordDefinition.class).orElse(null);
        if(owner == null) return null;
        List<Step> steps = owner.getSteps();
        for(int i = 1; i < steps.size(); i++) {
            Step step = steps.get(i);
            if(step.getKeywordCall().stream().noneMatch(call -> call.getArgumentList().contains(argument))) continue;
            if(!(steps.get(i - 1) instanceof Assignment assignment) || assignment.getLeftHandOperand().size() != 1) return null;
            String target = assignment.getLeftHandOperand().get(0).getName();
            if(!raw.contains(target)) return null;
            KeywordCall producer = assignment.getKeywordCall().orElse(null);
            if(producer == null) return null;
            String name = ValueResolver.getGenericVariableName(producer.getName());
            if(!name.startsWith("builtin.") && !source.findUserKeyword("", producer.getDefinitionToken()).isEmpty()) return null;
            name = name.replaceFirst("^builtin[.]", "");
            List<String> inputs = producer.getArgumentList().stream().map(a -> InvocationArguments.text(a.getDefinition())).toList();
            if(name.equals("evaluate") && inputs.size() == 1)
                return LiteralExpressions.evaluate(inputs.get(0)) instanceof String text ? raw.replace(target, text) : null;
            if((name.equals("setvariable") || name.equals("converttolowercase") || name.equals("string.converttolowercase"))
                    && inputs.size() == 1 && !inputs.get(0).contains("\\")
                    && !ValueResolver.hasVariable(Token.fromString(name.equals("setvariable")
                            ? inputs.get(0).replace("${CURDIR}", "").replace("${EXECDIR}", "") : inputs.get(0)))) {
                String value = inputs.get(0);
                if(!name.equals("setvariable")) value = value.toLowerCase(Locale.ROOT);
                return raw.replace(target, value);
            }
            if(name.equals("catenate") && !inputs.isEmpty()
                    && inputs.stream().noneMatch(text -> text.contains("\\") || ValueResolver.hasVariable(Token.fromString(text)))) {
                String first = inputs.get(0);
                String value = first.startsWith("SEPARATOR=") ? String.join(first.substring(10), inputs.subList(1, inputs.size()))
                        : String.join(" ", inputs);
                return raw.replace(target, value);
            }
            return null;
        }
        return null;
    }

    public File runtimeResourcePath(String path, SourceFile source) {
        if(path == null || source.getSource().isInMemory()) return null;
        try {
            String name = resolveFile(path, source);
            File file = new File(name);
            return file.isFile() && !file.getName().equalsIgnoreCase("__init__.robot") ? file : null;
        } catch(java.nio.file.InvalidPathException invalid) { return null; }
    }

    public static Map<String, Object> variableArguments(VariableFile file, BuildConfiguration configuration) {
        ImportPathResolver resolver = new ImportPathResolver(configuration);
        Map<String, VariableAssignment> scope = new LinkedHashMap<>();
        resolver.collect(file.getSourceFile(), scope, new HashSet<>());
        List<Object> arguments = new ArrayList<>();
        for(Value argument : file.getArguments()) {
            Object value = resolver.expression(rawValue(argument), file.getSourceFile(), scope, new HashSet<>());
            if(value == null) throw new IllegalArgumentException("Unresolved Python variable-file arguments");
            arguments.add(value);
        }
        return Collections.singletonMap("arguments", arguments);
    }

    public static void resolveLibraryImport(Library library, BuildConfiguration configuration) {
        ImportPathResolver resolver = new ImportPathResolver(configuration);
        Map<String, VariableAssignment> scope = new LinkedHashMap<>();
        resolver.collect(library.getSourceFile(), scope, new HashSet<>());
        String name = resolver.expand(library.getName(), library.getSourceFile(), scope, new HashSet<>());
        library.setResolvedName(resolver.resolveFileIdentifier(name, library.getSourceFile()));
    }

    /** Serialize only statically known argument expressions; Robot performs escaping and argument resolution. */
    public static Map<String, Object> libraryArguments(Library library, BuildConfiguration configuration) {
        return libraryArguments(library, configuration, false);
    }

    public static Map<String, Object> libraryArguments(Library library, BuildConfiguration configuration, boolean declarationsOnly) {
        ImportPathResolver resolver = new ImportPathResolver(configuration);
        SourceFile file = library.getSourceFile();
        Map<String, VariableAssignment> variables = new LinkedHashMap<>();
        resolver.collect(file, variables, new HashSet<>());
        int count = library.getArguments().size();
        boolean alias = library.getDeclaredAlias() != null;
        List<Object> arguments = new ArrayList<>();
        for(int i = 0; !declarationsOnly && i < count - (alias ? 2 : 0); i++) {
            Object expression = resolver.expression(library.getArgumentText(i), file, variables, new HashSet<>());
            if(expression == null) throw new IllegalArgumentException("Library constructor argument is not statically resolvable (argument " + (i + 1) + ")");
            arguments.add(expression);
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("arguments", arguments);
        if(alias && !library.hasContextualAlias()) {
            Object expression = resolver.expression(library.getDeclaredAlias(), file, variables, new HashSet<>());
            if(expression == null) throw new IllegalArgumentException("Library alias is not statically resolvable");
            result.put("alias", expression);
        }
        return result;
    }

    private Object expression(String text, SourceFile owner, Map<String, VariableAssignment> variables, Set<String> active) {
        if(text.contains("${{") || text.contains("@{") || text.contains("&{")) return null;
        Matcher matcher = VARIABLE.matcher(text);
        List<Object> parts = new ArrayList<>();
        int position = 0;
        while(matcher.find()) {
            int escapes = 0;
            for(int i = matcher.start() - 1; i >= 0 && text.charAt(i) == '\\'; i--) escapes++;
            if(escapes % 2 == 1) continue;
            if(matcher.end() < text.length() && text.charAt(matcher.end()) == '[') return null;
            if(matcher.start() > position) parts.add(Collections.singletonMap("literal", text.substring(position, matcher.start())));
            Object value = matcher.group(1).equals("%") ? environment(matcher.group(2)) : expressionVariable(matcher.group(2), owner, variables, active);
            if(value == null) return null;
            if(matcher.group(1).equals("%")) value = Collections.singletonMap("value", value);
            parts.add(Collections.singletonMap("variable", value));
            position = matcher.end();
        }
        if(position < text.length() || parts.isEmpty()) parts.add(Collections.singletonMap("literal", text.substring(position)));
        // An unmatched variable delimiter needs runtime semantics, not Python evaluation.
        if(text.substring(position).contains("${") && !text.substring(position).contains("\\${")) return null;
        return Collections.singletonMap("parts", parts);
    }

    private Object expressionVariable(String name, SourceFile owner, Map<String, VariableAssignment> variables, Set<String> active) {
        String key = normalize(name);
        if(!active.add(key)) return null;
        try {
            if(key.equals("true")) return Collections.singletonMap("value", true);
            if(key.equals("false")) return Collections.singletonMap("value", false);
            if(key.equals("none") || key.equals("null")) return Collections.singletonMap("value", null);
            if(key.equals("space")) return Collections.singletonMap("value", " ");
            if(key.equals("curdir") || key.equals("execdir") || key.equals("/") || key.equals("empty")) {
                String value = scalar(name, owner, variables, new HashSet<>());
                return value == null ? null : Collections.singletonMap("value", value);
            }
            if(key.matches("[+-]?\\d+")) return Collections.singletonMap("value", new java.math.BigInteger(key));
            if(key.matches("[+-]?(?:(?:\\d+\\.\\d*|\\d*\\.\\d+)(?:e[+-]?\\d+)?|\\d+e[+-]?\\d+)")) {
                double value = Double.parseDouble(key);
                return Double.isFinite(value) ? Collections.singletonMap("value", value) : null;
            }
            for(Map.Entry<String, String> configured : configuration.getImportVariables().entrySet())
                if(normalize(configured.getKey()).equals(key)) {
                    String value = expand(configured.getValue(), owner, variables, new HashSet<>());
                    return value == null ? null : Collections.singletonMap("value", value);
                }
            StaticVariableLookup.Definition found = StaticVariableLookup.find(owner, name);
            if(found != null && found.isData()) return supportedData(found.value)
                    ? Collections.singletonMap("data", dataExpression(found.value)) : null;
            VariableAssignment assignment = found == null ? variables.get(key) : found.declaration;
            if(assignment == null || !(assignment.getVariable() instanceof ScalarVariable) || assignment.getValues().size() != 1) return null;
            SourceFile definition = assignment.getSourceFile();
            Map<String, VariableAssignment> scope = new LinkedHashMap<>();
            collect(definition, scope, new HashSet<>());
            return expression(rawValue(assignment.getValues().get(0).getDefinition()), definition, scope, active);
        } finally { active.remove(key); }
    }

    private static String rawValue(SourceNode node) {
        if(node instanceof DictionaryEntry) {
            DictionaryEntry entry = (DictionaryEntry)node;
            return rawValue(entry.getKey()) + "=" + rawValue(entry.getValue());
        }
        return node.getDefinitionToken().getText();
    }

    private static boolean supportedData(Object value) {
        if(value == null || value instanceof String || value instanceof Boolean) return true;
        if(value instanceof Number) return !(value instanceof Double || value instanceof Float)
                || Double.isFinite(((Number)value).doubleValue());
        if(value instanceof Map) return ((Map<?, ?>)value).entrySet().stream()
                .allMatch(entry -> supportedData(entry.getKey()) && supportedData(entry.getValue()));
        return value instanceof List && ((List<?>)value).stream().allMatch(ImportPathResolver::supportedData);
    }

    private static Object dataExpression(Object value) {
        if(value instanceof Map) {
            List<Object> entries = new ArrayList<>();
            ((Map<?, ?>)value).forEach((key, item) -> entries.add(Arrays.asList(dataExpression(key), dataExpression(item))));
            return Collections.singletonMap("mapping", entries);
        }
        if(value instanceof List) {
            List<Object> items = new ArrayList<>();
            ((List<?>)value).forEach(item -> items.add(dataExpression(item)));
            return Collections.singletonMap("sequence", items);
        }
        return Collections.singletonMap("scalar", value);
    }

    boolean resolve(SourceFile file, ErrorManager errors, boolean report) {
        boolean changed = false;
        Map<String, VariableAssignment> variables = new LinkedHashMap<>();
        collect(file, variables, new HashSet<>());
        for(Resources resource : file.getSettings().getResources()) {
            String value = expand(resource.getFilePath().getText(), file, variables, new HashSet<>());
            if(value != null) {
                try {
                    value = resolveFile(value, file);
                } catch(java.nio.file.InvalidPathException exception) {
                    value = null;
                }
            }
            changed |= !Objects.equals(resource.getResolvedPath(), value);
            resource.setResolvedPath(value);
            unresolved(file, resource.getFilePath(), value, errors, report);
        }
        for(Library library : file.getSettings().getLibraries()) {
            String value = expand(library.getName(), file, variables, new HashSet<>());
            if(value == null) value = inheritedLibraryPath(library, file, variables);
            value = resolveFileIdentifier(value, file);
            changed |= !Objects.equals(library.getResolvedName(), value);
            library.setResolvedName(value);
            unresolved(file, library.getDefinitionToken(), value, errors, report);
        }
        for(VariableFile variableFile : file.getSettings().getVariableFiles()) {
            String value = expand(variableFile.getName(), file, variables, new HashSet<>());
            value = resolveFileIdentifier(value, file);
            changed |= !Objects.equals(variableFile.getResolvedName(), value);
            variableFile.setResolvedName(value);
            changed |= variableFiles.load(variableFile, errors, report);
            unresolved(file, variableFile.getDefinitionToken(), value, errors, report);
        }
        return changed;
    }

    private String inheritedLibraryPath(Library library, SourceFile resource,
                                        Map<String, VariableAssignment> variables) {
        if(!resource.getTestCases().isEmpty()) return null;
        String agreed = null;
        for(SourceFile suite : resource.getProject().getSourceFiles()) {
            if(suite == null || suite.getTestCases().isEmpty()
                    || !importsResource(suite, resource, new HashSet<>())) continue;
            Map<String, Object> inputs = new HashMap<>();
            for(Token reference : ValueResolver.findVariables(Token.fromString(library.getName()))) {
                String name = normalize(reference.getText());
                if(StaticVariableLookup.find(resource, name) != null
                        || suite.getVariables().stream().noneMatch(v -> normalize(v.getVariable().getName()).equals(name))) continue;
                String value = expand(reference.getText(), suite, Map.of(), new HashSet<>());
                if(value == null) return null;
                inputs.put(name, value);
            }
            String value = expand(library.getName(), resource, variables, new HashSet<>(), inputs);
            if(value == null || agreed != null && !agreed.equals(value)) return null;
            agreed = value;
        }
        return agreed;
    }

    private static boolean importsResource(SourceFile source, SourceFile target, Set<SourceFile> visited) {
        if(!visited.add(source)) return false;
        for(Resources resource : source.getSettings().getResources()) {
            SourceFile imported = resource.getTarget().orElse(null);
            if(imported != null && (imported == target || importsResource(imported, target, visited))) return true;
        }
        return false;
    }

    private String resolveFileIdentifier(String value, SourceFile file) {
        String lower = value == null ? "" : value.toLowerCase(Locale.ROOT);
        if(value == null || !(lower.endsWith(".py") || lower.endsWith(".yaml") || lower.endsWith(".yml")
                || lower.endsWith(".json") || value.contains("/") || value.contains("\\"))) return value;
        try {
            return resolveFile(value, file);
        } catch(java.nio.file.InvalidPathException exception) {
            return null;
        }
    }

    public String runtimeLibraryPath(String path, SourceFile source) { return resolveFileIdentifier(path, source); }

    private String resolveFile(String value, SourceFile owner) {
        java.nio.file.Path path = java.nio.file.Paths.get(value);
        if(path.isAbsolute()) return path.normalize().toString();
        java.nio.file.Path local = owner.getSource().asFile().getAbsoluteFile().getParentFile().toPath().resolve(path).normalize();
        if(java.nio.file.Files.isRegularFile(local)) return local.toString();
        File projectRoot = owner.getProject().getRootFolder().asFile();
        File execution = configuration.getExecutionDirectory() == null ? projectRoot : configuration.getExecutionDirectory();
        List<File> search = new ArrayList<>(configuration.getImportSearchPaths());
        search.add(projectRoot);
        if(configuration.getLibdocDependencyPaths() != null) search.addAll(configuration.getLibdocDependencyPaths());
        for(File directory : search) {
            if(!directory.isAbsolute()) directory = new File(execution, directory.getPath());
            java.nio.file.Path candidate = directory.toPath().toAbsolutePath().resolve(path).normalize();
            if(java.nio.file.Files.isRegularFile(candidate)) return candidate.toString();
        }
        // Retain a deterministic missing-file target for the ordinary I/O diagnostic.
        return local.toString();
    }

    private void unresolved(SourceFile file, Token token, String value, ErrorManager errors, boolean report) {
        if(report && value == null) {
            errors.registerSymbolError(file.getSource(), "Cannot statically resolve import: " + token.getText(),
                    Range.fromToken(token));
        }
    }

    private void collect(SourceFile file, Map<String, VariableAssignment> variables, Set<SourceFile> seen) {
        if(!seen.add(file)) return;
        for(VariableAssignment assignment : file.getVariables()) {
            if(assignment.getVariable() instanceof ScalarVariable) {
                variables.putIfAbsent(normalize(assignment.getDefinitionToken().getText()), assignment);
            }
        }
        for(Resources resource : file.getSettings().getResources()) {
            if(resource.isPathResolved()) resource.getTarget().ifPresent(target -> collect(target, variables, seen));
        }
    }

    private static String normalize(String name) {
        if(name.startsWith("${") && name.endsWith("}")) name = name.substring(2, name.length() - 1);
        return name.replace("_", "").replace(" ", "").toLowerCase(Locale.ROOT);
    }

    private String expand(String text, SourceFile owner, Map<String, VariableAssignment> variables, Set<String> active) {
        return expand(text, owner, variables, active, Map.of());
    }

    private String expand(String text, SourceFile owner, Map<String, VariableAssignment> variables, Set<String> active,
                          Map<String, Object> imported) {
        if(text.contains("${{") && !text.contains("\\")) text = LiteralExpressions.expandInline(text);
        if(text == null) return null;
        Matcher matcher = VARIABLE.matcher(text);
        StringBuilder result = new StringBuilder();
        int offset = 0;
        while(matcher.find(offset)) {
            if(matcher.start() > 0 && text.charAt(matcher.start() - 1) == '\\') return null;
            int end = matcher.end();
            result.append(text, offset, matcher.start());
            if(end < text.length() && text.charAt(end) == '[') {
                if(!matcher.group(1).equals("$")) return null;
                String name = matcher.group(2);
                if(configuration.getImportVariables().keySet().stream().anyMatch(key -> normalize(key).equals(normalize(name)))) return null;
                StaticVariableLookup.Definition value = imported.containsKey(normalize(name))
                        ? StaticVariableLookup.Definition.data(imported.get(normalize(name))) : StaticVariableLookup.find(owner, name);
                while(value != null && end < text.length() && text.charAt(end) == '[') {
                    int close = text.indexOf(']', end + 1);
                    if(close < 0) return null;
                    String index = expand(text.substring(end + 1, close), owner, variables, active, imported);
                    if(index == null) return null;
                    value = value.item(index);
                    end = close + 1;
                }
                if(value == null || !(value.value instanceof String path)) return null;
                result.append(path);
                offset = end;
                continue;
            }
            if(matcher.start() == 0 && matcher.end() == text.length() && matcher.group(1).equals("$")) {
                StaticVariableLookup.Definition data = StaticVariableLookup.find(owner, matcher.group(2));
                boolean configured = configuration.getImportVariables().keySet().stream()
                        .anyMatch(key -> normalize(key).equals(normalize(matcher.group(2))));
                if(!configured && data != null && data.isData() && !(data.value instanceof String)) return null;
            }
            String name = matcher.group(2);
            String value = matcher.group(1).equals("%") ? environment(name)
                    : imported.containsKey(normalize(name)) ? StaticVariableLookup.Definition.data(imported.get(normalize(name))).scalarText()
                    : scalar(name, owner, variables, active);
            if(value == null) return null;
            result.append(value);
            offset = end;
        }
        String value = result.append(text.substring(offset)).toString();
        return value.contains("${") || value.contains("%{") || value.contains("@{") || value.contains("&{")
                ? null : value;
    }

    private String environment(String expression) {
        int equals = expression.indexOf('=');
        String name = equals < 0 ? expression : expression.substring(0, equals);
        String value = System.getenv(name);
        return value != null ? value : equals < 0 ? null : expression.substring(equals + 1);
    }

    private String scalar(String name, SourceFile owner, Map<String, VariableAssignment> variables, Set<String> active) {
        String key = normalize(name);
        if(!active.add(key)) return null;
        try {
            if(key.equals("curdir")) return owner.getSource().isInMemory() ? null
                    : owner.getSource().asFile().getAbsoluteFile().getParent();
            if(key.equals("execdir")) {
                File directory = configuration.getExecutionDirectory();
                if(directory == null) directory = owner.getProject().getRootFolder().asFile();
                return directory == null ? null : directory.getAbsoluteFile().toPath().normalize().toString();
            }
            if(key.equals("/")) return File.separator;
            if(key.equals("empty")) return "";
            for(Map.Entry<String, String> entry : configuration.getImportVariables().entrySet()) {
                if(normalize(entry.getKey()).equals(key)) return expand(entry.getValue(), owner, variables, active);
            }
            StaticVariableLookup.Definition found = StaticVariableLookup.find(owner, name);
            if(found != null && found.isData()) return found.scalarText();
            VariableAssignment assignment = found == null ? variables.get(key) : found.declaration;
            if(assignment == null || !(assignment.getVariable() instanceof ScalarVariable) || assignment.getValues().size() != 1) return null;
            Argument argument = assignment.getValues().get(0);
            if(!(argument.getDefinition() instanceof Literal) && !argument.isScalarVariable()) return null;
            SourceFile definitionFile = assignment.getSourceFile();
            Map<String, VariableAssignment> definitionVariables = new LinkedHashMap<>();
            collect(definitionFile, definitionVariables, new HashSet<>());
            return expand(argument.getDefinitionToken().getText(), definitionFile, definitionVariables, active);
        } finally {
            active.remove(key);
        }
    }
}
