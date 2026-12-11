package lu.uni.serval.ikora.core.analytics.resolver;

import lu.uni.serval.ikora.core.model.*;
import java.util.*;
import java.util.regex.*;

/** Binds known scalar values only; never executes a Robot or Python keyword. */
public final class InvocationArguments {
    private static final Pattern stringTypeDeclaration = Pattern.compile(".+: +str");
    private static final Pattern declaration = Pattern.compile("^\\$\\{([^}]+)}(?:=(.*))?$", Pattern.DOTALL);
    private static final String listReference = "\\{[^{}]+}(?:\\[(?!1:])[^\\[\\]{}:]+])*";
    private static final Pattern listExpansion = Pattern.compile("@(" + listReference + ")(\\[1:])?");
    static final int LIST_LIMIT = 64;
    private InvocationArguments() {}

    /** Robot Run Keywords: AND separates calls; without AND every cell is a call. */
    public static List<List<Argument>> splitRunKeywords(List<Argument> arguments) {
        List<List<Argument>> result = new ArrayList<>();
        if(arguments.stream().noneMatch(a -> text(a.getDefinition()).equals("AND"))) {
            arguments.forEach(a -> result.add(Collections.singletonList(a)));
            return result;
        }
        int start = 0;
        for(int i = 0; i <= arguments.size(); i++)
            if(i == arguments.size() || text(arguments.get(i).getDefinition()).equals("AND")) {
                result.add(arguments.subList(start, i));
                start = i + 1;
            }
        return result;
    }

    public static Map<String, String> bind(KeywordCall call, UserKeyword keyword) {
        return scalarBindings(bindValues(call, keyword));
    }

    public static Map<String, String> scalarBindings(Map<String, ?> values) {
        Map<String, String> scalars = new HashMap<>();
        values.forEach((key, value) -> scalars.put(key, value instanceof String ? (String) value : null));
        return scalars;
    }

    public static Map<String, Object> bindValues(KeywordCall call, UserKeyword keyword) {
        return bindValues(call, keyword, new HashMap<>());
    }

    public static Map<String, Object> bindValues(KeywordCall call, UserKeyword keyword, Map<String, List<String>> origins) {
        List<Parameter> parameters = new ArrayList<>();
        boolean namedOnly = false, typedVarargs = false;
        String kwargs = null;
        String varargs = null;
        for(Argument argument : keyword.getArguments()) {
            String variable = argument.getDefinitionToken().getText();
            if(variable.startsWith("@{")) {
                namedOnly = true;
                if(!variable.equals("@{}")) {
                    varargs = ValueResolver.getGenericVariableName("$" + variable.substring(1));
                    typedVarargs = argument.getTokens().asList().stream().anyMatch(t -> t.getText().contains(": "));
                }
                continue;
            }
            if(variable.startsWith("&{")) { kwargs = ValueResolver.getGenericVariableName("$" + variable.substring(1)); continue; }
            Matcher match = declaration.matcher(variable);
            if(!match.matches()) continue;
            String value = null;
            boolean typed = false, stringType = false;
            for(Token token : argument.getTokens()) {
                Matcher original = declaration.matcher(token.getText());
                if(original.matches()) {
                    if(original.group(2) != null) value = original.group(2);
                    typed |= original.group(1).contains(": ");
                    stringType |= stringTypeDeclaration.matcher(original.group(1)).matches();
                }
            }
            parameters.add(new Parameter(match.group(1), value, !namedOnly, typed, stringType));
        }
        Map<String, Object> values = new HashMap<>();
        Token declaration = keyword.getDefinitionToken();
        if(ValueResolver.hasVariable(declaration)) {
            String name = StaticScalarValues.expand(call, call.getDefinitionToken().getText());
            values.putAll(ValueResolver.simpleEmbeddedArguments(declaration, name));
            if(values.isEmpty() && name != null && name.indexOf('.') >= 0)
                values.putAll(ValueResolver.simpleEmbeddedArguments(declaration, Token.fromString(name).splitLibrary().getRight().getText()));
            // The parser exposes embedded parameters in the same list as cell arguments.
            parameters.removeIf(parameter -> values.containsKey(parameter.key()));
        }
        parameters.forEach(p -> values.put(p.key(), null));
        if(varargs != null) values.put(varargs, null);
        if(kwargs != null) values.put(kwargs, null);
        Map<String, Object> namedRemainder = new LinkedHashMap<>();
        Map<String, Object> unknown = new HashMap<>(values);
        Map<String, String> unresolvedArguments = new HashMap<>();
        Set<Parameter> supplied = new HashSet<>();
        boolean named = false;
        int position = 0, items = 0;
        for(Cell cell : cells(call)) {
            String raw = cell.value;
            if(cell.unknownLength) {
                if(named || varargs == null || parameters.stream().skip(position).anyMatch(p -> p.positional))
                    return unknown;
                items = -1;
                continue;
            }
            if(!cell.expanded && raw.startsWith("&{")) {
                Object value = StaticScalarValues.expandCollection(call, "$" + raw.substring(1));
                if(!(value instanceof StaticScalarValues.KnownDictionary dictionary)
                        || dictionary.values().size() > LIST_LIMIT) return unknown;
                named = true;
                for(var entry : dictionary.values().entrySet()) {
                    if(!(entry.getKey() instanceof String name)) return unknown;
                    Parameter parameter = parameters.stream().filter(p -> p.name.equals(name)).findFirst().orElse(null);
                    if(parameter == null) {
                        if(kwargs == null || namedRemainder.containsKey(name)) return unknown;
                        namedRemainder.put(name, entry.getValue());
                        continue;
                    }
                    if(!supplied.add(parameter)) return unknown;
                    values.put(parameter.key(), (!parameter.typed || parameter.stringType) && entry.getValue() instanceof String
                            ? entry.getValue() : null);
                }
                continue;
            }
            if(!cell.expanded && raw.startsWith("@{")) return unknown;
            int equal = cell.expanded ? -1 : raw.indexOf('=');
            Parameter parameter = null;
            if(equal >= 0) {
                String name = ValueResolver.getGenericVariableName(raw.substring(0, equal));
                parameter = parameters.stream().filter(p -> ValueResolver.getGenericVariableName(p.name).equals(name)).findFirst().orElse(null);
            }
            String value = raw;
            if(parameter != null) { named = true; value = raw.substring(equal + 1); }
            else if(equal >= 0 && kwargs != null) {
                named = true;
                String name = raw.substring(0, equal);
                if(namedRemainder.containsKey(name)) return unknown;
                String argument = raw.substring(equal + 1);
                Object extra = cell.scalar(call, argument);
                if(extra == null) extra = StaticScalarValues.expandCollection(call, argument);
                namedRemainder.put(name, extra);
                continue;
            }
            else {
                if(named) return unknown;
                while(position < parameters.size() && !parameters.get(position).positional) position++;
                if(position >= parameters.size()) {
                    if(varargs != null) {
                        if(items >= 0 && items < LIST_LIMIT)
                            values.put(varargs + "[" + items++ + "]", typedVarargs ? null : cell.scalar(call, raw));
                        else items = -1;
                        continue;
                    }
                    return unknown;
                }
                parameter = parameters.get(position++);
            }
            if(!supplied.add(parameter)) return unknown;
            Object binding = parameter.typed && !parameter.stringType ? null
                    : cell.expanded ? cell.value : StaticScalarValues.invocationScalar(call, value);
            if(parameter.stringType && binding instanceof Boolean flag) binding = flag ? "True" : "False";
            if(parameter.stringType && binding instanceof Number) binding = binding.toString();
            if(binding == null && !parameter.typed && !cell.expanded)
                binding = StaticScalarValues.expandCollection(call, value);
            values.put(parameter.key(), binding);
            if(binding == null && !cell.expanded && ValueResolver.hasVariable(Token.fromString(value)))
                unresolvedArguments.put(parameter.key(), value);
        }
        if(varargs != null && items >= 0) values.put(varargs + "[]", Integer.toString(items));
        if(kwargs != null) values.put(kwargs, StaticScalarValues.KnownDictionary.fresh(namedRemainder));
        for(Parameter parameter : parameters) if(!supplied.contains(parameter)) {
            if(parameter.defaultValue == null) return unknown;
            Object value = parameter.typed && !parameter.stringType ? null
                    : StaticScalarValues.expandDefault(call, keyword, parameter.defaultValue, values);
            values.put(parameter.key(), parameter.stringType && !(value instanceof String) ? null : value);
        }
        unresolvedArguments.forEach((name, value) -> {
            List<String> chain = StaticScalarValues.argumentOrigins(call, value);
            if(!chain.isEmpty()) origins.put(name, chain);
        });
        return values;
    }

    /** Bind the string arguments consumed by a proven Python import effect. */
    public static Map<String, String> bindPythonImport(KeywordCall call, List<String> parameters, Set<String> namedOnly) {
        Map<String, String> values = new LinkedHashMap<>();
        int position = 0;
        boolean named = false;
        for(Cell cell : cells(call)) {
            if(cell.unknownLength) return null;
            String raw = cell.value;
            if(!cell.expanded && raw.startsWith("&{")) {
                Object value = StaticScalarValues.expandCollection(call, "$" + raw.substring(1));
                if(!(value instanceof StaticScalarValues.KnownDictionary dictionary)) return null;
                for(var entry : dictionary.values().entrySet()) {
                    if(!(entry.getKey() instanceof String name) || !(entry.getValue() instanceof String text)
                            || !parameters.contains(name) || values.putIfAbsent(name, text) != null) return null;
                }
                named = true;
                continue;
            }
            int equals = cell.expanded ? -1 : raw.indexOf('=');
            String name = equals > 0 ? raw.substring(0, equals) : "";
            String input = raw;
            if(parameters.contains(name)) {
                named = true;
                input = raw.substring(equals + 1);
            } else {
                if(named || position >= parameters.size()) return null;
                name = parameters.get(position++);
                if(namedOnly.contains(name)) return null;
            }
            Object value = cell.expanded ? cell.value : StaticScalarValues.invocationScalar(call, input);
            if(!(value instanceof String string) || values.putIfAbsent(name, string) != null) return null;
        }
        return values;
    }

    private static List<Cell> cells(KeywordCall call) {
        List<Cell> cells = new ArrayList<>();
        for(Argument argument : call.getArgumentList()) {
            String raw = text(argument.getDefinition());
            Matcher expansion = listExpansion.matcher(raw);
            if(!expansion.matches()) {
                cells.add(new Cell(raw, false, false));
                continue;
            }
            int start = expansion.group(2) == null ? 0 : 1;
            List<String> items = StaticScalarValues.expandList(call, "$" + expansion.group(1), start);
            if(items != null) for(String item : items) cells.add(new Cell(item, true, false));
            else {
                String first = StaticScalarValues.expand(call, "$" + expansion.group(1) + "[" + start + "]");
                if(first != null) cells.add(new Cell(first, true, false));
                cells.add(new Cell(null, true, true));
            }
        }
        return cells;
    }

    private record Cell(String value, boolean expanded, boolean unknownLength) {
        String scalar(KeywordCall call, String raw) {
            return expanded ? value : CallResolver.expandInvocationValue(call, raw);
        }
    }

    static String firstListItem(String list) {
        return list.matches("@" + listReference) ? "$" + list.substring(1) + "[0]" : null;
    }

    public static String text(SourceNode node) {
        if(node instanceof DictionaryEntry)
            return text(((DictionaryEntry) node).getKey()) + "=" + text(((DictionaryEntry) node).getValue());
        return node.getDefinitionToken().getText();
    }

    private static final class Parameter {
        final String name, defaultValue;
        final boolean positional, typed, stringType;
        Parameter(String name, String defaultValue, boolean positional, boolean typed, boolean stringType) {
            this.name = name; this.defaultValue = defaultValue; this.positional = positional; this.typed = typed;
            this.stringType = stringType;
        }
        String key() { return ValueResolver.getGenericVariableName("${" + name + "}"); }
    }
}
