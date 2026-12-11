package lu.uni.serval.ikora.core.model;

import java.util.*;
import java.util.regex.Pattern;
import lu.uni.serval.ikora.core.analytics.resolver.ValueResolver;

/** File declarations and data imports in Robot's first-import-wins order. No synthetic AST nodes. */
public final class StaticVariableLookup {
    private static final Pattern VARIABLE = Pattern.compile("^[$@&]\\{.*}$");
    private static final Set<String> DICT_ATTRIBUTES = Set.of("clear", "copy", "fromkeys", "get", "items", "keys",
            "move_to_end", "pop", "popitem", "setdefault", "update", "values");
    private StaticVariableLookup() {}
    public record Attributes(Map<String, String> values) {
        public Attributes { values = Map.copyOf(values); }
    }
    public static String normalize(String name) {
        return ValueResolver.getGenericVariableName(bareName(name));
    }

    private static String bareName(String name) {
        return name.length() >= 3 && name.charAt(1) == '{' && name.endsWith("}")
                && VARIABLE.matcher(name).matches() ? name.substring(2, name.length() - 1) : name;
    }

    public static Definition find(SourceFile file, String name) {
        return find(file, name, Collections.emptyMap());
    }

    public static Definition find(SourceFile file, String name, Map<Object, Map<?, ?>> writes) {
        return find(file, name, writes, Set.of());
    }

    public static Definition find(SourceFile file, String name, Map<Object, Map<?, ?>> writes, Set<Object> hidden) {
        String raw = bareName(name);
        Definition exact = declaration(file, ValueResolver.getGenericVariableName(raw));
        if(exact != null) return !hidden.isEmpty() && hidden.contains(exact.identity()) ? new Definition(null, UNKNOWN) : exact;
        // Exact declarations were checked above. Extended methods use a different evaluator.
        if(raw.endsWith(")")) return null;
        // DotDict attribute access is case-sensitive; only variable base names are normalized.
        for(int dot = raw.lastIndexOf('.'); dot > 0; dot = raw.lastIndexOf('.', dot - 1)) {
            Definition base = declaration(file, normalize(raw.substring(0, dot)));
            if(base == null) continue;
            if(!hidden.isEmpty() && hidden.contains(base.identity())) return new Definition(null, UNKNOWN);
            Object value = base.value;
            if(!base.isData()) value = writes.containsKey(base.declaration) ? writes.get(base.declaration) : base.dictionary();
            for(String part : raw.substring(dot + 1).split("\\.", -1)) {
                if(value instanceof Attributes attributes) {
                    if(!attributes.values().containsKey(part)) return new Definition(null, UNKNOWN);
                    value = attributes.values().get(part);
                    continue;
                }
                if(!isDictionaryKeyAttribute(part) || !(value instanceof Map<?, ?> map))
                    return new Definition(null, UNKNOWN);
                Map<?, ?> current = writes.getOrDefault(map, map);
                if(!current.containsKey(part)) return new Definition(null, UNKNOWN);
                value = current.get(part);
            }
            return new Definition(null, value);
        }
        return null;
    }

    public static boolean isDictionaryKeyAttribute(String name) {
        return name.matches("[A-Za-z]\\w*") && !DICT_ATTRIBUTES.contains(name);
    }

    public static Object mappingKey(Map<?, ?> map, Object key) {
        if(key == null || map.containsKey(key) || !(key instanceof Number || key instanceof Boolean)) return key;
        java.math.BigDecimal number = numericKey(key);
        if(number != null) for(Object existing : map.keySet()) {
            java.math.BigDecimal candidate = numericKey(existing);
            if(candidate != null && candidate.compareTo(number) == 0) return existing;
        }
        return key;
    }

    private static java.math.BigDecimal numericKey(Object value) {
        if(value instanceof Boolean flag) return flag ? java.math.BigDecimal.ONE : java.math.BigDecimal.ZERO;
        if(!(value instanceof Number number)) return null;
        if(value instanceof Double || value instanceof Float)
            return Double.isFinite(number.doubleValue()) ? new java.math.BigDecimal(number.doubleValue()) : null;
        return new java.math.BigDecimal(number.toString());
    }

    public static Object mappingValue(Map<?, ?> map, Object key) {
        if(key != null) return map.get(mappingKey(map, key));
        for(var entry : map.entrySet()) if(entry.getKey() == null) return entry.getValue();
        return null;
    }
    private static final Object UNKNOWN = new Object();

    private static Definition declaration(SourceFile file, String name) {
        String configured = file.getProject().getImportVariable(name);
        if(configured != null) return Definition.data(configured);
        return file.getProject().staticDeclaration(file, name, () -> find(file, name, new HashSet<>()));
    }

    private static Definition find(SourceFile file, String name, Set<SourceFile> visited) {
        if(file == null || !visited.add(file)) return null;
        for(VariableAssignment assignment : file.getVariables())
            if(normalize(assignment.getVariable().getName()).equals(name)) return new Definition(assignment, null);
        List<SourceNode> imports = new ArrayList<>();
        imports.addAll(file.getSettings().getResources());
        imports.addAll(file.getSettings().getVariableFiles());
        imports.sort(Comparator.comparingInt(node -> node instanceof Resources
                ? ((Resources)node).getFilePath().getLine() : node.getDefinitionToken().getLine()));
        for(SourceNode item : imports) {
            if(item instanceof Resources) {
                Definition value = find(((Resources)item).getTarget().orElse(null), name, visited);
                if(value != null) return value;
            } else {
                Map<String, Object> values = ((VariableFile)item).getStaticValues();
                if(values.containsKey(name)) return new Definition(null, values.get(name));
            }
        }
        return null;
    }

    public static final class Definition {
        public final VariableAssignment declaration;
        public final Object value;
        private volatile Optional<List<String>> literalItems;
        private Definition(VariableAssignment declaration, Object value) { this.declaration = declaration; this.value = value; }
        public static Definition data(Object value) { return new Definition(null, value); }
        public boolean isData() { return declaration == null; }
        public Object identity() { return isData() ? value : declaration; }
        public int listSize() {
            if(value instanceof List<?> list) return list.size();
            List<?> items = literalList();
            return items == null ? -1 : items.size();
        }

        public List<?> literalList() {
            if(value instanceof List<?> list) return list;
            var cached = literalItems;
            if(cached == null) {
                cached = isRobotList() && declaration.getValues().stream().allMatch(Definition::plainItem)
                        ? Optional.of(declaration.getValues().stream().map(Argument::getName).toList())
                        : Optional.empty();
                literalItems = cached;
            }
            return cached.orElse(null);
        }

        private boolean isRobotList() {
            return declaration != null && declaration.getVariable() instanceof ListVariable
                    && declaration.getVariable().getTokens().asList().stream().noneMatch(t -> t.getText().contains(": "));
        }

        private static boolean plainItem(Argument item) {
            return item.isLiteral() && !ValueResolver.hasVariable(item.getDefinitionToken())
                    && !item.getName().contains("\\") && !item.getName().contains("%{");
        }

        public Map<?, ?> dictionary() {
            if(value instanceof Map<?, ?> map) return map;
            if(declaration == null || !(declaration.getVariable() instanceof DictionaryVariable)
                    || declaration.getVariable().getTokens().asList().stream().anyMatch(t -> t.getText().contains(": ")))
                return null;
            Map<String, String> entries = new LinkedHashMap<>();
            for(Argument item : declaration.getValues()) {
                if(!(item.getDefinition() instanceof DictionaryEntry entry)
                        || !(entry.getKey() instanceof Literal) || !(entry.getValue() instanceof Literal))
                    return null;
                String key = entry.getKey().getDefinitionToken().getText();
                String value = entry.getValue().getDefinitionToken().getText();
                if(!plainText(key) || !plainText(value)) return null;
                entries.put(key, value);
            }
            return Collections.unmodifiableMap(entries);
        }

        private static boolean plainText(String text) {
            return !ValueResolver.hasVariable(Token.fromString(text)) && !text.contains("\\") && !text.contains("%{");
        }

        public Definition item(String key) {
            return item(key, null);
        }

        public Definition item(String key, Map<?, ?> updated) {
            return item(key, updated, null);
        }

        public Definition item(Object key, Map<?, ?> updated, List<?> updatedList) {
            Map<?, ?> map = updated == null ? dictionary() : updated;
            if(map != null) {
                if(key == null) {
                    for(var entry : map.entrySet()) if(entry.getKey() == null) return new Definition(null, entry.getValue());
                    return null;
                }
                Object matched = mappingKey(map, key);
                return map.containsKey(matched) ? new Definition(null, map.get(matched)) : null;
            }
            Object sequence = updatedList == null ? value : updatedList;
            if(key instanceof String text && (sequence instanceof List<?> || isRobotList())) {
                try {
                    int index = Integer.parseInt(text);
                    int size = sequence instanceof List<?> list ? list.size()
                            : index == 0 && isRobotList() ? declaration.getValues().size() : listSize();
                    if(index < 0) index += size;
                    if(index >= 0 && index < size) {
                        if(sequence instanceof List<?> list) return new Definition(null, list.get(index));
                        Argument item = declaration.getValues().get(index);
                        if(plainItem(item)) return new Definition(null, item.getName());
                    }
                } catch(NumberFormatException ignored) { /* Unsupported or out-of-range index. */ }
            }
            return null;
        }
        public String scalarText() {
            if(value == null) return "None";
            if(value instanceof String) return (String)value;
            if(value instanceof Boolean) return (Boolean)value ? "True" : "False";
            if(value instanceof Byte || value instanceof Short || value instanceof Integer || value instanceof Long
                    || value instanceof java.math.BigInteger) return value.toString();
            return null; // Containers, floats and tagged objects need type-aware semantics.
        }
    }
}
