package lu.uni.serval.ikora.core.analytics.resolver;

import java.util.*;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.nio.charset.StandardCharsets;
import java.math.BigDecimal;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.text.Normalizer;
import java.time.LocalDateTime;

/** A bounded interpreter for literals and known Robot values, with no Python execution. */
public final class LiteralExpressions {
    static final Set<String> MODULES = Set.of("pathlib", "re", "collections", "operator", "unicodedata", "json",
            "base64", "html", "shlex", "ast", "string", "itertools", "random", "datetime", "hashlib", "decimal",
            "fractions", "functools", "dataclasses", "csv", "io", "enum", "statistics", "types", "urllib.parse", "codecs");
    private static final int MAX_LENGTH = 2048;
    private static final int MAX_NESTING = 16;
    private static final Pattern TEMPLATE_FIELD = Pattern.compile("\\$(?:\\$|([a-zA-Z_]\\w*)|\\{([a-zA-Z_]\\w*)})");
    private static final Set<String> PYTHON_KEYWORDS = Set.of(
            "False", "None", "True", "and", "as", "assert", "async", "await", "break", "class", "continue",
            "def", "del", "elif", "else", "except", "finally", "for", "from", "global", "if", "import", "in",
            "is", "lambda", "nonlocal", "not", "or", "pass", "raise", "return", "try", "while", "with", "yield");
    private static final Pattern TOKEN = Pattern.compile(
            "\\s*(?:(?<string>r'(?:[^'\\\\\\r\\n]|\\\\[1-9])*'|r\"(?:[^\"\\\\\\r\\n]|\\\\[1-9])*\"|'[^'\\\\\\r\\n]*'|\"[^\"\\\\\\r\\n]*\")|(?<integer>[0-9]{1,18})|(?<name>\\$?[A-Za-z_]\\w*)|(?<symbol>\\*\\*|//|==|!=|<<|>>|<=|>=|[<>]|[*%=+|\\-\\[\\](){},.:]))");

    private static final Set<String> CONDITION_TOKENS = Set.of("True", "False", "and", "or", "not", "in", "len", "abs",
            "startswith", "lower", "upper", "strip", ".", "+", "-", "*", "**", "%", "//", "<<", ">>",
            "==", "!=", "<", ">", "<=", ">=", "(", ")", "[", "]", "{", "}", ":", ",");
    private static final Set<String> COMPARISONS = Set.of("==", "!=", "<", ">", "<=", ">=", "in", "not");
    private static final Pattern DECIMAL_INTEGER = Pattern.compile("0|[1-9][0-9]{0,17}");

    private LiteralExpressions() {}

    /** Evaluate only side-effect-free conditions with primitive Robot bindings. */
    static Boolean condition(String text, Function<String, Object> variables) {
        if(text == null || text.length() > MAX_LENGTH) return null;
        try {
            Parser parser = new Parser(text.strip(), variables);
            parser.conditionOnly = true;
            Object value = parser.expression(0);
            return parser.peek().isEmpty() ? Parser.truth(value) : null;
        } catch(IllegalArgumentException | ArithmeticException | IndexOutOfBoundsException invalid) {
            return null;
        }
    }

    record Slice(Long start, Long stop, long step) {
        Object apply(Object value) {
            if(step == 0) throw new IllegalArgumentException();
            if(value instanceof List<?> list) {
                List<Object> result = new ArrayList<>();
                forEachIndex(list.size(), index -> result.add(list.get(index)));
                return result;
            }
            if(value instanceof String text && text.length() <= MAX_LENGTH) {
                int[] points = text.codePoints().toArray();
                StringBuilder result = new StringBuilder();
                forEachIndex(points.length, index -> result.appendCodePoint(points[index]));
                return result.toString();
            }
            throw new IllegalArgumentException();
        }

        private void forEachIndex(int length, java.util.function.IntConsumer consumer) {
            long low = step > 0 ? 0 : -1;
            long high = step > 0 ? length : length - 1L;
            long stride = Math.max(-length - 1L, Math.min(length + 1L, step));
            long end = bound(stop, step > 0 ? high : low, length, low, high);
            for(long index = bound(start, step > 0 ? low : high, length, low, high);
                step > 0 ? index < end : index > end; index += stride) {
                consumer.accept((int) index);
            }
        }

        private static long bound(Long value, long fallback, int length, long low, long high) {
            if(value == null) return fallback;
            return Math.min(high, Math.max(low, value < 0 ? length + value : value));
        }
    }

    public static Object evaluate(String text) {
        return evaluate(text, name -> null);
    }

    static Object evaluate(String text, Function<String, Object> variables) {
        return evaluate(text, variables, null);
    }

    static Object evaluate(String text, Function<String, Object> variables, String module) {
        if(text == null || text.length() > MAX_LENGTH || text.contains("\u0024{") || text.contains("%{")
                || text.contains("@{") || text.contains("&{")) return null;
        try {
            var parser = new Parser(text.strip(), variables, module);
            Object value = parser.expression(0);
            return parser.peek().isEmpty() && (value instanceof String || value instanceof Long || value instanceof Boolean
                    || value instanceof List<?> || value instanceof Map<?, ?> || value instanceof ModeledText.Bytes
                    || value instanceof ModeledText.Regex) ? value : null;
        } catch(IllegalArgumentException | ArithmeticException | IndexOutOfBoundsException invalid) {
            return null;
        }
    }

    public static String expandInline(String text) {
        return expandInline(text, LiteralExpressions::evaluate);
    }

    static String expandInline(String text, Function<String, Object> evaluator) {
        StringBuilder result = new StringBuilder();
        int offset = 0;
        for(int start; (start = text.indexOf("\u0024{{", offset)) >= 0;) {
            char quote = 0;
            int braces = 0, end = start + 3;
            for(; end < text.length(); end++) {
                char current = text.charAt(end);
                if(quote != 0) {
                    if(current == '\\') end++;
                    else if(current == quote) quote = 0;
                } else if(current == '\'' || current == '"') quote = current;
                else if(current == '{') braces++;
                else if(current == '}' && braces-- == 0) break;
            }
            if(end + 1 >= text.length() || text.charAt(end + 1) != '}') return null;
            Object value = evaluator.apply(text.substring(start + 3, end));
            if(!(value instanceof String string)) return null;
            result.append(text, offset, start).append(string);
            offset = end + 2;
        }
        return result.append(text.substring(offset)).toString();
    }

    private static final class Parser {
        private final String input;
        private final Matcher matcher;
        private final Function<String, Object> variables;
        private final String module;
        private int[] remaining = { InvocationArguments.LIST_LIMIT * 4 };
        private Map<String, Object> locals = Map.of();
        private int offset;
        private int lookaheadOffset = -1;
        private int lookaheadEnd;
        private String lookahead;
        private boolean conditionOnly;
        Parser(String input) { this(input, name -> null); }
        Parser(String input, Function<String, Object> variables) { this(input, variables, null); }
        Parser(String input, Function<String, Object> variables, String module) {
            this.input = input;
            this.matcher = TOKEN.matcher(input);
            this.variables = variables;
            this.module = module;
        }

        String peek() {
            if(offset == input.length()) return "";
            if(lookaheadOffset != offset) {
                if(!matcher.region(offset, input.length()).lookingAt()) throw new IllegalArgumentException();
                lookahead = checkedToken(matcher);
                lookaheadEnd = matcher.end();
                lookaheadOffset = offset;
            }
            return lookahead;
        }

        String take() {
            String token = peek();
            if(token.isEmpty()) throw new IllegalArgumentException();
            offset = lookaheadEnd;
            return token;
        }

        private String checkedToken(java.util.regex.Matcher match) {
            String token = match.group().strip();
            if(conditionOnly && !CONDITION_TOKENS.contains(token) && !token.startsWith("$")
                    && match.group("string") == null
                    && (match.group("integer") == null || token.length() > 1 && token.startsWith("0")))
                throw new IllegalArgumentException();
            return token;
        }

        boolean accept(String value) {
            if(!peek().equals(value)) return false;
            take();
            return true;
        }
        void require(String value) {
            if(!accept(value)) throw new IllegalArgumentException();
        }

        Object expression(int level) {
            if(level >= MAX_NESTING) throw new IllegalArgumentException();
            Object value = conjunction(level);
            while(accept("or")) {
                Object other = conjunction(level);
                if(!truth(value)) value = other;
            }
            if(accept("if")) {
                Object condition = conjunction(level + 1);
                require("else");
                Object fallback = expression(level + 1);
                return truth(condition) ? value : fallback;
            }
            return value;
        }

        Object conjunction(int level) {
            Object value = conditionOnly ? predicate(level) : union(level);
            while(accept("and")) {
                Object other = conditionOnly ? predicate(level) : union(level);
                if(truth(value)) value = other;
            }
            return value;
        }

        private Object predicate(int level) {
            if(level >= MAX_NESTING) throw new IllegalArgumentException();
            if(accept("not")) return !truth(predicate(level + 1));
            Object left = shifts(level);
            if(!COMPARISONS.contains(peek())) return left;
            boolean matches = true;
            while(COMPARISONS.contains(peek())) {
                String operator = take();
                if(operator.equals("not")) require("in");
                Object right = shifts(level);
                matches &= compare(left, operator, right);
                left = right;
            }
            return matches;
        }

        private Object shifts(int level) {
            Object value = sum(level);
            while(peek().equals("<<") || peek().equals(">>")) {
                String operator = take();
                if(!(value instanceof Long left) || !(sum(level) instanceof Long right) || right < 0 || right >= 63)
                    throw new IllegalArgumentException();
                value = operator.equals("<<") ? Math.multiplyExact(left, 1L << right) : left >> right;
            }
            return value;
        }

        private static boolean compare(Object left, String operator, Object right) {
            if(operator.equals("in") || operator.equals("not")) {
                Collection<?> values = right instanceof Map<?, ?> map ? map.keySet() : right instanceof List<?> list ? list : null;
                if(!primitive(left) || values == null || !values.stream().allMatch(Parser::primitive))
                    throw new IllegalArgumentException();
                Object target = integerBoolean(left);
                return values.stream().map(Parser::integerBoolean).anyMatch(target::equals) == operator.equals("in");
            }
            if(!primitive(left) || !primitive(right)) throw new IllegalArgumentException();
            left = integerBoolean(left);
            right = integerBoolean(right);
            if(operator.equals("==") || operator.equals("!="))
                return left.equals(right) == operator.equals("==");
            if(!(left instanceof Long first) || !(right instanceof Long second)) throw new IllegalArgumentException();
            return switch(operator) {
                case "<" -> first < second;
                case ">" -> first > second;
                case "<=" -> first <= second;
                case ">=" -> first >= second;
                default -> throw new IllegalArgumentException();
            };
        }

        Object union(int level) {
            Object value = sum(level);
            while(accept("|")) {
                Object other = sum(level);
                if(!(value instanceof Map<?, ?> left) || !(other instanceof Map<?, ?> right)) throw new IllegalArgumentException();
                Map<Object, Object> merged = new LinkedHashMap<>(left);
                merged.putAll(right);
                if(merged.size() > InvocationArguments.LIST_LIMIT) throw new IllegalArgumentException();
                value = merged;
            }
            return value;
        }

        private static boolean truth(Object value) {
            if(value instanceof Boolean flag) return flag;
            if(value instanceof String text) return !text.isEmpty();
            if(value instanceof Long number) return number != 0;
            throw new IllegalArgumentException();
        }

        Object sum(int level) {
            Object value = product(level);
            while(peek().equals("+") || peek().equals("-")) {
                String op = take();
                Object other = product(level);
                if(op.equals("+") && value instanceof String a && other instanceof String b) value = bounded(a + b);
                else if(value instanceof Long a && other instanceof Long b) value = op.equals("+")
                        ? Math.addExact(a, b) : Math.subtractExact(a, b);
                else throw new IllegalArgumentException();
            }
            return value;
        }

        Object product(int level) {
            Object value = factor(level);
            while(peek().equals("//") || peek().equals("%") || peek().equals("*")) {
                String operator = take();
                if(operator.equals("%") && !conditionOnly) {
                    if(!(value instanceof String template)) throw new IllegalArgumentException();
                    require("(");
                    List<Object> values = arguments(")", level);
                    String[] parts = template.split("%s", -1);
                    if(parts.length != values.size() + 1 || String.join("", parts).contains("%")) throw new IllegalArgumentException();
                    StringBuilder result = new StringBuilder(parts[0]);
                    for(int i = 0; i < values.size(); i++) result.append(ascii(values.get(i))).append(parts[i + 1]);
                    value = bounded(result.toString());
                    continue;
                }
                Object other = factor(level);
                if(!(value instanceof Long left) || !(other instanceof Long right)) throw new IllegalArgumentException();
                if(operator.equals("*")) value = Math.multiplyExact(left, right);
                else if(operator.equals("%")) value = Math.floorMod(left, right);
                else {
                    if(left == Long.MIN_VALUE && right == -1) throw new IllegalArgumentException();
                    value = Math.floorDiv(left, right);
                }
            }
            return value;
        }

        private Object factor(int level) {
            if(!conditionOnly) return term(level);
            if(level >= MAX_NESTING) throw new IllegalArgumentException();
            String operator = peek();
            if(operator.equals("+") || operator.equals("-")) {
                take();
                if(!(factor(level + 1) instanceof Long number)) throw new IllegalArgumentException();
                return operator.equals("-") ? Math.negateExact(number) : number;
            }
            Object base = term(level);
            if(!accept("**")) return base;
            if(!(base instanceof Long number) || !(factor(level + 1) instanceof Long exponent) || exponent < 0)
                throw new IllegalArgumentException();
            // Checked squaring bounds the result and scales logarithmically with the exponent.
            long result = 1, power = number;
            for(long remaining = exponent; remaining != 0; remaining >>>= 1) {
                if((remaining & 1) != 0) result = Math.multiplyExact(result, power);
                if(remaining > 1) power = Math.multiplyExact(power, power);
            }
            return result;
        }

        Object term(int level) {
            Object value = atom(level);
            while(true) {
                if(accept("[")) {
                    boolean defaultStart = peek().equals(":") || accept("None");
                    Object key = defaultStart ? null : expression(level + 1);
                    if(accept(":")) {
                        Long stop = peek().equals(":") || peek().equals("]") ? null : sliceBound(level);
                        Long step = accept(":") && !peek().equals("]") ? sliceBound(level) : null;
                        require("]");
                        value = new Slice(defaultStart ? null : sliceInteger(key), stop, step == null ? 1 : step).apply(value);
                        continue;
                    }
                    require("]");
                    if(key instanceof Slice slice) value = slice.apply(value);
                    else value = subscript(value, key);
                } else if(accept(".")) {
                    String method = take();
                    if(value instanceof PosixPath path && method.equals("name")) {
                        value = path.name;
                        continue;
                    }
                    if(value instanceof Fields fields && !peek().equals("(")) {
                        value = fields.values.get(method);
                        if(value == null) throw new IllegalArgumentException();
                        continue;
                    }
                    require("(");
                    List<Object> args = arguments(")", level, false,
                            method.equals("SimpleNamespace") || method.equals("format") || value instanceof Template && method.equals("substitute"));
                    value = value instanceof ModuleReference reference ? qualified(reference.name, method, args)
                            : method(value, method, args);
                } else if(accept("(")) {
                    List<Object> args = arguments(")", level);
                    if(value instanceof Lambda lambda) value = lambda.invoke(args);
                    else if(value instanceof AttrGetter getter && args.size() == 1 && args.get(0) instanceof Fields fields)
                        value = fields.values.get(getter.name);
                    else if(value instanceof ItemGetter getter && args.size() == 1) value = subscript(args.get(0), getter.key);
                    else if(value instanceof BoundMethod method && args.isEmpty()) value = method(method.receiver, method.name, args);
                    else if(value instanceof MethodCaller caller && args.size() == 1 && args.get(0) instanceof String text)
                        value = method(text, caller.name, caller.arguments);
                    else if(value instanceof PartialMethod partial) {
                        List<Object> bindings = new ArrayList<>(partial.arguments);
                        bindings.addAll(args);
                        if(bindings.isEmpty() || bindings.size() > InvocationArguments.LIST_LIMIT
                                || !(bindings.get(0) instanceof String receiver)) throw new IllegalArgumentException();
                        value = method(receiver, partial.name, bindings.subList(1, bindings.size()));
                    }
                    else if(value instanceof DataClass type) value = type.newInstance(args);
                    else throw new IllegalArgumentException();
                } else return value;
            }
        }

        private static Object subscript(Object value, Object key) {
            if(value instanceof List<?> items && key instanceof Long index) {
                int position = Math.toIntExact(index);
                return items.get(position < 0 ? items.size() + position : position);
            }
            if(key != null && value instanceof Map<?, ?> map && map.containsKey(key)) return map.get(key);
            throw new IllegalArgumentException();
        }

        private Long sliceBound(int level) {
            return accept("None") ? null : sliceInteger(expression(level + 1));
        }

        private static Long sliceInteger(Object value) {
            if(value instanceof Long number) return number;
            throw new IllegalArgumentException();
        }

        Object atom(int level) {
            if(accept("[")) {
                int start = offset;
                if(accept("]")) return List.of();
                List<?> projected = projection("]", level);
                if(projected != null) return projected;
                // A comprehension's first expression is parsed with the loop binding.
                if(peek().matches("[A-Za-z_]\\w*")) {
                    String name = take();
                    if(accept("for")) {
                        List<?> result = comprehension(name, level);
                        require("]");
                        return result;
                    }
                    if(accept(".")) {
                        String method = take();
                        if(accept("(") && accept(")") && accept("for")) {
                            if(!validIdentifier(name)) throw new IllegalArgumentException();
                            require(name);
                            require("in");
                            Object values = expression(level + 1);
                            require("]");
                            if(!(values instanceof List<?> list)) throw new IllegalArgumentException();
                            return list.stream().map(value -> method(value, method, List.of())).toList();
                        }
                    }
                }
                offset = start;
                List<Object> values = new ArrayList<>();
                while(!accept("]")) {
                    boolean unpack = accept("*");
                    Object item = expression(level + 1);
                    if(unpack) {
                        if(!(item instanceof List<?> list)) throw new IllegalArgumentException();
                        values.addAll(list);
                    } else values.add(item);
                    if(values.size() > InvocationArguments.LIST_LIMIT) throw new IllegalArgumentException();
                    if(!accept(",")) { require("]"); break; }
                }
                return values;
            }
            if(accept("(")) {
                if(accept("lambda")) {
                    Lambda function = lambda(level);
                    require(")");
                    return function;
                }
                if(accept(")")) return List.of();
                Object first = expression(level + 1);
                if(accept(")")) return first;
                require(",");
                List<Object> tuple = new ArrayList<>();
                tuple.add(first);
                tuple.addAll(arguments(")", level));
                return tuple;
            }
            if(accept("{")) {
                if(conditionOnly) {
                    Map<Object, Object> values = new LinkedHashMap<>();
                    while(!accept("}")) {
                        Object key = expression(level + 1);
                        if(!primitive(key) || values.size() >= InvocationArguments.LIST_LIMIT) throw new IllegalArgumentException();
                        require(":");
                        values.put(integerBoolean(key), expression(level + 1));
                        if(!accept(",")) { require("}"); break; }
                    }
                    return values;
                }
                Map<String, Object> values = new FreshDictionary(remaining);
                int start = offset;
                if(peek().matches("[A-Za-z_]\\w*")) {
                    String key = take();
                    if(accept(":") && peek().matches("[A-Za-z_]\\w*")) {
                        String value = take();
                        if(accept("for")) {
                            if(key.equals(value) || !validIdentifier(key) || !validIdentifier(value))
                                throw new IllegalArgumentException();
                            require(key);
                            require(",");
                            require(value);
                            require("in");
                            Object inputValues = expression(level + 1);
                            require("}");
                            if(!(inputValues instanceof List<?> rows)) throw new IllegalArgumentException();
                            for(Object row : rows) {
                                if(!(row instanceof List<?> pair) || pair.size() != 2 || !(pair.get(0) instanceof String text))
                                    throw new IllegalArgumentException();
                                values.put(text, pair.get(1));
                            }
                            return values;
                        }
                    }
                }
                offset = start;
                while(!accept("}")) {
                    Object key = expression(level + 1);
                    require(":");
                    if(!(key instanceof String string)) throw new IllegalArgumentException();
                    values.put(string, expression(level + 1));
                    if(!accept(",")) { require("}"); break; }
                }
                return values;
            }
            boolean negative = accept("-");
            String token = take();
            if(DECIMAL_INTEGER.matcher(token).matches()) return Long.parseLong(negative ? "-" + token : token);
            if(negative) throw new IllegalArgumentException();
            if(token.startsWith("$")) {
                Object value = variables.apply(token.substring(1));
                if(value instanceof String text) return bounded(text);
                if(value instanceof List<?> list && list.size() > InvocationArguments.LIST_LIMIT
                        || value instanceof Map<?, ?> map && map.size() > InvocationArguments.LIST_LIMIT) throw new IllegalArgumentException();
                if(value != null) return pythonScalar(value);
                throw new IllegalArgumentException();
            }
            if(token.startsWith("'") || token.startsWith("\"")) return token.substring(1, token.length() - 1);
            if(token.equals("True") || token.equals("False")) return token.equals("True");
            if(locals.containsKey(token)) return pythonScalar(locals.get(token));
            if(token.startsWith("r'") || token.startsWith("r\"")) return token.substring(2, token.length() - 1);
            if(token.equals("b") && (peek().startsWith("'") || peek().startsWith("\""))) {
                String literal = take();
                return new ModeledText.Bytes(ascii(literal.substring(1, literal.length() - 1)).getBytes(StandardCharsets.US_ASCII));
            }
            if(token.equals("lambda")) return lambda(level);
            if(token.equals("f") && (peek().startsWith("'") || peek().startsWith("\""))) {
                String literal = take();
                return formatLiteral(literal.substring(1, literal.length() - 1), level);
            }
            if(Set.of("int", "str", "bool", "len", "chr").contains(token) && !peek().equals("(") && !peek().equals("."))
                return new Builtin(token);
            if(token.equals("slice")) {
                require("(");
                Long first = sliceBound(level);
                if(accept(")")) return new Slice(null, first, 1);
                require(",");
                Long stop = sliceBound(level);
                Long step = accept(",") ? sliceBound(level) : null;
                require(")");
                return new Slice(first, stop, step == null ? 1 : step);
            }
            if(accept(".")) {
                String function = take();
                if(token.equals("str") && !peek().equals("(") && validIdentifier(function)) return new StringMethod(function);
                require("(");
                if(!token.equals("str") && module != null && !module.equals(token)) throw new IllegalArgumentException();
                return qualified(token, function, arguments(")", level, false, function.equals("SimpleNamespace")));
            }
            require("(");
            if(token.equals("filter") && accept("None")) {
                require(",");
                Object source = expression(level + 1);
                accept(",");
                require(")");
                return new Items(iterableItems(source).stream().filter(Parser::truth).toList());
            }
            List<Object> args = arguments(")", level, token.equals("sorted") || token.equals("max"), token.equals("__import__"));
            if(token.equals("__import__") && args.size() == 2 && "urllib.parse".equals(args.get(0))
                    && args.get(1) instanceof NamedValue field && field.name.equals("fromlist")
                    && field.value instanceof List<?> names && !names.isEmpty()
                    && names.stream().allMatch(n -> n instanceof String name && (name.isEmpty() || validIdentifier(name)))
                    && (module == null || module.equals("urllib.parse")))
                return new ModuleReference("urllib.parse");
            if(args.size() == 2) return binaryBuiltin(token, args.get(0), args.get(1));
            if(args.size() != 1) throw new IllegalArgumentException();
            Object arg = args.get(0);
            if(token.equals("abs") && arg instanceof Long number) return Math.absExact(number);
            if(token.equals("__import__") && arg instanceof String imported
                    && MODULES.contains(imported) && !imported.contains(".")
                    && (module == null || module.equals(imported))) return new ModuleReference(imported);
            if(token.equals("len")) {
                if(arg instanceof List<?> list) return (long)list.size();
                if(arg instanceof Map<?, ?> map) return (long)map.size();
                if(arg instanceof String text) return (long)text.codePointCount(0, text.length());
                throw new IllegalArgumentException();
            }
            if(token.equals("chr") && arg instanceof Long codePoint) return character(codePoint);
            if(token.equals("str") && (arg instanceof String || arg instanceof Long)) return arg.toString();
            if(token.equals("int") && arg instanceof Long) return arg;
            if(token.equals("int") && arg instanceof IntegerConvertible numeric) return numeric.value;
            if(token.equals("int") && arg instanceof String string && string.matches("[+-]?[0-9]{1,18}")) return Long.parseLong(string);
            if(arg instanceof Items items) return switch(token) {
                case "next" -> items.values.get(0);
                case "list", "tuple" -> items.values;
                case "iter" -> items;
                case "dict" -> dictionary(items.values);
                default -> throw new IllegalArgumentException();
            };
            if(arg instanceof String && Set.of("list", "tuple", "iter", "reversed").contains(token))
                arg = iterableItems(arg);
            if(!(arg instanceof List<?> list)) throw new IllegalArgumentException();
            return switch(token) {
                case "bytes" -> {
                    byte[] bytes = new byte[list.size()];
                    for(int i = 0; i < bytes.length; i++) {
                        if(!(pythonScalar(list.get(i)) instanceof Long octet) || octet < 0 || octet > 255) throw new IllegalArgumentException();
                        bytes[i] = octet.byteValue();
                    }
                    yield new ModeledText.Bytes(bytes);
                }
                case "list", "tuple" -> list;
                case "iter" -> new Items(list);
                case "reversed" -> { List<Object> copy = new ArrayList<>(list); Collections.reverse(copy); yield new Items(copy); }
                case "sorted", "min" -> {
                    List<String> sorted = list.stream().map(Parser::ascii).sorted().toList();
                    yield token.equals("min") ? sorted.get(0) : sorted;
                }
                default -> throw new IllegalArgumentException();
            };
        }

        private Lambda lambda(int level) {
            List<String> parameters = new ArrayList<>();
            do {
                String name = identifier();
                if(parameters.contains(name)) throw new IllegalArgumentException();
                parameters.add(name);
            } while(accept(","));
            require(":");
            int start = offset;
            scanTo(Set.of(",", ")"));
            requireNoRobotBindings(start);
            return new Lambda(parameters, input.substring(start, offset).strip(), level, module, remaining);
        }

        private void scanTo(Set<String> ends) {
            int depth = 0;
            for(String token; !(token = peek()).isEmpty();) {
                if(depth == 0 && ends.contains(token)) return;
                if(Set.of("[", "{", "(").contains(token)) depth++;
                if(Set.of("]", "}", ")").contains(token) && --depth < 0) throw new IllegalArgumentException();
                take();
            }
        }

        private List<?> projection(String end, int level) {
            if(!input.contains("for")) return null;
            int start = offset;
            scanTo(Set.of("for", ",", end));
            int projectionEnd = offset;
            if(!accept("for")) { offset = start; return null; }
            String body = input.substring(start, projectionEnd).strip();
            if(body.matches("[A-Za-z_]\\w*")) { offset = start; return null; }
            String binding = identifier();
            require("in");
            Object inputValues = union(level + 1);
            if(!(inputValues instanceof List<?> rows) || rows.size() > InvocationArguments.LIST_LIMIT)
                throw new IllegalArgumentException();
            String condition = null;
            if(accept("if")) {
                int conditionStart = offset;
                scanTo(Set.of(end));
                condition = input.substring(conditionStart, offset).strip();
            }
            require(end);
            if(body.contains("$") || condition != null && condition.contains("$")) throw new IllegalArgumentException();
            List<Object> result = new ArrayList<>();
            for(Object row : rows) {
                if(--remaining[0] < 0) throw new IllegalArgumentException();
                Map<String, Object> bindings = Collections.singletonMap(binding, row);
                if(condition == null || truth(scoped(condition, bindings, level, module, remaining)))
                    result.add(scoped(body, bindings, level, module, remaining));
            }
            return result;
        }

        private static Object scoped(String body, Map<String, Object> bindings, int level, String module, int[] remaining) {
            Parser parser = new Parser(body, name -> null, module);
            parser.locals = bindings;
            parser.remaining = remaining;
            if(body.contains("if")) {
                if(level >= MAX_NESTING) throw new IllegalArgumentException();
                parser.scanTo(Set.of("if"));
                int trueEnd = parser.offset;
                if(parser.accept("if")) {
                    int conditionStart = parser.offset;
                    parser.scanTo(Set.of("else"));
                    int conditionEnd = parser.offset;
                    parser.require("else");
                    // Evaluate only the chosen arm. An unused arm may even
                    // refer to the same mutable literal as the chosen arm.
                    boolean condition = truth(scoped(body.substring(conditionStart, conditionEnd).strip(),
                            bindings, level + 1, module, remaining));
                    String chosen = condition ? body.substring(0, trueEnd) : body.substring(parser.offset);
                    return scoped(chosen.strip(), bindings, level + 1, module, remaining);
                }
                parser.offset = 0;
            }
            Object value = parser.union(level + 1);
            if(parser.accept("==")) {
                Object other = parser.union(level + 1);
                if(!primitive(value) || !primitive(other)) throw new IllegalArgumentException();
                value = Objects.equals(integerBoolean(value), integerBoolean(other));
            }
            if(!parser.peek().isEmpty()) throw new IllegalArgumentException();
            return value;
        }

        private static boolean primitive(Object value) {
            return value instanceof Long || value instanceof Boolean || value instanceof String;
        }

        private static Object pythonScalar(Object value) {
            if(value instanceof Byte || value instanceof Short || value instanceof Integer) return ((Number)value).longValue();
            return value;
        }

        private static Object integerBoolean(Object value) {
            return value instanceof Boolean flag ? (flag ? 1L : 0L) : value;
        }

        private List<?> comprehension(String projection, int level) {
            String first = identifier();
            String item = accept(",") ? identifier() : first;
            require("in");
            if(!first.equals(item)) {
                if(!projection.equals(item)) throw new IllegalArgumentException();
                require("enumerate");
                require("(");
                Object iterable = union(level + 1);
                require(")");
                require("if");
                require(first);
                require("==");
                int condition = offset;
                Object index = union(level + 1);
                requireNoRobotBindings(condition);
                if(!(iterable instanceof List<?> list) || !(index instanceof Long position)) throw new IllegalArgumentException();
                return position >= 0 && position < list.size() ? List.of(list.get(position.intValue())) : List.of();
            }
            Object iterable = union(level + 1);
            if(iterable instanceof String text) iterable = iterableItems(text);
            if(!(iterable instanceof List<?> list)) throw new IllegalArgumentException();
            if(accept("for")) {
                require(projection);
                require("in");
                require(item);
                List<Object> flattened = new ArrayList<>();
                for(Object row : list) {
                    if(!(row instanceof List<?> values) || flattened.size() + values.size() > InvocationArguments.LIST_LIMIT
                            || (remaining[0] -= values.size() + 1) < 0) throw new IllegalArgumentException();
                    flattened.addAll(values);
                }
                return flattened;
            }
            if(!projection.equals(item)) throw new IllegalArgumentException();
            if(!accept("if")) return list;
            require(item);
            if(peek().equals("]") || peek().equals(")"))
                return list.stream().map(Parser::pythonScalar).filter(Parser::truth).toList();
            require(".");
            require("startswith");
            require("(");
            List<Object> args = comprehensionArguments(level);
            return list.stream().filter(value -> truth(method(value, "startswith", args))).toList();
        }

        private List<Object> comprehensionArguments(int level) {
            int start = offset;
            List<Object> args = arguments(")", level);
            requireNoRobotBindings(start);
            return args;
        }

        private void requireNoRobotBindings(int start) {
            // Robot supplies $variables as eval locals, outside Python's nested scope.
            if(input.substring(start, offset).contains("$")) throw new IllegalArgumentException();
        }

        private String identifier() {
            String name = take();
            if(!validIdentifier(name)) throw new IllegalArgumentException();
            return name;
        }

        private static boolean validIdentifier(String name) {
            return name.matches("[A-Za-z_]\\w*") && !PYTHON_KEYWORDS.contains(name);
        }

        private static String formatLiteral(String template, int level) {
            StringBuilder output = new StringBuilder();
            int offset = 0;
            for(int start; (start = template.indexOf('{', offset)) >= 0;) {
                int end = template.indexOf('}', start + 1);
                if(end < 0) throw new IllegalArgumentException();
                String prefix = template.substring(offset, start);
                if(prefix.indexOf('}') >= 0) throw new IllegalArgumentException();
                Parser field = new Parser(template.substring(start + 1, end).strip());
                Object value = field.expression(level + 1);
                if(!field.peek().isEmpty() || !(value instanceof String || value instanceof Long))
                    throw new IllegalArgumentException();
                output.append(prefix).append(value);
                offset = end + 1;
            }
            String suffix = template.substring(offset);
            if(suffix.indexOf('}') >= 0) throw new IllegalArgumentException();
            return bounded(output.append(suffix).toString());
        }

        List<Object> arguments(String end, int level) {
            return arguments(end, level, false);
        }

        List<Object> arguments(String end, int level, boolean lengthKey) {
            return arguments(end, level, lengthKey, false);
        }

        List<Object> arguments(String end, int level, boolean lengthKey, boolean format) {
            List<Object> result = new ArrayList<>();
            while(!accept(end)) {
                if(result.size() == InvocationArguments.LIST_LIMIT) throw new IllegalArgumentException();
                if(lengthKey && result.size() == 1 && accept("key")) {
                    require("=");
                    require("len");
                    accept(",");
                    require(end);
                    result.add(LengthKey.INSTANCE);
                    break;
                }
                int position = offset;
                if(end.equals(")") && result.isEmpty() && validIdentifier(peek())) {
                    List<?> projected = projection(end, level);
                    if(projected != null) return List.of(new Items(projected));
                }
                if(format && accept("*")) {
                    Object value = expression(level + 1);
                    if(!(value instanceof List<?> list) || result.size() + list.size() > InvocationArguments.LIST_LIMIT)
                        throw new IllegalArgumentException();
                    result.addAll(list);
                    if(!accept(",")) { require(end); break; }
                    continue;
                }
                if(format && validIdentifier(peek())) {
                    String name = take();
                    if(accept("=")) {
                        result.add(new NamedValue(name, expression(level + 1)));
                        if(!accept(",")) { require(end); break; }
                        continue;
                    }
                    offset = position;
                }
                if(end.equals(")") && validIdentifier(peek())) {
                    String item = take();
                    if(accept("for")) {
                        if(!result.isEmpty()) throw new IllegalArgumentException();
                        result.add(new Items(comprehension(item, level)));
                        require(end);
                        break;
                    }
                    offset = position;
                }
                result.add(expression(level + 1));
                if(!accept(",")) { require(end); break; }
            }
            return result;
        }

        private static String ascii(Object value) {
            if(value instanceof String text && text.chars().allMatch(c -> c < 128)) return text;
            throw new IllegalArgumentException();
        }

        private static Object binaryBuiltin(String name, Object first, Object second) {
            if(name.equals("str") && first instanceof ModeledText.Bytes bytes && second instanceof String encoding)
                return bytes.decode(encoding);
            if(name.equals("isinstance") && second instanceof Builtin type) return switch(type.name) {
                case "int" -> first instanceof Long || first instanceof Boolean;
                case "str" -> first instanceof String;
                case "bool" -> first instanceof Boolean;
                default -> throw new IllegalArgumentException();
            };
            if(name.equals("getattr") && first instanceof String && second instanceof String method
                    && Set.of("upper", "lower", "title", "swapcase", "strip").contains(method))
                return new BoundMethod(first, method);
            if(first instanceof List<?> left && second instanceof List<?> right && name.equals("zip")) {
                List<Object> pairs = new ArrayList<>();
                for(int i = 0; i < Math.min(left.size(), right.size()); i++) {
                    if(left.get(i) == null || right.get(i) == null) throw new IllegalArgumentException();
                    pairs.add(List.of(left.get(i), right.get(i)));
                }
                return new Items(pairs);
            }
            if(first instanceof Lambda function && second instanceof List<?> list) {
                if(name.equals("map")) return new Items(list.stream().map(function::apply).toList());
                if(name.equals("filter")) return new Items(list.stream().filter(value -> truth(function.apply(value))).toList());
            }
            if(name.equals("map") && first instanceof Builtin builtin && builtin.name.equals("chr") && second instanceof List<?> list) {
                List<String> characters = new ArrayList<>();
                for(Object item : list) {
                    if(!(pythonScalar(item) instanceof Long codePoint)) throw new IllegalArgumentException();
                    characters.add(character(codePoint));
                }
                return new Items(characters);
            }
            if(first instanceof List<?> list && second == LengthKey.INSTANCE) {
                var byLength = Comparator.comparingInt((String value) -> value.codePointCount(0, value.length()));
                List<String> strings = list.stream().map(Parser::ascii).toList();
                if(name.equals("sorted")) return strings.stream().sorted(byLength).toList();
                if(name.equals("max")) return strings.stream().max(byLength).orElseThrow(IllegalArgumentException::new);
            }
            throw new IllegalArgumentException();
        }

        private static Map<String, Object> dictionary(List<?> pairs) {
            Map<String, Object> values = new LinkedHashMap<>();
            for(Object row : pairs) {
                if(!(row instanceof List<?> pair) || pair.size() != 2 || !(pair.get(0) instanceof String key))
                    throw new IllegalArgumentException();
                values.put(key, pair.get(1));
            }
            return values;
        }

        private static String character(long codePoint) {
            if(codePoint < 0 || codePoint > Character.MAX_CODE_POINT
                    || codePoint >= Character.MIN_SURROGATE && codePoint <= Character.MAX_SURROGATE)
                throw new IllegalArgumentException();
            return Character.toString((int)codePoint);
        }

        private static Object scalarLiteral(String text) {
            Parser literal = new Parser(text.strip(), name -> null, null);
            boolean negative = literal.accept("-");
            String token = literal.take();
            if(!literal.peek().isEmpty()) return null;
            if(token.matches("0|[1-9][0-9]{0,17}")) return Long.parseLong(negative ? "-" + token : token);
            if(negative) return null;
            if(token.startsWith("'") || token.startsWith("\"")) return token.substring(1, token.length() - 1);
            if(token.equals("True") || token.equals("False")) return token.equals("True");
            return null;
        }

        private static String substitute(String text, List<Object> arguments) {
            Map<String, String> fields = new HashMap<>();
            for(Object argument : arguments) {
                if(!(argument instanceof NamedValue field) || !(field.value instanceof String value)
                        || fields.putIfAbsent(field.name, value) != null) return null;
            }
            var matcher = TEMPLATE_FIELD.matcher(text);
            var result = new StringBuilder();
            int start = 0;
            for(int dollar; (dollar = text.indexOf('$', start)) >= 0;) {
                if(!matcher.region(dollar, text.length()).lookingAt()) return null;
                String key = matcher.group(1) == null ? matcher.group(2) : matcher.group(1);
                String replacement = key == null ? "$" : fields.get(key);
                if(replacement == null) return null;
                result.append(text, start, dollar).append(replacement);
                if(result.length() > MAX_LENGTH) return null;
                start = matcher.end();
            }
            return bounded(result.append(text, start, text.length()).toString());
        }

        private static Object qualified(String module, String name, List<Object> args) {
            Object extended = switch(module + "." + name) {
                case "csv.reader" -> args.size() == 1 && args.get(0) instanceof List<?> rows
                        ? new Items(rows.stream().map(row -> ModeledText.csvRow(ascii(row))).toList()) : null;
                case "statistics.mean" -> args.size() == 1 && args.get(0) instanceof List<?> numbers ? mean(numbers) : null;
                case "io.StringIO" -> args.size() == 1 && args.get(0) instanceof String text ? new TextStream(text) : null;
                case "types.SimpleNamespace" -> namespace(args);
                case "operator.attrgetter" -> args.size() == 1 && args.get(0) instanceof String field && validIdentifier(field)
                        ? new AttrGetter(field) : null;
                case "enum.Enum" -> enumType(args);
                case "random.Random" -> args.size() == 1 && args.get(0) instanceof Long ? SingletonChoice.INSTANCE : null;
                case "datetime.datetime" -> ModeledDates.fromPython(args);
                case "hashlib.sha256" -> args.size() == 1 && args.get(0) instanceof ModeledText.Bytes bytes ? sha256(bytes) : null;
                case "decimal.Decimal" -> decimal(args);
                case "fractions.Fraction" -> args.size() == 2 && args.get(0) instanceof Long numerator
                        && args.get(1) instanceof Long denominator && denominator != 0
                        ? new IntegerConvertible(numerator / denominator) : null;
                case "operator.methodcaller" -> !args.isEmpty() && args.get(0) instanceof String method && validIdentifier(method)
                        ? new MethodCaller(method, args.subList(1, args.size())) : null;
                case "functools.partial" -> !args.isEmpty() && args.get(0) instanceof StringMethod method
                        ? new PartialMethod(method.name, args.subList(1, args.size())) : null;
                case "collections.Counter" -> args.size() == 1 ? counter(iterableItems(args.get(0))) : null;
                case "dataclasses.make_dataclass" -> dataClass(args);
                case "dataclasses.asdict" -> args.size() == 1 && args.get(0) instanceof DataInstance instance ? instance.fields : null;
                default -> null;
            };
            if(extended != null) return extended;
            if(module.equals("codecs") && name.equals("decode") && args.size() == 2
                    && args.get(0) instanceof String text && "rot_13".equals(args.get(1))) {
                var decoded = new StringBuilder(text.length());
                for(char letter : text.toCharArray()) {
                    if(letter >= 'A' && letter <= 'Z') letter = (char)('A' + (letter - 'A' + 13) % 26);
                    else if(letter >= 'a' && letter <= 'z') letter = (char)('a' + (letter - 'a' + 13) % 26);
                    decoded.append(letter);
                }
                return decoded.toString();
            }
            if(module.equals("itertools") && name.equals("chain")) {
                List<Object> items = new ArrayList<>();
                for(Object argument : args) {
                    List<?> values = iterableItems(argument);
                    if(items.size() + values.size() > InvocationArguments.LIST_LIMIT) throw new IllegalArgumentException();
                    items.addAll(values);
                }
                return new Items(items);
            }
            if(args.size() == 1 && args.get(0) instanceof String text) {
                switch(module + "." + name) {
                    case "html.unescape": return ModeledText.htmlUnescape(text);
                    case "urllib.parse.parse_qs": return ModeledText.queryParameters(text);
                    case "base64.b32decode": return ModeledText.base32(text);
                    case "base64.b85decode": return ModeledText.base85(text);
                    case "re.compile": return ModeledText.regex("", text) == null ? null : new ModeledText.Regex(text);
                    case "urllib.parse.unquote": return ModeledText.percentDecode(text);
                    case "unicodedata.lookup":
                        int point = Character.codePointOf(text.toUpperCase(Locale.ROOT));
                        return text.equalsIgnoreCase(Character.getName(point)) ? Character.toString(point) : null;
                    case "shlex.split": return ModeledText.splitQuotedWords(text);
                    case "ast.literal_eval": return scalarLiteral(text);
                    case "string.Template": return new Template(text);
                    default: break;
                }
            }
            if(module.equals("json") && args.size() == 1) {
                if(name.equals("dumps") && args.get(0) instanceof String text) return new JsonString(text);
                if(name.equals("loads") && args.get(0) instanceof JsonString encoded) return encoded.value;
                if(name.equals("loads") && args.get(0) instanceof String text) return StaticScalarValues.readJsonLiteral(text);
            }
            if(module.equals("bytes") && name.equals("fromhex") && args.size() == 1) {
                String hex = ascii(args.get(0));
                if(!hex.matches("[ \\t]*(?:[0-9a-fA-F]{2}[ \\t]*)*")) throw new IllegalArgumentException();
                return new ModeledText.Bytes(HexFormat.of().parseHex(hex.replace(" ", "").replace("\t", "")));
            }
            if(module.equals("collections") && name.equals("deque") && args.size() == 1 && args.get(0) instanceof List<?> values)
                return new LiteralDeque(new ArrayList<>(values));
            if(module.equals("operator") && name.equals("itemgetter") && args.size() == 1)
                return new ItemGetter(args.get(0));
            if(module.equals("operator") && name.equals("add") && args.size() == 2)
                return bounded(ascii(args.get(0)) + ascii(args.get(1)));
            if(module.equals("unicodedata") && name.equals("normalize") && args.size() == 2 && args.get(1) instanceof String text)
                return bounded(Normalizer.normalize(text, Normalizer.Form.valueOf(ascii(args.get(0)))));
            if(module.equals("base64") && Set.of("b64decode", "urlsafe_b64decode").contains(name) && args.size() == 1) {
                String encoded = ascii(args.get(0));
                if(name.equals("urlsafe_b64decode")) encoded = encoded.replace('-', '+').replace('_', '/');
                if(encoded.length() % 4 != 0) throw new IllegalArgumentException();
                return new ModeledText.Bytes(Base64.getDecoder().decode(encoded));
            }
            if(module.equals("pathlib") && Set.of("PurePosixPath", "PurePath").contains(name)
                    && args.size() == 1 && args.get(0) instanceof String path) {
                if(name.equals("PurePath") && (path.contains("\\") || path.contains(":") || path.startsWith("//")))
                    throw new IllegalArgumentException();
                String filename = "";
                for(String part : path.split("/")) if(!part.isEmpty() && !part.equals(".")) filename = part;
                return new PosixPath(filename);
            }
            if(module.equals("re") && name.equals("sub") && args.size() == 3)
                return ModeledText.substitute(ascii(args.get(2)), ascii(args.get(0)), ascii(args.get(1)));
            if(module.equals("re") && Set.of("match", "search").contains(name) && args.size() == 2) {
                var matcher = ModeledText.regex(ascii(args.get(1)), ascii(args.get(0)));
                return matcher != null && (name.equals("match") ? matcher.lookingAt() : matcher.find()) ? matcher : null;
            }
            if(module.equals("str") && name.equals("maketrans") && args.size() == 2) {
                String from = ascii(args.get(0)), to = ascii(args.get(1));
                if(from.length() != to.length()) throw new IllegalArgumentException();
                Map<Character, Character> translations = new HashMap<>();
                for(int i = 0; i < from.length(); i++) translations.put(from.charAt(i), to.charAt(i));
                return new Translation(translations);
            }
            throw new IllegalArgumentException();
        }
        private Object method(Object value, String name, List<Object> args) {
            if(value instanceof TextStream stream && name.equals("read") && args.isEmpty()) return stream.read();
            if(value == SingletonChoice.INSTANCE && name.equals("choice") && args.size() == 1
                    && (args.get(0) instanceof List<?> || args.get(0) instanceof String)) {
                List<?> choices = iterableItems(args.get(0));
                if(choices.size() == 1) return choices.get(0);
                throw new IllegalArgumentException();
            }
            if(value instanceof LocalDateTime date && name.equals("strftime") && args.size() == 1
                    && args.get(0) instanceof String pattern) return ModeledDates.format(date, pattern);
            if(value instanceof Digest hash && name.equals("hexdigest") && args.isEmpty()) return hash.hex;
            if(value instanceof Counter counter && name.equals("most_common")) {
                long limit = args.isEmpty() ? InvocationArguments.LIST_LIMIT
                        : args.size() == 1 && args.get(0) instanceof Long count ? Math.max(0, count) : -1;
                if(limit >= 0) return counter.counts.entrySet().stream()
                        .sorted(Map.Entry.<String, Long>comparingByValue().reversed()).limit(limit)
                        .map(entry -> List.of(entry.getKey(), entry.getValue())).toList();
            }
            if(value instanceof Template template && name.equals("substitute")) return substitute(template.text, args);
            if(value instanceof LiteralDeque deque && args.isEmpty() && Set.of("pop", "popleft").contains(name))
                return deque.values.remove(name.equals("pop") ? deque.values.size() - 1 : 0);
            if(value instanceof ModeledText.Bytes bytes && name.equals("decode")) {
                if(args.isEmpty()) return bytes.utf8();
                if(args.size() == 1 && args.get(0) instanceof String encoding) return bytes.decode(encoding);
                throw new IllegalArgumentException();
            }
            if(value instanceof java.util.regex.Matcher match && name.equals("group") && args.size() == 1 && args.get(0) instanceof Long index)
                return match.group(Math.toIntExact(index));
            if(value instanceof java.util.regex.Matcher match && name.equals("expand") && args.size() == 1)
                return ModeledText.expandMatch(match, ascii(args.get(0)));
            if(value instanceof Map<?, ?> map && name.equals("get") && (args.size() == 1 || args.size() == 2))
                return map.containsKey(args.get(0)) ? map.get(args.get(0)) : args.size() == 2 ? args.get(1) : null;
            if(value instanceof Map<?, ?> map && name.equals("values") && args.isEmpty())
                return new Items(new ArrayList<>(map.values()));
            if(value instanceof Map<?, ?> map && name.equals("copy") && args.isEmpty()) {
                FreshDictionary copy = new FreshDictionary(remaining);
                map.forEach((key, element) -> copy.put(ascii(key), element));
                return copy;
            }
            if(value instanceof FreshDictionary map && map.evaluation == remaining
                    && name.equals("pop") && (args.size() == 1 || args.size() == 2)) {
                if(map.containsKey(args.get(0))) return map.remove(args.get(0));
                if(args.size() == 2) return args.get(1);
                throw new IllegalArgumentException();
            }
            if(!(value instanceof String text)) throw new IllegalArgumentException();
            if(name.equals("startswith") && args.size() == 1 && args.get(0) instanceof String prefix) return text.startsWith(prefix);
            if(name.equals("center") && args.size() == 1 && args.get(0) instanceof Long width && width >= 0 && width <= MAX_LENGTH) {
                int length = ascii(text).length();
                int padding = Math.max(0, width.intValue() - length);
                int left = padding / 2 + (padding & width.intValue() & 1);
                return " ".repeat(left) + text + " ".repeat(padding - left);
            }
            if(name.equals("translate") && args.size() == 1 && args.get(0) instanceof Translation translation) {
                StringBuilder result = new StringBuilder();
                for(char character : text.toCharArray()) result.append(translation.characters.getOrDefault(character, character));
                return result.toString();
            }
            if(name.equals("format_map") && args.size() == 1 && args.get(0) instanceof Map<?, ?> map)
                return namedFormat(text, map);
            if(name.equals("format") && args.stream().anyMatch(NamedValue.class::isInstance)) {
                Map<String, Object> fields = new LinkedHashMap<>();
                for(Object item : args) {
                    if(!(item instanceof NamedValue field) || fields.containsKey(field.name)) throw new IllegalArgumentException();
                    fields.put(field.name, field.value);
                }
                return namedFormat(text, fields);
            }
            if(args.size() == 1 && args.get(0) instanceof String part) {
                if(name.equals("partition") && !part.isEmpty()) {
                    int index = text.indexOf(part);
                    return index < 0 ? List.of(text, "", "") : List.of(text.substring(0, index), part,
                            text.substring(index + part.length()));
                }
                if(name.equals("removeprefix")) return text.startsWith(part) ? text.substring(part.length()) : text;
                if(name.equals("removesuffix")) return text.endsWith(part) ? text.substring(0, text.length() - part.length()) : text;
            }
            if((name.equals("split") || name.equals("rsplit") || name.equals("partition"))
                    && (args.size() == 1 || args.size() == 2) && args.get(0) instanceof String separator && !separator.isEmpty()) {
                if(name.equals("partition") && args.size() == 1) {
                    int at = text.indexOf(separator);
                    return at < 0 ? List.of(text, "", "") : List.of(text.substring(0, at), separator, text.substring(at + separator.length()));
                }
                if(name.equals("split") && args.size() == 1) {
                    String[] parts = text.split(Pattern.quote(separator), InvocationArguments.LIST_LIMIT + 1);
                    if(parts.length > InvocationArguments.LIST_LIMIT) throw new IllegalArgumentException();
                    return Arrays.asList(parts);
                }
                if(args.size() == 2 && Long.valueOf(1).equals(args.get(1)) && !name.equals("partition")) {
                    int at = name.equals("rsplit") ? text.lastIndexOf(separator) : text.indexOf(separator);
                    return at < 0 ? List.of(text) : List.of(text.substring(0, at), text.substring(at + separator.length()));
                }
            }
            if(name.equals("replace") && args.size() == 2 && args.get(0) instanceof String from && !from.isEmpty()
                    && args.get(1) instanceof String to
                    && (long) text.length() * Math.max(1, to.length()) <= MAX_LENGTH * 2)
                return bounded(text.replace(from, to));
            Object joined = args.size() == 1 && args.get(0) instanceof Items items ? items.values : args.size() == 1 ? args.get(0) : null;
            if(name.equals("join") && joined instanceof List<?> list) {
                if(list.stream().anyMatch(element -> !(element instanceof String))) throw new IllegalArgumentException();
                return bounded(String.join(text, list.stream().map(String.class::cast).toList()));
            }
            if(name.equals("format")) return positionalFormat(text, args);
            if(!args.isEmpty()) throw new IllegalArgumentException();
            return switch(name) {
                case "upper" -> ascii(text).toUpperCase(Locale.ROOT);
                case "lower" -> ascii(text).toLowerCase(Locale.ROOT);
                case "title" -> title(ascii(text));
                case "capitalize" -> ascii(text).isEmpty() ? text
                        : text.substring(0, 1).toUpperCase(Locale.ROOT) + text.substring(1).toLowerCase(Locale.ROOT);
                case "strip" -> ascii(text).strip();
                case "swapcase" -> ascii(text).chars().collect(StringBuilder::new,
                        (result, ch) -> result.append((char) (Character.isUpperCase(ch) ? Character.toLowerCase(ch)
                                : Character.toUpperCase(ch))), StringBuilder::append).toString();
                default -> throw new IllegalArgumentException();
            };
        }

        private static String namedFormat(String text, Map<?, ?> map) {
            var field = Pattern.compile("\\{([A-Za-z_]\\w*)}").matcher(text);
            if(field.replaceAll("").matches("(?s).*[{}].*")) throw new IllegalArgumentException();
            StringBuilder result = new StringBuilder();
            field.reset();
            while(field.find()) field.appendReplacement(result, java.util.regex.Matcher.quoteReplacement(ascii(map.get(field.group(1)))));
            return bounded(field.appendTail(result).toString());
        }

        private static String positionalFormat(String text, List<Object> arguments) {
            var fields = Pattern.compile("\\{([0-9]{0,2})}").matcher(text);
            if(fields.replaceAll("").matches("(?s).*[{}].*")) throw new IllegalArgumentException();
            var result = new StringBuilder();
            int automatic = 0;
            boolean indexed = false;
            fields.reset();
            while(fields.find()) {
                String index = fields.group(1);
                int position;
                if(index.isEmpty()) {
                    if(indexed) throw new IllegalArgumentException();
                    position = automatic++;
                } else {
                    if(automatic != 0) throw new IllegalArgumentException();
                    indexed = true;
                    position = Integer.parseInt(index);
                }
                Object value = arguments.get(position);
                if(!(value instanceof String || value instanceof Long)) throw new IllegalArgumentException();
                fields.appendReplacement(result, java.util.regex.Matcher.quoteReplacement(value.toString()));
                if(result.length() > MAX_LENGTH) throw new IllegalArgumentException();
            }
            return bounded(fields.appendTail(result).toString());
        }

        private static List<?> iterableItems(Object input) {
            if(input instanceof Items items) return items.values;
            if(input instanceof List<?> list && list.size() <= InvocationArguments.LIST_LIMIT) return list;
            if(input instanceof String text && text.codePointCount(0, text.length()) <= InvocationArguments.LIST_LIMIT)
                return text.codePoints().mapToObj(Character::toString).toList();
            throw new IllegalArgumentException();
        }

        private static Fields namespace(List<Object> args) {
            Map<String, Object> fields = new LinkedHashMap<>();
            for(Object arg : args) {
                if(!(arg instanceof NamedValue field) || field.name.startsWith("_")
                        || fields.putIfAbsent(field.name, field.value) != null) return null;
            }
            return new Fields(fields);
        }

        private static Fields enumType(List<Object> args) {
            if(args.size() != 2 || !(args.get(0) instanceof String type) || !validIdentifier(type)
                    || !(args.get(1) instanceof Map<?, ?> members)) return null;
            Map<String, Object> fields = new LinkedHashMap<>();
            for(var member : members.entrySet()) {
                if(!(member.getKey() instanceof String name) || !validIdentifier(name) || name.startsWith("_")
                        || name.equals("mro") || !(member.getValue() instanceof String || member.getValue() instanceof Long)) return null;
                fields.put(name, new Fields(Map.of("value", member.getValue())));
            }
            return new Fields(fields);
        }

        private static Object mean(List<?> numbers) {
            if(numbers.isEmpty()) return null;
            long sum = 0;
            for(Object number : numbers) {
                if(!(number instanceof Long n) || n < Integer.MIN_VALUE || n > Integer.MAX_VALUE) return null;
                sum += n;
            }
            long quotient = sum / numbers.size();
            return sum % numbers.size() == 0 ? quotient : new IntegerConvertible(quotient);
        }

        private static Digest sha256(ModeledText.Bytes bytes) {
            try { return new Digest(HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes.copy()))); }
            catch(NoSuchAlgorithmException unavailable) { throw new IllegalArgumentException(unavailable); }
        }

        private static IntegerConvertible decimal(List<Object> arguments) {
            if(arguments.size() != 1) return null;
            Object input = arguments.get(0);
            if(input instanceof Long value) return new IntegerConvertible(value);
            if(!(input instanceof String text) || text.length() > 64 || !text.matches("[+-]?(?:[0-9]+(?:\\.[0-9]*)?|\\.[0-9]+)"))
                return null;
            return new IntegerConvertible(new BigDecimal(text).toBigInteger().longValueExact());
        }

        private static Counter counter(List<?> input) {
            Map<String, Long> counts = new LinkedHashMap<>();
            for(Object item : input) {
                if(!(item instanceof String key)) return null;
                counts.merge(key, 1L, Long::sum);
            }
            return new Counter(counts);
        }

        private static DataClass dataClass(List<Object> arguments) {
            if(arguments.size() != 2 || !(arguments.get(0) instanceof String name) || !validIdentifier(name)
                    || !(arguments.get(1) instanceof List<?> fields)) return null;
            Set<String> names = new LinkedHashSet<>();
            for(Object item : fields) {
                Object field = item;
                if(item instanceof List<?> pair && pair.size() == 2 && pair.get(1) instanceof Builtin builtin
                        && Set.of("str", "int", "bool").contains(builtin.name)) field = pair.get(0);
                if(!(field instanceof String key) || !validIdentifier(key) || key.startsWith("__") || !names.add(key))
                    return null;
            }
            return new DataClass(List.copyOf(names));
        }
    }

    private record Items(List<?> values) {}
    private record Builtin(String name) {}
    private enum LengthKey { INSTANCE }
    private record PosixPath(String name) {}
    private record ModuleReference(String name) {}
    private record Template(String text) {}
    private enum SingletonChoice { INSTANCE }
    private record Digest(String hex) {}
    private record IntegerConvertible(long value) {}
    private record StringMethod(String name) {}
    private record MethodCaller(String name, List<Object> arguments) {}
    private record PartialMethod(String name, List<Object> arguments) {}
    private record Counter(Map<String, Long> counts) {}
    private record DataInstance(Map<String, Object> fields) {}
    private record DataClass(List<String> names) {
        DataInstance newInstance(List<Object> arguments) {
            if(arguments.size() != names.size()) throw new IllegalArgumentException();
            Map<String, Object> fields = new LinkedHashMap<>();
            for(int i = 0; i < names.size(); i++) {
                Object value = arguments.get(i);
                if(!(value instanceof String || value instanceof Long || value instanceof Boolean))
                    throw new IllegalArgumentException();
                fields.put(names.get(i), value);
            }
            return new DataInstance(fields);
        }
    }
    private record Fields(Map<String, Object> values) {}
    private record AttrGetter(String name) {}
    private static final class TextStream {
        private String contents;
        TextStream(String contents) { this.contents = contents; }
        String read() {
            if(contents == null) throw new IllegalArgumentException();
            String result = contents;
            contents = null;
            return result;
        }
    }
    private record ItemGetter(Object key) {}
    private record LiteralDeque(List<?> values) {}
    private record BoundMethod(Object receiver, String name) {}
    private record Translation(Map<Character, Character> characters) {}
    private record NamedValue(String name, Object value) {}
    private record JsonString(String value) {}
    private static final class FreshDictionary extends LinkedHashMap<String, Object> {
        final int[] evaluation;
        FreshDictionary(int[] evaluation) { this.evaluation = evaluation; }
    }
    private record Lambda(List<String> parameters, String body, int level, String module, int[] remaining) {
        Object apply(Object value) { return invoke(Collections.singletonList(value)); }
        Object invoke(List<Object> values) {
            if(values.size() != parameters.size() || --remaining[0] < 0) throw new IllegalArgumentException();
            Map<String, Object> bindings = new HashMap<>();
            for(int i = 0; i < values.size(); i++) bindings.put(parameters.get(i), values.get(i));
            return Parser.scoped(body, bindings, level, module, remaining);
        }
    }
    private static String bounded(String text) {
        if(text.length() > MAX_LENGTH) throw new IllegalArgumentException();
        return text;
    }

    static String title(String text) {
        StringBuilder value = new StringBuilder(text.length());
        boolean word = false;
        for(char ch : text.toCharArray()) {
            value.append(word ? Character.toLowerCase(ch) : Character.toUpperCase(ch));
            word = Character.isLetter(ch);
        }
        return value.toString();
    }
}
