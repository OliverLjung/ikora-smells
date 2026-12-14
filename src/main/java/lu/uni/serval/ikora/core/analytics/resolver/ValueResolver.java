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
package lu.uni.serval.ikora.core.analytics.resolver;

import lu.uni.serval.ikora.core.model.*;

import java.security.InvalidParameterException;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class ValueResolver {
    private enum Matching{
        IS_VARIABLE, HAS_VARIABLE, FIND_VARIABLE
    }

    private static final Pattern isVariablePattern;
    private static final Pattern hasVariablePattern;
    private static final Pattern findVariablePattern;
    private static final Pattern escapePattern;
    private static final Pattern variableDelimiters = Pattern.compile("(^[&@$]\\{)|(}$)");
    private static final Pattern nameSeparators = Pattern.compile("(?U)[\\s_]");
    private static final Pattern repeatedLiterals = Pattern.compile("\\(([a-zA-Z0-9]+(?:\\|[a-zA-Z0-9]+)+)\\)([+*])");
    private static final int EMBEDDED_MATCH_LIMIT = 250_000;

    static {
        isVariablePattern = Pattern.compile("^(([@$&])\\{)(.*?)(})$");
        hasVariablePattern = Pattern.compile("(.*)(([@$&])\\{)(.*?)(})(.*)");
        findVariablePattern = Pattern.compile("(([@$&])\\{)(.*?)(})");
        escapePattern = Pattern.compile("[<>!={}()\\[\\].+*?^$\\\\|-]");
    }

    private ValueResolver() {}

    public static boolean matches(Token left, Token right){
        return matches(left.getText(), right.getText());
    }

    public static boolean matches(String left, String right) {
        if((left.contains("\\") || right.contains("\\"))
                && !hasVariable(Token.fromString(left)) && !hasVariable(Token.fromString(right)))
            return getGenericVariableName(unescapeKeyword(left)).equals(getGenericVariableName(unescapeKeyword(right)));
        if(!getVariableMatcher(left, Matching.FIND_VARIABLE).find()){
            return getGenericVariableName(left).equals(getGenericVariableName(right));
        }
        try {
            return buildRegex(left).matcher(new MatchInput(right, 0, right.length(), new int[]{EMBEDDED_MATCH_LIMIT})).matches();
        } catch(java.util.regex.PatternSyntaxException invalid) {
            return false;
        } catch(EmbeddedMatchLimit | StackOverflowError limited) {
            SuiteAnalysisContext.markEmbeddedMatchLimit(right);
            return false;
        }
    }

    static Map<String, Object> simpleEmbeddedArguments(Token declaration, String name) {
        if(name == null || declaration.getText().matches("(?s).*\\\\[1-9].*")) return Map.of();
        try {
            List<String> variables = new ArrayList<>();
            var matcher = buildRegex(declaration.getText(), variables)
                    .matcher(new MatchInput(name, 0, name.length(), new int[]{EMBEDDED_MATCH_LIMIT}));
            if(variables.isEmpty()) return Map.of();
            if(!matcher.matches() || matcher.groupCount() != variables.size()) return Map.of();
            var bindings = new HashMap<String, Object>();
            for(int i = 0; i < variables.size(); i++)
                bindings.put(getGenericVariableName("${" + variables.get(i) + "}"), matcher.group(i + 1));
            return bindings;
        } catch(java.util.regex.PatternSyntaxException invalid) {
            return Map.of();
        } catch(EmbeddedMatchLimit | StackOverflowError limited) {
            SuiteAnalysisContext.markEmbeddedMatchLimit(name);
            return Map.of();
        }
    }

    /**
     * Prove a local target even when values of its embedded arguments are unknown.
     * A possible competing local name prevents this fallback.
     */
    public static Optional<Keyword> localEmbeddedTarget(KeywordCall call) {
        SourceFile source = call.getSourceFile();
        if(source != SuiteAnalysisContext.current() || SuiteAnalysisContext.analysisBudgetExhausted()
                || SuiteAnalysisContext.hasSizeAnalysisContext()) return Optional.empty();
        Token original = call.getOriginalKeywordToken();
        String text = call.getDefinitionToken().getText().strip();
        if(original != null && !original.getText().equals(call.getDefinitionToken().getText())
                || text.chars().anyMatch(c -> ".\\[]%".indexOf(c) >= 0)) return Optional.empty();
        Token partial = Token.fromString(text);
        if(!Gherkin.getCleanName(partial).getText().equals(text)) return Optional.empty();
        List<Token> references = findVariables(partial);
        if(references.isEmpty() || !plainScalars(references)) return Optional.empty();
        // The unknown value must not be able to introduce a BDD prefix.
        int firstSpace = text.indexOf(' ');
        if(firstSpace < 0 || firstSpace >= references.get(0).getStartOffset()) return Optional.empty();
        NameEnds callEnds = nameEnds(text, references);

        UserKeyword match = null;
        for(UserKeyword keyword : source.getUserKeywords()) {
            String name = keyword.getDefinitionToken().getText().strip();
            List<Token> arguments = findVariables(Token.fromString(name));
            NameEnds ends = nameEnds(name, arguments);
            if(!overlap(callEnds, ends)) continue;
            if(match != null || arguments.isEmpty() || !plainScalars(arguments)
                    || !capturesReferences(name, text, arguments.size(), references)) return Optional.empty();
            match = keyword;
        }
        return Optional.ofNullable(match);
    }

    private static boolean plainScalars(List<Token> variables) {
        return variables.stream().allMatch(token -> token.getText().matches("\\$\\{[\\w -]+}"));
    }

    private record NameEnds(String first, String last) {}

    private static NameEnds nameEnds(String text, List<Token> variables) {
        String first = variables.isEmpty() ? text : text.substring(0, variables.get(0).getStartOffset());
        String last = variables.isEmpty() ? text : plainScalars(variables)
                ? text.substring(variables.get(variables.size() - 1).getEndOffset()) : "";
        return new NameEnds(getGenericVariableName(first), getGenericVariableName(last));
    }

    private static boolean overlap(NameEnds left, NameEnds right) {
        return (left.first.startsWith(right.first) || right.first.startsWith(left.first))
                && (left.last.endsWith(right.last) || right.last.endsWith(left.last));
    }

    private static boolean capturesReferences(String declaration, String text, int count, List<Token> references) {
        try {
            Matcher match = buildRegex(declaration).matcher(new MatchInput(text, 0, text.length(),
                    new int[]{EMBEDDED_MATCH_LIMIT}));
            if(!match.matches() || match.groupCount() != count) return false;
            for(Token reference : references) {
                boolean captured = false;
                for(int i = 1; i <= count; i++)
                    captured |= match.start(i) <= reference.getStartOffset() && match.end(i) >= reference.getEndOffset();
                if(!captured) return false;
            }
            return true;
        } catch(java.util.regex.PatternSyntaxException | EmbeddedMatchLimit | StackOverflowError invalid) {
            return false;
        }
    }

    public static boolean isVariable(Token token) {
        return isVariable(token.getText());
    }

    public static boolean isVariable(String text) {
        Matcher matcher = getVariableMatcher(text, Matching.IS_VARIABLE);
        return matcher.matches();
    }

    public static boolean hasVariable(Token token) {
        if(scanVariables(token, null)) return true;
        String text = token.getText();
        for(int at = text.indexOf("%{"); at >= 0; at = text.indexOf("%{", at + 2))
            if(!escaped(text, at) && text.indexOf('}', at + 2) >= 0) return true;
        return false;
    }

    public static List<Token> findVariables(Token token) {
        List<Token> variables = new ArrayList<>();
        scanVariables(token, variables);
        return variables;
    }

    // Same non-overlapping spans as [@$&]\{.*?}. An escaped opening still
    // consumes its span. Java's default regex dot stops at line terminators.
    private static boolean scanVariables(Token token, List<Token> variables) {
        String text = token.getText();
        for(int open = text.indexOf('{', 1); open >= 0; open = text.indexOf('{', open + 1)) {
            char prefix = text.charAt(open - 1);
            if(prefix != '$' && prefix != '@' && prefix != '&') continue;
            int end = open + 1;
            while(end < text.length() && text.charAt(end) != '}' && !isRegexLineTerminator(text.charAt(end))) end++;
            if(end == text.length()) break;
            if(text.charAt(end) == '}' && !escaped(text, open - 1)) {
                if(variables == null) return true;
                variables.add(token.extract(open - 1, end + 1));
            }
            open = end;
        }
        return false;
    }

    private static boolean isRegexLineTerminator(char value) {
        return value == '\n' || value == '\r' || value == '\u0085' || value == '\u2028' || value == '\u2029';
    }

    private static boolean escaped(String text, int index) {
        int previous = index - 1;
        while(previous >= 0 && text.charAt(previous) == '\\') previous--;
        return (index - previous - 1) % 2 != 0;
    }

    private static String unescapeKeyword(String raw) {
        StringBuilder result = new StringBuilder(raw.length());
        for(int i = 0; i < raw.length(); i++) {
            char ch = raw.charAt(i);
            if(ch == '\\' && i + 1 < raw.length())
                ch = switch(raw.charAt(++i)) {
                    case 'n' -> '\n';
                    case 'r' -> '\r';
                    case 't' -> '\t';
                    default -> raw.charAt(i);
                };
            result.append(ch);
        }
        return result.toString();
    }

    private static Pattern buildRegex(String name) {
        return buildRegex(name, null);
    }

    private static Pattern buildRegex(String name, List<String> variables) {
        String text = name.trim();
        Matcher matcher = getVariableMatcher(text, Matching.FIND_VARIABLE);
        StringBuilder pattern = new StringBuilder();
        int offset = 0;
        while(matcher.find(offset)) {
            int start = matcher.start();
            int end = matcher.end();
            int colon = matcher.group(3).indexOf(':');
            if(variables != null) {
                String variable = colon < 0 ? matcher.group(3) : matcher.group(3).substring(0, colon);
                if(!matcher.group(2).equals("$") || !variable.matches("[\\w -]+"))
                    throw new java.util.regex.PatternSyntaxException("Invalid embedded argument name", text, start);
                variables.add(variable);
            }
            pattern.append(Pattern.quote(text.substring(offset, start)));
            if(matcher.group(2).equals("$") && colon >= 0) {
                int regexStart = start + 3 + colon;
                int depth = 0;
                boolean characterClass = false;
                for(end = regexStart; end < text.length(); end++) {
                    char current = text.charAt(end);
                    if(current == '\\') { end++; continue; }
                    if(current == '[') characterClass = true;
                    if(current == ']') characterClass = false;
                    if(characterClass) continue;
                    if(current == '{') depth++;
                    if(current == '}' && depth-- == 0) break;
                }
                if(end >= text.length()) throw new java.util.regex.PatternSyntaxException("Unclosed embedded argument", text, start);
                String custom = text.substring(regexStart, end++);
                custom = optimizeRepeatedLiterals(custom, end < text.length() ? text.charAt(end) : ' ');
                pattern.append(variables == null ? "(?:" : "(").append(custom).append(')');
            } else pattern.append("(.*)");
            offset = end;
        }
        pattern.append(Pattern.quote(text.substring(offset)));
        return Pattern.compile(pattern.toString(), Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CHARACTER_CLASS);
    }

    private static String optimizeRepeatedLiterals(String regex, char following) {
        var match = repeatedLiterals.matcher(regex);
        if(!match.matches()) return regex;
        String[] tokens = match.group(1).split("\\|");
        if(tokens.length > 64) return regex;
        if(Arrays.stream(tokens).allMatch(token -> token.length() == 1))
            return "[" + match.group(1).replace("|", "") + "]" + match.group(2);
        // With prefix-free tokens and a separator, repeating another token can never
        // consume the separator. The possessive quantifier can use an iterative match.
        if(Character.isLetterOrDigit(following) || following == '$' || following == '@' || following == '&')
            return regex;
        Set<String> unique = new HashSet<>();
        for(String token : tokens) unique.add(token.toLowerCase(Locale.ROOT));
        for(String token : unique)
            for(int prefix = 1; prefix < token.length(); prefix++)
                if(unique.contains(token.substring(0, prefix))) return regex;
        return "(?:" + match.group(1) + ")" + match.group(2) + "+";
    }

    private static final class EmbeddedMatchLimit extends RuntimeException {
        @Override public synchronized Throwable fillInStackTrace() { return this; }
    }

    private record MatchInput(String text, int start, int end, int[] remaining) implements CharSequence {
        @Override public int length() { return end - start; }
        @Override public char charAt(int index) {
            if(--remaining[0] < 0) throw new EmbeddedMatchLimit();
            return text.charAt(start + index);
        }
        @Override public CharSequence subSequence(int from, int to) {
            return new MatchInput(text, start + from, start + to, remaining);
        }
        @Override public String toString() { return text.substring(start, end); }
    }

    private static Matcher getVariableMatcher(String name, Matching matching) {
        return switch (matching) {
            case IS_VARIABLE -> isVariablePattern.matcher(name);
            case HAS_VARIABLE -> hasVariablePattern.matcher(name);
            case FIND_VARIABLE -> findVariablePattern.matcher(name);
            default ->
                    throw new InvalidParameterException(String.format("Matcher of type %s not supported", matching.name()));
        };
    }

    public static String escape(String s){
        return escapePattern.matcher(s).replaceAll("\\\\$0");
    }

    public static String getBareVariableName(String s){
        return variableDelimiters.matcher(s).replaceAll("").trim();
    }

    public static String getGenericVariableName(String s){
        boolean hasSeparator = false;
        for(int i = 0; i < s.length(); i++) {
            char current = s.charAt(i);
            if(current > 127) return nameSeparators.matcher(s).replaceAll("").toLowerCase(Locale.ROOT).trim();
            hasSeparator |= asciiNameSeparator(current);
        }
        if(!hasSeparator) return s.toLowerCase(Locale.ROOT).trim();
        var name = new StringBuilder(s.length());
        for(int i = 0; i < s.length(); i++) {
            char current = s.charAt(i);
            if(!asciiNameSeparator(current)) name.append((char)(current >= 'A' && current <= 'Z' ? current + 32 : current));
        }
        return name.toString().trim();
    }

    private static boolean asciiNameSeparator(char character) {
        return character == '_' || character == ' ' || character >= '\t' && character <= '\r';
    }

    public static List<Node> getValueNodes(Argument argument){
        final SourceNode definition = argument.getDefinition();

        if(Variable.class.isAssignableFrom(definition.getClass())){
            return getValueNodes((Variable)definition);
        }

        if(Literal.class.isAssignableFrom(definition.getClass())){
            return Collections.singletonList(definition);
        }

        return Collections.emptyList();
    }

    public static List<Node> getValueNodes(Variable variable){
        final Set<Dependable> definition = variable.getDefinition(Link.Import.BOTH);
        final List<Node> values = new ArrayList<>();

        for(Dependable node: definition){
            if(VariableAssignment.class.isAssignableFrom(node.getClass())){
                values.addAll(((VariableAssignment)node).getValues());
            }
            else if(LibraryVariable.class.isAssignableFrom(node.getClass())){
                values.add(node);
            }
            else if(UserKeyword.class.isAssignableFrom(node.getClass())){
                ((UserKeyword) node).getParameterByName(variable.getDefinitionToken()).ifPresent(values::add);
            }
            else if(Variable.class.isAssignableFrom(node.getClass())){
                values.addAll(getValueNodes((Variable)node));
            }
        }

        return values;
    }
}
