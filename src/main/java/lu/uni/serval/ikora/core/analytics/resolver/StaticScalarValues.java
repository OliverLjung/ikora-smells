package lu.uni.serval.ikora.core.analytics.resolver;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.ObjectReader;
import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.regex.Pattern;
import lu.uni.serval.ikora.core.model.*;
import static lu.uni.serval.ikora.core.model.AnalysisBudgetTrace.Phase.*;
import lu.uni.serval.ikora.core.libraries.LibraryKeywordInfo;
import lu.uni.serval.ikora.core.libraries.SignatureKeyword;
import lu.uni.serval.ikora.core.libraries.builtin.ScopeVariableNames;
import lu.uni.serval.ikora.core.libraries.builtin.keywords.*;
import lu.uni.serval.ikora.core.utils.Ast;

/** Conservative scalar data flow. This class never executes a keyword. */
public final class StaticScalarValues {
    private static final ThreadLocal<Set<KeywordCall>> computing = ThreadLocal.withInitial(HashSet::new);
    private static final ThreadLocal<Set<UserKeyword>> returning = ThreadLocal.withInitial(HashSet::new);
    private static final ThreadLocal<Set<VariableAssignment>> declaring = ThreadLocal.withInitial(HashSet::new);
    private static final Pattern item = Pattern.compile("\\[([^\\[\\]{}]*|\\$\\{[^{}]+}(?:\\[-?[0-9]{1,9}])?)\\]");
    private static final String sliceInteger = "-?[0-9]{1,18}";
    private static final String sliceOperand = "(" + sliceInteger + "|\\$\\{[\\w -]+})?";
    private static final Pattern sliceBounds = Pattern.compile(
            "(" + sliceInteger + ")?:(" + sliceInteger + ")?(?::(" + sliceInteger + ")?)?");
    private static final Pattern listExpansionSlice = Pattern.compile(
            "(\\$\\{[\\w -]+})\\[" + sliceOperand + ":" + sliceOperand + "(?::" + sliceOperand + ")?]");
    private static final Pattern collectionReference = Pattern.compile("\\$\\{[^{}]+}");
    private static final Pattern variableNameFragment = Pattern.compile("(?U)[\\w .-]+");
    private static final String integerLiteral = "-?(?:0|[1-9][0-9]{0,17})";
    private static final Pattern integerComparison = Pattern.compile("(" + integerLiteral + ")\\s*(==|!=|<=|>=|<|>)\\s*(" + integerLiteral + ")");
    private static final Pattern integerArithmetic = Pattern.compile("(" + integerLiteral + ")\\s*([+-])\\s*(" + integerLiteral + ")");
    private static final Pattern stringComparison = Pattern.compile("(['\"])([^'\"\\\\\\r\\n]*)\\1\\s*(==|!=)\\s*(['\"])([^'\"\\\\\\r\\n]*)\\4");
    private static final Pattern jsonLoads = Pattern.compile("json\\.loads\\(\\s*\\$([A-Za-z_]\\w*)\\s*\\)");
    private static final String pythonName = "\\$([A-Za-z_]\\w*)";
    private static final Pattern pythonVariable = Pattern.compile(pythonName);
    private static final Pattern numericCondition = Pattern.compile(
            pythonName + "\\s*(==|!=|<=|>=|<|>)\\s*(" + integerLiteral + ")");
    private static final String pythonIdentifier = "[A-Za-z_]\\w*";
    private static final String dictionaryReference = "\\$(?:\\{" + pythonIdentifier + "}|" + pythonIdentifier + ")";
    private static final String dictionarySource = "(?:" + dictionaryReference + "|\\{\\s*\\*\\*" + dictionaryReference
            + "(?:\\s*,\\s*\\*\\*" + dictionaryReference + ")*\\s*,?\\s*})";
    private static final String dictionaryProjection = "\\{\\s*(?<key>" + pythonIdentifier + ")\\s*:\\s*(?<value>"
            + pythonIdentifier + ")\\s+for\\s+";
    private static final String itemPair = "\\k<key>\\s*,\\s*\\k<value>\\s+in\\s+";
    private static final String pythonItems = "\\s*\\.\\s*items\\(\\s*\\)\\s*}";
    private static final Pattern copyComprehension = Pattern.compile(
            dictionaryProjection + itemPair + "(?<source>" + dictionarySource + ")" + pythonItems);
    private static final Pattern mergeComprehension = Pattern.compile(dictionaryProjection + "(?<table>"
            + pythonIdentifier + ")\\s+in\\s+(?<sources>.+?)\\s+for\\s+" + itemPair + "\\k<table>" + pythonItems);
    private static final Pattern mappingReference = Pattern.compile(dictionaryReference);
    private static final Set<String> pythonKeywords = Set.of("False", "None", "True", "and", "as", "assert", "async",
            "await", "break", "class", "continue", "def", "del", "elif", "else", "except", "finally", "for", "from",
            "global", "if", "import", "in", "is", "lambda", "nonlocal", "not", "or", "pass", "raise", "return",
            "try", "while", "with", "yield", "__debug__");
    private static final int COMPREHENSION_LIMIT = 4096;
    private static final Pattern listComprehension = Pattern.compile("\\[\\s*(" + pythonIdentifier
            + ")\\s+for\\s+\\1\\s+in\\s+" + pythonName + "\\s*]");
    private static final String pythonString = "(?:'[^'\\\\\\r\\n]*'|\"[^\"\\\\\\r\\n]*\")";
    private static final Pattern filteredList = Pattern.compile("\\[\\s*(?<row>" + pythonIdentifier
            + ")\\s+for\\s+\\k<row>\\s+in\\s+\\$(?<source>" + pythonIdentifier + ")\\s+if\\s+\\k<row>"
            + "\\[(?<column>[0-9]{1,3})]\\s*(?<op>==|!=)\\s*(?<value>" + pythonString + "|" + integerLiteral + ")\\s*]");
    private static final String pythonItem = "\\[\\s*(" + pythonString + "|" + integerLiteral + ")\\s*]";
    private static final String pythonReplaceSuffix = "(?:\\.replace\\(\\s*(?<from>" + pythonString
            + ")\\s*,\\s*(?<to>" + pythonString + ")\\s*\\))?";
    private static final Pattern pythonItemPattern = Pattern.compile(pythonItem);
    private static final Pattern pythonProjection = Pattern.compile(pythonName + "(?<items>(?:" + pythonItem + ")+)" + pythonReplaceSuffix);
    private static final Pattern literalJson = Pattern.compile("(?:json|__import__\\(\\s*(?:'json'|\"json\")\\s*\\))\\.loads\\(\\s*'([^'\\\\]*)'\\s*\\)"
            + "(?<items>(?:" + pythonItem + ")*)" + pythonReplaceSuffix);
    private static final Pattern robotGroupExpansion = Pattern.compile("(?<prefix>[^\\\\]*\\.expand\\(\\s*r)(?<quote>['\"])(?<template>(?:\\\\\\\\[1-9])+)(?:\\k<quote>)\\s*\\)\\s*");
    private static final Pattern literalPathRead = Pattern.compile(
            "(?:pathlib|__import__\\((?:'pathlib'|\"pathlib\")\\))\\.Path\\(\\s*(r'''[^'\\r\\n]*'''|" + pythonString
                    + ")(?:\\s*,\\s*(" + pythonString + "))?\\s*\\)\\.read_text\\(\\s*\\)");
    private static final Pattern pythonTextMethod = Pattern.compile("\\$(" + pythonIdentifier + "(?:\\." + pythonIdentifier
            + ")*?)\\.(title|upper|lower|strip)\\(\\s*\\)");
    private static final Pattern pythonSplit = Pattern.compile(pythonName
            + "\\.split\\(\\s*(?:(" + pythonString + ")(?:\\s*,\\s*(" + integerLiteral + "))?)?\\s*\\)"
            + "(?<items>(?:" + pythonItem + ")*)" + pythonReplaceSuffix);
    private static final String scalarReference = "\\$\\{[\\w -]+}";
    private static final String interpolatedValue = scalarReference + "(?:\\[[\\w -]+])*";
    private static final String interpolatedString = "(?:'" + interpolatedValue + "'|\"" + interpolatedValue + "\")";
    private static final String literalList = "\\[" + pythonString + "(?:\\s*,\\s*" + pythonString + ")*]";
    private static final String readOnlyComparison = "(?:" + interpolatedString + "\\s*(?:==|!=)\\s*" + pythonString
            + "|" + interpolatedString + "\\s+(?:not\\s+)?in\\s+" + literalList
            + "|" + pythonString + "\\s+(?:not\\s+)?in\\s+" + interpolatedString + ")";
    private static final Pattern logicalCondition = Pattern.compile("((?:not\\s+)?(?:\\$" + pythonIdentifier + "|" + scalarReference + ")"
            + "(?:\\s+is\\s+(?:not\\s+)?None)?|" + readOnlyComparison + ")\\s+(and|or)\\s+([^\\r\\n]+)");
    private static final Pattern emptyCollectionLogical = Pattern.compile("(\\$\\{[^{}]+}\\s*(?:==|!=)\\s*[@&]\\{EMPTY})"
            + "\\s+(and|or)\\s+([^\\r\\n]+)", Pattern.CASE_INSENSITIVE);
    private static final Pattern emptyCollectionCondition = Pattern.compile(
            "(\\$\\{[^{}]+})\\s*(==|!=)\\s*([@&])\\{EMPTY}", Pattern.CASE_INSENSITIVE);
    private static final Pattern pythonBooleanCondition = Pattern.compile("(not\\s+)?" + pythonName + "(\\s+is\\s+(not\\s+)?None)?");
    private static final Pattern scalarBooleanCondition = Pattern.compile("(not\\s+)?(" + scalarReference + ")");
    private static final Pattern collectionSizeCondition = Pattern.compile("len\\(" + pythonName + "\\)\\s*(==|!=)\\s*([0-9]{1,3})");
    private static final Pattern dictionaryMembership = Pattern.compile("(" + pythonString + ")\\s+(not\\s+)?in\\s+" + pythonName);
    private static final Pattern literalMembership = Pattern.compile("(" + pythonString + ")\\s+(not\\s+)?in\\s+(.+)", Pattern.DOTALL);
    private static final Pattern quotedString = Pattern.compile(pythonString);
    private static final Pattern variableComparison = Pattern.compile(pythonName + "\\s*(==|!=)\\s*(" + pythonString + ")");
    private static final Pattern dictionaryGet = Pattern.compile(pythonName + "\\.get\\(\\s*(" + pythonString
            + ")(?:\\s*,\\s*(" + pythonString + "|\\{\\s*}|\\[\\s*]|True|False|None))?\\s*\\)");
    private static final Pattern listSlice = Pattern.compile(pythonName + "\\[([0-9]{0,3}):]");
    private static final Pattern stringAddition = Pattern.compile("(" + pythonString + "|" + pythonName
            + ")\\s*\\+\\s*(" + pythonString + ")");
    private static final Pattern stringTernary = Pattern.compile("(" + pythonString + ")\\s+if\\s+(.+?)\\s+else\\s+(" + pythonString + ")");
    private static final Pattern jsonPathComponent = Pattern.compile(
            "\\.([A-Za-z_][A-Za-z0-9_]*)|\\[(['\"])([^'\"\\\\\\r\\n]+)\\2\\]|\\[(-?[0-9]+)\\]");
    private static final ObjectReader jsonValue = new ObjectMapper().readerFor(Object.class)
            .with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);
    private static final int JSON_FILE_LIMIT = 1024 * 1024;
    private static final int LOOP_LIMIT = 16;
    private static final int EXACT_LOOP_LIMIT = 1024;
    private static final Object POSSIBLE_DICTIONARY_KEYS = new Object();
    private static final Pattern extendedListIndex = Pattern.compile("\\$\\{([^{}\\[\\].]+)\\[(-?\\d+)]}");
    private static final Pattern extendedCollection = Pattern.compile("\\$\\{([\\w -]+)((?:\\[[^\\[\\]{}]+])+)}");
    private static final Pattern extendedIndex = Pattern.compile("\\[(" + integerLiteral + "|" + pythonString + ")]");
    private static final Pattern scalarReferencePattern = Pattern.compile(scalarReference);
    private static final Pattern listReferencePattern = Pattern.compile("@\\{[\\w -]+}");
    private static final Pattern simpleScalarCell = Pattern.compile("\\$\\{[^{}.]+}");
    private static final Pattern rangeInteger = Pattern.compile(integerLiteral);
    private static final Pattern indexedScalar = Pattern.compile("(" + scalarReference + ")\\[(-?\\d{1,3})]");
    private static final Pattern stringMethod = Pattern.compile("\\$\\{([\\w -]+)\\.(replace|lower|upper|strip|title)\\("
            + "\\s*(?:(" + pythonString + ")\\s*,\\s*(" + pythonString + ")\\s*)?\\)}");
    private static final Pattern environmentReference = Pattern.compile("%\\{([A-Za-z_][A-Za-z_0-9]*)(?:=([^{}]*))?}");
    private static final Pattern chainedStringMethods = Pattern.compile("\\$\\{([A-Za-z_]\\w*)((?:\\.(?:lower|upper|strip|title)\\(\\)){2,8})}");
    private static final Pattern itemAssignmentToken = Pattern.compile("^[$@&]\\{.*}\\[.*");
    private static final Pattern opaquePythonFunction = Pattern.compile("^\\w+\\(.*");
    private static final Pattern readOnlyPythonFunction = Pattern.compile("^(?:isinstance|str|len|list|dict|bool)\\(.*");
    private static final Pattern readOnlyPythonReference = Pattern.compile("(?:not\\s+)?" + pythonName + "(?:\\s+is\\s+(?:not\\s+)?None)?");
    private static final Pattern readOnlyPythonComparison = Pattern.compile(pythonName + "\\s*(?:<=|>=|==|!=|<|>)\\s*" + integerLiteral);
    private static final Pattern readOnlyRobotReference = Pattern.compile("(?:not\\s+)?" + scalarReference);
    private static final Pattern readOnlyRobotDisjunction = Pattern.compile("not\\s+" + scalarReference + "\\s+or\\s+not\\s+" + scalarReference);
    private static final Pattern readOnlyRobotComparison = Pattern.compile(readOnlyComparison);
    private static final Pattern readOnlyRobotConjunction = Pattern.compile(scalarReference + "\\s+and\\s+" + readOnlyComparison);
    private static final Pattern readOnlyPythonMembership = Pattern.compile(pythonString + "\\s+(?:not\\s+)?in\\s+" + pythonName);

    private StaticScalarValues() {}
    private record ImportLiteral(String value) {}

    public static String expand(KeywordCall call, String text) {
        return expand(call, text, false);
    }

    public static String expandImport(KeywordCall call, String text) {
        return expand(call, text, true);
    }

    /** A proven forwarding chain passes test/suite scope without adding locals. */
    public static String expandScopedImport(String text, SourceFile source) {
        if(SuiteAnalysisContext.analysisBudgetExhausted()) return null;
        var state = new State();
        state.unknownGlobals = SuiteAnalysisContext.globalsAreUnknown();
        state.hiddenCollections.addAll(SuiteAnalysisContext.changedCollections());
        state.putAll(SuiteAnalysisContext.scopedValues());
        state.replaceAll((name, value) -> value instanceof ImportLiteral literal ? literal.value : value);
        return expand(text, state, source, new HashSet<>());
    }

    private static String expand(KeywordCall call, String text, boolean importOperand) {
        if(text == null) return null;
        if(text.indexOf('{') < 0 && text.indexOf('\\') < 0) return text;
        boolean inline = text.contains("${{") && !text.contains("\\");
        if(text.equals(call.getDefinitionToken().getText()) && text.contains("\\")
                && !ValueResolver.hasVariable(call.getDefinitionToken())) return text;
        if(!inline && unsafe(text) && !text.contains("%{")) return null;
        if(!inline && !text.contains("%{") && ValueResolver.findVariables(Token.fromString(text)).isEmpty()) return text;
        if(SuiteAnalysisContext.analysisBudgetExhausted()) {
            Result cached = SuiteAnalysisContext.cachedScalarValues(call);
            if(cached != null) {
                String known = expand(text, cached.state.copy(), call.getSourceFile(), new HashSet<>());
                if(known != null) return known;
            }
            return expand(text, literalSuffix(call), call.getSourceFile(), new HashSet<>());
        }
        Set<KeywordCall> pending = computing.get();
        if(!pending.add(call)) return null;
        try {
            Result values = SuiteAnalysisContext.scalarValues(call, () -> new Result(before(call)));
            State state = values.state.copy();
            if(importOperand) state.replaceAll((name, value) -> value instanceof ImportLiteral literal ? literal.value : value);
            String known = expand(text, state, call.getSourceFile(), new HashSet<>());
            if(known == null && text.equals(call.getDefinitionToken().getText())
                    && scalarReferencePattern.matcher(text).matches() && state.get(key(text)) instanceof ImportLiteral literal
                    && call.resolveStableCandidate(SuiteAnalysisContext.current(), literal.value()).isPresent())
                known = literal.value();
            return known != null || !SuiteAnalysisContext.analysisBudgetExhausted() ? known
                    : expand(text, literalSuffix(call), call.getSourceFile(), new HashSet<>());
        }
        finally { pending.remove(call); if(pending.isEmpty()) computing.remove(); }
    }

    private static State literalSuffix(KeywordCall target) {
        State state = new State();
        state.unknownGlobals = true;
        state.unknownEnvironment = true;
        SourceNode top = target;
        while(top.getAstParent() instanceof Step || top.getAstParent() instanceof Argument)
            top = top.getAstParent();
        if(!(top.getAstParent() instanceof KeywordDefinition owner)) return state;
        var steps = owner.getSteps();
        int index = steps.indexOf(top);
        for(int i = index - 1; i >= 0; i--) {
            if(!(steps.get(i) instanceof Assignment assignment) || assignment.getLeftHandOperand().size() != 1
                    || !(assignment.getLeftHandOperand().get(0) instanceof ScalarVariable variable)) break;
            var call = assignment.getKeywordCall().orElse(null);
            if(call == null || call.getArgumentList().size() != 1 || ValueResolver.hasVariable(call.getDefinitionToken())
                    || !(call.getKeyword().orElse(null) instanceof SetVariable)) break;
            String value = InvocationArguments.text(call.getArgumentList().get(0).getDefinition());
            if(unsafe(value) || ValueResolver.hasVariable(Token.fromString(value))) break;
            state.putIfAbsent(key(variable.getName()), value);
        }
        return state;
    }

    static Object invocationScalar(KeywordCall call, String text) {
        if(!scalarReferencePattern.matcher(text).matches()) return expand(call, text);
        Set<KeywordCall> pending = computing.get();
        if(!pending.add(call)) return null;
        try {
            State state = SuiteAnalysisContext.scalarValues(call, () -> new Result(before(call))).state.copy();
            return runtimeImportArgument(text, state, call.getSourceFile());
        } finally { pending.remove(call); if(pending.isEmpty()) computing.remove(); }
    }

    public static String dynamicOrigin(KeywordCall call) {
        return dynamicOrigins(call).get(0);
    }

    public static List<String> dynamicOrigins(KeywordCall call) {
        if(SuiteAnalysisContext.analysisBudgetExhausted()) return exhaustedOrigins(call);
        State state = SuiteAnalysisContext.scalarValues(call, () -> new Result(before(call))).state;
        if(SuiteAnalysisContext.analysisBudgetExhausted()) return exhaustedOrigins(call);
        if(SuiteAnalysisContext.isWithinLimitedLoop(call)) return List.of("loop_limit");
        if(call.getDefinitionToken().getText().contains("%{")) return List.of("environment_value");
        for(Token variable : ValueResolver.findVariables(call.getDefinitionToken())) {
            String name = key(variable.getText());
            if(state.origins.containsKey(name)) return state.origins.get(name);
            if(state.containsKey(name) && state.get(name) == null) return List.of("unknown_input");
            if(!state.containsKey(name) && definition(variable, call.getSourceFile(), state) == null)
                return List.of("undefined_variable");
        }
        return List.of("other");
    }

    private static List<String> exhaustedOrigins(KeywordCall target) {
        String text = target.getDefinitionToken().getText();
        if(text.contains("%{")) return List.of("environment_value");
        var known = SuiteAnalysisContext.cachedScalarValues(target);
        for(Token ref : ValueResolver.findVariables(target.getDefinitionToken())) {
            if(known != null && known.state.origins.containsKey(key(ref.getText())))
                return known.state.origins.get(key(ref.getText()));
        }
        var producer = immediateScalarProducer(target);
        if(producer != null) {
            var keyword = producer.getKeyword().orElse(null);
            if(isLibraryKeyword(keyword, "OperatingSystem", "getenvironmentvariable")) return List.of("environment_value");
            if(isLibraryKeyword(keyword, "String", "generaterandomstring")) return List.of("library_return");
        }
        return List.of("budget_exhausted");
    }

    public static KeywordCall immediateScalarProducer(KeywordCall target) {
        String text = target.getDefinitionToken().getText();
        SourceNode top = target;
        while(top.getAstParent() instanceof Step || top.getAstParent() instanceof Argument)
            top = top.getAstParent();
        if(text.matches(scalarReference) && top.getAstParent() instanceof KeywordDefinition owner) {
            int index = owner.getSteps().indexOf(top);
            if(index > 0 && owner.getSteps().get(index - 1) instanceof Assignment assignment
                    && assignment.getLeftHandOperand().size() == 1
                    && key(assignment.getLeftHandOperand().get(0).getName()).equals(key(text)))
                return assignment.getKeywordCall().orElse(null);
        }
        return null;
    }

    private static List<String> assignmentOrigins(String reason, KeywordCall call, State state) {
        for(Argument argument : call.getArgumentList()) {
            String value = InvocationArguments.text(argument.getDefinition());
            for(Token variable : ValueResolver.findVariables(Token.fromString(value))) {
                List<String> upstream = state.origins.get(key(variable.getText()));
                if(upstream != null) return prependOrigin(reason, upstream);
            }
            if(call.getKeyword().orElse(null) instanceof Evaluate) {
                var references = pythonVariable.matcher(quotedString.matcher(value).replaceAll(""));
                while(references.find()) {
                    List<String> upstream = state.origins.get(key("${" + references.group(1) + "}"));
                    if(upstream != null) return prependOrigin(reason, upstream);
                }
            }
        }
        return List.of(reason);
    }

    private static List<String> prependOrigin(String reason, List<String> upstream) {
        List<String> chain = new ArrayList<>(upstream.size() + 1);
        chain.add(reason);
        chain.addAll(upstream);
        return List.copyOf(chain);
    }

    public static List<String> argumentOrigins(KeywordCall call, String value) {
        Set<KeywordCall> pending = computing.get();
        if(!pending.add(call)) return List.of();
        try {
            State state = SuiteAnalysisContext.scalarValues(call, () -> new Result(before(call))).state;
            for(Token variable : ValueResolver.findVariables(Token.fromString(value))) {
                List<String> upstream = state.origins.get(key(variable.getText()));
                if(upstream != null) return prependOrigin("unknown_input", upstream);
            }
            return List.of();
        } finally { pending.remove(call); if(pending.isEmpty()) computing.remove(); }
    }

    public static Object expandDefault(KeywordCall caller, UserKeyword keyword, String text, Map<String, ?> parameters) {
        State state = new State(); state.putAll(parameters);
        if(ValueResolver.findVariables(Token.fromString(text)).stream().anyMatch(variable -> !state.containsKey(key(variable.getText())))) {
            Set<KeywordCall> pending = computing.get();
            if(!pending.add(caller)) state.unknownGlobals = true;
            else try {
                State callerState = SuiteAnalysisContext.scalarValues(caller, () -> new Result(before(caller))).state;
                state.unknownGlobals = callerState.unknownGlobals;
                state.hiddenCollections.addAll(callerState.changedCollections());
                callerState.scopedValues.forEach((name, value) -> {
                    if(!state.containsKey(name)) state.put(name, value);
                });
            }
            finally { pending.remove(caller); if(pending.isEmpty()) computing.remove(); }
        }
        return elementValue(text, state, keyword.getSourceFile());
    }

    public static boolean globalsUnknownBefore(KeywordCall call) {
        Set<KeywordCall> pending = computing.get();
        if(!pending.add(call)) return true;
        try { return SuiteAnalysisContext.scalarValues(call, () -> new Result(before(call))).state.unknownGlobals; }
        finally { pending.remove(call); if(pending.isEmpty()) computing.remove(); }
    }

    static List<String> librarySearchOrder(KeywordCall call) {
        Set<KeywordCall> pending = computing.get();
        if(!pending.add(call)) return List.of();
        try { return SuiteAnalysisContext.scalarValues(call, () -> new Result(before(call))).state.searchOrder; }
        finally { pending.remove(call); if(pending.isEmpty()) computing.remove(); }
    }

    private static boolean applySearchOrder(KeywordCall call, State state, SourceFile source) {
        if(!(call.getKeyword().orElse(null) instanceof SetLibrarySearchOrder)) return false;
        State input = state.copy();
        input.replaceAll((name, value) -> value instanceof ImportLiteral literal ? literal.value : value);
        List<Object> names = listParts(call.getArgumentList(), input, source, false);
        state.searchOrder = names == null || names.stream().anyMatch(value -> !(value instanceof String))
                ? List.of() : names.stream().map(String.class::cast).toList();
        return true;
    }

    private static boolean applySingleSearchOrderEffect(KeywordCall call, State state, SourceFile source,
                                                       Set<UserKeyword> active) {
        Keyword target = active.isEmpty() ? call.getKeyword().orElse(null)
                : call.resolveStableCandidate(SuiteAnalysisContext.current(), call.getDefinitionToken().getText()).orElse(null);
        if(target instanceof RunKeyword) {
            var inner = singleNestedCall(call);
            return inner != null && applySingleSearchOrderEffect(inner, state, source, active);
        }
        if(!(target instanceof UserKeyword user)) {
            if(!(target instanceof SetLibrarySearchOrder)) return false;
            if(active.isEmpty()) return applySearchOrder(call, state, source);
            List<String> names = call.getArgumentList().stream()
                    .map(arg -> InvocationArguments.text(arg.getDefinition())).toList();
            if(names.stream().anyMatch(name -> unsafe(name) || ValueResolver.hasVariable(Token.fromString(name)))) return false;
            state.searchOrder = names;
            return true;
        }
        if(!call.getArgumentList().isEmpty() || !user.getArguments().isEmpty()
                || user.getSetup().isPresent() || user.getTearDown().isPresent() || user.getSteps().size() != 1
                || !(user.getSteps().get(0) instanceof KeywordCall body) || active.size() >= LOOP_LIMIT
                || !active.add(user)) return false;
        try {
            return applySingleSearchOrderEffect(body, state, user.getSourceFile(), active);
        } finally {
            active.remove(user);
        }
    }

    public static Set<Object> changedCollectionsBefore(KeywordCall call) {
        Set<KeywordCall> pending = computing.get();
        if(!pending.add(call)) return Set.of();
        try { return SuiteAnalysisContext.scalarValues(call, () -> new Result(before(call))).state.changedCollections(); }
        finally { pending.remove(call); if(pending.isEmpty()) computing.remove(); }
    }

    public static boolean filesMayHaveChangedBefore(KeywordCall call) {
        Set<KeywordCall> pending = computing.get();
        if(!pending.add(call)) return true;
        try { return SuiteAnalysisContext.scalarValues(call, () -> new Result(before(call))).state.filesMayHaveChanged; }
        finally { pending.remove(call); if(pending.isEmpty()) computing.remove(); }
    }

    public static Map<String, Object> scopedValuesBefore(KeywordCall call) {
        Set<KeywordCall> pending = computing.get();
        if(!pending.add(call)) return Map.of();
        try { return Map.copyOf(SuiteAnalysisContext.scalarValues(call, () -> new Result(before(call))).state.scopedValues); }
        finally { pending.remove(call); if(pending.isEmpty()) computing.remove(); }
    }

    static List<String> expandList(KeywordCall call, String name, int start) {
        if(unsafe(name)) return null;
        Set<KeywordCall> pending = computing.get();
        if(!pending.add(call)) return null;
        try {
            State state = SuiteAnalysisContext.scalarValues(call, () -> new Result(before(call))).state.copy();
            return listValues(name, start, state, call.getSourceFile());
        } finally { pending.remove(call); if(pending.isEmpty()) computing.remove(); }
    }

    private static List<String> listValues(String name, int start, State state, SourceFile source) {
        Object values = collectionValue(name, state, source);
        return values instanceof List<?> list ? list.stream().skip(start).map(StaticScalarValues::scalar).toList() : null;
    }

    @SuppressWarnings("unchecked")
    private static List<Object> knownList(String name, State state, SourceFile source) {
        if(!collectionReference.matcher(name).matches() || unsafe(name)) return null;
        String key = key(name);
        if(state.containsKey(key)) {
            if(state.get(key) instanceof List<?> list) {
                List<Object> bound = state.globalLists.get(list);
                return bound == null ? (List<Object>) list : bound;
            }
            String count = scalar(state.get(key + "[]"));
            if(count == null) return null;
            List<Object> values = new ArrayList<>();
            for(int i = 0; i < Integer.parseInt(count); i++) values.add(scalar(state.get(key + "[" + i + "]")));
            state.put(key, values);
            return values;
        }
        if(state.unknownGlobals || shadowed(state, key)) return null;
        StaticVariableLookup.Definition list = definition(Token.fromString(name), source, state);
        List<?> literals = list == null ? null : list.literalList();
        if(literals == null) {
            return list != null && declaredCollection(list) instanceof List<?> values
                    ? state.globalLists.computeIfAbsent(containerIdentity(list), ignored -> new ArrayList<>(values)) : null;
        }
        if(literals.size() > EXACT_LOOP_LIMIT) return null;
        return state.globalLists.computeIfAbsent(containerIdentity(list),
                ignored -> Collections.unmodifiableList((List<Object>) literals));
    }

    static Object expandCollection(KeywordCall call, String name) {
        if(name == null || !name.startsWith("${") || unsafe(name)) return null;
        Set<KeywordCall> pending = computing.get();
        if(!pending.add(call)) return null;
        try {
            State state = SuiteAnalysisContext.scalarValues(call, () -> new Result(before(call))).state.copy();
            if(name.matches("\\$\\{[^{}]+}") && state.get(key(name)) instanceof Number number
                    && number.toString().matches(integerLiteral)) return number;
            Object value = collectionValue(name, state, call.getSourceFile());
            return value instanceof List<?> list ? new BoundList(list) : value;
        } finally { pending.remove(call); if(pending.isEmpty()) computing.remove(); }
    }

    private static Object declaredCollection(StaticVariableLookup.Definition found) {
        VariableAssignment declaration = found.declaration;
        if(declaration == null) return null;
        Set<VariableAssignment> pending = declaring.get();
        if(pending.size() >= 20 || !pending.add(declaration)) return null;
        try {
            State scope = new State();
            SourceFile source = declaration.getSourceFile();
            if(declaration.getVariable() instanceof DictionaryVariable)
                return createDictionary(declaration.getValues(), scope, source, false, true);
            if(declaration.getVariable() instanceof ListVariable)
                return listParts(declaration.getValues(), scope, source, true);
            return null;
        } finally {
            pending.remove(declaration);
            if(pending.isEmpty()) declaring.remove();
        }
    }

    private static Object collectionValue(String text, State state, SourceFile source) {
        if(!text.startsWith("${")) return null;
        if(text.indexOf("${", 2) >= 0) text = reduceVariableNames(text, state, source, new HashSet<>());
        if(text == null) return null;
        var variable = collectionReference.matcher(text);
        if(unsafe(text) || !variable.lookingAt()) return null;
        String name = variable.group(), normalized = key(name);
        if(variable.end() == text.length()) {
            Object local = state.get(normalized);
            if(local instanceof ListChoices || local instanceof DictionaryChoices) return local;
            if(local instanceof ModeledXml) return collectionBinding(local, state);
            if(local instanceof StaticVariableLookup.Attributes)
                return state.hiddenCollections.contains(local) ? null : local;
            KnownDictionary map = dictionary(name, state, source);
            if(map != null) return map;
            List<?> list = knownList(name, state, source);
            if(list != null || state.containsKey(normalized)) return list;
            if(!state.unknownGlobals && !shadowed(state, normalized)) {
                var found = definition(Token.fromString(name), source, state);
                if(found != null && found.value instanceof StaticVariableLookup.Attributes) return found.value;
            }
            if(!extendedCollection.matcher(name).matches()) return null;
            if(!state.unknownGlobals && definition(Token.fromString(name), source, state) != null) return null;
            return collectionBinding(extendedCollectionItem(name, state, source), state);
        }
        Object value = state.get(normalized);
        if(!state.containsKey(normalized) && !state.unknownGlobals && !shadowed(state, normalized)) {
            StaticVariableLookup.Definition found = definition(Token.fromString(name), source, state);
            if(found != null) {
                value = found.value;
                if(!found.isData()) {
                    KnownDictionary map = dictionary(name, state, source);
                    value = map == null ? knownList(name, state, source) : map;
                }
            }
        }
        var index = item.matcher(text);
        for(int end = variable.end(); end < text.length(); end = index.end()) {
            index.region(end, text.length());
            if(!index.lookingAt()) return null;
            Object subscript = subscript(index.group(1), value, state, source, new HashSet<>());
            if(subscript == unknownIndex) return null;
            value = collectionItem(value, subscript, state);
        }
        return collectionBinding(value, state);
    }

    private static Object collectionBinding(Object value, State state) {
        if(value instanceof ModeledXml xml) return state.hiddenCollections.contains(xml.element().getOwnerDocument()) ? null : value;
        if(value instanceof KnownDictionary map) return state.current(map);
        if(value instanceof Map<?, ?> map) return state.current(new KnownDictionary(map, map));
        if(value instanceof List<?> list && list.size() <= InvocationArguments.LIST_LIMIT)
            return state.globalLists.computeIfAbsent(list, ignored -> new ArrayList<>(list));
        return null;
    }

    private static boolean unsafe(String text) {
        return text.contains("\\") || text.contains("@{") || text.contains("&{") || text.contains("%{")
                || text.contains("${{");
    }

    private static String expand(String text, State state, SourceFile source, Set<String> active) {
        if(text == null) return null;
        if(text.indexOf('{') < 0 && text.indexOf('\\') < 0) return text;
        if(text.contains("${{") && !text.contains("\\"))
            text = LiteralExpressions.expandInline(text, expression -> evaluateLiteral(expression, state, source));
        if(text == null) return null;
        if(text.contains("%{") && !text.contains("\\")) {
            var marker = environmentReference.matcher(text);
            StringBuilder result = new StringBuilder();
            while(marker.find()) {
                String name = marker.group(1);
                String value = state.environment.get(name);
                if(value == null && !state.environment.containsKey(name) && !state.unknownEnvironment
                        && System.getenv(name) == null) value = marker.group(2);
                if(value == null || unsafe(value) || ValueResolver.hasVariable(Token.fromString(value))) return null;
                marker.appendReplacement(result, java.util.regex.Matcher.quoteReplacement(value));
            }
            text = marker.appendTail(result).toString();
        }
        if(unsafe(text.indexOf('\\') < 0 ? text : text.replace("${\\n}", ""))) return null;
        var chained = chainedStringMethods.matcher(text);
        if(chained.matches()) {
            Object value = evaluateLiteral("$" + chained.group(1) + chained.group(2), state, source);
            return scalar(value);
        }
        var method = stringMethod.matcher(text);
        boolean hasStringMethod = method.find();
        // A nested variable inside a quoted method argument is a string value,
        // not part of the variable's identifier.
        if(!hasStringMethod && text.indexOf("${", 2) >= 0) {
            text = reduceVariableNames(text, state, source, active);
            if(text == null) return null;
            method = stringMethod.matcher(text);
            hasStringMethod = method.find();
        }
        if(hasStringMethod) {
            String expression = method.group();
            if(active.size() >= 20 || !active.add(expression)) return null;
            String value = expandStringMethod(method, state, source, active);
            String prefix = expand(text.substring(0, method.start()), state, source, active);
            String suffix = expand(text.substring(method.end()), state, source, active);
            active.remove(expression);
            if(value == null || prefix == null || suffix == null) return null;
            String result = prefix + value + suffix;
            return ValueResolver.hasVariable(Token.fromString(result)) ? null : result;
        }
        var extended = extendedListIndex.matcher(text);
        if(extended.matches() && !state.containsKey(key(text)) && !state.unknownGlobals
                && definition(Token.fromString(text), source, state) == null) {
            String base = "${" + extended.group(1) + "}";
            if(knownList(base, state, source) != null)
                return expand(base + "[" + extended.group(2) + "]", state, source, active);
        }
        StringBuilder result = new StringBuilder();
        int end = 0;
        for(Token variable : ValueResolver.findVariables(Token.fromString(text))) {
            if(variable.getStartOffset() < end) continue; // Already resolved inside an index.
            result.append(text, end, variable.getStartOffset());
            end = variable.getEndOffset();
            boolean indexed = end < text.length() && text.charAt(end) == '[';
            String key = key(variable.getText());
            if(active.size() >= 20 || !active.add(key)) return null;
            String value;
            boolean literal = false;
            SourceFile valueSource = source;
            StaticVariableLookup.Definition definition = null;
            List<?> list = state.get(key) instanceof List<?> local ? local : null;
            KnownDictionary map = state.get(key) instanceof KnownDictionary local ? local : null;
            Object alternatives = state.get(key) instanceof DictionaryChoices || state.get(key) instanceof ListChoices ? state.get(key) : null;
            if(indexed && !state.containsKey(key) && !state.unknownGlobals && !shadowed(state, key)) {
                definition = definition(variable, source, state);
                if(definition != null) {
                    list = knownList(variable.getText(), state, source);
                    if(list == null && !definition.isData()) map = dictionary(variable.getText(), state, source);
                }
            }
            if(state.containsKey(key) || list != null || map != null) {
                String lookup = key;
                if(indexed) {
                    var match = item.matcher(text).region(end, text.length());
                    if(!match.lookingAt()) return null;
                    if(map != null || list != null || alternatives != null) {
                        Object container = map != null ? map : list != null ? list : alternatives;
                        Object index = subscript(match.group(1), container, state, source, active);
                        if(index == unknownIndex) return null;
                        Object selected = collectionItem(container, index, state);
                        while(match.end() < text.length() && text.charAt(match.end()) == '[') {
                            match.region(match.end(), text.length());
                            if(!match.lookingAt()) return null;
                            index = subscript(match.group(1), selected, state, source, active);
                            if(index == unknownIndex) return null;
                            selected = collectionItem(selected, index, state);
                        }
                        value = scalar(selected);
                    }
                    else {
                        if(match.end() < text.length() && text.charAt(match.end()) == '[') return null;
                        String index = listIndex(match.group(1), state, source);
                        if(index == null) return null;
                        int position;
                        try { position = Integer.parseInt(index.strip()); }
                        catch(NumberFormatException invalid) { return null; }
                        if(position < 0) {
                            String count = scalar(state.get(key + "[]"));
                            if(count == null) return null;
                            position += Integer.parseInt(count);
                        }
                        lookup += "[" + position + "]";
                        value = scalar(state.get(lookup));
                    }
                    end = match.end();
                } else {
                    Object local = state.get(lookup);
                    value = local instanceof Number && (variable.getStartOffset() != 0 || end != text.length())
                            ? local.toString() : scalar(local);
                }
                literal = true;
            } else {
                // A local/parameter base also shadows extended global names, e.g. ${config.NAME}.
                if(shadowed(state, key)) {
                    String raw = variable.getText();
                    int dot = raw.indexOf('.');
                    if(dot < 0 || indexed) return null;
                    Object local = state.get(key(raw.substring(0, dot) + "}"));
                    String field = raw.substring(dot + 1, raw.length() - 1);
                    if(local instanceof StaticVariableLookup.Attributes attributes) {
                        if(state.hiddenCollections.contains(local) || !attributes.values().containsKey(field)) return null;
                        result.append(attributes.values().get(field));
                        active.remove(key);
                        continue;
                    }
                    if(!(local instanceof KnownDictionary dictionary) || !state.localDictionaries.contains(dictionary.identity)
                            || !StaticVariableLookup.isDictionaryKeyAttribute(field)
                            || !(state.current(dictionary).values.get(field) instanceof String known)) return null;
                    result.append(known);
                    active.remove(key);
                    continue;
                }
                if(definition == null && !state.unknownGlobals && !indexed) definition = definition(variable, source, state);
                while(indexed && end < text.length() && text.charAt(end) == '[') {
                    if(definition == null) return null;
                    var match = item.matcher(text).region(end, text.length());
                    if(!match.lookingAt()) return null;
                    Object index = subscript(match.group(1), definition.dictionary(), state, source, active);
                    if(index == unknownIndex) return null;
                    Object identity = containerIdentity(definition);
                    definition = definition.item(index, state.dictionaryWrites.get(identity),
                            state.globalListMutated ? state.globalLists.get(identity) : null);
                    if(definition == null) return null;
                    end = match.end();
                }
                literal = definition != null && definition.isData();
                // A whole variable retains its type in Robot; only interpolation produces a string.
                if(literal && variable.getStartOffset() == 0 && end == text.length()
                        && !(definition.value instanceof String)) return null;
                value = state.unknownGlobals ? null : global(variable, definition);
                if(value == null && definition == null && !indexed) {
                    value = scalar(extendedCollectionItem(variable.getText(), state, source));
                    if(value == null) value = pathVariable(key, source);
                    literal = value != null;
                }
                if(definition != null && !definition.isData()) valueSource = definition.declaration.getSourceFile();
                if(value == null && definition == null && (variable.getStartOffset() != 0 || end != text.length()))
                    value = literalReference(variable.getText(), state, source);
            }
            if(value != null && !literal) value = expand(value, state, valueSource, active);
            active.remove(key);
            if(value == null) return null;
            result.append(value);
        }
        String expanded = result.append(text, end, text.length()).toString();
        return ValueResolver.hasVariable(Token.fromString(expanded)) ? null : expanded;
    }

    private static String reduceVariableNames(String text, State state, SourceFile source, Set<String> active) {
        for(int substitutions = 0; substitutions < LOOP_LIMIT; substitutions++) {
            int inner = -1;
            int end = -1;
            boolean outer = false;
            for(int i = 0; i < text.length(); i++) {
                if(text.startsWith("${", i)) {
                    if(outer) inner = i;
                    outer = true;
                    i++;
                } else if(text.charAt(i) == '}') {
                    if(inner != -1) { end = i; break; }
                    outer = false;
                }
            }
            if(inner == -1) return text;
            if(end == -1) return null;
            String fragment = expand(text.substring(inner, end + 1), state, source, active);
            if(fragment == null || !variableNameFragment.matcher(fragment).matches()) return null;
            text = text.substring(0, inner) + fragment + text.substring(end + 1);
        }
        return null;
    }

    private static Object extendedCollectionItem(String reference, State state, SourceFile source) {
        var access = extendedCollection.matcher(reference);
        if(!access.matches()) return null;
        Object value = collectionValue("${" + access.group(1) + "}", state, source);
        var index = extendedIndex.matcher(access.group(2));
        for(int end = 0; end < access.group(2).length(); end = index.end()) {
            if(!index.find(end) || index.start() != end) return null;
            String subscript = index.group(1);
            boolean quoted = subscript.startsWith("'") || subscript.startsWith("\"");
            if(quoted ? !(value instanceof KnownDictionary || value instanceof DictionaryChoices || value instanceof Map<?, ?>)
                    : !(value instanceof List<?> || value instanceof ListChoices)) return null;
            value = collectionItem(value, quoted ? unquote(subscript) : subscript, state);
        }
        return value;
    }

    private static String expandStringMethod(java.util.regex.Matcher method, State state, SourceFile source, Set<String> active) {
        String expression = method.group();
        Token token = Token.fromString(expression);
        String base = "${" + method.group(1) + "}";
        // Robot resolves an exact variable name before trying extended syntax.
        if(state.containsKey(key(expression))) return scalar(state.get(key(expression)));
        if(!state.containsKey(key(base)) && !state.unknownGlobals) {
            var found = definition(token, source, state);
            if(found != null) return global(token, found);
        }
        String value = expand(base, state, source, active);
        if(value == null) return null;
        if(method.group(2).equals("replace")) {
            if(method.group(3) == null) return null;
            String from = expandQuoted(method.group(3), state, source, active);
            String to = expandQuoted(method.group(4), state, source, active);
            if(from == null || to == null || from.isEmpty() && value.codePointCount(0, value.length()) != value.length()) return null;
            return value.replace(from, to);
        }
        if(method.group(3) != null || !value.matches("[ -~\\t\\r\\n]*")) return null;
        return switch(method.group(2)) {
            case "lower" -> value.toLowerCase(Locale.ROOT);
            case "upper" -> value.toUpperCase(Locale.ROOT);
            case "title" -> LiteralExpressions.title(value);
            default -> value.strip();
        };
    }

    private static String expandQuoted(String literal, State state, SourceFile source, Set<String> active) {
        String value = expand(unquote(literal), state, source, active);
        return value == null || value.indexOf(literal.charAt(0)) >= 0 || value.matches("(?s).*[\\\\\\r\\n].*") ? null : value;
    }

    private static final Object unknownIndex = new Object();

    private static Object subscript(String raw, Object container, State state, SourceFile source, Set<String> active) {
        boolean mapping = container instanceof Map<?, ?> || container instanceof KnownDictionary
                || container instanceof DictionaryChoices;
        if(mapping && collectionReference.matcher(raw).matches()) {
            String name = key(raw);
            if(state.containsKey(name)) {
                Object value = state.get(name);
                if(value == NoneValue.INSTANCE) return null;
                return value instanceof String || value instanceof Number || value instanceof Boolean ? value : unknownIndex;
            }
            if(!state.unknownGlobals && !shadowed(state, name)) {
                var found = definition(Token.fromString(raw), source, state);
                if(found != null && found.isData()) {
                    Object value = found.value;
                    return value == null || value instanceof String || value instanceof Number || value instanceof Boolean ? value : unknownIndex;
                }
                if(found == null) {
                    Object primitive = numericOrBooleanReference(raw, state, source);
                    if(primitive != null) return primitive;
                    String literal = raw.substring(2, raw.length() - 1);
                    if(literal.equalsIgnoreCase("none") || literal.equalsIgnoreCase("null")) return null;
                    if(literal.matches("[+-]?[0-9]{0,18}\\.[0-9]{1,18}")) return Double.valueOf(literal);
                }
            }
        }
        String expanded = expand(raw, state, source, active);
        if(expanded == null && !mapping) expanded = numericIndex(raw, state, source);
        return expanded == null ? unknownIndex : expanded;
    }

    private static Object collectionItem(Object value, Object key, State state) {
        if(value instanceof KnownDictionary map) {
            Map<?, ?> values = state.current(map).values;
            return StaticVariableLookup.mappingValue(values, key);
        }
        if(value instanceof Map<?, ?> map) {
            Map<?, ?> values = state.dictionaryWrites.getOrDefault(map, map);
            return StaticVariableLookup.mappingValue(values, key);
        }
        if(value instanceof List<?> list) {
            List<?> updated = state.globalLists.get(list);
            return key instanceof String index ? listProjection(updated == null ? list : updated, index) : null;
        }
        if(value instanceof DictionaryChoices choices)
            return agreedProjection(choices.options.stream().map(map -> collectionItem(map, key, state)).toList());
        if(value instanceof ListChoices choices)
            return agreedProjection(choices.options.stream().map(list -> collectionItem(list, key, state)).toList());
        return null;
    }

    private static Object listProjection(List<?> list, String index) {
        var bounds = sliceBounds.matcher(index);
        if(!bounds.matches()) return listItem(list, index);
        Long start = bounds.group(1) == null ? null : Long.valueOf(bounds.group(1));
        Long stop = bounds.group(2) == null ? null : Long.valueOf(bounds.group(2));
        long step = bounds.group(3) == null ? 1 : Long.parseLong(bounds.group(3));
        return step == 0 ? null : new LiteralExpressions.Slice(start, stop, step).apply(list);
    }

    private static int normalizeSliceIndex(int index, int length) {
        return Math.min(length, Math.max(0, index < 0 ? length + index : index));
    }

    private static Object listExpansion(String text, State state, SourceFile source) {
        var slice = listExpansionSlice.matcher(text);
        if(!slice.matches()) return collectionValue(text, state, source);
        List<Object> list = knownList(slice.group(1), state, source);
        String start = slice.group(2) == null ? "" : listIndex(slice.group(2), state, source);
        String stop = slice.group(3) == null ? "" : listIndex(slice.group(3), state, source);
        String step = slice.group(4) == null ? "" : listIndex(slice.group(4), state, source);
        if(list == null || start == null || stop == null || step == null) return null;
        return listProjection(list, start + ":" + stop + ":" + step);
    }

    private static Object agreedProjection(List<?> values) {
        if(values.isEmpty()) return null;
        Object first = values.get(0);
        if(first == null || values.stream().allMatch(value -> first == value || !(first instanceof List<?>) && first.equals(value))) return first;
        return dictionaryAlternatives(values);
    }

    private static DictionaryChoices dictionaryAlternatives(List<?> values) {
        List<KnownDictionary> options = new ArrayList<>();
        Set<Object> identities = Collections.newSetFromMap(new IdentityHashMap<>());
        for(Object value : values) {
            if(value instanceof KnownDictionary map) {
                if(identities.add(map.identity)) options.add(map);
            } else if(value instanceof DictionaryChoices choices) {
                for(KnownDictionary map : choices.options) if(identities.add(map.identity)) options.add(map);
            } else return null;
            if(options.size() > LOOP_LIMIT) return null;
        }
        return new DictionaryChoices(List.copyOf(options));
    }

    private static boolean shadowed(State state, String key) {
        for(int dot = key.lastIndexOf('.'); dot > 1; dot = key.lastIndexOf('.', dot - 1))
            if(state.containsKey(key.substring(0, dot) + "}")) return true;
        return false;
    }

    private static StaticVariableLookup.Definition definition(Token variable, SourceFile source, State state) {
        SourceFile suite = SuiteAnalysisContext.current();
        StaticVariableLookup.Definition found = StaticVariableLookup.find(suite == null ? source : suite, variable.getText(), state.dictionaryWrites, state.hiddenCollections);
        if(found == null && suite != null && suite != source)
            found = StaticVariableLookup.find(source, variable.getText(), state.dictionaryWrites, state.hiddenCollections);
        return found;
    }

    private static String scalar(Object value) { return value instanceof String ? (String) value : null; }

    private static Object containerIdentity(StaticVariableLookup.Definition definition) {
        return definition.identity();
    }

    private static KnownDictionary dictionary(String name, State state, SourceFile source) {
        if(!collectionReference.matcher(name).matches() || unsafe(name)) return null;
        String key = key(name);
        if(state.containsKey(key)) return state.get(key) instanceof KnownDictionary map ? state.current(map) : null;
        if(state.unknownGlobals || shadowed(state, key)) return null;
        StaticVariableLookup.Definition found = definition(Token.fromString(name), source, state);
        if(found == null) return null;
        Map<?, ?> values = found.dictionary();
        if(values == null && declaredCollection(found) instanceof Map<?, ?> map) values = map;
        return values == null ? null : state.current(new KnownDictionary(containerIdentity(found), values));
    }

    private static String global(Token variable, StaticVariableLookup.Definition found) {
        if(found == null) {
            if(key(variable.getText()).equals("${empty}")) return "";
            if(key(variable.getText()).equals("${space}")) return " ";
            if(key(variable.getText()).equals("${\\n}")) return System.lineSeparator();
            return null;
        }
        if(found.isData()) return found.scalarText();
        VariableAssignment definition = found.declaration;
        if(!(definition.getVariable() instanceof ScalarVariable)
                || definition.getVariable().getTokens().asList().stream().anyMatch(t -> t.getText().contains(": "))
                || definition.getValues().size() != 1 || !definition.getValues().get(0).isLiteral()) return null;
        return definition.getValues().get(0).getName();
    }

    private static String pathVariable(String name, SourceFile source) {
        if(name.equals("${/}")) return File.separator;
        if(source == null || source.getSource().isInMemory()) return null;
        if(name.equals("${curdir}")) return source.getSource().asFile().getAbsoluteFile().getParent();
        if(name.equals("${execdir}")) return source.getProject().getExecutionDirectory().getAbsolutePath();
        return null;
    }

    private static State before(SourceNode call) {
        if(SuiteAnalysisContext.analysisBudgetExhausted()) {
            State unavailable = new State();
            unavailable.invalidate();
            return unavailable;
        }
        KeywordDefinition owner = Ast.getParentByType(call, KeywordDefinition.class).orElse(null);
        var frame = SuiteAnalysisContext.snapshot();
        if(frame != null && frame.getLoop() != null && frame.getOwner() == owner) {
            List<Step> steps = frame.getLoop().getSteps();
            Prefix prefix = cachedPrefix(steps, call);
            State state = prefix == null ? frame.getLoopEntry().state.copy() : prefix.values.state.copy();
            if(advanceToCall(steps.subList(prefix == null ? 0 : prefix.index, steps.size()), call, state)) return state;
        }
        if(frame != null && frame.getLoop() == null && frame.getOwner() == owner && owner != null) {
            if(call instanceof Step step && step.getAstParent() == owner) {
                Result entry = SuiteAnalysisContext.cachedStepValues(step);
                if(entry != null) return entry.state.copy();
            }
            List<Step> steps = owner.getSteps();
            Prefix prefix = cachedPrefix(steps, call);
            if(prefix != null) {
                State state = prefix.values.state.copy();
                if(advanceToCall(steps.subList(prefix.index, steps.size()), call, state)) return state;
            }
        }
        State initial = new State();
        initial.unknownGlobals = SuiteAnalysisContext.globalsAreUnknown();
        initial.hiddenCollections.addAll(SuiteAnalysisContext.changedCollections());
        initial.filesMayHaveChanged = SuiteAnalysisContext.filesMayHaveChanged();
        initial.putAll(SuiteAnalysisContext.scopedValues());
        initial.scopedValues.putAll(SuiteAnalysisContext.scopedValues());
        if(owner == null) return initial;
        if(owner instanceof UserKeyword) for(Argument parameter : ((UserKeyword) owner).getArguments())
            initial.put(key(parameter.getDefinitionToken().getText()), null);
        initial.putAll(SuiteAnalysisContext.valuesFor(call));
        initial.origins.putAll(SuiteAnalysisContext.bindingOrigins());
        if(owner instanceof UserKeyword && ((UserKeyword) owner).getSetup().filter(setup -> contains(setup, call)).isPresent()) return initial;
        if(owner instanceof TestCase && ((TestCase) owner).getSetup().filter(setup -> contains(setup, call)).isPresent()) return initial;
        TestProcessing setup = owner instanceof UserKeyword ? ((UserKeyword)owner).getSetup().orElse(null)
                : owner instanceof TestCase ? ((TestCase)owner).getSetup().orElse(owner.getSourceFile().getSettings().getTestSetup()) : null;
        State state = owner instanceof TestCase test ? afterSuiteSetup(test, initial) : initial;
        if(setup != null) setup.getCall().ifPresent(fixture -> {
            SourceFile source = owner.getSourceFile();
            if(!applySearchOrder(fixture, state, source) && !applyVariableImport(fixture, state, source)
                    && !(owner instanceof TestCase && applyScopeWrite(fixture, state, source, false))
                    && !preservesVariables(fixture, new HashSet<>(), state)
                    && !(owner instanceof TestCase && applyScopedKeyword(fixture, state)))
                applyUnknownEffects(fixture, state, source, new HashSet<>());
        });
        if(advanceToCall(owner.getSteps(), call, state)) return state;
        if(owner instanceof UserKeyword && ((UserKeyword) owner).getTearDown().filter(teardown -> contains(teardown, call)).isPresent()) return state;
        if(owner instanceof TestCase && ((TestCase) owner).getTearDown().filter(teardown -> contains(teardown, call)).isPresent()) return state;
        state.invalidate();
        return state;
    }

    private record Prefix(int index, Result values) {}

    private static Prefix cachedPrefix(List<Step> steps, SourceNode target) {
        for(SourceNode node = target; node != null; node = node.getAstParent()) {
            if(!(node instanceof Step)) continue;
            int index = steps.indexOf(node);
            if(index < 0) continue;
            // The entry state also covers a call nested inside a Run Keyword wrapper.
            for(int i = index; i >= 0; i--) {
                Result cached = SuiteAnalysisContext.cachedStepValues(steps.get(i));
                if(cached != null) return new Prefix(i, cached);
            }
            break;
        }
        return null;
    }

    private static State afterSuiteSetup(TestCase test, State state) {
        SourceFile source = test.getSourceFile();
        TestProcessing setup = source.getSettings().getSuiteSetup();
        var preceding = test.getPrecedingGlobals();
        if(setup == null && preceding.isEmpty() && !source.getProject().hasSuiteInitializers()) return state;
        Result cached = SuiteAnalysisContext.suiteSetupValues(test);
        if(cached != null) return cached.state.copy();
        preceding.forEach((name, value) -> {
            if(!state.containsKey(name) && definition(Token.fromString(name), source, state) == null) {
                state.put(name, value);
                state.scopedValues.put(name, value);
            }
        });
        boolean inherited = applyParentSuiteSetup(source, state) || !preceding.isEmpty();
        if(setup == null && !inherited) return state;
        applySuiteSetup(setup, state, source);
        // The entry is shared by multiple metric traversals. Keep mutable containers private.
        if(state.globalLists.isEmpty() && state.dictionaryBases.isEmpty() && state.dictionaryWrites.isEmpty()
                && state.values().stream().allMatch(StaticScalarValues::immutableSetupValue)
                && state.scopedValues.values().stream().allMatch(StaticScalarValues::immutableSetupValue))
            SuiteAnalysisContext.rememberSuiteSetup(test, new Result(state.copy()));
        return state;
    }

    /** Carry proven global writes across sibling suite files in Robot's default order. */
    public static void capturePrecedingSuiteGlobals(Project project) {
        if(project.getRootFolder().isInMemory() || project.hasSuiteInitializers()) return;
        List<SourceFile> suites = project.getSourceFiles().stream()
                .filter(file -> !file.getTestCases().isEmpty()).toList();
        if(suites.size() < 2 || suites.stream().map(file -> file.getSource().asFile().getParentFile()).distinct().count() != 1)
            return;
        if(suites.stream().map(file -> file.getSource().asFile().getName().toLowerCase(Locale.ROOT)).distinct().count() != suites.size())
            return;
        State globals = new State();
        for(SourceFile suite : suites.stream().sorted(Comparator.comparing(
                file -> file.getSource().asFile().getName().toLowerCase(Locale.ROOT))).toList()) {
            Settings settings = suite.getSettings();
            if(!settings.getLibraries().isEmpty() || !settings.getVariableFiles().isEmpty() || !settings.getResources().isEmpty()) return;
            if(settings.getSuiteSetup() != null || settings.getSuiteTeardown() != null
                    || settings.getTestSetup() != null || settings.getTestTeardown() != null || settings.getTestTemplate() != null
                    || settings.hasDefaultTag("robot:skip") || settings.hasForceTag("robot:skip"))
                return;
            for(TestCase test : suite.getTestCases()) {
                if(test.getSetup().isPresent() || test.getTearDown().isPresent() || test.getTemplate().isPresent()
                        || test.getTags().stream().anyMatch(tag -> ValueResolver.hasVariable(tag.getDefinitionToken())
                                || tag.getDefinitionToken().getText().equalsIgnoreCase("robot:skip"))) return;
                test.setPrecedingGlobals(globals.scopedValues);
                for(Step step : test.getSteps()) {
                    if(!(step instanceof KeywordCall call)) return;
                    var keywords = call.getAllPotentialKeywords(Link.Import.STATIC);
                    if(keywords.size() != 1) return;
                    Keyword keyword = keywords.iterator().next();
                    if(keyword instanceof NoOperation && call.getArgumentList().isEmpty()) continue;
                    if(!(keyword instanceof SetGlobalVariable) || !applyScopeWrite(call, globals, suite, false)
                            || globals.scopedValues.values().stream().anyMatch(value -> !immutableSetupValue(value))) return;
                }
            }
        }
    }

    private static boolean applyParentSuiteSetup(SourceFile source, State state) {
        if(source.getSource().isInMemory()) return false;
        var project = source.getProject();
        Path root = project.getRootFolder().asFile().toPath().toAbsolutePath().normalize();
        Path directory = source.getSource().asFile().toPath().toAbsolutePath().normalize().getParent();
        Deque<SourceFile> parents = new ArrayDeque<>();
        for(Path parent = directory; parent != null && parent.startsWith(root); parent = parent.getParent()) {
            project.getSourceFile(parent.resolve("__init__.robot").toUri())
                    .filter(initializer -> initializer != source).ifPresent(parents::addFirst);
        }
        if(parents.isEmpty()) return false;
        State inherited = new State();
        for(SourceFile parent : parents) {
            TestProcessing setup = parent.getSettings().getSuiteSetup();
            if(setup == null || setup.getCall().isEmpty()) continue;
            KeywordCall call = setup.getCall().get();
            Keyword keyword = call.getKeyword().orElse(null);
            if((keyword instanceof SetGlobalVariable || keyword instanceof SetSuiteVariable && usesChildScope(call))
                    && applyScopeWrite(call, inherited, parent, true)) continue;
            if(!preservesVariables(call, new HashSet<>(), inherited)) inherited = new State();
        }
        inherited.scopedValues.forEach((name, value) -> {
            if(!state.containsKey(name) && definition(Token.fromString(name), source, state) == null) {
                state.put(name, value);
                state.scopedValues.put(name, value);
            }
        });
        return !inherited.scopedValues.isEmpty();
    }

    private static boolean immutableSetupValue(Object value) {
        return value == null || value instanceof String || value instanceof Number
                || value instanceof Boolean || value == NoneValue.INSTANCE;
    }

    private static boolean advanceToCall(List<Step> steps, SourceNode call, State state) {
        for(Step step : steps) {
            if(state.invalidations == 0 && !state.unknownGlobals && state.size() <= 32
                    && state.dictionaryWrites.size() <= 4 && state.globalLists.isEmpty())
                SuiteAnalysisContext.rememberStepValues(step, () -> new Result(state.copy()));
            if(step == call) return true;
            if(contains(step, call)) {
                if(step instanceof ControlBlock block) {
                    // EXCEPT can enter after any preceding statement in the TRY body.
                    if(block.getKind() == ControlBlock.Kind.TRY) {
                        var handler = block.getSteps().stream().filter(child -> child instanceof ControlBlock branch
                                && branch.getKind() == ControlBlock.Kind.EXCEPT && contains(branch, call)).findFirst();
                        if(handler.isPresent()) {
                            var known = knownFailureHandler(block, state, call.getSourceFile());
                            if(known != null && known.handler == handler.get()) {
                                known.bind(state);
                                return advanceToCall(known.handler.getSteps(), call, state);
                            }
                            State prefix = state.copy();
                            List<State> possibilities = new ArrayList<>();
                            possibilities.add(prefix.copy());
                            for(Step child : block.getSteps()) {
                                if(child instanceof ControlBlock branch && branch.getKind() == ControlBlock.Kind.EXCEPT) break;
                                update(child, prefix, call.getSourceFile());
                                possibilities.add(prefix.copy());
                            }
                            state.retainAgreements(possibilities);
                            state.replaceAll((name, value) -> value instanceof KeywordChoices ? null : value);
                            advanceToCall(handler.get().getSteps(), call, state);
                        } else advanceToCall(block.getSteps(), call, state);
                    } else if(block.getKind() == ControlBlock.Kind.WHILE || literalGroup(block))
                        advanceToCall(block.getSteps(), call, state);
                    else if(block.getKind() == ControlBlock.Kind.IF) {
                        List<Step> selected = selectedBranch(block, state, call.getSourceFile());
                        if(selected != null && advanceToCall(selected, call, state)) return true;
                        if(selected == null) {
                            for(List<Step> branch : branchBodies(block))
                                if(advanceToContainingBranch(branch, call, state)) return true;
                        }
                        state.invalidate();
                    } else if(block.getKind() == ControlBlock.Kind.FOR) {
                        advanceToLoopBody(step, call, state);
                    } else state.invalidate();
                } else if(step instanceof ForLoop) advanceToLoopBody(step, call, state);
                return true;
            }
            update(step, state, call.getSourceFile());
        }
        return false;
    }

    private static void advanceToLoopBody(Step loop, SourceNode call, State state) {
        // The size walker supplies its own iteration frames.
        if(SuiteAnalysisContext.hasSizeAnalysisContext()) {
            state.invalidate();
            return;
        }
        List<State> entries = new ArrayList<>();
        for(var frame : knownLoopIterations(loop).orElse(List.of())) {
            try(var iteration = SuiteAnalysisContext.restore(frame)) {
                State entry = frame.getLoopEntry().state.copy();
                if(advanceToCall(loop.getSteps(), call, entry)) entries.add(entry);
            }
        }
        // A structural visitor visits the call once. Only retain facts that
        // agree across all the iterations that can reach it.
        if(entries.isEmpty() || SuiteAnalysisContext.analysisBudgetExhausted()) state.invalidate();
        else state.retainAgreements(entries);
    }

    public static Optional<List<SuiteAnalysisContext.Snapshot>> loopIterations(Step step) {
        return SuiteAnalysisContext.loopFrames(step, false, () -> Optional.ofNullable(loopIterations(step, before(step), false)));
    }

    public static Optional<List<SuiteAnalysisContext.Snapshot>> knownLoopIterations(Step step) {
        return SuiteAnalysisContext.loopFrames(step, true, () -> Optional.ofNullable(loopIterations(step, before(step), false, null, true)));
    }

    /** An empty list means no iterations. Null means iteration bindings could not be analyzed. */
    private static List<SuiteAnalysisContext.Snapshot> loopIterations(Step step, State state, boolean replayLast) {
        return loopIterations(step, state, replayLast, null);
    }

    private static final class LoopReturns {
        final List<Flow> paths = new ArrayList<>();
        final List<State> exceptionEntries;
        boolean fallsThrough;

        LoopReturns(List<State> exceptionEntries) { this.exceptionEntries = exceptionEntries; }
    }

    private static List<SuiteAnalysisContext.Snapshot> loopIterations(Step step, State state, boolean replayLast, LoopReturns returns) {
        return loopIterations(step, state, replayLast, returns, false);
    }

    private static List<SuiteAnalysisContext.Snapshot> loopIterations(Step step, State state, boolean replayLast,
                                                                      LoopReturns returns, boolean knownOnly) {
        // Linking can inspect a loop before there is a test context to carry its bindings.
        var context = SuiteAnalysisContext.snapshot();
        if(context == null) return null;
        SourceFile source = step.getSourceFile();
        int limit = LOOP_LIMIT / context.getLoopMultiplier();
        List<Variable> variables;
        List<String> input;
        String mode;
        if(step instanceof ControlBlock loop) {
            variables = loop.getIterators();
            input = loop.getArgumentList().stream().map(a -> InvocationArguments.text(a.getDefinition())).toList();
            mode = loop.getLoopMode();
        } else if(step instanceof ForLoop loop) {
            variables = List.of(loop.getIterator());
            List<? extends SourceNode> cells = loop.getInterval() instanceof NodeList<?> list ? list : List.of(loop.getInterval());
            input = cells.stream().map(InvocationArguments::text).toList();
            mode = loop.getInToken().getText();
        } else return null;
        if(variables.stream().flatMap(variable -> variable.getTokens().asList().stream())
                .anyMatch(token -> token.getText().contains(": "))) return null;
        List<Step> transfers = step.getSteps().stream().flatMap(ControlBlock::descendants)
                .filter(StaticScalarValues::loopTransfer).toList();
        if(limit > 0 && input.size() == 1 && listReferencePattern.matcher(input.get(0)).matches()) {
            String name = key("$" + input.get(0).substring(1));
            if(state.get(name) instanceof ListChoices lists) {
                if(knownOnly) return null;
                List<SuiteAnalysisContext.Snapshot> frames = new ArrayList<>();
                List<State> outcomes = new ArrayList<>();
                for(List<?> values : lists.options) {
                    State path = state.copy();
                    path.put(name, new ArrayList<>(values));
                    LoopReturns alternative = returns == null ? null : new LoopReturns(returns.exceptionEntries);
                    var iterations = loopIterations(step, path, replayLast, alternative);
                    if(iterations == null || frames.size() + iterations.size() > InvocationArguments.LIST_LIMIT) return null;
                    frames.addAll(iterations);
                    if(returns != null) returns.paths.addAll(alternative.paths);
                    if(replayLast && (alternative == null || alternative.fallsThrough)) outcomes.add(path);
                }
                if(returns != null) returns.fallsThrough = !outcomes.isEmpty();
                if(replayLast) state.retainAgreements(outcomes);
                return frames;
            }
        }
        // Exact rows can use the collection-size budget. Keep the smaller budget for alternatives
        // and speculative iterations, where control-flow joins may multiply the work.
        var terminal = knownOnly ? null : context.terminalScopedLoop(step);
        int collectionLimit = mode.equals("IN") || mode.equals("IN ENUMERATE")
                ? EXACT_LOOP_LIMIT : InvocationArguments.LIST_LIMIT;
        int exactLimit = Math.min(collectionLimit, EXACT_LOOP_LIMIT / (terminal == null ? context.getLoopMultiplier() : 1));
        // A short, concrete leaf loop can finish under the shared work and context
        // budgets even when its enclosing loops turn the estimate into a large product.
        if(!knownOnly && returns == null && transfers.isEmpty() && mode.equals("IN") && input.size() == 1
                && listReferencePattern.matcher(input.get(0)).matches()
                && state.get(key("$" + input.get(0).substring(1))) instanceof List<?> list
                && list.size() <= LOOP_LIMIT && list.stream().allMatch(value -> value instanceof String || value instanceof Number)
                && step.getSteps().stream().allMatch(body -> body instanceof KeywordCall || body instanceof Assignment))
            exactLimit = Math.max(exactLimit, Math.min(LOOP_LIMIT, 2 * EXACT_LOOP_LIMIT / context.getLoopMultiplier()));
        // A fixed short range is already charged, row by row, to the shared budget.
        boolean fixedRange = !knownOnly && transfers.isEmpty() && mode.equals("IN RANGE") && !input.isEmpty()
                && input.stream().allMatch(cell -> rangeInteger.matcher(cell).matches())
                && (returns == null || returns.exceptionEntries == null) && context.hasDirectScalarScope();
        if(fixedRange) exactLimit = Math.max(LOOP_LIMIT, exactLimit);
        boolean repeatPathReads = !knownOnly && returns == null && state.scopedWrites == null
                && literalRange(step) && !step.getSteps().isEmpty()
                && step.getSteps().stream().allMatch(body -> body instanceof KeywordCall call
                        && pathReadWithRangeArguments(call, variables));
        Set<String> loopWrites = !knownOnly && returns == null && transfers.isEmpty() && !repeatPathReads
                ? independentLoopWrites(step.getSteps(), variables) : null;
        boolean summarize = repeatPathReads || loopWrites != null;
        boolean firstRowExits = mode.equals("IN RANGE") && step.getSteps().stream()
                .anyMatch(body -> body instanceof ControlBlock block && block.getKind() == ControlBlock.Kind.BREAK)
                && transfers.stream().noneMatch(transfer -> transfer(transfer) == Exit.CONTINUE);
        boolean[] truncated = {false};
        boolean inspectPrefix = mode.equals("IN RANGE")
                && transfers.stream().anyMatch(transfer -> transfer(transfer) == Exit.BREAK);
        boolean inspectInvariantRange = summarize && !replayLast && mode.equals("IN RANGE");
        List<List<Object>> rows = loopRows(step, mode, variables.size(), input, state, source,
                summarize ? collectionLimit : exactLimit,
                firstRowExits, inspectPrefix || inspectInvariantRange, truncated);
        if(summarize && rows != null && (rows.size() >= LOOP_LIMIT || rows.size() > exactLimit)) {
            State entry = state.copy();
            bindLoopRow(variables, rows.get(0), entry, true, false);
            var frame = SuiteAnalysisContext.forIteration(step, new Result(entry), 1);
            try(var iteration = SuiteAnalysisContext.restore(frame)) {
                if(repeatPathReads || step.getSteps().stream().allMatch(body -> invariantLoopStep(body, loopWrites))) {
                    if(!SuiteAnalysisContext.chargeAnalysis(1, step, LOOP_SUMMARY)) return null;
                    if(replayLast) {
                        bindLoopRow(variables, rows.get(rows.size() - 1), state, true, false);
                        if(!repeatPathReads && loopWrites.size() > variables.size())
                            for(Step body : step.getSteps()) update(body, state, source);
                    }
                    return List.of(frame);
                }
            }
        }
        if(truncated[0] && inspectInvariantRange && !inspectPrefix || rows != null && rows.size() > exactLimit) {
            SuiteAnalysisContext.markLoopLimit(step);
            return null;
        }
        if(rows == null && (returns != null || knownOnly)) return null;
        // An unknown list may also be empty. Join the incoming state with the potential iteration.
        boolean unknownIteration = rows == null && limit > 0 && mode.equals("IN") && input.size() == 1
                && input.get(0).matches("@\\{[^{}]*(?:\\$\\{[\\w -]+}[^{}]*)?}(?:\\[[^{}]+])*");
        if(unknownIteration && !transfers.isEmpty()) {
            // Include the zero-iteration path and widen bindings that can change on a back edge.
            State entry = state.copy();
            State iteration = state.copy();
            for(Variable variable : variables) {
                String name = key(variable.getName());
                iteration.overwrite(name);
                iteration.origins.put(name, List.of("unknown_loop_iterable"));
            }
            var frame = SuiteAnalysisContext.forIteration(step, new Result(iteration.copy()), 1);
            List<State> outcomes = new ArrayList<>();
            outcomes.add(entry);
            try(var contextFrame = SuiteAnalysisContext.restore(frame)) {
                for(Flow path : flow(step.getSteps(), iteration.copy(), source))
                    if(path.exit != Exit.RETURN) outcomes.add(path.state);
            }
            State head = replayLast ? state : entry.copy();
            head.retainAgreements(outcomes);
            head.replaceAll((name, value) -> (value instanceof KeywordChoices || value instanceof ListChoices)
                    && !Objects.equals(value, entry.get(name)) ? null : value);
            head.scopedValues.keySet().removeIf(name -> head.get(name) == null);
            if(replayLast) return List.of(frame);
            for(Variable variable : variables) {
                String name = key(variable.getName());
                head.overwrite(name);
                head.origins.put(name, List.of("unknown_loop_iterable"));
            }
            return List.of(SuiteAnalysisContext.forIteration(step, new Result(head), 1));
        }
        if(unknownIteration && replayLast) {
            State incoming = state.copy();
            State path = state.copy();
            for(Variable variable : variables) path.overwrite(key(variable.getName()));
            var frame = SuiteAnalysisContext.forIteration(step, new Result(path.copy()), 1);
            try(SuiteAnalysisContext iteration = SuiteAnalysisContext.restore(frame)) {
                for(Step body : step.getSteps()) update(body, path, source);
            }
            state.retainAgreements(List.of(incoming, path));
            return List.of(frame);
        }
        if(unknownIteration)
            rows = List.of(Collections.nCopies(variables.size(), null));
        if(rows == null) return null;
        if(terminal != null && returns != null && returns.exceptionEntries == null && replayLast
                && state.scopedWrites != null && rows.size() == terminal.iterations()
                && rows.stream().allMatch(row -> row.get(0) instanceof Long))
            rows = rows.subList(rows.size() - 1, rows.size());
        if(!SuiteAnalysisContext.chargeAnalysis(rows.size(), step, LOOP_ROWS)) {
            if(replayLast) state.invalidate();
            return null;
        }
        List<SuiteAnalysisContext.Snapshot> result = new ArrayList<>();
        int initialInvalidations = state.invalidations;
        List<State> exits = new ArrayList<>();
        boolean reachesEnd = true;
        for(List<Object> row : rows) {
            bindLoopRow(variables, row, state, state.invalidations == initialInvalidations, unknownIteration);
            // A speculative prefix is charged row by row against the shared budget.
            // Its maximum length is not the number of iterations an inner loop sees.
            var frame = SuiteAnalysisContext.forIteration(step, new Result(state.copy()),
                    truncated[0] || terminal != null || fixedRange && rows.size() <= LOOP_LIMIT ? 1 : rows.size());
            result.add(frame);
            if(replayLast || truncated[0] || result.size() < rows.size()) {
                try(SuiteAnalysisContext iteration = SuiteAnalysisContext.restore(frame)) {
                    if(transfers.isEmpty() && returns == null) {
                        for(Step body : step.getSteps()) update(body, state, source);
                    } else {
                        List<State> next = new ArrayList<>();
                        for(Flow path : flow(step.getSteps(), state.copy(), source, returns != null,
                                returns == null ? null : returns.exceptionEntries)) {
                            if(path.exit == Exit.BREAK) exits.add(path.state);
                            else if(path.exit != Exit.RETURN) next.add(path.state);
                            else if(returns != null) returns.paths.add(path);
                        }
                        if(next.isEmpty()) { reachesEnd = false; break; }
                        state.retainAgreements(next);
                    }
                }
            }
        }
        if(truncated[0] && reachesEnd) {
            SuiteAnalysisContext.markLoopLimit(step);
            return null;
        }
        if(returns != null) returns.fallsThrough = reachesEnd || !exits.isEmpty();
        if(replayLast && !exits.isEmpty()) {
            if(reachesEnd) exits.add(state.copy());
            state.retainAgreements(exits);
        }
        if(returns != null && returns.exceptionEntries == null && terminal == null && transfers.isEmpty()
                && reachesEnd && replayLast && !truncated[0] && recordsLoop(state, step))
            state.completedLoops.put(step, result);
        return result;
    }

    private static boolean recordsLoop(State state, Step step) {
        var frame = SuiteAnalysisContext.snapshot();
        return state.completedLoops != null && frame != null && frame.getLoop() == null
                && frame.getOwner() instanceof UserKeyword user && user.getSteps().contains(step);
    }

    private static void bindLoopRow(List<Variable> variables, List<Object> row, State state,
                                    boolean collectionsKnown, boolean unknownIteration) {
        for(int i = 0; i < variables.size(); i++) {
            String name = key(variables.get(i).getName());
            state.overwrite(name);
            Object item = row.get(i);
            if(item instanceof List<?> || item instanceof Map<?, ?> || item instanceof KnownDictionary)
                item = collectionsKnown ? collectionBinding(item, state) : null;
            state.put(name, item);
            if(unknownIteration) state.origins.put(name, List.of("unknown_loop_iterable"));
        }
    }

    private static Set<String> independentLoopWrites(List<Step> body, List<Variable> variables) {
        if(body.isEmpty()) return null;
        List<Step> steps = body.stream().flatMap(ControlBlock::descendants).toList();
        Set<String> written = new HashSet<>();
        for(Variable variable : variables) written.add(key(variable.getName()));
        for(Step step : steps) {
            if(step instanceof Assignment assignment) {
                if(invariantAssignment(assignment) == null) return null;
                for(Variable target : assignment.getLeftHandOperand()) {
                    String name = key(target.getName());
                    if(variables.stream().anyMatch(variable -> key(variable.getName()).equals(name))) return null;
                    written.add(name);
                }
            } else if(literalRange(step)) {
                for(Variable iterator : ((ControlBlock) step).getIterators()) {
                    if(!written.add(key(iterator.getName()))) return null;
                }
            } else if(!(step instanceof KeywordCall) && !literalGroup(step) && !invariantControl(step)) return null;
        }
        for(Step step : steps) {
            if(step instanceof Assignment assignment && !invariantTokens(invariantAssignment(assignment).getTokens(), written)) return null;
            if(step instanceof KeywordCall call && !invariantTokens(call.getTokens(), written)) return null;
            if(step instanceof ControlBlock block && (block.getKind() == ControlBlock.Kind.IF
                    || block.getKind() == ControlBlock.Kind.ELSE_IF)
                    && block.getArgumentList().stream().anyMatch(arg -> !invariantTokens(arg.getTokens(), written))) return null;
        }
        return written;
    }

    private static boolean pathReadWithRangeArguments(KeywordCall call, List<Variable> iterators) {
        Keyword keyword = call.resolveStableCandidate(SuiteAnalysisContext.current(),
                call.getDefinitionToken().getText()).orElse(null);
        if(!(isLibraryKeyword(keyword, "OperatingSystem", "normalizepath")
                || isLibraryKeyword(keyword, "OperatingSystem", "joinpath"))
                || ValueResolver.hasVariable(call.getDefinitionToken())) return false;
        // Discarded results depend only on literals and the integer range iterators.
        Set<String> names = new HashSet<>();
        for(Variable iterator : iterators) names.add(key(iterator.getName()));
        for(Argument argument : call.getArgumentList()) {
            for(Token token : argument.getTokens().asList()) {
                if(unsafe(token.getText())) return false;
                for(Token reference : ValueResolver.findVariables(token))
                    if(!reference.getText().matches(scalarReference) || !names.contains(key(reference.getText()))) return false;
            }
        }
        return true;
    }

    private static boolean invariantControl(Step step) {
        if(!(step instanceof ControlBlock block)) return false;
        return switch(block.getKind()) {
            case IF, ELSE_IF, ELSE, FINALLY -> true;
            // Do not summarize the choice of an exception handler.
            case TRY -> block.getSteps().stream().noneMatch(child -> child instanceof ControlBlock arm
                    && (arm.getKind() == ControlBlock.Kind.EXCEPT || arm.getKind() == ControlBlock.Kind.ELSE));
            default -> false;
        };
    }

    private static boolean literalRange(Step step) {
        if(!(step instanceof ControlBlock loop) || loop.getKind() != ControlBlock.Kind.FOR) return false;
        if(!("IN RANGE".equals(loop.getLoopMode()) && loop.getIterators().size() == 1
                && loop.getIterators().get(0).getTokens().asList().stream().noneMatch(token -> token.getText().contains(": "))
                && loop.getArgumentList().size() == 1)) return false;
        String bound = InvocationArguments.text(loop.getArgumentList().get(0).getDefinition());
        return bound.matches("[1-9][0-9]?") && Integer.parseInt(bound) <= InvocationArguments.LIST_LIMIT;
    }

    private static KeywordCall invariantAssignment(Assignment assignment) {
        var targets = assignment.getLeftHandOperand();
        if(targets.isEmpty() || targets.size() > 2 || itemAssignment(assignment) != null
                || targets.stream().anyMatch(variable -> !(variable instanceof ScalarVariable)
                || variable.getTokens().asList().stream().anyMatch(token -> token.getText().contains(": ")))) return null;
        return assignment.getKeywordCall().filter(call -> !call.getArgumentList().isEmpty()).orElse(null);
    }

    private static boolean invariantTokens(Tokens tokens, Set<String> written) {
        for(Token token : tokens.asList()) {
            if(unsafe(token.getText())) return false;
            for(Token reference : ValueResolver.findVariables(token))
                if(!reference.getText().matches("\\$\\{[\\w -]+}") || written.contains(key(reference.getText()))) return false;
            var python = pythonVariable.matcher(token.getText());
            while(python.find()) if(written.contains(key("${" + python.group(1) + "}"))) return false;
        }
        return true;
    }

    private static boolean invariantLoopStep(Step step, Set<String> written) {
        if(literalRange(step)) {
            State entry = before(step);
            bindLoopRow(((ControlBlock) step).getIterators(), List.of(0L), entry, true, false);
            var frame = SuiteAnalysisContext.forIteration(step, new Result(entry), 1);
            try(var iteration = SuiteAnalysisContext.restore(frame)) {
                return step.getSteps().stream().allMatch(child -> invariantLoopStep(child, written));
            }
        }
        if(step instanceof ControlBlock block && block.getKind() == ControlBlock.Kind.IF)
            return knownIfBranch(block).filter(selected -> selected.stream()
                    .allMatch(child -> invariantLoopStep(child, written))).isPresent();
        if(literalGroup(step) || invariantControl(step))
            return step.getSteps().stream().allMatch(child -> invariantLoopStep(child, written));
        if(step instanceof Assignment assignment) {
            KeywordCall call = invariantAssignment(assignment);
            Keyword keyword = call.getKeyword().orElse(null);
            State entry = before(call);
            SourceFile source = call.getSourceFile();
            if(keyword instanceof RunKeywordAndIgnoreError) {
                if(assignment.getLeftHandOperand().size() != 2) return false;
                KeywordCall inner = singleNestedCall(call);
                return inner != null && invariantScalar(invariantCallResult(inner, entry, source));
            }
            if(assignment.getLeftHandOperand().size() != 1) return false;
            Object value = invariantCallResult(call, entry, source);
            return invariantScalar(value) || value instanceof ModeledXml;
        }
        return readOnlyLoopStep(step, new HashSet<>(), written);
    }

    private static Object invariantCallResult(KeywordCall call, State state, SourceFile source) {
        Keyword keyword = call.getKeyword().orElse(null);
        int size = call.getArgumentList().size();
        if(keyword instanceof WaitUntilKeywordSucceeds && validRetry(call, state, source)) {
            KeywordCall child = singleNestedCall(call);
            return child == null ? null : invariantCallResult(child, state, source);
        }
        if(keyword instanceof Evaluate && size == 1) {
            String[] arguments = readArguments(call.getArgumentList(), List.of("expression"), true);
            return arguments == null || arguments[0] == null ? null : evaluateLiteral(arguments[0], state, source);
        }
        if(keyword instanceof SetVariable && size == 1 || keyword instanceof CallMethod && size == 2
                || isLibraryKeyword(keyword, "XML", "parsexml") || isLibraryKeyword(keyword, "DateTime", "convertdate")
                || isDictionaryGetter(keyword) || isCollectionsKeyword(keyword, "getfromlist")
                || size == 1 && (isLibraryKeyword(keyword, "String", "converttouppercase")
                || isLibraryKeyword(keyword, "String", "converttolowercase")))
            return callResult(call, state, source);
        return null;
    }

    private static boolean invariantScalar(Object value) {
        return value instanceof String || value instanceof Long || value instanceof Boolean;
    }

    private static boolean literalGroup(Step step) {
        return step instanceof ControlBlock group && group.getKind() == ControlBlock.Kind.GROUP
                && group.getArgumentList().stream().map(argument -> argument.getDefinitionToken().getText())
                .noneMatch(text -> unsafe(text) || ValueResolver.hasVariable(Token.fromString(text)));
    }

    private static boolean readOnlyLoopStep(Step step, Set<UserKeyword> active, Set<String> written) {
        if(step instanceof KeywordCall call) return readOnlyLoopCall(call, active, written);
        return literalGroup(step) && step.getSteps().stream().allMatch(child -> readOnlyLoopStep(child, active, written));
    }

    private static boolean readOnlyLoopCall(KeywordCall call, Set<UserKeyword> active, Set<String> written) {
        if(!SuiteAnalysisContext.chargeAnalysis(1, call, LOOP_INVARIANCE) || !invariantTokens(call.getTokens(), written)) return false;
        Keyword keyword = call.getKeyword().orElse(null);
        if(keyword instanceof NoOperation) return call.getArgumentList().isEmpty();
        if(keyword instanceof ShouldBeEqual) {
            String[] operands = readArguments(call.getArgumentList(), List.of("first", "second"));
            if(operands == null || operands[0] == null || operands[1] == null) return false;
            State entry = before(call);
            String left = invariantString(operands[0], entry), right = invariantString(operands[1], entry);
            return left != null && left.equals(right);
        }
        if(keyword instanceof RunKeywordIf || keyword instanceof RunKeywordUnless) {
            return knownConditionalWrapperCalls(call, keyword instanceof RunKeywordUnless)
                    .filter(calls -> calls.stream().allMatch(nested -> readOnlyLoopCall(nested, active, written))).isPresent();
        }
        if(keyword instanceof RunKeyword) {
            List<KeywordCall> nested = nestedCalls(call);
            return nested.size() == 1 && readOnlyLoopCall(nested.get(0), active, written);
        }
        if(!(keyword instanceof UserKeyword user) || user.getSetup().isPresent() || user.getTearDown().isPresent()
                || user.getSteps().isEmpty() || active.size() >= 8 || !active.add(user)) return false;
        try(var invocation = SuiteAnalysisContext.forCall(call, user)) {
            return user.getSteps().stream().allMatch(step -> readOnlyLoopStep(step, active, written));
        } finally { active.remove(user); }
    }

    private static String invariantString(String operand, State state) {
        if(!ValueResolver.hasVariable(Token.fromString(operand))) return operand;
        if(operand.matches(scalarReference) && state.get(key(operand)) instanceof String text
                && !text.matches("(?i)(?:[+.-]?[0-9].*|true|false|none|null|nan|inf(?:inity)?)")) return text;
        return null;
    }

    private enum Exit { NEXT, CONTINUE, BREAK, RETURN }
    private static final Object incompleteFlow = new Object();
    private record Flow(State state, Exit exit, Object value) {
        Flow(State state, Exit exit) { this(state, exit, null); }
    }

    private static List<Flow> flow(List<Step> steps, State state, SourceFile source) {
        return flow(steps, state, source, false);
    }

    private static List<Flow> flow(List<Step> steps, State state, SourceFile source, boolean captureReturns) {
        return flow(steps, state, source, captureReturns, null);
    }

    private static List<Flow> flow(List<Step> steps, State state, SourceFile source, boolean captureReturns,
                                   List<State> exceptionEntries) {
        List<Flow> exits = new ArrayList<>();
        for(Step step : steps) {
            if(!SuiteAnalysisContext.chargeAnalysis(1, step, CONTROL_FLOW)) {
                state.invalidate();
                return List.of(new Flow(state, Exit.RETURN, incompleteFlow));
            }
            if(exceptionEntries != null) exceptionEntries.add(state.copy());
            if(captureReturns && (step instanceof ForLoop
                    || step instanceof ControlBlock block && block.getKind() == ControlBlock.Kind.FOR)) {
                LoopReturns returns = new LoopReturns(exceptionEntries);
                if(loopIterations(step, state, true, returns) == null) return List.of(new Flow(state, Exit.RETURN, incompleteFlow));
                exits.addAll(returns.paths);
                if(!returns.fallsThrough) return exits;
                continue;
            }
            if(step instanceof ControlBlock block && block.getKind() == ControlBlock.Kind.TRY
                    && (captureReturns || block.getSteps().stream().flatMap(ControlBlock::descendants)
                            .anyMatch(StaticScalarValues::loopTransfer))) {
                List<State> next = new ArrayList<>();
                for(Flow path : flowThroughTry(block, state, source, captureReturns, exceptionEntries)) {
                    if(path.exit == Exit.NEXT) next.add(path.state);
                    else exits.add(path);
                }
                if(next.isEmpty()) return exits;
                state.retainAgreements(next);
                continue;
            }

            if(captureReturns && step instanceof ControlBlock block && block.getKind() == ControlBlock.Kind.WHILE) {
                var paths = whileExits(block, state, source, true, exceptionEntries);
                if(paths == null) return List.of(new Flow(state, Exit.RETURN, incompleteFlow));
                List<State> next = new ArrayList<>();
                for(Flow path : paths) {
                    if(path.exit == Exit.NEXT) next.add(path.state);
                    else exits.add(path);
                }
                if(next.isEmpty()) return exits;
                state.retainAgreements(next);
                continue;
            }
            if(literalGroup(step)) {
                List<State> next = new ArrayList<>();
                for(Flow path : flow(step.getSteps(), state.copy(), source, captureReturns, exceptionEntries)) {
                    if(path.exit == Exit.NEXT) next.add(path.state);
                    else exits.add(path);
                }
                if(next.isEmpty()) return exits;
                state.retainAgreements(next);
                continue;
            }
            if(step instanceof ControlBlock block && block.getKind() == ControlBlock.Kind.IF) {
                List<Step> selected = selectedBranch(block, state, source);
                if(captureReturns && selected == null && !safeBranches(block, state, source))
                    return List.of(new Flow(state, Exit.RETURN, incompleteFlow));
                List<State> next = new ArrayList<>();
                for(List<Step> branch : selected == null ? branchBodies(block) : List.of(selected))
                    for(Flow path : flow(branch, state.copy(), source, captureReturns, exceptionEntries)) {
                        if(path.exit == Exit.NEXT) next.add(path.state);
                        else exits.add(path);
                    }
                if(next.isEmpty()) return exits;
                state.retainAgreements(next);
                continue;
            }
            KeywordCall wrapped = captureReturns ? step.getKeywordCall().orElse(null) : null;
            if(wrapped != null && wrapperCanReturn(wrapped)) {
                List<State> next = new ArrayList<>();
                for(Flow path : wrappedReturn(wrapped, state.copy(), source, exceptionEntries)) {
                    if(path.exit == Exit.NEXT) next.add(path.state);
                    else exits.add(path);
                }
                if(next.isEmpty()) return exits;
                state.retainAgreements(next);
                continue;
            }
            Exit exit = transfer(step);
            if(exit != Exit.NEXT) {
                KeywordCall call = step.getKeywordCall().orElse(null);
                boolean conditional = !(step instanceof ControlBlock) && call != null
                        && ValueResolver.getGenericVariableName(call.getName()).endsWith("if");
                Boolean condition = !conditional ? Boolean.TRUE : call.getArgumentList().isEmpty() ? null
                        : constantCondition(InvocationArguments.text(call.getArgumentList().get(0).getDefinition()), state, source);
                if(!Boolean.FALSE.equals(condition)) {
                    Object value = null;
                    if(captureReturns && exit == Exit.RETURN) {
                        NodeList<Argument> arguments = step instanceof ControlBlock block ? block.getArgumentList() : call.getArgumentList();
                        int first = conditional ? 1 : 0;
                        if(arguments.size() >= first)
                            value = returnCells(arguments.subList(first, arguments.size()).stream()
                                    .map(argument -> InvocationArguments.text(argument.getDefinition())).toList(), state, source);
                    }
                    exits.add(new Flow(state.copy(), exit, value));
                }
                if(Boolean.TRUE.equals(condition)) return exits;
            } else update(step, state, source);
        }
        exits.add(new Flow(state, Exit.NEXT));
        return exits;
    }

    private static boolean wrapperCanReturn(KeywordCall call) {
        String name = ValueResolver.getGenericVariableName(call.getName());
        if(!name.startsWith("runkeyword") && !name.startsWith("builtin.runkeyword")) return false;
        Keyword keyword = call.getKeyword().orElse(null);
        if(keyword instanceof RunKeywordAndReturn || keyword instanceof RunKeywordAndReturnIf) return true;
        if(!(keyword instanceof RunKeyword || keyword instanceof RunKeywords || keyword instanceof RunKeywordIf
                || keyword instanceof RunKeywordUnless || keyword instanceof RunKeywordAndIgnoreError
                || keyword instanceof RunKeywordAndReturnStatus)) return false;
        return nestedCalls(call).stream().anyMatch(child -> wrapperCanReturn(child) || transfer(child) == Exit.RETURN);
    }

    private static List<Flow> wrappedReturn(KeywordCall call, State state, SourceFile source, List<State> exceptionEntries) {
        Keyword keyword = call.getKeyword().orElse(null);
        List<KeywordCall> nested = nestedCalls(call);
        if(keyword instanceof RunKeywordAndReturn || keyword instanceof RunKeywordAndReturnIf) {
            if(keyword instanceof RunKeywordAndReturnIf) {
                if(call.getArgumentList().isEmpty()) return List.of(new Flow(state, Exit.RETURN));
                Boolean selected = constantCondition(InvocationArguments.text(call.getArgumentList().get(0).getDefinition()), state, source);
                if(Boolean.FALSE.equals(selected)) return List.of(new Flow(state, Exit.NEXT));
                if(selected == null) return List.of(new Flow(state, Exit.RETURN), new Flow(state.copy(), Exit.NEXT));
            }
            Object value = nested.size() == 1 ? callResult(nested.get(0), state, source) : null;
            return List.of(new Flow(state, Exit.RETURN, value));
        }
        if(keyword instanceof RunKeywordIf || keyword instanceof RunKeywordUnless) {
            var selected = knownConditionalWrapperCalls(call, keyword instanceof RunKeywordUnless, state);
            if(selected.isEmpty()) return List.of(new Flow(state, Exit.RETURN), new Flow(state.copy(), Exit.NEXT));
            nested = selected.get();
        }
        return flow(new ArrayList<>(nested), state, source, true, exceptionEntries);
    }

    private static List<Flow> flowThroughTry(ControlBlock block, State entry, SourceFile source, boolean captureReturns,
                                             List<State> outerExceptions) {
        List<Step> body = new ArrayList<>();
        List<ControlBlock> handlers = new ArrayList<>();
        List<Step> otherwise = List.of(), cleanup = List.of();
        for(Step child : block.getSteps()) {
            if(child instanceof ControlBlock branch) {
                switch(branch.getKind()) {
                    case EXCEPT -> { handlers.add(branch); continue; }
                    case ELSE -> { otherwise = branch.getSteps(); continue; }
                    case FINALLY -> { cleanup = branch.getSteps(); continue; }
                    default -> { }
                }
            }
            body.add(child);
        }

        List<Flow> outcomes = new ArrayList<>();
        KnownFailure failure = knownFailureHandler(block, entry, source);
        if(failure != null) {
            State caught = entry.copy();
            failure.bind(caught);
            outcomes.addAll(flow(failure.handler.getSteps(), caught, source, captureReturns, outerExceptions));
        } else {
            List<State> prefixes = knownTrySuccess(body) ? null : new ArrayList<>();
            if(prefixes != null) prefixes.add(entry.copy());
            for(Flow path : flow(body, entry.copy(), source, captureReturns, prefixes)) {
                if(path.exit == Exit.NEXT) outcomes.addAll(flow(otherwise, path.state, source, captureReturns, outerExceptions));
                else outcomes.add(path);
            }
            if(prefixes != null) {
                if(outerExceptions != null) outerExceptions.addAll(prefixes);
                for(ControlBlock handler : handlers) {
                    State caught = entry.copy();
                    caught.retainAgreements(prefixes);
                    for(Variable variable : handler.getIterators()) caught.overwrite(key(variable.getName()));
                    outcomes.addAll(flow(handler.getSteps(), caught, source, captureReturns, outerExceptions));
                }
            }
        }

        if(cleanup.isEmpty()) return outcomes;
        List<Flow> cleaned = new ArrayList<>();
        for(Flow pending : outcomes)
            for(Flow path : flow(cleanup, pending.state, source, captureReturns, outerExceptions))
                cleaned.add(path.exit == Exit.NEXT ? new Flow(path.state, pending.exit, pending.value) : path);
        return cleaned;
    }

    private record KnownFailure(ControlBlock handler, String message) {
        void bind(State state) {
            for(Variable variable : handler.getIterators()) {
                String name = key(variable.getName());
                state.overwrite(name);
                state.put(name, message);
            }
        }
    }

    private static KnownFailure knownFailureHandler(ControlBlock block, State state, SourceFile source) {
        KeywordCall failure = firstKnownFailure(block);
        return failure == null ? null : matchFailureHandler(block, failure, state, source);
    }

    private static KeywordCall firstKnownFailure(ControlBlock block) {
        for(Step step : block.getSteps()) {
            KeywordCall call = step.getKeywordCall().orElse(null);
            if(call == null) break;
            Keyword keyword = call.getKeyword().orElse(null);
            if(call.getArgumentList().size() <= 1 && keyword instanceof Fail)
                return call;
            if(call.getArgumentList().isEmpty() && keyword instanceof UserKeyword user
                    && user.getArguments().isEmpty() && user.getSteps().isEmpty()
                    && user.getDeclaredReturnValues().isEmpty())
                return call;
            if(step instanceof KeywordCall && harmlessBeforeFailure(call, new HashSet<>())) continue;
            break;
        }
        return null;
    }

    private static boolean harmlessBeforeFailure(KeywordCall call, Set<UserKeyword> active) {
        Keyword keyword = call.getKeyword().orElse(null);
        var arguments = call.getArgumentList();
        if(keyword instanceof Log && arguments.size() == 1) {
            String text = InvocationArguments.text(arguments.get(0).getDefinition());
            return !unsafe(text) && !text.contains("=") && !ValueResolver.hasVariable(Token.fromString(text));
        }
        if(!arguments.isEmpty()) return false;
        if(keyword instanceof NoOperation) return true;
        if(!(keyword instanceof UserKeyword user) || !user.getArguments().isEmpty()
                || user.getSetup().isPresent() || user.getTearDown().isPresent()
                || user.getSteps().isEmpty() || !user.getDeclaredReturnValues().isEmpty()
                || active.size() >= 8 || !active.add(user)) return false;
        try {
            return user.getSteps().stream().allMatch(step -> step instanceof KeywordCall nested && harmlessBeforeFailure(nested, active));
        } finally { active.remove(user); }
    }

    public static boolean knownTrySuccess(List<Step> steps) {
        Set<UserKeyword> active = new HashSet<>();
        return steps.stream().allMatch(step -> step instanceof KeywordCall call && harmlessBeforeFailure(call, active));
    }

    private static KnownFailure matchFailureHandler(ControlBlock block, KeywordCall failure, State state, SourceFile source) {
        String message = null;
        if(failure.getKeyword().orElse(null) instanceof UserKeyword) {
            message = "User keyword cannot be empty.";
        } else if(!failure.getArgumentList().isEmpty()) {
            String raw = InvocationArguments.text(failure.getArgumentList().get(0).getDefinition());
            if(raw.startsWith("@{") || raw.startsWith("&{")) return null;
            if(raw.startsWith("msg=")) raw = raw.substring("msg=".length());
            message = expand(raw.replace("\\=", "="), state, source, new HashSet<>());
            if(message != null && (message.isEmpty() || message.startsWith("*HTML*"))) message = null;
        }
        for(Step step : block.getSteps()) if(step instanceof ControlBlock handler && handler.getKind() == ControlBlock.Kind.EXCEPT) {
            List<Argument> patterns = handler.getArgumentList();
            if(patterns.isEmpty()) return new KnownFailure(handler, message);
            if(message == null) return null;
            int patternCount = patterns.size();
            String last = InvocationArguments.text(patterns.get(patternCount - 1).getDefinition());
            String type = "LITERAL";
            if(last.startsWith("type=")) {
                type = expand(last.substring("type=".length()), state, source, new HashSet<>());
                if(type == null) return null;
                patternCount--;
            }
            if(patternCount == 0) return new KnownFailure(handler, message);
            boolean matches = false;
            for(int i = 0; i < patternCount; i++) {
                String text = InvocationArguments.text(patterns.get(i).getDefinition());
                if(text.startsWith("type=")) return null;
                String pattern = expand(text.replace("\\=", "="), state, source, new HashSet<>());
                if(pattern == null) return null;
                Boolean matched = switch(type.toUpperCase(Locale.ROOT)) {
                    case "LITERAL" -> message.equals(pattern);
                    case "START" -> message.startsWith(pattern);
                    case "GLOB" -> ModeledText.simpleGlob(message, pattern);
                    case "REGEXP" -> {
                        var matcher = ModeledText.regex(message, pattern);
                        yield matcher == null ? null : matcher.matches();
                    }
                    default -> null;
                };
                if(matched == null) return null;
                if(matched) {
                    matches = true;
                    break;
                }
            }
            if(matches) return new KnownFailure(handler, message);
        }
        return null;
    }

    public static Optional<List<Step>> knownTrySteps(ControlBlock block) {
        KeywordCall call = firstKnownFailure(block);
        if(call == null) {
            List<Step> body = block.getSteps().stream().takeWhile(step -> !isTryArm(step)).toList();
            if(!knownTrySuccess(body)) return Optional.empty();
            return Optional.of(block.getSteps().stream().filter(step -> !(step instanceof ControlBlock arm)
                    || arm.getKind() != ControlBlock.Kind.EXCEPT).toList());
        }
        KnownFailure failure = matchFailureHandler(block, call, before(block), block.getSourceFile());
        if(failure == null) return Optional.empty();
        List<Step> steps = new ArrayList<>();
        for(Step step : block.getSteps()) {
            steps.add(step);
            if(step.getKeywordCall().orElse(null) == call) break;
        }
        steps.add(failure.handler);
        for(Step step : block.getSteps())
            if(step instanceof ControlBlock arm && arm.getKind() == ControlBlock.Kind.FINALLY) steps.add(arm);
        return Optional.of(steps);
    }

    private static boolean isTryArm(Step step) {
        return step instanceof ControlBlock arm && switch(arm.getKind()) {
            case EXCEPT, ELSE, FINALLY -> true;
            default -> false;
        };
    }

    private static Boolean whileCondition(ControlBlock block, State state, SourceFile source) {
        return block.getArgumentList().isEmpty() ? null : constantCondition(
                InvocationArguments.text(block.getArgumentList().get(0).getDefinition()), state, source);
    }

    private static List<Flow> whileExits(ControlBlock block, State entry, SourceFile source, boolean captureReturns,
                                         List<State> exceptionEntries) {
        return whileExits(block, entry, source, captureReturns, exceptionEntries, null);
    }

    public static Optional<List<SuiteAnalysisContext.Snapshot>> whileIterations(ControlBlock block) {
        return SuiteAnalysisContext.loopFrames(block, false, () -> {
            List<SuiteAnalysisContext.Snapshot> frames = new ArrayList<>();
            return whileExits(block, before(block), block.getSourceFile(), true, null, frames) == null
                    ? Optional.empty() : Optional.of(List.copyOf(frames));
        });
    }

    private static List<Flow> whileExits(ControlBlock block, State entry, SourceFile source, boolean captureReturns,
                                         List<State> exceptionEntries, List<SuiteAnalysisContext.Snapshot> frames) {
        Boolean condition = whileCondition(block, entry, source);
        if(condition == null) return null;
        if(!condition) return List.of(new Flow(entry.copy(), Exit.NEXT));

        if(frames == null && exceptionEntries == null && captureReturns && entry.scopedWrites != null) {
            var frame = SuiteAnalysisContext.snapshot();
            var loop = frame == null ? null : frame.terminalScopedLoop(block);
            if(loop != null && loop.first() < loop.last() && entry.get(loop.counter()) instanceof Long first && first == loop.first()) {
                State last = entry.copy();
                last.put(loop.counter(), loop.last());
                var iteration = SuiteAnalysisContext.forIteration(block, new Result(last.copy()), 1);
                try(var context = SuiteAnalysisContext.restore(iteration)) {
                    var paths = flow(block.getSteps(), last, source, true);
                    if(paths.size() == 1 && paths.get(0).exit == Exit.NEXT && !paths.get(0).state.scopeIncomplete
                            && Boolean.FALSE.equals(whileCondition(block, paths.get(0).state, source))) return paths;
                }
            }
        }

        int runtimeLimit = Integer.MAX_VALUE;
        boolean passAtLimit = false;
        for(Argument argument : block.getArgumentList().subList(1, block.getArgumentList().size())) {
            String option = InvocationArguments.text(argument.getDefinition());
            int separator = option.indexOf('=');
            if(separator < 0) return null;
            String value = listIndex(option.substring(separator + 1), entry, source);
            if(value == null) return null;
            switch(option.substring(0, separator)) {
                case "limit" -> {
                    if(value.isEmpty() || value.equalsIgnoreCase("NONE")) {
                        runtimeLimit = Integer.MAX_VALUE;
                    } else {
                        if(!value.matches("[0-9]{1,9}")) return null;
                        runtimeLimit = Integer.parseInt(value);
                        if(runtimeLimit == 0) return null;
                    }
                }
                case "on_limit" -> {
                    passAtLimit = value.equalsIgnoreCase("PASS");
                    if(!passAtLimit && !value.isEmpty() && !value.equalsIgnoreCase("FAIL")) return null;
                }
                case "on_limit_message" -> { }
                default -> { return null; }
            }
        }
        boolean numericCounter = !block.getArgumentList().isEmpty()
                && numericCondition.matcher(InvocationArguments.text(block.getArgumentList().get(0).getDefinition())).matches();
        int limit = Math.min(numericCounter ? InvocationArguments.LIST_LIMIT : LOOP_LIMIT, runtimeLimit);
        boolean record = frames == null && exceptionEntries == null && captureReturns && recordsLoop(entry, block);
        if(record) frames = new ArrayList<>();
        State state = entry.copy();
        List<Flow> exits = new ArrayList<>();
        for(int i = 0; i < limit; i++) {
            List<State> backEdges = new ArrayList<>();
            List<Flow> iteration;
            if(frames == null && (state.scopedWrites == null || SuiteAnalysisContext.snapshot() == null))
                iteration = flow(block.getSteps(), state, source, captureReturns, exceptionEntries);
            else {
                var frame = SuiteAnalysisContext.forIteration(block, new Result(state.copy()), 1);
                if(frames != null) frames.add(frame);
                try(var context = SuiteAnalysisContext.restore(frame)) {
                    iteration = flow(block.getSteps(), state, source, captureReturns, exceptionEntries);
                }
            }
            for(Flow path : iteration) {
                if(path.value == incompleteFlow) return null;
                switch(path.exit) {
                    case NEXT, CONTINUE -> backEdges.add(path.state);
                    case BREAK -> exits.add(new Flow(path.state, Exit.NEXT));
                    case RETURN -> exits.add(path);
                }
            }
            if(backEdges.isEmpty()) {
                if(record) entry.completedLoops.put(block, frames);
                return exits;
            }
            if(exits.size() >= LOOP_LIMIT) return null;
            state = backEdges.get(0).copy();
            if(backEdges.size() > 1) state.retainAgreements(backEdges);
            condition = whileCondition(block, state, source);
            if(condition == null || SuiteAnalysisContext.analysisBudgetExhausted()) return null;
            if(!condition) {
                exits.add(new Flow(state, Exit.NEXT));
                if(record) entry.completedLoops.put(block, frames);
                return exits;
            }
        }
        if(passAtLimit && limit == runtimeLimit) {
            exits.add(new Flow(state, Exit.NEXT));
            if(record) entry.completedLoops.put(block, frames);
            return exits;
        }
        return null;
    }

    private static Exit transfer(Step step) {
        if(!loopTransfer(step)) return Exit.NEXT;
        if(step instanceof ControlBlock block) return Exit.valueOf(block.getKind().name());
        String name = ValueResolver.getGenericVariableName(step.getKeywordCall().orElseThrow().getName())
                .replaceFirst("^builtin\\.", "");
        if(name.startsWith("continue")) return Exit.CONTINUE;
        if(name.startsWith("exit")) return Exit.BREAK;
        return Exit.RETURN;
    }

    private static String unqualifiedBuiltinName(KeywordCall call) {
        String name = ValueResolver.getGenericVariableName(call.getName());
        return name.startsWith("builtin.") ? name.substring("builtin.".length()) : name;
    }

    private static boolean loopTransfer(Step step) {
        if(step instanceof ControlBlock block)
            return Set.of(ControlBlock.Kind.BREAK, ControlBlock.Kind.CONTINUE, ControlBlock.Kind.RETURN).contains(block.getKind());
        return step.getKeywordCall().map(call -> {
            String name = unqualifiedBuiltinName(call);
            if(!Set.of("exitforloop", "exitforloopif", "continueforloop", "continueforloopif", "returnfromkeyword",
                    "returnfromkeywordif").contains(name)) return false;
            Keyword keyword = call.getKeyword().orElse(null);
            return keyword instanceof ExitForLoop || keyword instanceof ExitForLoopIf || keyword instanceof ContinueForLoop
                    || keyword instanceof ContinueForLoopIf || keyword instanceof ReturnFromKeyword || keyword instanceof ReturnFromKeywordIf;
        }).orElse(false);
    }

    private static List<List<Object>> loopRows(Step loop, String mode, int variables, List<String> input,
                                               State state, SourceFile source, int limit, boolean firstRowExits,
                                               boolean inspectPrefix, boolean[] truncated) {
        if(variables == 0) return null;
        if(limit == 0) {
            SuiteAnalysisContext.markLoopLimit(loop);
            return null;
        }
        if(mode.equals("IN ZIP")) return zipRows(variables, input, state, source, limit);
        if(!Set.of("IN", "IN ENUMERATE", "IN RANGE").contains(mode)) return null;
        int start = 0;
        if(mode.equals("IN ENUMERATE") && !input.isEmpty() && input.get(input.size() - 1).startsWith("start=")) {
            String seed = listIndex(input.get(input.size() - 1).substring(6), state, source);
            if(seed == null) return null;
            try { start = Integer.parseInt(seed); } catch(NumberFormatException invalid) { return null; }
            input = input.subList(0, input.size() - 1);
        }
        if(mode.equals("IN") && input.size() == 1 && input.get(0).startsWith("&{")) {
            KnownDictionary map = dictionary("$" + input.get(0).substring(1), state, source);
            if(map == null || map.values.containsKey(POSSIBLE_DICTIONARY_KEYS) || map.values.size() > limit || variables != 2) return null;
            return map.values.entrySet().stream().map(entry -> Arrays.<Object>asList(entry.getKey(), entry.getValue())).toList();
        }
        List<Object> items = new ArrayList<>();
        for(String cell : input) {
            if(cell.startsWith("@{")) {
                String scalar = "$" + cell.substring(1);
                Object value = listExpansion(scalar, state, source);
                if(value == null && input.size() == 1 && (mode.equals("IN") || mode.equals("IN ENUMERATE")))
                    value = immediatelyExpandedGenerator(loop, scalar);
                if(!(value instanceof List<?> list)) return null;
                items.addAll(list);
            } else {
                boolean range = mode.equals("IN RANGE");
                Object primitive = range ? null : numericOrBooleanReference(cell, state, source);
                if(primitive != null) items.add(primitive);
                else {
                    String value = range ? listIndex(cell, state, source) : expand(cell, state, source, new HashSet<>());
                    if(range && value != null && !rangeInteger.matcher(value).matches()
                            && LiteralExpressions.evaluate(value) instanceof Long bound) value = bound.toString();
                    if(value == null && (range || !simpleScalarCell.matcher(cell).matches())) return null;
                    items.add(value != null ? value : collectionValue(cell, state, source));
                }
            }
            if(items.size() > (mode.equals("IN RANGE") ? InvocationArguments.LIST_LIMIT : EXACT_LOOP_LIMIT)) {
                SuiteAnalysisContext.markLoopLimit(loop);
                return null;
            }
        }
        if(mode.equals("IN RANGE")) return variables == 1
                ? rangeRows(loop, items, limit, firstRowExits, inspectPrefix, truncated) : null;
        boolean enumerate = mode.equals("IN ENUMERATE");
        int width = enumerate ? variables - 1 : variables;
        if(width < 1 || items.size() % width != 0) return null;
        if(items.size() / width > limit) {
            SuiteAnalysisContext.markLoopLimit(loop);
            return null;
        }
        List<List<Object>> rows = new ArrayList<>();
        for(int i = 0; i < items.size(); i += width) {
            List<Object> row = new ArrayList<>();
            if(enumerate) row.add((long) start + i / width);
            row.addAll(items.subList(i, i + width));
            rows.add(row);
        }
        return rows;
    }

    private static List<String> immediatelyExpandedGenerator(Step loop, String scalar) {
        if(!scalarReferencePattern.matcher(scalar).matches()) return null;
        // A generator is single-use. The preceding assignment proves it is fresh,
        // and the expansion is eager. Do not retain it in the variable state.
        if(!(loop.getAstParent(false) instanceof NodeList<?> siblings)) return null;
        int index = siblings.indexOf(loop);
        if(index < 1 || !(siblings.get(index - 1) instanceof Assignment assignment)
                || assignment.getLeftHandOperand().size() != 1
                || !(assignment.getLeftHandOperand().get(0) instanceof ScalarVariable target)
                || target.getTokens().asList().stream().anyMatch(token -> token.getText().contains(": "))
                || !key(target.getName()).equals(key(scalar))) return null;
        KeywordCall call = assignment.getKeywordCall().orElse(null);
        if(call == null || !call.getArgumentList().isEmpty() || ValueResolver.hasVariable(call.getDefinitionToken())) return null;
        return call.getKeyword().orElse(null) instanceof SignatureKeyword signature ? signature.getLiteralYields() : null;
    }

    private static List<List<Object>> zipRows(int variables, List<String> input, State state, SourceFile source, int limit) {
        String mode = "STRICT";
        Object fill = null;
        List<List<Object>> columns = new ArrayList<>();
        for(String cell : input) {
            if(cell.startsWith("mode=")) {
                mode = expand(cell.substring(5), state, source, new HashSet<>());
                if(mode == null) return null;
                mode = mode.toUpperCase(Locale.ROOT);
                if(!Set.of("LONGEST", "SHORTEST", "STRICT").contains(mode)) return null;
                continue;
            }
            if(cell.startsWith("fill=")) {
                fill = elementValue(cell.substring(5), state, source);
                continue;
            }
            List<Object> list = knownList(cell, state, source);
            if(list == null || list.size() > limit) return null;
            columns.add(list);
        }
        if(columns.isEmpty() || variables != columns.size()) return null;
        int shortest = columns.stream().mapToInt(List::size).min().orElse(0);
        int longest = columns.stream().mapToInt(List::size).max().orElse(0);
        if(mode.equals("STRICT") && shortest != longest) return null;
        int count = mode.equals("LONGEST") ? longest : shortest;
        List<List<Object>> rows = new ArrayList<>();
        for(int i = 0; i < count; i++) {
            List<Object> row = new ArrayList<>(variables);
            for(var column : columns) row.add(i < column.size() ? column.get(i) : fill);
            rows.add(row);
        }
        return rows;
    }

    private static List<List<Object>> rangeRows(Step loop, List<Object> items, int limit, boolean firstRowExits,
                                                boolean inspectPrefix, boolean[] truncated) {
        if(items.isEmpty() || items.size() > 3) return null;
        try {
            long start = items.size() == 1 ? 0 : Integer.parseInt(items.get(0).toString());
            long stop = Integer.parseInt(items.get(items.size() == 1 ? 0 : 1).toString());
            long increment = items.size() == 3 ? Integer.parseInt(items.get(2).toString()) : 1;
            if(increment == 0) return null;
            List<List<Object>> rows = new ArrayList<>();
            for(long i = start; increment > 0 ? i < stop : i > stop; i += increment) {
                if(rows.size() == limit) {
                    if(inspectPrefix) {
                        truncated[0] = true;
                        return rows;
                    }
                    SuiteAnalysisContext.markLoopLimit(loop);
                    return null;
                }
                rows.add(List.of(i));
                if(firstRowExits) break;
            }
            return rows;
        } catch(NumberFormatException | NullPointerException invalid) {
            return null;
        }
    }

    private static void applySuiteSetup(TestProcessing fixture, State state, SourceFile source) {
        if(fixture == null) return;
        fixture.getCall().ifPresent(call -> {
            if(applySearchOrder(call, state, source) || applyVariableImport(call, state, source)
                    || preservesVariables(call, new HashSet<>(), state)) return;
            if(applyScopeWrite(call, state, source, true)) return;
            if(call.getArgumentList().isEmpty() && call.getKeyword().orElse(null) instanceof UserKeyword user
                    && user.getArguments().isEmpty() && user.getSetup().isEmpty() && user.getTearDown().isEmpty()) {
                State local = state.copy();
                try(var invocation = SuiteAnalysisContext.forCall(call, user)) {
                    for(Step step : user.getSteps()) update(step, local, user.getSourceFile());
                }
                local.scopedValues.forEach((name, value) -> {
                    state.put(name, value);
                    state.scopedValues.put(name, value);
                });
                state.filesMayHaveChanged |= local.filesMayHaveChanged;
                return;
            }
            applyUnknownEffects(call, state, source, new HashSet<>());
        });
    }

    private static void update(Step step, State state, SourceFile source) {
        if(state.scopedWrites != null && !isScopedStatement(step)) {
            state.invalidate();
            return;
        }
        if(step instanceof Assignment assignment && unchangedLiteralAssignment(assignment, state)) return;
        if(!SuiteAnalysisContext.chargeAnalysis(1, step, STATE_UPDATE)) {
            state.invalidate();
            return;
        }
        if(SuiteAnalysisContext.snapshot() != null && (step instanceof ForLoop
                || step instanceof ControlBlock loop && loop.getKind() == ControlBlock.Kind.FOR)) {
            if(loopIterations(step, state, true) == null) state.invalidate();
            return;
        }
        if(step instanceof ControlBlock block && block.getKind() == ControlBlock.Kind.TRY) {
            if(knownFailureHandler(block, state, source) != null) {
                var paths = flowThroughTry(block, state, source, false, null).stream()
                        .filter(path -> path.exit == Exit.NEXT).map(Flow::state).toList();
                if(!paths.isEmpty()) state.retainAgreements(paths);
                return;
            }
            State success = state.copy();
            List<State> prefixes = new ArrayList<>();
            prefixes.add(success.copy());
            List<State> outcomes = new ArrayList<>();
            List<Step> cleanup = List.of();
            boolean mayFail = false;
            Set<UserKeyword> active = new HashSet<>();
            for(Step child : block.getSteps()) {
                if(child instanceof ControlBlock branch && branch.getKind() == ControlBlock.Kind.EXCEPT) {
                    if(!mayFail || endsInFail(branch.getSteps())) continue;
                    State handler = state.copy();
                    handler.retainAgreements(prefixes);
                    for(Step inner : branch.getSteps()) update(inner, handler, source);
                    outcomes.add(handler);
                } else if(child instanceof ControlBlock branch && branch.getKind() == ControlBlock.Kind.ELSE) {
                    for(Step inner : branch.getSteps()) update(inner, success, source);
                } else if(child instanceof ControlBlock branch && branch.getKind() == ControlBlock.Kind.FINALLY) {
                    cleanup = branch.getSteps();
                } else {
                    if(!mayFail) mayFail = !(child instanceof KeywordCall call && harmlessBeforeFailure(call, active));
                    update(child, success, source);
                    prefixes.add(success.copy());
                }
            }
            outcomes.add(success);
            state.retainAgreements(outcomes);
            for(Step inner : cleanup) update(inner, state, source);
            return;
        }
        if(step instanceof ControlBlock block && block.getKind() == ControlBlock.Kind.WHILE) {
            Boolean condition = whileCondition(block, state, source);
            if(Boolean.FALSE.equals(condition)) return;
            if(Boolean.TRUE.equals(condition)) {
                var outcomes = whileExits(block, state, source, false, null);
                if(outcomes != null) {
                    state.retainAgreements(outcomes.stream().filter(path -> path.exit == Exit.NEXT)
                            .map(Flow::state).toList());
                } else state.invalidate();
                return;
            }
            State iteration = state.copy();
            for(Step child : block.getSteps()) update(child, iteration, source);
            state.retainAgreements(List.of(state.copy(), iteration));
            // A single abstract iteration cannot bound the different values an unbounded loop can produce.
            state.replaceAll((name, value) -> value instanceof KeywordChoices || value instanceof ListChoices ? null : value);
            return;
        }
        if(step instanceof ControlBlock block && block.getKind() == ControlBlock.Kind.IF) {
            List<Step> selected = selectedBranch(block, state, source);
            if(selected != null) {
                flow(selected, state, source);
                return;
            }
            List<State> paths = new ArrayList<>();
            for(List<Step> branch : branchBodies(block))
                for(Flow path : flow(branch, state.copy(), source))
                    if(path.exit == Exit.NEXT) paths.add(path.state);
            if(!paths.isEmpty()) state.retainAgreements(paths);
            return;
        }
        if(literalGroup(step)) {
            flow(step.getSteps(), state, source);
            return;
        }
        if(step instanceof Assignment) {
            Assignment assignment = (Assignment) step;
            KeywordCall expression = assignment.getKeywordCall().orElse(null);
            Object value = expression == null ? null : callResult(expression, state, source);
            boolean modeledExpression = value instanceof ImportLiteral || value != null && expression != null
                    && (additionalReadKeyword(expression.getKeyword().orElse(null))
                    || expression.getKeyword().orElse(null) instanceof SignatureKeyword signature && signature.getLiteralReturn() != null);
            if(expression != null) {
                Keyword keyword = expression.getKeyword().orElse(null);
                if(keyword instanceof Evaluate && value == null && state.scopedWrites != null) {
                    state.invalidate();
                    return;
                }
                if(state.scopedWrites != null && value != null
                        && (keyword instanceof WaitUntilKeywordSucceeds || keyword instanceof RunKeywordAndContinueOnFailure))
                    modeledExpression = preservesVariables(expression, new HashSet<>(), state);
                if(isLibraryKeyword(keyword, "OperatingSystem", "getfile")) {
                    JsonInput file = locateJsonInput(expression, state, source, false);
                    value = readSnapshotText(file);
                    if(value == null) value = file;
                    modeledExpression = value != null;
                } else if(isLibraryKeyword(keyword, "OperatingSystem", "getbinaryfile")) {
                    String[] input = readArguments(expression.getArgumentList(), List.of("path"));
                    byte[] bytes = input == null || input[0] == null ? null : readSnapshotBytes(
                            locateSnapshotInput(expand(input[0], state, source, new HashSet<>()), state, source, true, StandardCharsets.UTF_8));
                    value = bytes == null ? null : new ModeledText.Bytes(bytes);
                    modeledExpression = value != null;
                } else if(isLibraryKeyword(keyword, "JSONLibrary", "loadjsonfromfile")) {
                    value = readJsonInput(locateJsonInput(expression, state, source, true));
                    modeledExpression = value != null;
                } else if(keyword instanceof Evaluate || isLibraryKeyword(keyword, "JSONLibrary", "convertstringtojson")) {
                    if(!(keyword instanceof Evaluate)) value = parseJsonInput(expression, false, state, source);
                    if(keyword instanceof Evaluate && isDateExpression(expression)) value = UnknownDate.TEXT;
                    modeledExpression = value != null || keyword instanceof Evaluate && readOnlyEvaluate(expression, state, source);
                } else if(isLibraryKeyword(keyword, "JSONLibrary", "getvaluefromjson")) {
                    value = lookupJsonPath(expression, state, source);
                    modeledExpression = value != null;
                }
                if(isLibraryKeyword(keyword, "String", "splitstring")) {
                    modeledExpression = value != null;
                }
                if(keyword instanceof SetVariable && expression.getArgumentList().size() == 1 && value == null) {
                    String name = InvocationArguments.text(expression.getArgumentList().get(0).getDefinition());
                    value = collectionValue(name, state, source);
                    if(value == null && name.contains("\\")) value = ModeledText.literalEscapes(name);
                    var projection = extendedListIndex.matcher(name);
                    if(value == null && projection.matches())
                        value = dictionaryKeywordOptions(state.get(key("${" + projection.group(1) + "}")), projection.group(2), state);
                    var itemProjection = indexedScalar.matcher(name);
                    if(value == null && itemProjection.matches())
                        value = dictionaryKeywordOptions(state.get(key(itemProjection.group(1))), itemProjection.group(2), state);
                    if(value == null && state.get(key(name)) instanceof JsonInput input) value = input;
                    if(value == null && state.get(key(name)) instanceof ModeledText.Bytes bytes) value = bytes;
                    if(value == null && state.get(key(name)) instanceof Boolean flag) value = flag;
                    if(value == null && !state.unknownGlobals && !state.containsKey(key(name))
                            && name.matches("(?i)\\$\\{(?:true|false|none|null)}")
                            && definition(Token.fromString(name), source, state) == null)
                        value = switch(key(name)) {
                            case "${true}" -> Boolean.TRUE;
                            case "${false}" -> Boolean.FALSE;
                            default -> NoneValue.INSTANCE;
                        };
                }
                if(isCollectionsKeyword(keyword, "getdictionarykeys")) {
                    value = dictionaryKeys(expression, state, source);
                    modeledExpression = value != null;
                }
                if(isLibraryKeyword(keyword, "String", "replacestring")) modeledExpression = value instanceof String;
                if(isCollectionsKeyword(keyword, "popfromdictionary") || isCollectionsKeyword(keyword, "keepindictionary")
                        || isCollectionsKeyword(keyword, "removefromdictionary") || isCollectionsKeyword(keyword, "settodictionary"))
                    modeledExpression = applyDictionaryWrite(expression, state, source);
                if(isCollectionsKeyword(keyword, "removefromlist")) {
                    CollectionMutation mutation = removeListItem(expression.getArgumentList(), state, source);
                    if(mutation != null) { value = mutation.value(); modeledExpression = true; }
                }
                if(keyword instanceof CallMethod) {
                    CollectionMutation mutation = applyCollectionMethod(expression, state, source);
                    if(mutation != null) { value = mutation.value(); modeledExpression = true; }
                }
            }
            Token itemWrite = itemAssignment(assignment);
            boolean pure = expression != null && (expression.getKeyword().orElse(null) instanceof SetVariableIf
                    && value != null || modeledExpression
                    || preservesUpdate(expression, state));
            if(itemWrite != null) {
                if(!pure || value == null || assignment.getLeftHandOperand().size() != 1
                        || !applyItemWrite(assignment.getLeftHandOperand().get(0), itemWrite, value, state, source))
                    state.invalidate();
                return;
            }
            // Model the mutation independently of the return value, which changed in Robot 7.4.
            if(!pure && expression != null && !applyListWrite(expression, state, source)
                    && !applyScopedKeyword(expression, state)
                    && !applyWrappedScope(expression, state, source, 0))
                applyUnknownEffects(expression, state, source, new HashSet<>());
            List<String> origins = null;
            boolean partial = value instanceof KnownDictionary dictionary
                    && dictionary.values.values().stream().anyMatch(Objects::isNull);
            if((value == null || value instanceof ImportLiteral || partial) && expression != null) {
                Keyword producer = expression.getKeyword().orElse(null);
                String origin = partial ? (producer instanceof Evaluate ? "partial_evaluate" : "partial_collection")
                        : producer instanceof Evaluate ? "unsupported_evaluate"
                        : isLibraryKeyword(producer, "OperatingSystem", "getenvironmentvariable") ? "environment_value"
                        : producer instanceof LibraryKeywordInfo ? "library_return" : "unmodelled_call";
                origins = assignmentOrigins(origin, expression, state);
            }
            for(Variable variable : assignment.getLeftHandOperand()) {
                String name = key(variable.getName());
                state.overwrite(name);
                if(origins != null) state.origins.put(name, origins);
            }
            boolean unsupported = assignment.getLeftHandOperand().stream().flatMap(v -> v.getTokens().asList().stream())
                    .anyMatch(t -> t.getText().contains(": "));
            if(!unsupported && value != null && assignment.getLeftHandOperand().size() == 1) {
                Variable target = assignment.getLeftHandOperand().get(0);
                if(value instanceof List<?> list && target instanceof ListVariable)
                    state.put(key(target.getName()), new ArrayList<>(list));
                else if(target instanceof ScalarVariable) state.put(key(target.getName()), value);
                else if(target instanceof DictionaryVariable && value instanceof KnownDictionary map) {
                    value = KnownDictionary.fresh(map.values);
                    state.put(key(target.getName()), value);
                }
                if(value instanceof KnownDictionary map && (target instanceof DictionaryVariable
                        || expression.getKeyword().orElse(null) instanceof CreateDictionary)) state.localDictionaries.add(map.identity);
            } else if(!unsupported && value instanceof List<?> list) assignListItems(assignment.getLeftHandOperand(), list, state);
        } else if(step instanceof ControlBlock declaration && declaration.getKind() == ControlBlock.Kind.VAR) {
            applyVarDeclaration(declaration, state, source);
        } else {
            KeywordCall call = step.getKeywordCall().orElse(null);
            if(call != null && !applyEnvironmentWrite(call, state, source)
                    && !applySingleSearchOrderEffect(call, state, source, new HashSet<>())
                    && !applyVariableImport(call, state, source) && !applyResourceImportEffect(call, state)
                    && !applyScopeWrite(call, state, source, false)
                    && !applyDictionaryWrite(call, state, source) && !applyListWrite(call, state, source)
                    && applyCollectionMethod(call, state, source) == null
                    && !applyStaticHelperEffect(call, state) && !applyScopedKeyword(call, state) && !preservesUpdate(call, state)
                    && !applyWrappedScope(call, state, source, 0))
                applyUnknownEffects(call, state, source, new HashSet<>());
        }
    }

    private static boolean preservesUpdate(KeywordCall call, State state) {
        if(state.scopedWrites != null) {
            Keyword keyword = call.getKeyword().orElse(null);
            if(keyword == null) return !SuiteAnalysisContext.analysisBudgetExhausted()
                    && isKnownMissingCall(call, state, call.getSourceFile());
            if(keyword instanceof UserKeyword || isVariablePreservingWrapper(keyword)) return false;
        }
        return preservesVariables(call, new HashSet<>(), state);
    }

    private static boolean unchangedLiteralAssignment(Assignment assignment, State state) {
        if(assignment.getLeftHandOperand().size() != 1 || itemAssignment(assignment) != null) return false;
        Variable target = assignment.getLeftHandOperand().get(0);
        if(!(target instanceof ScalarVariable)
                || target.getTokens().asList().stream().anyMatch(token -> token.getText().contains(": "))
                || !(state.get(key(target.getName())) instanceof String current)) return false;
        KeywordCall call = assignment.getKeywordCall().orElse(null);
        if(call == null || call.getArgumentList().size() != 1) return false;
        String input = InvocationArguments.text(call.getArgumentList().get(0).getDefinition());
        return current.equals(input) && !unsafe(input) && !ValueResolver.hasVariable(Token.fromString(input))
                && call.getKeyword().orElse(null) instanceof SetVariable;
    }

    private static boolean applyEnvironmentWrite(KeywordCall call, State state, SourceFile source) {
        Keyword keyword = call.getKeyword().orElse(null);
        if(!isLibraryKeyword(keyword, "OperatingSystem", "setenvironmentvariable") || call.getArgumentList().size() != 2) return false;
        String name = expand(InvocationArguments.text(call.getArgumentList().get(0).getDefinition()), state, source, new HashSet<>());
        if(name == null || !name.matches("[A-Za-z_][A-Za-z_0-9]*")) return false;
        String value = expand(InvocationArguments.text(call.getArgumentList().get(1).getDefinition()), state, source, new HashSet<>());
        state.environment.put(name, value);
        return true;
    }

    private static void applyVarDeclaration(ControlBlock declaration, State state, SourceFile source) {
        if(declaration.getDeclaration() == null) { state.invalidate(); return; }
        Variable variable = declaration.getDeclaration().getVariable();
        String name = key(variable.getName());
        Object value = null;
        if(knownVariableScope(declaration) && isUntypedVariable(declaration)) {
            var arguments = declaration.getArgumentList();
            if(variable instanceof DictionaryVariable)
                value = KnownDictionary.fresh(createDictionary(arguments, state, source, false, true));
            else if(variable instanceof ListVariable) value = listParts(arguments, state, source, true);
            else if(variable instanceof ScalarVariable) {
                if(arguments.size() == 1) {
                    String input = InvocationArguments.text(arguments.get(0).getDefinition());
                    value = elementValue(input, state, source);
                    if(value == null) value = numericOrBooleanReference(input, state, source);
                }
                else {
                    var parts = listParts(arguments, state, source, false);
                    if(parts != null && !parts.contains(null))
                        value = String.join(declaration.getValueSeparator(), parts.stream().map(String.class::cast).toList());
                }
            }
        }
        state.overwrite(name);
        if(value != null) state.put(name, value);
        if(!declaration.getVariableScope().equals("LOCAL")) {
            state.scopedValues.remove(name);
            if(value != null) state.scopedValues.put(name, value);
            state.noteScopedWrite(name);
        }
    }

    private static void assignListItems(List<Variable> targets, List<?> values, State state) {
        int remainder = -1;
        for(int i = 0; i < targets.size(); i++) {
            if(targets.get(i) instanceof ListVariable && remainder == -1) remainder = i;
            else if(!(targets.get(i) instanceof ScalarVariable)) return;
        }
        int extra = values.size() - targets.size();
        if(remainder == -1 ? extra != 0 : extra < -1) return;
        for(int i = 0, offset = 0; i < targets.size(); i++) {
            Object value;
            if(i == remainder) {
                value = new ArrayList<>(values.subList(offset, offset + extra + 1));
                offset += extra + 1;
            } else value = values.get(offset++);
            if(value != null) state.put(key(targets.get(i).getName()), value);
        }
    }

    private static boolean applyWrappedScope(KeywordCall call, State state, SourceFile source, int depth) {
        if(depth >= LOOP_LIMIT) return false;
        Keyword keyword = call.getKeyword().orElse(null);
        if(keyword instanceof RunKeywordIf || keyword instanceof RunKeywordUnless)
            return applyConditionalScope(call, state, source, depth, keyword instanceof RunKeywordUnless);
        if(keyword instanceof RunKeywords) {
            State path = state.copy();
            for(KeywordCall nested : nestedCalls(call))
                if(!applyScopedTarget(nested, path, source, depth) && !preservesUpdate(nested, path)) return false;
            state.retainAgreements(List.of(path));
            return true;
        }
        if(!(keyword instanceof RunKeyword || keyword instanceof RunKeywordAndIgnoreError
                || keyword instanceof RunKeywordAndReturnStatus)) return false;
        List<KeywordCall> nested = nestedCalls(call);
        return nested.size() == 1 && (applyScopedTarget(nested.get(0), state, source, depth)
                || state.scopedWrites != null && preservesUpdate(nested.get(0), state));
    }

    private static boolean applyScopedTarget(KeywordCall target, State state, SourceFile source, int depth) {
        if(state.scopedWrites != null && !isScopedStatement(target)) return false;
        return applyVariableImport(target, state, source) || applyResourceImportEffect(target, state)
                || applyScopeWrite(target, state, source, false) || applyScopedKeyword(target, state)
                || applyWrappedScope(target, state, source, depth + 1);
    }

    private static boolean applyResourceImportEffect(KeywordCall call, State state) {
        if(state.scopedWrites == null || !(call.getKeyword().orElse(null) instanceof ImportResource)) return false;
        // The import resolver tracks visibility. A resource import is not a scoped variable setter.
        state.filesMayHaveChanged = true;
        state.environment.clear();
        state.unknownEnvironment = true;
        return true;
    }

    private static boolean applyConditionalScope(KeywordCall call, State state, SourceFile source, int depth, boolean unless) {
        List<State> paths = new ArrayList<>();
        Boolean condition = Boolean.TRUE;
        boolean maySkip = true;
        boolean hasTarget = false;
        for(Argument argument : call.getArgumentList()) {
            if(argument.getType() instanceof lu.uni.serval.ikora.core.types.ConditionType) {
                String text = InvocationArguments.text(argument.getDefinition());
                condition = constantCondition(text, state, source);
                if(condition == null && !readOnlyCondition(text, state, source)) return false;
                if(unless && condition != null) condition = !condition;
            } else if(argument.getDefinition() instanceof KeywordCall target) {
                hasTarget = true;
                if(Boolean.FALSE.equals(condition)) continue;
                State path = state.copy();
                if(!applyScopedTarget(target, path, source, depth)
                        && !preservesUpdate(target, path)) return false;
                paths.add(path);
                if(Boolean.TRUE.equals(condition)) {
                    maySkip = false;
                    break;
                }
            } else if(argument.getName().equals("ELSE")) condition = Boolean.TRUE;
        }
        if(!hasTarget) return false;
        if(maySkip) paths.add(state.copy());
        state.retainAgreements(paths);
        return true;
    }

    private static boolean applyVariableImport(KeywordCall call, State state, SourceFile source) {
        if(!(call.getKeyword().orElse(null) instanceof ImportVariables) || call.getArgumentList().isEmpty()
                || call.getArgumentList().size() > InvocationArguments.LIST_LIMIT
                || source.getSource().isInMemory()) return false;
        String raw = InvocationArguments.text(call.getArgumentList().get(0).getDefinition());
        String path = expand(raw, state, source, new HashSet<>());
        if(path == null) return false;
        List<Object> arguments = new ArrayList<>();
        for(Argument argument : call.getArgumentList().subList(1, call.getArgumentList().size())) {
            Object value = runtimeImportArgument(InvocationArguments.text(argument.getDefinition()), state, source);
            if(value == null) return false;
            arguments.add(value);
        }
        try {
            Path file = source.getSource().asFile().toPath().toAbsolutePath().getParent().resolve(path).normalize().toRealPath();
            var values = source.getProject().readRuntimeVariables(source, file, arguments);
            values.forEach((name, value) -> {
                String variable = key("$" + '{' + name + '}');
                Object binding = collectionBinding(value, state);
                if(binding == null) binding = value;
                state.overwrite(variable);
                state.noteScopedWrite(variable);
                if(binding != null) {
                    state.put(variable, binding);
                    state.scopedValues.put(variable, binding);
                }
            });
            return true;
        } catch(java.io.IOException | java.nio.file.InvalidPathException invalid) {
            return false;
        }
    }

    private static Object runtimeImportArgument(String text, State state, SourceFile source) {
        Object value = numericOrBooleanReference(text, state, source);
        return value == null ? expand(text, state, source, new HashSet<>()) : value;
    }

    private static Object numericOrBooleanReference(String text, State state, SourceFile source) {
        if(scalarReferencePattern.matcher(text).matches()) {
            String name = key(text);
            Object local = state.get(name);
            if(local instanceof Boolean || local instanceof Number) return local;
            if(!state.containsKey(name) && !state.unknownGlobals && definition(Token.fromString(text), source, state) == null) {
                String bare = StaticVariableLookup.normalize(text);
                if(bare.equals("true") || bare.equals("false")) return Boolean.valueOf(bare);
                if(bare.matches(integerLiteral)) return Long.valueOf(bare);
                var arithmetic = extendedInteger.matcher(text);
                if(arithmetic.matches()) {
                    Object base = state.get(key("${" + arithmetic.group(1).strip() + "}"));
                    if(base instanceof Long || base instanceof Integer) try {
                        long left = ((Number) base).longValue();
                        long right = Long.parseLong(arithmetic.group(3));
                        return arithmetic.group(2).equals("+") ? Math.addExact(left, right) : Math.subtractExact(left, right);
                    } catch(ArithmeticException ignored) {
                        return null;
                    }
                }
            }
        }
        return null;
    }

    private static final Pattern extendedInteger = Pattern.compile("\\$\\{([A-Za-z_]\\w*)\\s*([+-])\\s*(" + integerLiteral + ")\\}");

    private static final ThreadLocal<Set<ControlBlock>> resolvingEffectBranches = ThreadLocal.withInitial(HashSet::new);

    private static void applyUnknownEffects(KeywordCall call, State state, SourceFile source, Set<UserKeyword> visited) {
        if(state.scopedWrites != null) {
            state.invalidate();
            return;
        }
        Keyword keyword = call.getKeyword().orElse(null);
        if(keyword instanceof UserKeyword && applyStaticHelperEffect(call, state)) return;
        // Charge for recursive replay separately from ordinary opaque library calls.
        int work = keyword instanceof UserKeyword || isVariablePreservingWrapper(keyword) ? 16 : 1;
        if(!SuiteAnalysisContext.chargeAnalysis(work, call, UNKNOWN_EFFECTS)) {
            state.invalidate();
            return;
        }
        if(keyword instanceof SetLibrarySearchOrder) {
            state.searchOrder = List.of();
            return;
        }
        if(keyword == null && isKnownMissingCall(call, state, source)) return;
        state.environment.clear();
        state.unknownEnvironment = true;
        if(isScopeSetter(keyword)) {
            if(!visited.isEmpty() && keyword instanceof SetLocalVariable || call.getArgumentList().isEmpty()) return;
            String raw = InvocationArguments.text(call.getArgumentList().get(0).getDefinition());
            try {
                String name = key(ScopeVariableNames.create(Token.fromString(raw)).getName());
                state.overwrite(name);
                state.scopedValues.remove(name);
                if(!(keyword instanceof SetLocalVariable)) state.noteScopedWrite(name);
            } catch(lu.uni.serval.ikora.core.exception.MalformedVariableException invalid) {
                state.invalidate();
            }
            return;
        }
        if(isVariablePreservingWrapper(keyword)) {
            if((keyword instanceof RunKeywordIf || keyword instanceof RunKeywordUnless)
                    && call.getArgumentList().stream().filter(a -> a.getType() instanceof lu.uni.serval.ikora.core.types.ConditionType)
                    .map(a -> InvocationArguments.text(a.getDefinition())).anyMatch(StaticScalarValues::opaquePythonCall)) {
                state.invalidate();
                return;
            }
            for(KeywordCall nested : nestedCalls(call)) applyUnknownEffects(nested, state, source, visited);
            return;
        }
        if(keyword instanceof Evaluate) {
            if(isDateExpression(call)) return;
            String expression = call.getArgumentList().isEmpty() ? ""
                    : InvocationArguments.text(call.getArgumentList().get(0).getDefinition());
            if(opaquePythonCall(expression)) {
                if(!preservesVariables(call, new HashSet<>(), state)) state.invalidate();
            } else {
                // Replay the callee's prefix only when the expression could
                // affect a collection visible to the caller.
                var references = pythonVariable.matcher(expression);
                Boolean preserves = null;
                while(references.find()) {
                    Object value = collectionValue("${" + references.group(1) + "}", state, source);
                    if(value == null) continue;
                    if(preserves == null) preserves = preservesVariables(call, new HashSet<>(), state);
                    if(preserves) break;
                    forgetMutableValue(value, state);
                }
            }
            return;
        }
        if(keyword instanceof UserKeyword user) {
            var fixed = SuiteAnalysisContext.current() != null && call.getArgumentList().isEmpty() && !visited.contains(user)
                    ? source.getProject().fixedImportEffects(user) : null;
            if(fixed != null) {
                var scoped = fixed.scopedResource();
                if(scoped != null) {
                    String raw = InvocationArguments.text(scoped.getArgumentList().get(0).getDefinition());
                    forgetMutableValue(collectionValue(raw, state, scoped.getSourceFile()), state);
                }
                state.filesMayHaveChanged = true;
                return;
            }
            if(visited.size() >= SuiteAnalysisContext.MAX_INVOCATION_DEPTH || !visited.add(user)) {
                if(inConditionalBranch(call)
                        && (!SuiteAnalysisContext.mayWriteScope(user, () -> hasScopedWrite(user))
                        || preservesForwardedScope(call, user, state)))
                    state.forgetUnknownUserEffects();
                else state.invalidate();
                return;
            }
            try(var frame = SuiteAnalysisContext.forCall(call, user)) {
                user.getSetup().flatMap(TestProcessing::getCall)
                        .ifPresent(setup -> applyUnknownEffects(setup, state, user.getSourceFile(), visited));
                applyUnknownBodyEffects(user.getSteps(), state, user.getSourceFile(), visited,
                        SuiteAnalysisContext.snapshot() != null);
                user.getTearDown().flatMap(TestProcessing::getCall)
                        .ifPresent(teardown -> applyUnknownEffects(teardown, state, user.getSourceFile(), visited));
            } finally {
                visited.remove(user);
            }
        }
        state.filesMayHaveChanged = true;
        // Collection arguments may be mutated through aliases. Keep unrelated scalars.
        for(Argument argument : call.getArgumentList()) {
            String raw = InvocationArguments.text(argument.getDefinition());
            int equal = raw.indexOf('=');
            if(equal >= 0) raw = raw.substring(equal + 1);
            forgetMutableValue(collectionValue(raw, state, source), state);
        }
    }

    private static boolean inConditionalBranch(KeywordCall call) {
        for(SourceNode parent = call.getAstParent(); parent != null && !(parent instanceof KeywordDefinition);
                parent = parent.getAstParent()) {
            if(parent instanceof ControlBlock block && block.getKind() == ControlBlock.Kind.IF) return true;
        }
        return false;
    }

    private static boolean preservesForwardedScope(KeywordCall call, UserKeyword user, State state) {
        // A recursive cycle may run an arm that is unreachable in the current frame.
        // Prove all arms harmless and every dispatch argument unchanged on the back edge.
        SourceFile suite = SuiteAnalysisContext.current();
        if(suite == null || Ast.getParentByType(call, KeywordDefinition.class).orElse(null) != user
                || user.getSetup().isPresent() || user.getTearDown().isPresent()) return false;
        List<String> parameters = user.getArguments().stream().map(a -> a.getDefinitionToken().getText()).toList();
        if(parameters.stream().anyMatch(parameter -> !parameter.matches(scalarReference))) return false;
        List<KeywordCall> recursive = new ArrayList<>();
        Set<Integer> forwarded = new HashSet<>();
        var steps = user.getSteps().stream().flatMap(ControlBlock::descendants).toList();
        for(Step step : steps) {
            if(step instanceof ControlBlock block && (block.getKind() == ControlBlock.Kind.IF
                    || block.getKind() == ControlBlock.Kind.ELSE_IF || block.getKind() == ControlBlock.Kind.ELSE)) {
                if(block.getArgumentList().stream().map(a -> InvocationArguments.text(a.getDefinition()))
                        .anyMatch(condition -> !integerComparison.matcher(condition.replaceAll(scalarReference, "0")).matches()))
                    return false;
                continue;
            }
            if(!(step instanceof KeywordCall body)) return false;
            String name = body.getDefinitionToken().getText();
            Keyword target = body.resolveStableCandidate(suite, name).orElse(null);
            if(target == user) {
                if(body.getArgumentList().stream().map(a -> InvocationArguments.text(a.getDefinition()))
                        .anyMatch(argument -> !(argument.matches(scalarReference) || extendedInteger.matcher(argument).matches()
                                || !unsafe(argument) && !ValueResolver.hasVariable(Token.fromString(argument))))) return false;
                recursive.add(body);
            } else if(target instanceof RunKeyword && body.getArgumentList().size() == 1) {
                var nested = singleNestedCall(body);
                if(nested == null) return false;
                String argument = nested.getDefinitionToken().getText();
                int index = parameters.indexOf(argument);
                if(index < 0 || !(state.get(key(argument)) instanceof String value)) return false;
                Keyword selected = nested.resolveStableCandidate(suite, value).orElse(null);
                if(!(selected instanceof UserKeyword leaf) || leaf == user || leaf.getSetup().isPresent()
                        || leaf.getTearDown().isPresent()
                        || !leaf.getSteps().stream().allMatch(child -> child instanceof KeywordCall leafCall
                        && leafCall.resolveStableCandidate(suite, leafCall.getDefinitionToken().getText())
                                .filter(NoOperation.class::isInstance).isPresent())) return false;
                forwarded.add(index);
            } else return false;
        }
        return !forwarded.isEmpty() && recursive.contains(call) && recursive.stream().allMatch(child ->
                child.getArgumentList().size() == parameters.size() && forwarded.stream().allMatch(index ->
                InvocationArguments.text(child.getArgumentList().get(index).getDefinition()).equals(parameters.get(index))));
    }

    private static void applyUnknownBodyEffects(List<Step> steps, State state, SourceFile source,
                                                Set<UserKeyword> visited, boolean contextual) {
        for(Step step : steps) {
            if(SuiteAnalysisContext.analysisBudgetExhausted()) {
                state.invalidate();
                return;
            }
            step.getKeywordCall().ifPresent(call -> applyUnknownEffects(call, state, source, visited));
            if(step instanceof ControlBlock block) {
                switch(block.getKind()) {
                    case VAR -> {
                        if(block.getDeclaration() != null && !block.getVariableScope().equals("LOCAL"))
                            state.overwrite(key(block.getDeclaration().getVariable().getName()));
                    }
                    case WHILE -> {
                        var frames = contextual ? SuiteAnalysisContext.cachedWhileFrames(block) : null;
                        if(frames != null) {
                            for(var frame : frames) try(var iteration = SuiteAnalysisContext.restore(frame)) {
                                applyUnknownBodyEffects(block.getSteps(), state, source, visited, true);
                            }
                        } else applyUnknownBodyEffects(block.getSteps(), state, source, visited, false);
                    }
                    case FOR -> applyUnknownBodyEffects(block.getSteps(), state, source, visited, false);
                    case IF -> {
                        List<Step> selected = contextual ? selectedEffectBranch(block, source) : null;
                        applyUnknownBodyEffects(selected == null ? block.getSteps() : selected, state, source, visited, contextual);
                    }
                    default -> applyUnknownBodyEffects(block.getSteps(), state, source, visited, contextual);
                }
            } else if(step instanceof ForLoop) {
                applyUnknownBodyEffects(step.getSteps(), state, source, visited, false);
            }
        }
    }

    private static List<Step> selectedEffectBranch(ControlBlock block, SourceFile source) {
        var pending = resolvingEffectBranches.get();
        if(!pending.add(block)) return null;
        try {
            return selectedBranch(block, before(block), source);
        } finally {
            pending.remove(block);
            if(pending.isEmpty()) resolvingEffectBranches.remove();
        }
    }

    private static void forgetMutableValue(Object value, State state) {
        if(value instanceof ModeledXml xml) state.hiddenCollections.add(xml.element().getOwnerDocument());
        else if(value instanceof StaticVariableLookup.Attributes) state.hiddenCollections.add(value);
        else if(value instanceof ListChoices choices) {
            state.replaceAll((variable, binding) -> binding == choices ? null : binding);
            state.scopedValues.values().removeIf(binding -> binding == choices);
        } else if(value instanceof KnownDictionary map) state.forgetDictionary(map);
        else if(value instanceof DictionaryChoices choices) choices.options.forEach(state::forgetDictionary);
        else if(value instanceof List<?> list && !(list instanceof BoundList)) {
            List<?> writable = state.writableList(list);
            Collections.fill(writable, null);
            state.markListMutation(writable);
        }
    }

    private static boolean isKnownMissingCall(KeywordCall call, State state, SourceFile source) {
        Token token = call.getDefinitionToken();
        if(!ValueResolver.hasVariable(token)) return true;
        String name = expand(token.getText(), state, source, new HashSet<>());
        // A computed name can be known to this execution path before the call is linked.
        return name != null && call.resolveDynamicCandidate(name).isEmpty();
    }

    private static boolean opaquePythonCall(String expression) {
        return opaquePythonFunction.matcher(expression).matches() && !readOnlyPythonFunction.matcher(expression).matches();
    }

    private static final ThreadLocal<Set<UserKeyword>> scoping = ThreadLocal.withInitial(HashSet::new);

    public record ScopedEffect(Map<String, Object> writes, Set<String> definiteWrites, boolean filesMayHaveChanged) {}

    private static boolean applyScopedKeyword(KeywordCall call, State caller) {
        if(SuiteAnalysisContext.current() == null || !(call.getKeyword().orElse(null) instanceof UserKeyword user)
                || user.getSteps().isEmpty()
                || caller.scopedWrites == null && !SuiteAnalysisContext.mayWriteScope(user, () -> hasScopedWrite(user))
                || !isScopedBody(user)) return false;
        var active = scoping.get();
        if(active.size() >= LOOP_LIMIT || !active.add(user)) return false;
        try(var invocation = SuiteAnalysisContext.forCall(call, user)) {
            var frame = SuiteAnalysisContext.snapshot();
            boolean matchingEntry = frame.matchesScopedEntry(caller.scopedValues, caller.unknownGlobals, caller.filesMayHaveChanged);
            var summarized = matchingEntry && caller.changedCollections().isEmpty() ? frame.countedLoopSummary() : null;
            if(summarized != null && SuiteAnalysisContext.chargeAnalysis(summarized.work(), call, LOOP_SUMMARY)) {
                var writes = summarized.writes();
                applyScopedEffect(caller, new ScopedEffect(writes, writes.keySet(), false));
                return true;
            }
            var proof = matchingEntry ? frame.scopedEffectProof(active) : null;
            ScopedEffect cached = frame.scopedEffect(proof, true);
            var exact = cached == null && proof != null ? frame.preservationProof(active) : null;
            if(cached == null) cached = frame.scopedEffect(exact, false);
            if(cached != null) {
                applyScopedEffect(caller, cached);
                return true;
            }
            State local = new State();
            local.unknownGlobals = caller.unknownGlobals;
            local.filesMayHaveChanged = caller.filesMayHaveChanged;
            local.putAll(caller.scopedValues);
            local.scopedValues.putAll(caller.scopedValues);
            for(Argument argument : user.getArguments()) local.put(key(argument.getDefinitionToken().getText()), null);
            local.putAll(SuiteAnalysisContext.valuesFor(user));
            local.origins.putAll(SuiteAnalysisContext.bindingOrigins());
            local.scopedWrites = new HashSet<>();
            local.definiteScopedWrites = new HashSet<>();
            if(matchingEntry && frame.hasDirectScalarScope() && caller.changedCollections().isEmpty())
                local.completedLoops = new IdentityHashMap<>();
            var paths = flow(user.getSteps(), local, user.getSourceFile(), true);
            if(paths.isEmpty() || paths.stream().anyMatch(path -> path.value == incompleteFlow
                    || path.exit != Exit.NEXT && path.exit != Exit.RETURN)) return false;
            if(paths.stream().anyMatch(path -> path.state.scopeIncomplete
                    || path.state.unknownGlobals && !caller.unknownGlobals)) return false;
            frame.rememberLoopFrames(local.completedLoops);
            Map<String, Object> result = new HashMap<>();
            Set<String> writes = new HashSet<>();
            Set<String> definite = new HashSet<>(paths.get(0).state.definiteScopedWrites);
            for(Flow path : paths) {
                writes.addAll(path.state.scopedWrites);
                definite.retainAll(path.state.definiteScopedWrites);
            }
            for(String name : writes) {
                Object value = paths.get(0).state.scopedValues.get(name);
                boolean agrees = value != null && paths.stream().allMatch(path -> Objects.equals(value, path.state.scopedValues.get(name)));
                result.put(name, agrees ? value : null);
            }
            var effect = new ScopedEffect(Collections.unmodifiableMap(result), Set.copyOf(definite),
                    paths.stream().anyMatch(path -> path.state.filesMayHaveChanged));
            if(proof != null && !SuiteAnalysisContext.analysisBudgetExhausted()
                    && result.values().stream().allMatch(StaticScalarValues::immutableSetupValue)) {
                // A conditional write may leave an ignored input untouched.
                boolean independent = writes.stream().allMatch(name -> definite.contains(name) || frame.observesScopedName(name));
                frame.rememberScopedEffect(independent ? proof : exact, independent, effect);
            }
            applyScopedEffect(caller, effect);
            return true;
        } finally {
            active.remove(user);
            if(active.isEmpty()) scoping.remove();
        }
    }

    private static void applyScopedEffect(State caller, ScopedEffect effect) {
        caller.filesMayHaveChanged |= effect.filesMayHaveChanged();
        effect.writes().forEach((name, value) -> {
            caller.overwrite(name);
            if(effect.definiteWrites().contains(name)) caller.noteScopedWrite(name);
            else if(caller.scopedWrites != null) caller.scopedWrites.add(name);
            if(value == null) caller.scopedValues.remove(name);
            else {
                caller.put(name, value);
                caller.scopedValues.put(name, value);
            }
        });
    }

    private static boolean hasScopedWrite(UserKeyword user) {
        try(var context = SuiteAnalysisContext.restore(null)) {
            Deque<SourceNode> pending = new ArrayDeque<>();
            Set<SourceNode> visited = Collections.newSetFromMap(new IdentityHashMap<>());
            pending.add(user);
            while(!pending.isEmpty() && visited.size() < 512) {
                SourceNode node = pending.removeFirst();
                if(!visited.add(node)) continue;
                if(node instanceof ControlBlock block && block.getKind() == ControlBlock.Kind.VAR
                        && !block.getVariableScope().equals("LOCAL")) return true;
                if(node instanceof KeywordCall call && ValueResolver.hasVariable(call.getDefinitionToken())) return true;
                if(node instanceof KeywordCall call) for(Keyword target : call.getAllPotentialKeywords(Link.Import.STATIC)) {
                    if(target instanceof SetTestVariable || target instanceof SetSuiteVariable
                            || target instanceof SetGlobalVariable || target instanceof ImportVariables) return true;
                    if(target instanceof UserKeyword nested) pending.add(nested);
                }
                pending.addAll(node.getAstChildren());
            }
            // A bounded scan that did not finish cannot rule out scope writes.
            return !pending.isEmpty();
        }
    }

    private static boolean isScopedBody(UserKeyword user) {
        return user.getSetup().filter(setup -> !isNoOperation(setup)).isEmpty()
                && user.getTearDown().filter(teardown -> !isNoOperation(teardown)).isEmpty()
                && user.getSteps().stream().allMatch(StaticScalarValues::isScopedStatement);
    }

    private static boolean isScopedStatement(Step step) {
        if(step instanceof ControlBlock block) return switch(block.getKind()) {
            case VAR -> isUntypedVariable(block) && knownVariableScope(block) && block.getDeclaration() != null;
            case IF, ELSE_IF, ELSE, FOR, WHILE, TRY, EXCEPT, FINALLY, GROUP ->
                    block.getSteps().stream().allMatch(StaticScalarValues::isScopedStatement);
            case RETURN, CONTINUE, BREAK -> true;
        };
        KeywordCall call = step.getKeywordCall().orElse(null);
        Keyword keyword = call == null ? null : call.getKeyword().orElse(null);
        // Check a callee in its own invocation, once the wrapper target and arguments are bound.
        if(keyword instanceof UserKeyword || keyword == null && call != null) return true;
        if(keyword instanceof RunKeyword || keyword instanceof RunKeywords || keyword instanceof RunKeywordIf
                || keyword instanceof RunKeywordUnless || keyword instanceof RunKeywordAndIgnoreError
                || keyword instanceof RunKeywordAndReturnStatus || step instanceof Assignment
                && (keyword instanceof WaitUntilKeywordSucceeds || keyword instanceof RunKeywordAndContinueOnFailure))
            return !nestedCalls(call).isEmpty()
                    && nestedCalls(call).stream().allMatch(StaticScalarValues::isScopedStatement);
        return keyword instanceof ImportVariables || keyword instanceof ImportResource || isScopeSetter(keyword) || keyword instanceof NoOperation
                || keyword instanceof Evaluate && step instanceof Assignment
                || keyword instanceof Log || keyword instanceof LogToConsole || keyword instanceof Comment
                || keyword instanceof GetTime || keyword instanceof SetVariable || keyword instanceof SetVariableIf
                || keyword instanceof Catenate || keyword instanceof CreateList || keyword instanceof CreateDictionary
                || keyword instanceof GetVariableValue || isDictionaryGetter(keyword) || isCollectionsKeyword(keyword, "getfromlist")
                || isLibraryKeyword(keyword, "OperatingSystem", "getenvironmentvariable");
    }

    private static boolean applyStaticHelperEffect(KeywordCall call, State state) {
        SourceFile suite = SuiteAnalysisContext.current();
        if(suite == null || SuiteAnalysisContext.analysisBudgetExhausted()
                || !(call.getKeyword().orElse(null) instanceof UserKeyword user)
                || call.getArgumentList().size() != user.getArguments().size()) return false;
        var effect = staticHelperEffect(user, suite);
        if(effect == null) return false;
        for(Argument argument : call.getArgumentList()) {
            String text = InvocationArguments.text(argument.getDefinition());
            if(unsafe(text) || text.indexOf('=') >= 0) {
                SuiteAnalysisContext.recordSkippedReuse("unsupported_effect_argument");
                return false;
            }
            if(ValueResolver.hasVariable(Token.fromString(text))
                    && (!text.matches(scalarReference) || !state.containsKey(key(text)) || state.get(key(text)) == null
                        || !immutableSetupValue(state.get(key(text))))) {
                SuiteAnalysisContext.recordSkippedReuse("mutable_or_unknown_effect_argument");
                return false;
            }
        }
        if(!SuiteAnalysisContext.applyEffectSummary(user, call, UNKNOWN_EFFECTS)) return false;
        if(effect == Project.StaticEffect.OPAQUE_LIBRARY) {
            state.environment.clear();
            state.unknownEnvironment = true;
            state.filesMayHaveChanged = true;
        }
        return true;
    }

    public static Project.StaticEffect staticHelperEffect(UserKeyword user, SourceFile suite) {
        return suite == null ? null : staticHelperEffect(user, suite, new HashSet<>());
    }

    private static Project.StaticEffect staticHelperEffect(UserKeyword user, SourceFile suite, Set<UserKeyword> active) {
        if(active.size() >= SuiteAnalysisContext.MAX_INVOCATION_DEPTH || !active.add(user)) return null;
        try {
            return suite.getProject().staticEffect(suite, user, () -> {
                if(user.getSetup().isPresent() || user.getTearDown().isPresent()) return null;
                Set<String> parameters = new HashSet<>();
                for(Argument argument : user.getArguments()) {
                    String name = argument.getDefinitionToken().getText();
                    if(!name.matches(scalarReference) || argument.getTokens().asList().stream()
                            .anyMatch(token -> token.getText().contains(": ") || token.getText().contains("="))) return null;
                    parameters.add(key(name));
                }
                return staticEffectSteps(user.getSteps(), suite, parameters, active);
            });
        } finally {
            active.remove(user);
        }
    }

    private static final Pattern scalarPythonRead = Pattern.compile(
            "(?:len|str|bool)\\(\\s*(?:(\\$" + pythonIdentifier + ")|(?:str|bool)\\(\\s*(\\$"
                    + pythonIdentifier + ")\\s*\\))\\s*\\)");
    private static final Pattern scalarNoneCheck = Pattern.compile("\\s*\\$(" + pythonIdentifier
            + ")\\s+is\\s+(?:not\\s+)?None\\s*");

    private static Project.StaticEffect staticEffectSteps(List<Step> steps, SourceFile suite, Set<String> scalars,
                                                           Set<UserKeyword> active) {
        var effect = Project.StaticEffect.READ_ONLY;
        for(Step step : steps) {
            Project.StaticEffect child;
            if(step instanceof KeywordCall call) {
                child = staticEffectCall(call, suite, scalars, active);
            } else if(step instanceof Assignment assignment && assignment.getLeftHandOperand().size() == 1
                    && assignment.getLeftHandOperand().get(0) instanceof ScalarVariable variable
                    && scalarReferencePattern.matcher(variable.getName()).matches()
                    && variable.getTokens().asList().stream().noneMatch(token -> token.getText().contains(":"))) {
                var call = assignment.getKeywordCall().orElse(null);
                if(call == null || call.getArgumentList().size() != 1
                        || call.resolveStableCandidate(suite, call.getDefinitionToken().getText())
                                .filter(SetVariable.class::isInstance).isEmpty()) return null;
                String value = InvocationArguments.text(call.getArgumentList().get(0).getDefinition());
                if(unsafe(value) || ValueResolver.hasVariable(Token.fromString(value)) && !scalars.contains(key(value)))
                    return null;
                scalars.add(key(variable.getName()));
                child = Project.StaticEffect.READ_ONLY;
            } else if(step instanceof ControlBlock block && (block.getKind() == ControlBlock.Kind.IF
                    || block.getKind() == ControlBlock.Kind.ELSE_IF || block.getKind() == ControlBlock.Kind.ELSE)) {
                if(block.getKind() != ControlBlock.Kind.ELSE) {
                    if(block.getArgumentList().size() != 1) return null;
                    var guard = scalarNoneCheck.matcher(InvocationArguments.text(block.getArgumentList().get(0).getDefinition()));
                    if(!guard.matches() || !scalars.contains(key("${" + guard.group(1) + "}"))) return null;
                }
                // Each arm must be safe with the inputs that existed before the branch.
                child = staticEffectSteps(branchBodies(block).get(0), suite, new HashSet<>(scalars), active);
                for(Step alternative : block.getSteps()) {
                    if(!(alternative instanceof ControlBlock arm) || (arm.getKind() != ControlBlock.Kind.ELSE_IF
                            && arm.getKind() != ControlBlock.Kind.ELSE)) continue;
                    var alternativeEffect = staticEffectSteps(List.of(arm), suite, new HashSet<>(scalars), active);
                    if(alternativeEffect == null) return null;
                    if(child != null && alternativeEffect == Project.StaticEffect.OPAQUE_LIBRARY) child = alternativeEffect;
                }
            } else return null;
            if(child == null) return null;
            if(child == Project.StaticEffect.OPAQUE_LIBRARY) effect = child;
        }
        return effect;
    }

    private static Project.StaticEffect staticEffectCall(KeywordCall call, SourceFile suite, Set<String> parameters,
                                                          Set<UserKeyword> active) {
        Keyword target = call.resolveStableCandidate(suite, call.getDefinitionToken().getText()).orElse(null);
        if(target instanceof Evaluate) {
            String[] args = readArguments(call.getArgumentList(), List.of("expression", "modules", "namespace"));
            if(args == null || args[0] == null || args[1] != null || args[2] != null) return null;
            var read = scalarPythonRead.matcher(args[0]);
            if(!read.matches()) return null;
            String reference = read.group(1) == null ? read.group(2) : read.group(1);
            return parameters.contains(key("${" + reference.substring(1) + "}")) ? Project.StaticEffect.READ_ONLY : null;
        }
        for(Argument argument : call.getArgumentList()) {
            if(argument.getDefinition() instanceof KeywordCall) continue;
            String input = InvocationArguments.text(argument.getDefinition());
            if(unsafe(input) || ValueResolver.hasVariable(Token.fromString(input)) && !parameters.contains(key(input))) return null;
        }
        if(target instanceof UserKeyword child) return call.getArgumentList().size() == child.getArguments().size()
                ? staticHelperEffect(child, suite, active) : null;
        if(target instanceof RunKeyword || target instanceof RunKeywords || target instanceof RunKeywordAndIgnoreError
                || target instanceof RunKeywordAndReturnStatus || target instanceof RunKeywordAndContinueOnFailure) {
            var nested = nestedCalls(call);
            if(nested.isEmpty()) return null;
            var effect = Project.StaticEffect.READ_ONLY;
            for(KeywordCall inner : nested) {
                var child = staticEffectCall(inner, suite, parameters, active);
                if(child == null) return null;
                if(child == Project.StaticEffect.OPAQUE_LIBRARY) effect = child;
            }
            return effect;
        }
        if(target instanceof NoOperation || target instanceof Log || target instanceof LogToConsole
                || isLibraryKeyword(target, "OperatingSystem", "getenvironmentvariable")
                || isLibraryKeyword(target, "OperatingSystem", "listdirectory")
                || isLibraryKeyword(target, "OperatingSystem", "listfilesindirectory")
                || isLibraryKeyword(target, "OperatingSystem", "listdirectoriesindirectory"))
            return Project.StaticEffect.READ_ONLY;
        if(target instanceof SignatureKeyword signature && signature.getRuntimeLibraryImport() == null
                && !signature.getLibraryName().toLowerCase(Locale.ROOT).endsWith("builtin")
                && !signature.getLibraryName().toLowerCase(Locale.ROOT).endsWith("operatingsystem"))
            return Project.StaticEffect.OPAQUE_LIBRARY;
        return null;
    }

    private static boolean isScopeSetter(Keyword keyword) {
        return keyword instanceof SetLocalVariable || keyword instanceof SetTestVariable
                || keyword instanceof SetSuiteVariable || keyword instanceof SetGlobalVariable;
    }

    private static boolean usesChildScope(KeywordCall call) {
        List<Argument> arguments = call.getArgumentList();
        if(arguments.size() != 3) return false;
        String option = InvocationArguments.text(arguments.get(2).getDefinition());
        return option.startsWith("children=") && option.substring(9).equalsIgnoreCase("true");
    }

    private static boolean applyScopeWrite(KeywordCall call, State state, SourceFile source, boolean suiteSetup) {
        Keyword keyword = call.getKeyword().orElse(null);
        boolean local = keyword instanceof SetLocalVariable;
        boolean test = keyword instanceof SetTestVariable;
        boolean suite = keyword instanceof SetSuiteVariable;
        boolean global = keyword instanceof SetGlobalVariable;
        if(!local && !test && !suite && !global) return false;
        int count = call.getArgumentList().size();
        if(suite && usesChildScope(call)) count--;
        if(count < 1 || count > 2) return false;
        if(suiteSetup && (local || test)) return false;
        String raw = InvocationArguments.text(call.getArgumentList().get(0).getDefinition());
        if(raw.startsWith("${${")) {
            raw = reduceVariableNames(raw, state, source, new HashSet<>());
            if(raw == null) return false;
        }
        if(!raw.matches("(?:\\\\?\\$\\{[\\w -]+}|\\$[\\w -]+)")) return false;
        try {
            String name = key(ScopeVariableNames.create(Token.fromString(raw)).getName());
            // Unescaped names may themselves be resolved through a variable.
            if(raw.startsWith("${")) {
                String current = expand(raw, state, source, new HashSet<>());
                if(current == null && (state.unknownGlobals || state.containsKey(name) || definition(Token.fromString(raw), source, state) != null)
                        || current != null && current.matches("(?s)[@$&].*")) return false;
            }
            String arg = count == 1 ? name : InvocationArguments.text(call.getArgumentList().get(1).getDefinition());
            if(suite && arg.startsWith("children=")) return false;
            Object value = elementValue(arg, state, source);
            if(value == null) return false;
            state.overwrite(name);
            state.put(name, value);
            if(!local) {
                state.scopedValues.put(name, value);
                state.noteScopedWrite(name);
            }
            return true;
        } catch(lu.uni.serval.ikora.core.exception.MalformedVariableException invalid) {
            return false;
        }
    }

    private static List<Step> selectedBranch(ControlBlock root, State state, SourceFile source) {
        List<ControlBlock> branches = new ArrayList<>();
        branches.add(root);
        List<Step> body = new ArrayList<>();
        for(Step step : root.getSteps()) {
            if(step instanceof ControlBlock block && (block.getKind() == ControlBlock.Kind.ELSE_IF
                    || block.getKind() == ControlBlock.Kind.ELSE)) branches.add(block);
            else body.add(step);
        }
        for(ControlBlock branch : branches) {
            if(branch.getKind() == ControlBlock.Kind.ELSE) return branch.getSteps();
            if(branch.getArgumentList().size() != 1) return null;
            Boolean condition = constantCondition(InvocationArguments.text(branch.getArgumentList().get(0).getDefinition()),
                    state, source);
            if(condition == null) return null;
            if(condition) return branch == root ? body : branch.getSteps();
        }
        return List.of();
    }

    private static boolean advanceToContainingBranch(List<Step> body, SourceNode call, State state) {
        return body.stream().anyMatch(step -> contains(step, call)) && advanceToCall(body, call, state);
    }

    private static List<List<Step>> branchBodies(ControlBlock root) {
        List<List<Step>> bodies = new ArrayList<>();
        List<Step> first = new ArrayList<>();
        bodies.add(first);
        boolean hasElse = false;
        for(Step child : root.getSteps()) {
            if(child instanceof ControlBlock branch && (branch.getKind() == ControlBlock.Kind.ELSE
                    || branch.getKind() == ControlBlock.Kind.ELSE_IF)) {
                bodies.add(branch.getSteps());
                hasElse |= branch.getKind() == ControlBlock.Kind.ELSE;
            } else first.add(child);
        }
        if(!hasElse) bodies.add(List.of());
        return bodies;
    }

    private static boolean endsInFail(List<Step> body) {
        return !body.isEmpty() && body.get(body.size() - 1).getKeywordCall()
                .filter(call -> Set.of("fail", "builtin.fail").contains(ValueResolver.getGenericVariableName(call.getName())))
                .flatMap(KeywordCall::getKeyword).orElse(null) instanceof Fail;
    }

    private static boolean safeBranches(ControlBlock root, State state, SourceFile source) {
        if(!readOnlyCondition(root, state, source)) return false;
        for(Step step : root.getSteps())
            if(step instanceof ControlBlock branch && branch.getKind() == ControlBlock.Kind.ELSE_IF
                    && !readOnlyCondition(branch, state, source)) return false;
        return true;
    }

    private static boolean readOnlyCondition(ControlBlock block, State state, SourceFile source) {
        if(block.getArgumentList().size() != 1) return false;
        return readOnlyCondition(InvocationArguments.text(block.getArgumentList().get(0).getDefinition()), state, source);
    }

    private static boolean readOnlyCondition(String condition, State state, SourceFile source) {
        if(readOnlyPythonReference.matcher(condition).matches()) return true;
        if(readOnlyPythonComparison.matcher(condition).matches()) return true;
        String expanded = expand(condition, state, source, new HashSet<>());
        if(constantCondition(condition, state, source) != null) return true;
        if(expanded == null) return readOnlyRobotReference.matcher(condition).matches()
                || readOnlyRobotDisjunction.matcher(condition).matches()
                || readOnlyRobotComparison.matcher(condition).matches()
                || readOnlyRobotConjunction.matcher(condition).matches()
                || condition.matches(scalarReference + "\\s+and\\s+\\$" + pythonIdentifier
                        + "\\s+is\\s+not\\s+None\\s+and\\s+" + scalarReference + "\\s*!=\\s*&\\{EMPTY}");
        var membership = readOnlyPythonMembership.matcher(expanded);
        return membership.matches() && dictionary("${" + membership.group(1) + "}", state, source) != null;
    }

    private static boolean readOnlyEvaluate(KeywordCall call, State state, SourceFile source) {
        String[] args = readArguments(call.getArgumentList(), List.of("expression", "modules", "namespace"));
        if(args == null || args[0] == null || args[2] != null) return false;
        if(args[1] != null) return args[1].equals("random")
                && args[0].matches("random\\.randint\\(\\s*" + integerLiteral + "\\s*,\\s*" + integerLiteral + "\\s*\\)");
        // A Robot $var is a value reference, so substituting it cannot inject Python source.
        if(args[0].matches(pythonName + "(?:\\s+(?:not\\s+)?in\\s+\\[" + pythonString + "])?")) return true;
        if(args[0].matches(pythonName + "\\.(?:lower|upper|strip)\\(\\s*\\)")
                && expand("${" + args[0].substring(1, args[0].indexOf('.')) + "}", state, source, new HashSet<>()) != null) return true;
        if(args[0].matches("isinstance\\(\\s*" + pythonName + "\\s*,\\s*str\\s*\\)")) return true;
        if(dictionaryGet.matcher(args[0]).matches()) return true;
        if(args[0].matches(pythonString + "\\s+in\\s+" + pythonName + "\\s+and\\s+"
                + pythonString + "\\s+in\\s+" + pythonName)) return true;
        String expanded = expand(args[0], state, source, new HashSet<>());
        if(expanded == null && args[0].matches(scalarReference + "\\s*[+-]\\s*" + integerLiteral)) return true;
        if(expanded == null && args[0].matches(readOnlyComparison + "|" + scalarReference
                + "|list\\(" + scalarReference + "\\)")) return true;
        if(expanded != null && expanded.matches(pythonString + "\\s+(?:not\\s+)?in\\s+" + literalList)) return true;
        // These selectors only read the captured list and inspect its primitive text values.
        var selector = Pattern.compile("(?:\\[|next\\(\\()(?<item>" + pythonIdentifier + ")"
                + "(?:\\.split\\('=',\\s*1\\)\\[1])?\\s+for\\s+\\k<item>\\s+in\\s+\\$(?<array>" + pythonIdentifier + ")"
                + "\\[1:]\\s+if\\s+(?:not\\s+)?str\\(\\k<item>\\)\\.startswith\\(" + pythonString + "\\)(?:]|\\),\\s*None\\))")
                .matcher(args[0]);
        if(!selector.matches()) return false;
        List<Object> list = knownList("${" + selector.group("array") + "}", state, source);
        return list != null && list.stream().allMatch(String.class::isInstance);
    }

    private enum UnknownDate { TEXT }

    private static boolean isDateExpression(KeywordCall call) {
        String[] args = readArguments(call.getArgumentList(), List.of("expression", "modules", "namespace"));
        return args != null && "datetime.date.today().isoformat()".equals(args[0])
                && (args[1] == null || args[1].equals("datetime")) && args[2] == null;
    }

    private static final Pattern replaceComprehension = Pattern.compile(
            "\\{\\s*(?<k>" + pythonIdentifier + ")\\.replace\\(\\s*(?<token>" + pythonString + ")\\s*,\\s*(?<replacement>"
            + pythonString + ")\\s*\\)\\s*:\\s*(?<projection>.+?)\\s+for\\s+\\k<k>\\s*,\\s*(?<v>"
            + pythonIdentifier + ")\\s+in\\s+(?<source>" + dictionarySource + ")" + pythonItems);
    private static final Pattern replaceListComprehension = Pattern.compile(
            "\\{\\s*(?<k>" + pythonIdentifier + ")\\s*:\\s*\\[\\s*(?<item>" + pythonIdentifier
            + ")\\.replace\\(\\s*(?<token>" + pythonString + ")\\s*,\\s*(?<replacement>" + pythonString
            + ")\\s*\\)\\s+if\\s+isinstance\\(\\s*\\k<item>\\s*,\\s*str\\s*\\)\\s+else\\s+\\k<item>"
            + "\\s+for\\s+\\k<item>\\s+in\\s+(?<v>" + pythonIdentifier + ")\\s*]"
            + "\\s+for\\s+\\k<k>\\s*,\\s*\\k<v>\\s+in\\s+(?<source>" + dictionarySource + ")" + pythonItems);

    private static KnownDictionary replaceProjection(String expression, State state, SourceFile source) {
        var match = replaceComprehension.matcher(expression);
        boolean replaceKeys = match.matches();
        if(!replaceKeys) {
            match = replaceListComprehension.matcher(expression);
            if(!match.matches() || pythonKeywords.contains(match.group("item"))) return null;
        }
        if(!validPair(match.group("k"), match.group("v"))) return null;
        String token = unquote(match.group("token"));
        String argument = unquote(match.group("replacement"));
        String replacement = expand(argument, state, source, new HashSet<>());
        if(token.isEmpty() || unsafe(token) || ValueResolver.hasVariable(Token.fromString(token))) return null;
        // Date interpolation is Python-literal-safe even when its exact value is unknown.
        if(replacement == null && (!argument.matches("\\$\\{[^{}.]+}")
                || state.get(key(argument)) != UnknownDate.TEXT)) return null;
        if(replacement != null && (replacement.contains("'") || replacement.contains("\"")
                || replacement.contains("\\") || replacement.contains("\n") || replacement.contains("\r"))) return null;
        String value = match.group("v");
        boolean transformList = !replaceKeys || Pattern.compile("\\[(?<item>" + pythonIdentifier + ")\\.replace\\(\\s*"
                + Pattern.quote(match.group("token")) + ",\\s*" + Pattern.quote(match.group("replacement"))
                + "\\s*\\)\\s+if\\s+isinstance\\(\\k<item>,\\s*str\\)\\s+else\\s+\\k<item>\\s+for\\s+\\k<item>\\s+in\\s+"
                + Pattern.quote(value) + "\\]").matcher(match.group("projection")).matches();
        if(!transformList && !match.group("projection").equals(value)) return null;
        int[] remaining = {COMPREHENSION_LIMIT};
        Object table = comprehensionInput(match.group("source"), state, source, remaining);
        if(table instanceof KnownDictionary known) table = known.values;
        if(!(table instanceof Map<?, ?> map) || map.size() > COMPREHENSION_LIMIT) return null;
        Map<String, Object> result = new LinkedHashMap<>();
        for(var entry : map.entrySet()) {
            if(!(entry.getKey() instanceof String name)) return null;
            if(replaceKeys && replacement == null && name.contains(token)) return null;
            Object item = entry.getValue();
            if(transformList) {
                if(!(item instanceof List<?> list) || (remaining[0] -= list.size()) < 0) return null;
                List<Object> copy = new ArrayList<>();
                List<?> updated = state.globalLists.get(list);
                for(Object part : updated == null ? list : updated)
                    copy.add(part instanceof String text && text.contains(token)
                            ? replacement == null ? null : text.replace(token, replacement) : part);
                item = copy;
            }
            result.put(!replaceKeys || replacement == null ? name : name.replace(token, replacement), item);
        }
        return KnownDictionary.fresh(result);
    }

    public static Optional<List<KeywordCall>> knownConditionalWrapperCalls(KeywordCall call, boolean unless) {
        return knownConditionalWrapperCalls(call, unless, before(call));
    }

    private static Optional<List<KeywordCall>> knownConditionalWrapperCalls(KeywordCall call, boolean unless, State state) {
        Boolean condition = null;
        for(Argument argument : call.getArgumentList()) {
            if(argument.getType() instanceof lu.uni.serval.ikora.core.types.ConditionType) {
                condition = constantCondition(InvocationArguments.text(argument.getDefinition()), state, call.getSourceFile());
                if(condition == null) return Optional.empty();
                if(unless) condition = !condition;
            } else if(argument.getDefinition() instanceof KeywordCall nested) {
                if(Boolean.TRUE.equals(condition)) return Optional.of(List.of(nested));
            } else if(argument.getName().equals("ELSE")) condition = true;
        }
        return Optional.of(List.of());
    }

    public static Optional<List<Step>> knownIfBranch(ControlBlock block) {
        return Optional.ofNullable(selectedBranch(block, before(block), block.getSourceFile()));
    }

    public static Boolean knownFirstCondition(KeywordCall call) {
        return call.getArgumentList().isEmpty() ? null : constantCondition(
                InvocationArguments.text(call.getArgumentList().get(0).getDefinition()), before(call), call.getSourceFile());
    }

    public static Boolean knownWhileCondition(ControlBlock block) {
        return whileCondition(block, before(block), block.getSourceFile());
    }

    private static Object evaluateKnown(KeywordCall call, State state, SourceFile source) {
        String[] input = readArguments(call.getArgumentList(), List.of("expression", "modules", "namespace"), true);
        if(input == null || input[0] == null || input[2] != null) return null;
        String expression = input[0];
        if(expression.length() > COMPREHENSION_LIMIT) return null;
        if(input[1] == null || input[1].equals("json")) {
            var json = literalJson.matcher(expression);
            if(json.matches() && !ValueResolver.hasVariable(Token.fromString(json.group(1)))) {
                try {
                    Object value = jsonValue.readValue(json.group(1));
                    return projectPythonValue(value, json, state, source);
                } catch(IOException invalidJson) { return null; }
            }
        }
        if(input[1] == null || LiteralExpressions.MODULES.contains(input[1])) {
            Object literal = evaluateLiteral(expression, state, source, input[1]);
            if(literal != null) return literal instanceof Map<?, ?> map ? KnownDictionary.fresh(map) : literal;
        }
        if((input[1] == null || input[1].equals("pathlib")) && expression.endsWith(".read_text()")) {
            String expanded = expand(expression, state, source, new HashSet<>());
            if(expanded == null) return null;
            var read = literalPathRead.matcher(expanded);
            if(read.matches()) {
                String first = read.group(1);
                String path = first.startsWith("r'''") ? first.substring(4, first.length() - 3) : unquote(first);
                if(first.startsWith("r'''") && path.endsWith("\\")) return null;
                String second = read.group(2);
                if(second != null) {
                    try { path = Path.of(path).resolve(unquote(second)).toString(); }
                    catch(InvalidPathException invalid) { return null; }
                }
                String text = readSnapshotText(locateSnapshotInput(path, state, source, false, StandardCharsets.US_ASCII));
                return text == null ? null : text.replace('\r', '\n');
            }
        }
        if(jsonLoads.matcher(expression).matches()) return parseJsonInput(call, true, state, source);
        if(input[1] != null) return input[1].equals("datetime") && expression.length() <= COMPREHENSION_LIMIT
                ? replaceProjection(expression, state, source) : null;
        if(expression.startsWith("{")) {
            KnownDictionary map = dictionaryComprehension(expression, state, source);
            return map == null && expression.length() <= COMPREHENSION_LIMIT ? replaceProjection(expression, state, source) : map;
        }
        if(expression.matches("\\[\\s*(?:" + pythonString + "(?:\\s*,\\s*" + pythonString + ")*\\s*,?)?\\s*]")) {
            List<Object> list = new ArrayList<>();
            var items = Pattern.compile(pythonString).matcher(expression);
            while(items.find()) {
                if(list.size() >= InvocationArguments.LIST_LIMIT || ValueResolver.hasVariable(Token.fromString(items.group()))) return null;
                list.add(unquote(items.group()));
            }
            return list;
        }
        var type = Pattern.compile("isinstance\\(\\s*" + pythonName + "\\s*,\\s*str\\s*\\)").matcher(expression);
        if(type.matches()) {
            String name = "${" + type.group(1) + "}";
            Object value = state.get(key(name));
            if(value != null) return value instanceof String || value == UnknownDate.TEXT;
            String known = expand(name, state, source, new HashSet<>());
            if(known != null) return true;
            if(collectionValue(name, state, source) != null) return false;
        }
        var copiedList = listComprehension.matcher(expression);
        if(copiedList.matches() && !pythonKeywords.contains(copiedList.group(1))) {
            List<Object> list = knownList("${" + copiedList.group(2) + "}", state, source);
            return list == null ? null : new ArrayList<>(list);
        }
        var filtered = filteredList.matcher(expression);
        if(filtered.matches() && !pythonKeywords.contains(filtered.group("row"))) {
            String literal = filtered.group("value");
            Object value = literal.matches(integerLiteral) ? Long.valueOf(literal)
                    : expandQuoted(literal, state, source, new HashSet<>());
            List<Object> rows = knownList("${" + filtered.group("source") + "}", state, source);
            if(rows == null || value == null) return null;
            int column = Integer.parseInt(filtered.group("column"));
            List<Object> selected = new ArrayList<>();
            for(Object row : rows) {
                if(!(row instanceof List<?> original)) return null;
                List<?> cells = state.globalLists.containsKey(row) ? state.globalLists.get(row) : original;
                if(column >= cells.size() || cells.get(column) == null) return null;
                Object cell = cells.get(column);
                if(cell == UnknownDate.TEXT || cell instanceof KeywordChoices) return null;
                Boolean matches = pythonLiteralEquals(value, cell);
                if(matches == null) return null;
                if(matches == filtered.group("op").equals("==")) selected.add(row);
            }
            return selected;
        }
        var split = pythonSplit.matcher(expression);
        if(split.matches()) {
            String text = expand("${" + split.group(1) + "}", state, source, new HashSet<>());
            String separator = split.group(2) == null ? null
                    : expand(unquote(split.group(2)), state, source, new HashSet<>());
            if(text == null || split.group(2) != null && separator == null) return null;
            long max = split.group(3) == null ? -1 : Long.parseLong(split.group(3));
            return projectPythonValue(splitText(text, separator, (int) Math.max(-1, Math.min(Integer.MAX_VALUE, max))), split, state, source);
        }
        var projection = pythonProjection.matcher(expression);
        if(projection.matches()) return projectPythonValue(
                collectionValue("${" + projection.group(1) + "}", state, source), projection, state, source);
        var textMethod = pythonTextMethod.matcher(expression);
        if(textMethod.matches()) {
            String text = expand("${" + textMethod.group(1) + "}", state, source, new HashSet<>());
            if(text == null || text.chars().anyMatch(ch -> ch >= 128)) return null;
            return switch(textMethod.group(2)) {
                case "title" -> LiteralExpressions.title(text);
                case "upper" -> text.toUpperCase(Locale.ROOT);
                case "lower" -> text.toLowerCase(Locale.ROOT);
                default -> text.strip();
            };
        }
        var firstItem = Pattern.compile("next\\(\\s*iter\\(\\s*" + pythonName + "\\s*\\)\\s*\\)").matcher(expression);
        if(firstItem.matches()) {
            List<Object> list = knownList("${" + firstItem.group(1) + "}", state, source);
            return list == null || list.isEmpty() ? null : list.get(0);
        }
        if(expression.matches(pythonString)) return unquote(expression);
        var comparison = variableComparison.matcher(expression);
        if(comparison.matches()) {
            String value = expand("${" + comparison.group(1) + "}", state, source, new HashSet<>());
            return value == null ? null : value.equals(unquote(comparison.group(3))) == comparison.group(2).equals("==");
        }
        if(expression.equals("True") || expression.equals("False")) return Boolean.valueOf(expression);
        var get = dictionaryGet.matcher(expression);
        if(get.matches()) {
            KnownDictionary map = dictionary("${" + get.group(1) + "}", state, source);
            if(map == null) return null;
            String field = unquote(get.group(2));
            Object value = map.values.get(field);
            if(value == null && !map.values.containsKey(field)) {
                if(mayContainDictionaryKey(map, field)) return null;
                String fallback = get.group(3);
                if(fallback == null || fallback.equals("None")) return NoneValue.INSTANCE;
                if(fallback.startsWith("{")) return KnownDictionary.fresh(new LinkedHashMap<>());
                if(fallback.startsWith("[")) return new ArrayList<>();
                if(fallback.equals("True") || fallback.equals("False")) return Boolean.valueOf(fallback);
                return unquote(fallback);
            }
            if(value instanceof String || value instanceof Boolean || value instanceof Number) return value;
            if(value == null && map.identity instanceof Map<?, ?> && !state.dictionaryWrites.containsKey(map.identity))
                return NoneValue.INSTANCE;
            return collectionBinding(value, state);
        }
        var slice = listSlice.matcher(expression);
        if(slice.matches()) {
            List<Object> list = knownList("${" + slice.group(1) + "}", state, source);
            int start = slice.group(2).isEmpty() ? 0 : Integer.parseInt(slice.group(2));
            return list == null ? null : new ArrayList<>(list.subList(Math.min(start, list.size()), list.size()));
        }
        var addition = stringAddition.matcher(expression);
        if(addition.matches()) {
            String prefix = addition.group(2) == null ? unquote(addition.group(1))
                    : expand("${" + addition.group(2) + "}", state, source, new HashSet<>());
            return prefix == null ? null : prefix + unquote(addition.group(3));
        }
        var ternary = stringTernary.matcher(expression);
        if(ternary.matches()) {
            Boolean condition = constantCondition(ternary.group(2), state, source);
            return condition == null ? null : unquote(ternary.group(condition ? 1 : 3));
        }
        String expanded = expand(expression, state, source, new HashSet<>());
        if(expanded == null) return null;
        var arithmetic = integerArithmetic.matcher(expanded);
        if(!arithmetic.matches()) return null;
        long left = Long.parseLong(arithmetic.group(1)), right = Long.parseLong(arithmetic.group(3));
        return arithmetic.group(2).equals("+") ? left + right : left - right;
    }

    private static Object evaluateLiteral(String expression, State state, SourceFile source) {
        return evaluateLiteral(expression, state, source, null);
    }

    private static Object evaluateLiteral(String expression, State state, SourceFile source, String module) {
        return LiteralExpressions.evaluate(expression, name -> {
            String reference = "${" + name + "}";
            Object binding = state.get(key(reference));
            if(binding instanceof String || binding instanceof Boolean || binding instanceof Long || binding instanceof ModeledText.Bytes
                    || binding instanceof Byte || binding instanceof Short || binding instanceof Integer) return binding;
            Object collection = collectionValue(reference, state, source);
            if(collection instanceof KnownDictionary dictionary) return dictionary.values;
            if(collection instanceof List<?>) return collection;
            return expand(reference, state, source, new HashSet<>());
        }, module);
    }

    private enum NoneValue { INSTANCE }

    private static KnownDictionary dictionaryComprehension(String expression, State state, SourceFile source) {
        if(expression.length() > COMPREHENSION_LIMIT) return null;
        var copy = copyComprehension.matcher(expression);
        var merge = mergeComprehension.matcher(expression);
        List<Object> tables = new ArrayList<>();
        int[] remaining = { COMPREHENSION_LIMIT };
        if(expression.endsWith("}") && expression.substring(1).stripLeading().startsWith("**")) {
            String entries = expression.substring(1, expression.length() - 1).strip().replaceFirst(",\\s*$", "");
            for(String item : entries.split(",", -1)) {
                String member = item.strip();
                if(!member.startsWith("**")) return null;
                tables.add(comprehensionInput(member.substring(2).strip(), state, source, remaining));
            }
        } else if(copy.matches() && validPair(copy.group("key"), copy.group("value"))) {
            tables.add(comprehensionInput(copy.group("source"), state, source, remaining));
        } else if(merge.matches() && validPair(merge.group("key"), merge.group("value"))
                && !pythonKeywords.contains(merge.group("table"))) {
            String inputs = merge.group("sources").strip();
            if(mappingReference.matcher(inputs).matches()) {
                if(!(comprehensionInput(inputs, state, source, remaining) instanceof List<?> list)) return null;
                tables.addAll(list);
            } else {
                if(!(inputs.startsWith("[") && inputs.endsWith("]"))
                        && !(inputs.startsWith("(") && inputs.endsWith(")") && inputs.contains(","))) return null;
                String members = inputs.substring(1, inputs.length() - 1).strip().replaceFirst(",\\s*$", "");
                for(String reference : members.split(",", -1))
                    tables.add(comprehensionInput(reference.strip(), state, source, remaining));
            }
        } else return null;

        Map<String, Object> result = new LinkedHashMap<>();
        for(Object table : tables) {
            if(table instanceof KnownDictionary known) table = known.values;
            else if(table instanceof Map<?, ?> map) table = state.dictionaryWrites.getOrDefault(map, map);
            if(!(table instanceof Map<?, ?> map) || (remaining[0] -= map.size()) < 0) return null;
            for(var entry : map.entrySet()) {
                if(!(entry.getKey() instanceof String key)) return null;
                result.put(key, entry.getValue());
            }
        }
        return KnownDictionary.fresh(result);
    }

    private static boolean validPair(String key, String value) {
        return !key.equals(value) && !pythonKeywords.contains(key) && !pythonKeywords.contains(value);
    }

    private static Object comprehensionInput(String reference, State state, SourceFile source, int[] remaining) {
        if(reference.startsWith("{")) return dictionaryComprehension(reference, state, source);
        if(!mappingReference.matcher(reference).matches()) return null;
        boolean interpolate = reference.startsWith("${");
        Object value = collectionValue(interpolate ? reference : "${" + reference.substring(1) + "}", state, source);
        // Robot's ${name} substitutes a Python literal. $name preserves the original objects.
        return interpolate ? copyLiteral(value, state, remaining, 0) : value;
    }

    private static Object copyLiteral(Object value, State state, int[] remaining, int depth) {
        if(--remaining[0] < 0 || depth > 16) return null;
        if(value instanceof String || value instanceof Boolean || value instanceof Integer || value instanceof Long) return value;
        if(value instanceof KnownDictionary map) value = map.values;
        if(value instanceof Map<?, ?> map) {
            Map<String, Object> copy = new LinkedHashMap<>();
            for(var entry : state.dictionaryWrites.getOrDefault(map, map).entrySet()) {
                if(!(entry.getKey() instanceof String key)) return null;
                Object item = copyLiteral(entry.getValue(), state, remaining, depth + 1);
                if(item == null) return null;
                copy.put(key, item);
            }
            return copy;
        }
        if(value instanceof List<?> list) {
            List<Object> copy = new ArrayList<>();
            List<?> updated = state.globalLists.get(list);
            for(Object entry : updated == null ? list : updated) {
                Object item = copyLiteral(entry, state, remaining, depth + 1);
                if(item == null) return null;
                copy.add(item);
            }
            return copy;
        }
        return null;
    }

    private static Object projectPythonValue(Object value, java.util.regex.Matcher expression, State state, SourceFile source) {
        var items = pythonItemPattern.matcher(expression.group("items"));
        while(items.find()) {
            String item = items.group(1);
            if(item.matches(integerLiteral)) {
                if(!(value instanceof List<?>)) return null;
            } else {
                if(!(value instanceof KnownDictionary || value instanceof Map<?, ?>)) return null;
                item = expandQuoted(item, state, source, new HashSet<>());
                if(item == null) return null;
            }
            value = collectionItem(value, item, state);
        }
        if(expression.group("from") == null)
            return value instanceof String || value instanceof Number || value instanceof Boolean ? value : collectionBinding(value, state);
        if(!(value instanceof String text)) return null;
        String from = expandQuoted(expression.group("from"), state, source, new HashSet<>());
        String to = expandQuoted(expression.group("to"), state, source, new HashSet<>());
        if(from == null || to == null || from.isEmpty() && text.codePointCount(0, text.length()) != text.length()) return null;
        return text.replace(from, to);
    }

    private static Boolean pythonLiteralEquals(Object literal, Object value) {
        if(literal instanceof Long number) {
            if(value instanceof Boolean flag) return number == (flag ? 1 : 0);
            if(value instanceof Integer || value instanceof Long) return number.longValue() == ((Number) value).longValue();
            if(value instanceof Number) return null;
        }
        return literal.equals(value);
    }

    private static String unquote(String value) { return value.substring(1, value.length() - 1); }

    private static List<String> dictionaryKeys(KeywordCall call, State state, SourceFile source) {
        String[] input = readArguments(call.getArgumentList(), List.of("dictionary", "sort_keys"));
        if(input == null || input[0] == null) return null;
        KnownDictionary map = dictionary(input[0], state, source);
        Boolean sort = input[1] == null ? Boolean.TRUE : constantCondition(input[1], state, source);
        if(map == null || sort == null || map.values.size() > InvocationArguments.LIST_LIMIT) return null;
        List<String> keys = new ArrayList<>();
        for(Object key : map.values.keySet()) {
            if(!(key instanceof String text)) return null;
            keys.add(text);
        }
        if(sort) keys.sort(StaticScalarValues::compareDictionaryKeys);
        return keys;
    }

    private static int compareDictionaryKeys(String left, String right) {
        // Python orders strings by code point, including supplementary characters.
        for(int offset = 0; offset < left.length() && offset < right.length();) {
            int a = left.codePointAt(offset), b = right.codePointAt(offset);
            if(a != b) return Integer.compare(a, b);
            offset += Character.charCount(a);
        }
        return Integer.compare(left.length(), right.length());
    }

    private static boolean preservesVariables(KeywordCall call, Set<UserKeyword> visited, State effects) {
        if(call.getTokens().asList().stream().anyMatch(t -> t.getText().contains("${{"))) return false;
        Keyword keyword = call.getKeyword().orElse(null);
        if(keyword instanceof Catenate || keyword instanceof SetVariable || keyword instanceof Log || keyword instanceof Fail
                || keyword instanceof LogMany || keyword instanceof LogToConsole || keyword instanceof LogVariables || keyword instanceof NoOperation
                || keyword instanceof Comment || keyword instanceof GetTime || keyword instanceof ShouldBeEqual
                || keyword instanceof GetLength || keyword instanceof Sleep || keyword instanceof ConvertToInteger
                || keyword instanceof ShouldContain) return true;
        if(keyword instanceof Evaluate && SuiteAnalysisContext.current() != null) {
            if(isDateExpression(call)) return true;
            Set<KeywordCall> pending = computing.get();
            if(!pending.add(call)) return false;
            try {
                State state = before(call);
                return evaluateKnown(call, state, call.getSourceFile()) != null
                        || readOnlyEvaluate(call, state, call.getSourceFile());
            }
            finally { pending.remove(call); if(pending.isEmpty()) computing.remove(); }
        }
        if(keyword instanceof GetVariableValue) return true;
        if(keyword instanceof CreateDictionary || keyword instanceof CreateList || isDictionaryGetter(keyword)
                || isCollectionsKeyword(keyword, "getfromlist") || isCollectionsKeyword(keyword, "getdictionarykeys")
                || isCollectionsKeyword(keyword, "getdictionaryvalues") || isCollectionsKeyword(keyword, "getdictionaryitems")
                || isCollectionsKeyword(keyword, "getmatches") || isCollectionsKeyword(keyword, "removeduplicates")
                || isCollectionsKeyword(keyword, "copylist") || isCollectionsKeyword(keyword, "copydictionary"))
            return call.getTokens().asList().stream().flatMap(t -> ValueResolver.findVariables(t).stream())
                    .allMatch(t -> t.getText().matches("\\$\\{[\\w -]+}"));
        if(isLibraryKeyword(keyword, "String", "replacestring")) return true;
        if(isVariablePreservingWrapper(keyword)) {
            if(keyword instanceof RunKeywordIf || keyword instanceof RunKeywordUnless) {
                Set<KeywordCall> pending = computing.get();
                if(!pending.add(call)) return false;
                try {
                    var selected = knownConditionalWrapperCalls(call, keyword instanceof RunKeywordUnless);
                    return selected.isPresent() && selected.get().stream().allMatch(child -> preservesVariables(child, visited, effects));
                } finally { pending.remove(call); if(pending.isEmpty()) computing.remove(); }
            }
            List<KeywordCall> nested = nestedCalls(call);
            return !nested.isEmpty() && nested.stream().allMatch(child -> preservesVariables(child, visited, effects));
        }
        if(keyword == null) return !ValueResolver.hasVariable(call.getDefinitionToken());
        if(keyword instanceof LibraryKeywordInfo library) {
            if(isLibraryKeyword(library, "OperatingSystem", "fileshouldexist")
                    || isLibraryKeyword(library, "OperatingSystem", "fileshouldnotexist")
                    || isLibraryKeyword(library, "OperatingSystem", "directoryshouldexist")
                    || isLibraryKeyword(library, "OperatingSystem", "directoryshouldnotexist")) return true;
            if(!isLibraryKeyword(library, "OperatingSystem", "getenvironmentvariable")) effects.filesMayHaveChanged = true;
            return opaqueLibraryPreservesVariables(call, library);
        }
        if(!(keyword instanceof UserKeyword) || visited.size() >= SuiteAnalysisContext.MAX_INVOCATION_DEPTH || !visited.add((UserKeyword) keyword)) return false;
        UserKeyword user = (UserKeyword) keyword;
        try(SuiteAnalysisContext context = SuiteAnalysisContext.forCall(call, user)) {
            var frame = SuiteAnalysisContext.snapshot();
            Boolean cached = frame == null ? null : frame.preservedFilesEffect();
            var proofKey = cached == null && frame != null ? frame.preservationProof(visited) : null;
            if(proofKey != null) {
                cached = frame.preservedFilesEffect(proofKey);
                if(cached != null) frame.rememberPreservedVariables(cached);
            }
            if(cached != null) {
                effects.filesMayHaveChanged |= cached;
                return true;
            }
            State proof = new State();
            boolean preserves = user.getSetup().flatMap(TestProcessing::getCall).filter(c -> !preservesVariables(c, visited, proof)).isEmpty()
                    && user.getTearDown().flatMap(TestProcessing::getCall).filter(c -> !preservesVariables(c, visited, proof)).isEmpty()
                    && preservesBody(user.getSteps(), visited, proof);
            effects.filesMayHaveChanged |= proof.filesMayHaveChanged;
            if(preserves && frame != null && !SuiteAnalysisContext.analysisBudgetExhausted())
                frame.rememberPreservedVariables(proofKey, proof.filesMayHaveChanged);
            return preserves;
        } finally { visited.remove(user); }
    }

    private static boolean opaqueLibraryPreservesVariables(KeywordCall call, LibraryKeywordInfo library) {
        // Ordinary library calls have no modeled Robot scope writes. A passed container may
        // be mutated in place, so retain the existing conservative behavior in that case.
        if(isLibraryKeyword(library, "OperatingSystem", "getenvironmentvariable")) return true;
        if(library.getLibraryName().toLowerCase(Locale.ROOT).endsWith("operatingsystem"))
            return isLibraryKeyword(library, "OperatingSystem", "removefile");
        if(library.getLibraryName().toLowerCase(Locale.ROOT).endsWith("builtin")) return false;
        for(Argument argument : call.getArgumentList()) {
            String value = InvocationArguments.text(argument.getDefinition());
            if(unsafe(value)) return false;
            int equal = value.indexOf('=');
            if(equal >= 0) value = value.substring(equal + 1);
            Object input = expandCollection(call, value);
            if(input instanceof List<?> || input instanceof KnownDictionary || input instanceof ModeledXml) return false;
        }
        return true;
    }

    private static boolean preservesBody(List<Step> body, Set<UserKeyword> visited, State effects) {
        for(Step step : body) {
            if(!SuiteAnalysisContext.chargeAnalysis(1, step, SCOPE_EFFECT_CHECK)) return false;
            if(step.getTokens().asList().stream().anyMatch(t -> t.getText().contains("${{"))) return false;
            if(step instanceof Assignment assignment && itemAssignment(assignment) != null) return false;
            if(step instanceof ControlBlock block) {
                if(Set.of(ControlBlock.Kind.RETURN, ControlBlock.Kind.CONTINUE, ControlBlock.Kind.BREAK)
                        .contains(block.getKind())) return true;
                if(block.getKind() == ControlBlock.Kind.WHILE && SuiteAnalysisContext.snapshot() != null) {
                    var frames = whileIterations(block);
                    if(frames.isEmpty()) return false;
                    for(var frame : frames.get()) try(var iteration = SuiteAnalysisContext.restore(frame)) {
                        if(!preservesBody(block.getSteps(), visited, effects)) return false;
                    }
                    continue;
                }
                if(block.getKind() == ControlBlock.Kind.IF) {
                    State state = before(block);
                    List<Step> selected = selectedBranch(block, state, block.getSourceFile());
                    if(selected != null ? !preservesBody(selected, visited, effects)
                            : !safeBranches(block, state, block.getSourceFile())
                            || branchBodies(block).stream().anyMatch(branch -> !preservesBody(branch, visited, effects))) return false;
                    continue;
                }
                if(switch(block.getKind()) {
                    case TRY, EXCEPT, ELSE, FINALLY, GROUP -> true;
                    default -> false;
                }) {
                    if(!preservesBody(block.getSteps(), visited, effects)) return false;
                    continue;
                }
            }
            if(isLocalScalarDeclaration(step)) continue;
            if(step instanceof ForLoop || step instanceof ControlBlock block && block.getKind() == ControlBlock.Kind.FOR) {
                var frames = loopIterations(step);
                if(frames.isEmpty()) return false;
                for(var frame : frames.get()) try(var iteration = SuiteAnalysisContext.restore(frame)) {
                    if(!preservesBody(step.getSteps(), visited, effects)) return false;
                }
                continue;
            }
            if(!step.getKeywordCall().map(c -> preservesLocalDictionaryWrite(c) || preservesVariables(c, visited, effects)).orElse(false))
                return false;
        }
        return true;
    }

    private static boolean preservesLocalDictionaryWrite(KeywordCall call) {
        if(!isCollectionsKeyword(call.getKeyword().orElse(null), "settodictionary") || call.getArgumentList().isEmpty()) return false;
        String target = InvocationArguments.text(call.getArgumentList().get(0).getDefinition());
        State state = before(call);
        KnownDictionary map = dictionary(target, state, call.getSourceFile());
        return map != null && state.localDictionaries.contains(map.identity) || isKeywordArguments(target, call);
    }

    private static boolean isKeywordArguments(String target, SourceNode call) {
        return target.matches(scalarReference) && Ast.getParentByType(call, UserKeyword.class)
                .map(user -> user.getArguments().stream().map(a -> a.getDefinitionToken().getText())
                        .anyMatch(name -> name.startsWith("&{") && key(name).equals(key(target)))
                        && user.getSteps().stream().flatMap(ControlBlock::descendants).noneMatch(step ->
                                step instanceof Assignment assignment && assignment.getLeftHandOperand().stream()
                                        .anyMatch(variable -> key(variable.getName()).equals(key(target)))))
                .orElse(false);
    }

    private static List<KeywordCall> nestedCalls(KeywordCall call) {
        List<KeywordCall> nested = new ArrayList<>();
        Deque<SourceNode> pending = new ArrayDeque<>();
        for(Argument argument : call.getArgumentList()) pending.add(argument.getDefinition());
        while(!pending.isEmpty()) {
            SourceNode node = pending.removeFirst();
            if(node instanceof KeywordCall) nested.add((KeywordCall) node);
            else pending.addAll(node.getAstChildren());
        }
        return nested;
    }

    private static Object callResult(KeywordCall call, State state, SourceFile source) {
        Keyword keyword = call.getKeyword().orElse(null);
        if(keyword instanceof SignatureKeyword signature && call.getArgumentList().isEmpty()) {
            if(signature.getLiteralReturn() instanceof Map<?, ?> map) return KnownDictionary.fresh(map);
            if(signature.getLiteralReturn() instanceof List<?> list) return new ArrayList<>(list);
            if(signature.getLiteralReturn() != null) return signature.getLiteralReturn();
            if(signature.getImportLiteralReturn() != null) return new ImportLiteral(signature.getImportLiteralReturn());
        }
        if(additionalReadKeyword(keyword)) return additionalReadResult(call, keyword, state, source);
        if(isDictionaryGetter(keyword)) {
            Object found = lookupDictionary(call.getArgumentList(), state, source);
            return found instanceof String || found instanceof DictionaryOptions ? found : collectionBinding(found, state);
        }
        if(isCollectionsKeyword(keyword, "getfromlist")) return lookupList(call.getArgumentList(), state, source);
        if(keyword instanceof GetVariableValue) return getVariableValue(call.getArgumentList(), state, source);
        if(isCollectionsKeyword(keyword, "copylist")) return copyContainer(call, "list_", state, source);
        if(isCollectionsKeyword(keyword, "copydictionary")) return copyContainer(call, "dictionary", state, source);
        if(keyword instanceof CreateDictionary) return KnownDictionary.fresh(createDictionary(call.getArgumentList(), state, source, true, true));
        if(keyword instanceof CreateList) return listParts(call.getArgumentList(), state, source, true);
        if(keyword instanceof Evaluate) return evaluateKnown(call, state, source);
        if(isLibraryKeyword(keyword, "String", "splitstring") || isLibraryKeyword(keyword, "String", "splitstringfromright"))
            return splitString(call.getArgumentList(), state, source, isLibraryKeyword(keyword, "String", "splitstringfromright"));
        if(isLibraryKeyword(keyword, "String", "replacestring")) {
            String[] input = readArguments(call.getArgumentList(), List.of("string", "search_for", "replace_with"));
            if(input == null || Arrays.asList(input).contains(null)) return null;
            String text = expand(input[0], state, source, new HashSet<>());
            String search = expand(input[1], state, source, new HashSet<>());
            if(text == null || search == null || search.isEmpty()) return null;
            String replacement = expand(input[2], state, source, new HashSet<>());
            if(replacement == null && !input[2].matches("\\$\\{[^{}.]+}")) return null;
            if(!text.contains(search)) return text;
            return replacement == null ? null : text.replace(search, replacement);
        }
        if(keyword instanceof SetVariableIf) return conditionalValue(call.getArgumentList(), state, source);
        if(keyword instanceof UserKeyword) return returnedValue(call, (UserKeyword) keyword);
        if(keyword instanceof RunKeywordAndIgnoreError || keyword instanceof RunKeywordAndReturnStatus)
            return knownStatusResult(call, keyword instanceof RunKeywordAndReturnStatus, state, source);
        if(keyword instanceof RunKeywordAndExpectError) return expectedErrorResult(call, state, source);
        if(keyword instanceof RunKeywordAndContinueOnFailure || keyword instanceof WaitUntilKeywordSucceeds) {
            if(keyword instanceof WaitUntilKeywordSucceeds && !validRetry(call, state, source)) return null;
            KeywordCall child = singleNestedCall(call);
            return child == null ? null : knownSuccessResult(child, state, source);
        }
        if(keyword instanceof RunKeyword || keyword instanceof RunKeywordIf || keyword instanceof RunKeywordUnless) {
            List<KeywordCall> nested = keyword instanceof RunKeyword ? nestedCalls(call)
                    : knownConditionalWrapperCalls(call, keyword instanceof RunKeywordUnless, state).orElse(List.of());
            return nested.size() == 1 ? callResult(nested.get(0), state, source) : null;
        }
        if(keyword instanceof SetVariable) {
            var arguments = call.getArgumentList();
            if(arguments.size() != 1) return listParts(arguments, state, source, true);
            String raw = InvocationArguments.text(arguments.get(0).getDefinition()).replace("\\=", "=");
            Object value = elementValue(raw, state, source);
            if(value != null) return value;
            String number = numericIndex(raw, state, source);
            return number == null ? null : Long.valueOf(number);
        }
        if(!(keyword instanceof Catenate)) return null;
        List<Object> values = listParts(call.getArgumentList(), state, source, false, true);
        if(values == null) return null;
        List<String> parts = new ArrayList<>(values.size());
        for(Object value : values) {
            if(value instanceof String text) parts.add(text);
            else if(value instanceof Long || value instanceof Integer || value instanceof Short || value instanceof Byte)
                parts.add(value.toString());
            else if(value instanceof Boolean flag) parts.add(flag ? "True" : "False");
            else return null;
        }
        if(!parts.isEmpty() && parts.get(0).startsWith("SEPARATOR="))
            return String.join(parts.get(0).substring(10), parts.subList(1, parts.size()));
        return String.join(" ", parts);
    }

    private static boolean additionalReadKeyword(Keyword keyword) {
        return keyword instanceof ConvertToString || keyword instanceof ConvertToInteger
                || keyword instanceof ReplaceVariables || keyword instanceof CallMethod || keyword instanceof GetCount
                || isLibraryKeyword(keyword, "OperatingSystem", "getenvironmentvariable")
                || isLibraryKeyword(keyword, "OperatingSystem", "joinpath") || isLibraryKeyword(keyword, "OperatingSystem", "normalizepath")
                || isLibraryKeyword(keyword, "String", "fetchfromleft") || isLibraryKeyword(keyword, "String", "fetchfromright")
                || isCollectionsKeyword(keyword, "getdictionaryvalues") || isCollectionsKeyword(keyword, "getdictionaryitems")
                || isCollectionsKeyword(keyword, "getslicefromlist")
                || isCollectionsKeyword(keyword, "combinelists") || isCollectionsKeyword(keyword, "getcount")
                || isCollectionsKeyword(keyword, "getindexfromlist")
                || isCollectionsKeyword(keyword, "countvaluesinlist")
                || isCollectionsKeyword(keyword, "popfromdictionary")
                || isLibraryKeyword(keyword, "XML", "parsexml") || isLibraryKeyword(keyword, "XML", "getelementattribute")
                || isLibraryKeyword(keyword, "XML", "getelementtext") || isLibraryKeyword(keyword, "XML", "getelement")
                || isLibraryKeyword(keyword, "DateTime", "addtimetodate") || isLibraryKeyword(keyword, "DateTime", "subtracttimefromdate")
                || isLibraryKeyword(keyword, "Process", "runprocess")
                || isLibraryKeyword(keyword, "DateTime", "convertdate")
                || isLibraryKeyword(keyword, "String", "converttouppercase") || isLibraryKeyword(keyword, "String", "converttolowercase")
                || isLibraryKeyword(keyword, "String", "converttotitlecase") || isLibraryKeyword(keyword, "String", "stripstring")
                || isLibraryKeyword(keyword, "String", "removestring") || isLibraryKeyword(keyword, "String", "getsubstring")
                || isLibraryKeyword(keyword, "String", "getline") || isLibraryKeyword(keyword, "String", "replacestringusingregexp")
                || isLibraryKeyword(keyword, "String", "formatstring") || modeledStringOperation(keyword);
    }

    private static boolean modeledStringOperation(Keyword keyword) {
        if(!(keyword instanceof LibraryKeywordInfo info)) return false;
        String name = ValueResolver.getGenericVariableName(info.getName());
        return Set.of("splittolines", "getlinesmatchingpattern", "getlinesmatchingregexp", "getregexpmatches",
                        "getlinescontainingstring", "removestringusingregexp", "encodestringtobytes", "decodebytestostring").contains(name)
                && isLibraryKeyword(info, "String", name);
    }

    private static Object additionalReadResult(KeywordCall call, Keyword keyword, State state, SourceFile source) {
        var args = call.getArgumentList();
        List<String> raw = args.stream().map(a -> InvocationArguments.text(a.getDefinition())).toList();
        if(raw.isEmpty()) return null;
        if(isLibraryKeyword(keyword, "XML", "parsexml")) {
            String[] input = readArguments(args, List.of("source"));
            return input == null ? null : ModeledXml.parse(expand(input[0], state, source, new HashSet<>()));
        }
        if(isLibraryKeyword(keyword, "XML", "getelementattribute") || isLibraryKeyword(keyword, "XML", "getelementtext")
                || isLibraryKeyword(keyword, "XML", "getelement"))
            return xmlResult(args, state, source, isLibraryKeyword(keyword, "XML", "getelementattribute"), isLibraryKeyword(keyword, "XML", "getelement"));
        if(isLibraryKeyword(keyword, "Process", "runprocess")) {
            if(raw.size() != 3 || !raw.get(1).equals("-c") || source == null || source.getProject() == null) return null;
            String executable = expand(raw.get(0), state, source, new HashSet<>());
            if(!source.getProject().isPythonInterpreter(executable)) return null;
            // Only a single literal print with the configured interpreter and default output handling.
            var print = Pattern.compile("print\\(('[^'\\\\\\r\\n]*'|\"[^\"\\\\\\r\\n]*\")\\)").matcher(raw.get(2));
            if(!print.matches() || raw.get(2).contains("{")) return null;
            return new StaticVariableLookup.Attributes(Map.of("stdout", unquote(print.group(1))));
        }
        boolean add = isLibraryKeyword(keyword, "DateTime", "addtimetodate");
        boolean subtract = isLibraryKeyword(keyword, "DateTime", "subtracttimefromdate");
        if(add || subtract || isLibraryKeyword(keyword, "DateTime", "convertdate")) {
            String[] input = readArguments(args, add || subtract ? List.of("date", "time", "result_format") : List.of("date", "result_format"));
            if(input == null || input[0] == null || input[1] == null) return null;
            String date = expand(input[0], state, source, new HashSet<>());
            String formatArg = input[input.length - 1];
            if(formatArg == null) return null;
            String format = expand(formatArg, state, source, new HashSet<>());
            var calendar = ModeledDates.fromIsoDate(date);
            if(add || subtract) calendar = ModeledDates.shift(calendar, expand(input[1], state, source, new HashSet<>()), subtract);
            return format == null || !format.contains("%") ? null : ModeledDates.format(calendar, format);
        }
        if(isLibraryKeyword(keyword, "OperatingSystem", "joinpath") || isLibraryKeyword(keyword, "OperatingSystem", "normalizepath"))
            return pathResult(call, state, source, isLibraryKeyword(keyword, "OperatingSystem", "joinpath"));
        if(isLibraryKeyword(keyword, "String", "fetchfromleft") || isLibraryKeyword(keyword, "String", "fetchfromright")) {
            String[] input = readArguments(args, List.of("string", "marker"));
            if(input == null || input[0] == null || input[1] == null) return null;
            String text = expand(input[0], state, source, new HashSet<>());
            String marker = expand(input[1], state, source, new HashSet<>());
            if(text == null || marker == null || marker.isEmpty()) return null;
            if(isLibraryKeyword(keyword, "String", "fetchfromleft")) {
                int offset = text.indexOf(marker);
                return offset < 0 ? text : text.substring(0, offset);
            }
            int start = 0;
            for(int offset; (offset = text.indexOf(marker, start)) >= 0;) start = offset + marker.length();
            return text.substring(start);
        }
        if(keyword instanceof ConvertToInteger && raw.size() == 1) {
            String text = expand(raw.get(0), state, source, new HashSet<>());
            return text != null && text.strip().matches("[+-]?[0-9]{1,18}") ? Long.valueOf(text.strip()) : null;
        }
        if(isCollectionsKeyword(keyword, "combinelists")) {
            List<Object> result = new ArrayList<>();
            for(String input : raw) {
                List<Object> values = knownList(input, state, source);
                if(values == null || values.size() + result.size() > InvocationArguments.LIST_LIMIT) return null;
                result.addAll(values);
            }
            return result;
        }
        if(isCollectionsKeyword(keyword, "getindexfromlist")) {
            String[] input = readArguments(args, List.of("list_", "value", "start", "end"));
            if(input == null || input[0] == null || input[1] == null) return null;
            List<Object> list = knownList(input[0], state, source);
            String value = expand(input[1], state, source, new HashSet<>());
            if(list == null || value == null || !list.stream().allMatch(String.class::isInstance)) return null;
            // Older Robot versions report a negative offset for a negative start.
            if(input[2] != null && Optional.ofNullable(listIndex(input[2], state, source)).orElse("").startsWith("-"))
                return null;
            int start = sliceIndex(input[2], 0, list.size(), state, source);
            int end = sliceIndex(input[3], list.size(), list.size(), state, source);
            if(start < 0 || end < 0) return null;
            for(int index = start; index < end; index++) if(value.equals(list.get(index))) return (long) index;
            return -1L;
        }
        if((keyword instanceof GetCount || isCollectionsKeyword(keyword, "getcount")) && raw.size() == 2) {
            List<Object> values = knownList(raw.get(0), state, source);
            String searched = expand(raw.get(1), state, source, new HashSet<>());
            return values == null || searched == null || values.stream().anyMatch(Objects::isNull) ? null
                    : values.stream().filter(searched::equals).count();
        }
        if(isCollectionsKeyword(keyword, "countvaluesinlist")) {
            String[] input = readArguments(args, List.of("list_", "value", "start", "end"));
            if(input == null || input[0] == null || input[1] == null) return null;
            List<Object> values = knownList(input[0], state, source);
            Object value = elementValue(input[1], state, source);
            if(values == null || !(value instanceof String text)) return null;
            int start = sliceIndex(input[2], 0, values.size(), state, source);
            int end = sliceIndex(input[3], values.size(), values.size(), state, source);
            if(start < 0 || end < 0) return null;
            List<Object> range = values.subList(start, Math.max(start, end));
            return range.stream().allMatch(String.class::isInstance) ? range.stream().filter(text::equals).count() : null;
        }
        if(isCollectionsKeyword(keyword, "popfromdictionary")) return lookupDictionary(args, state, source);
        if(isLibraryKeyword(keyword, "String", "decodebytestostring") && raw.size() == 2
                && ModeledText.utf8(raw.get(1)) && state.get(key(raw.get(0))) instanceof ModeledText.Bytes bytes)
            return bytes.utf8();
        if(isLibraryKeyword(keyword, "OperatingSystem", "getenvironmentvariable")) {
            String[] input = readArguments(args, List.of("name", "default"));
            if(input == null || input[0] == null) return null;
            String name = expand(input[0], state, source, new HashSet<>());
            if(name == null || !name.matches("[A-Za-z_][A-Za-z_0-9]*")) return null;
            if(state.environment.containsKey(name)) return state.environment.get(name);
            if(state.unknownEnvironment) return null;
            // Absence on the analysis host does not establish that Robot takes the default.
            return System.getenv(name);
        }
        boolean dictionaryItems = isCollectionsKeyword(keyword, "getdictionaryitems");
        if(dictionaryItems || isCollectionsKeyword(keyword, "getdictionaryvalues")) {
            List<String> keys = dictionaryKeys(call, state, source);
            String[] input = readArguments(args, List.of("dictionary", "sort_keys"));
            if(keys == null || input == null) return null;
            KnownDictionary map = dictionary(input[0], state, source);
            if(map == null) return null;
            if(!dictionaryItems) return keys.stream().map(map.values::get).toList();
            if(keys.size() > InvocationArguments.LIST_LIMIT / 2) return null;
            List<Object> items = new ArrayList<>(keys.size() * 2);
            for(String key : keys) {
                items.add(key);
                items.add(map.values.get(key));
            }
            return items;
        }
        if(isCollectionsKeyword(keyword, "getslicefromlist")) {
            String[] input = readArguments(args, List.of("list_", "start", "end"));
            if(input == null || input[0] == null) return null;
            List<Object> list = knownList(input[0], state, source);
            if(list == null) return null;
            int start = sliceIndex(input[1], 0, list.size(), state, source);
            int stop = sliceIndex(input[2], list.size(), list.size(), state, source);
            return start < 0 || stop < 0 ? null : new ArrayList<>(list.subList(start, Math.max(start, stop)));
        }
        if(keyword instanceof CallMethod) {
            if(raw.size() == 3 && scalarReferencePattern.matcher(raw.get(0)).matches()) {
                Object receiver = state.get(key(raw.get(0)));
                if(receiver instanceof ModeledText.Regex regex && raw.get(1).equals("match")) {
                    String text = expand(raw.get(2), state, source, new HashSet<>());
                    var match = text == null ? null : ModeledText.regex(text, regex.pattern());
                    if(match == null || !match.lookingAt()) return null;
                    var groups = new ArrayList<String>();
                    for(int i = 0; i <= match.groupCount(); i++) groups.add(match.group(i));
                    return new ModeledText.RegexMatch(Collections.unmodifiableList(groups));
                }
                if(receiver instanceof ModeledText.RegexMatch match && raw.get(1).equals("group")) {
                    Object index = numericOrBooleanReference(raw.get(2), state, source);
                    return index instanceof Long group && group >= 0 && group < match.groups().size()
                            ? match.groups().get(group.intValue()) : null;
                }
            }
            if(raw.size() == 3 && (raw.get(1).equals("partition") || raw.get(1).equals("format_map"))
                    && !raw.get(2).contains("=")) {
                String receiver = expand(raw.get(0), state, source, new HashSet<>());
                if(receiver == null) return null;
                Object argument = raw.get(1).equals("partition") ? expand(raw.get(2), state, source, new HashSet<>())
                        : dictionary(raw.get(2), state, source);
                if(argument instanceof KnownDictionary map) argument = map.values;
                Object value = argument;
                return LiteralExpressions.evaluate("$receiver." + raw.get(1) + "($argument)",
                        name -> name.equals("receiver") ? receiver : value);
            }
            if(raw.size() == 2 && raw.get(1).equals("copy")) {
                List<Object> values = knownList(raw.get(0), state, source);
                return values == null ? null : new ArrayList<>(values);
            }
            if(raw.size() == 2 && Set.of("lower", "upper", "capitalize", "title", "strip", "swapcase").contains(raw.get(1))) {
                Object receiver = elementValue(raw.get(0), state, source);
                if(!(receiver instanceof String)) return null;
                return LiteralExpressions.evaluate("$receiver." + raw.get(1) + "()", name -> receiver);
            }
            if(raw.size() != 3 || !raw.get(1).equals("get")) return null;
            KnownDictionary map = dictionary(raw.get(0), state, source);
            String key = expand(raw.get(2), state, source, new HashSet<>());
            if(map == null || key == null) return null;
            Object value = map.values.get(key);
            return value instanceof String ? value : collectionBinding(value, state);
        }
        String text = expand(ModeledText.argumentEscapes(raw.get(0)), state, source, new HashSet<>());
        if(text == null) return null;
        if(modeledStringOperation(keyword)) return modeledStringResult(keyword, raw, text, state, source);
        if(isLibraryKeyword(keyword, "String", "formatstring")) {
            Map<String, String> replacements = new HashMap<>();
            for(String argument : raw.subList(1, raw.size())) {
                int separator = argument.indexOf('=');
                if(separator <= 0) return null;
                String value = expand(argument.substring(separator + 1), state, source, new HashSet<>());
                if(value == null) return null;
                replacements.put(argument.substring(0, separator), value);
            }
            var field = Pattern.compile("\\{([A-Za-z_]\\w*)}").matcher(text);
            if(field.replaceAll("").matches("(?s).*[{}}].*")) return null;
            StringBuilder formatted = new StringBuilder();
            field.reset();
            while(field.find()) {
                String value = replacements.get(field.group(1));
                if(value == null) return null;
                field.appendReplacement(formatted, java.util.regex.Matcher.quoteReplacement(value));
            }
            return field.appendTail(formatted).toString();
        }
        if(raw.size() == 1) {
            if(keyword instanceof ConvertToString || keyword instanceof ReplaceVariables) return text;
            if(isLibraryKeyword(keyword, "String", "stripstring")) return text.strip();
            if(text.chars().anyMatch(ch -> ch >= 128)) return null;
            if(isLibraryKeyword(keyword, "String", "converttotitlecase")) return LiteralExpressions.title(text);
            if(isLibraryKeyword(keyword, "String", "converttolowercase")) return text.toLowerCase(Locale.ROOT);
            if(isLibraryKeyword(keyword, "String", "converttouppercase")) return text.toUpperCase(Locale.ROOT);
        }
        if(isLibraryKeyword(keyword, "String", "getsubstring") && raw.size() <= 3
                && text.codePointCount(0, text.length()) == text.length()) {
            int from = sliceIndex(raw.size() > 1 ? raw.get(1) : null, 0, text.length(), state, source);
            int to = sliceIndex(raw.size() > 2 ? raw.get(2) : null, text.length(), text.length(), state, source);
            return from < 0 || to < 0 ? null : text.substring(from, Math.max(from, to));
        }
        if(isLibraryKeyword(keyword, "String", "getline") && raw.size() == 2) {
            List<String> lines = ModeledText.lines(text);
            return lines == null ? null : listItem(lines, listIndex(raw.get(1), state, source));
        }
        if(isLibraryKeyword(keyword, "String", "removestring")) {
            for(String piece : raw.subList(1, raw.size())) {
                String remove = expand(piece, state, source, new HashSet<>());
                if(remove == null || remove.isEmpty()) return null;
                text = text.replace(remove, "");
            }
            return text;
        }
        if(isLibraryKeyword(keyword, "String", "replacestringusingregexp") && raw.size() == 3) {
            String pattern = expand(raw.get(1), state, source, new HashSet<>());
            String replacement = expand(raw.get(2), state, source, new HashSet<>());
            if(raw.get(1).matches("[A-Za-z0-9 _-]+") && replacement != null && !replacement.contains("\\"))
                return text.replace(raw.get(1), replacement);
            return pattern == null || replacement == null ? null : ModeledText.substitute(text, pattern, replacement);
        }
        return null;
    }

    private static String pathResult(KeywordCall call, State state, SourceFile source, boolean join) {
        var args = call.getArgumentList();
        boolean windows = java.io.File.separatorChar == '\\';
        List<String> input;
        if(join) {
            input = args.stream().map(arg -> InvocationArguments.text(arg.getDefinition())).toList();
            // A named base cannot be followed by positional path parts.
            if(input.get(0).startsWith("base=")) {
                if(input.size() != 1) return null;
                input = List.of(input.get(0).substring("base=".length()));
            }
        } else {
            String[] parsed = readArguments(args, List.of("path", "case_normalize"));
            if(parsed == null || parsed[0] == null) return null;
            if(parsed[1] != null) {
                Boolean normalizeCase = constantCondition(parsed[1], state, source);
                if(normalizeCase == null || windows && normalizeCase) return null;
            }
            input = List.of(parsed[0]);
        }
        try {
            java.nio.file.Path path = java.nio.file.Path.of("");
            for(String raw : input) {
                String part = expand(raw, state, source, new HashSet<>());
                if(part == null || !windows && part.startsWith("//") && !part.startsWith("///")) return null;
                java.nio.file.Path component = java.nio.file.Path.of(part);
                if(component.getRoot() != null && !component.isAbsolute()) return null;
                path = path.resolve(component);
            }
            if(path.toString().startsWith("~")) return null;
            String result = path.normalize().toString();
            return result.isEmpty() ? "." : result;
        } catch(java.nio.file.InvalidPathException invalid) {
            return null;
        }
    }

    private static Object xmlResult(List<Argument> args, State state, SourceFile source, boolean attribute, boolean getElement) {
        String[] input = readArguments(args, attribute ? List.of("source", "name", "xpath", "default") : List.of("source", "xpath"));
        if(input == null || input[0] == null || attribute && input[1] == null) return null;
        String selector = input[attribute ? 2 : 1];
        String path = selector == null ? "." : expand(selector, state, source, new HashSet<>());
        if(path == null) return null;
        ModeledXml xml = collectionValue(input[0], state, source) instanceof ModeledXml parsed ? parsed
                : ModeledXml.parse(expand(input[0], state, source, new HashSet<>()));
        var element = xml == null ? null : xml.select(path);
        if(element == null) return null;
        if(getElement) return new ModeledXml(element);
        if(!attribute) return element.getTextContent();
        String name = expand(input[1], state, source, new HashSet<>());
        if(name == null || !name.matches("[A-Za-z_][A-Za-z_0-9.-]*")) return null;
        return element.hasAttribute(name) ? element.getAttribute(name)
                : input[3] == null ? null : elementValue(input[3], state, source);
    }

    private static Object modeledStringResult(Keyword keyword, List<String> raw, String text, State state, SourceFile source) {
        if(isLibraryKeyword(keyword, "String", "splittolines") && raw.size() == 1) return ModeledText.lines(text);
        boolean regexp = isLibraryKeyword(keyword, "String", "getregexpmatches");
        if(text.length() > ModeledText.LIMIT || (regexp ? raw.size() < 2 || raw.size() > 3 : raw.size() != 2)) return null;
        String argument = raw.get(1);
        // Literal bracket escapes in Robot pattern cells have two backslashes.
        String pattern = regexp && argument.contains("\\") && argument.matches("(?:[^\\\\]|\\\\\\\\[\\[\\]])*")
                && !ValueResolver.hasVariable(Token.fromString(argument))
                ? argument.replace("\\\\", "\\") : expand(argument, state, source, new HashSet<>());
        if(pattern == null) return null;
        if(isLibraryKeyword(keyword, "String", "encodestringtobytes"))
            return ModeledText.utf8(pattern) ? new ModeledText.Bytes(text.getBytes(StandardCharsets.UTF_8)) : null;
        if(isLibraryKeyword(keyword, "String", "removestringusingregexp")) return ModeledText.substitute(text, pattern, "");
        if(regexp) {
            var regex = ModeledText.regex(text, pattern);
            String groupText = raw.size() == 3 ? listIndex(raw.get(2), state, source) : "0";
            if(regex == null || groupText == null || !groupText.matches("[0-9]{1,3}")) return null;
            int group = Integer.parseInt(groupText);
            if(group > regex.groupCount()) return null;
            List<String> matches = new ArrayList<>();
            while(regex.find()) {
                if(matches.size() == InvocationArguments.LIST_LIMIT) return null;
                matches.add(regex.group(group));
            }
            return matches;
        }
        List<String> lines = ModeledText.lines(text);
        if(lines == null) return null;
        if(isLibraryKeyword(keyword, "String", "getlinescontainingstring")) {
            String needle = pattern;
            return String.join("\n", lines.stream().filter(line -> line.contains(needle)).toList());
        }
        List<String> matches = new ArrayList<>();
        boolean glob = isLibraryKeyword(keyword, "String", "getlinesmatchingpattern");
        if(!glob && !isLibraryKeyword(keyword, "String", "getlinesmatchingregexp")) return null;
        if(glob && !pattern.matches("[A-Za-z0-9 _.-]*\\*?")) return null;
        for(String line : lines) {
            if(glob) {
                if(pattern.endsWith("*") ? line.startsWith(pattern.substring(0, pattern.length() - 1)) : line.equals(pattern))
                    matches.add(line);
            } else {
                var match = ModeledText.regex(line, pattern);
                if(match == null) return null;
                if(match.matches()) matches.add(line);
            }
        }
        return String.join("\n", matches);
    }

    private static int sliceIndex(String input, int fallback, int length, State state, SourceFile source) {
        if(input == null) return fallback;
        try {
            int index = Integer.parseInt(listIndex(input, state, source));
            return normalizeSliceIndex(index, length);
        } catch(NumberFormatException invalid) { return -1; }
    }

    private static Object knownStatusResult(KeywordCall call, boolean statusOnly, State state, SourceFile source) {
        KeywordCall child = singleNestedCall(call);
        if(child == null) return null;
        Keyword target = child.getKeyword().orElse(null);
        if(target instanceof Fail && child.getArgumentList().size() == 1) {
            if(statusOnly) return Boolean.FALSE;
            String message = expand(InvocationArguments.text(child.getArgumentList().get(0).getDefinition()), state, source, new HashSet<>());
            return Arrays.asList("FAIL", message);
        }
        if(target instanceof NoOperation && child.getArgumentList().isEmpty())
            return statusOnly ? Boolean.TRUE : Arrays.asList("PASS", null);
        Object value = knownSuccessResult(child, state, source);
        return value == null ? null : statusOnly ? Boolean.TRUE : List.of("PASS", value);
    }

    private static KeywordCall singleNestedCall(KeywordCall call) {
        var nested = nestedCalls(call);
        return nested.size() == 1 ? nested.get(0) : null;
    }

    private static boolean validRetry(KeywordCall call, State state, SourceFile source) {
        var arguments = call.getArgumentList();
        if(arguments.size() != 3 || !arguments.get(2).isKeywordCall()) return false;
        String retry = expand(InvocationArguments.text(arguments.get(0).getDefinition()), state, source, new HashSet<>());
        String interval = expand(InvocationArguments.text(arguments.get(1).getDefinition()), state, source, new HashSet<>());
        String seconds = "(?i)[0-9]{1,6}(?:\\.[0-9]{1,6})? *(?:s|secs?|seconds?)?";
        return retry != null && interval != null && interval.matches(seconds)
                && (retry.matches("(?i)[1-9][0-9]{0,5} *(?:x|times)") || retry.matches(seconds));
    }

    private static Object expectedErrorResult(KeywordCall call, State state, SourceFile source) {
        KeywordCall child = singleNestedCall(call);
        if(call.getArgumentList().size() != 2 || child == null || !(child.getKeyword().orElse(null) instanceof Fail)
                || child.getArgumentList().size() != 1) return null;
        String[] argument = readArguments(child.getArgumentList(), List.of("msg"));
        if(argument == null || argument[0] == null || argument[0].startsWith("@{") || argument[0].startsWith("&{")) return null;
        String message = expand(argument[0].replace("\\=", "="), state, source, new HashSet<>());
        if(message == null || message.isBlank() || message.startsWith("*HTML*")) return null;
        String pattern = expand(InvocationArguments.text(call.getArgumentList().get(0).getDefinition()), state, source, new HashSet<>());
        if(pattern == null || pattern.startsWith("REGEXP:")) return null;
        if(pattern.startsWith("EQUALS:")) return message.equals(pattern.substring(7).stripLeading()) ? message : null;
        if(pattern.startsWith("STARTS:")) return message.startsWith(pattern.substring(7).stripLeading()) ? message : null;
        if(pattern.startsWith("GLOB:")) pattern = pattern.substring(5).stripLeading();
        return Boolean.TRUE.equals(ModeledText.simpleGlob(message, pattern)) ? message : null;
    }

    private static Object knownSuccessResult(KeywordCall child, State state, SourceFile source) {
        Keyword target = child.getKeyword().orElse(null);
        if(target instanceof UserKeyword user) {
            if(!user.getArguments().isEmpty() || !user.getDeclaredReturnValues().isEmpty() || !child.getArgumentList().isEmpty()
                    || user.getSteps().isEmpty() || !user.getSteps().stream().allMatch(StaticScalarValues::closedReturnStep)) return null;
        } else if(!(target instanceof SetVariable || target instanceof CreateList || target instanceof CreateDictionary
                || target instanceof Catenate || target instanceof WaitUntilKeywordSucceeds
                || target instanceof RunKeywordAndContinueOnFailure || target instanceof RunKeywordAndExpectError)) return null;
        return callResult(child, state, source);
    }

    private static boolean closedReturnStep(Step step) {
        if(step instanceof ControlBlock block) {
            return switch(block.getKind()) {
                case TRY, FINALLY, GROUP -> block.getSteps().stream().allMatch(StaticScalarValues::closedReturnStep);
                case RETURN -> literalReturnArguments(block.getArgumentList());
                default -> false;
            };
        }
        KeywordCall call = step.getKeywordCall().orElse(null);
        Keyword keyword = call == null ? null : call.getKeyword().orElse(null);
        if(keyword instanceof RunKeywordIf || keyword instanceof RunKeywordAndReturn) {
            if(keyword instanceof RunKeywordIf && call.getArgumentList().stream()
                    .filter(argument -> argument.getType() instanceof lu.uni.serval.ikora.core.types.ConditionType)
                    .map(argument -> InvocationArguments.text(argument.getDefinition()))
                    .anyMatch(condition -> !condition.equals("True") && !condition.equals("False"))) return false;
            var nested = nestedCalls(call);
            return !nested.isEmpty() && literalReturnArguments(call.getArgumentList())
                    && nested.stream().allMatch(StaticScalarValues::closedReturnStep);
        }
        if(keyword instanceof NoOperation) return call.getArgumentList().isEmpty();
        return (keyword instanceof SetVariable || keyword instanceof CreateList || keyword instanceof CreateDictionary
                || keyword instanceof Catenate) && literalReturnArguments(call.getArgumentList());
    }

    private static boolean literalReturnArguments(List<Argument> arguments) {
        return arguments.stream().filter(argument -> !argument.isKeywordCall())
                .map(argument -> InvocationArguments.text(argument.getDefinition()))
                .allMatch(text -> text.equals("@{EMPTY}") || !unsafe(text) && !text.contains("$"));
    }

    private static Object getVariableValue(List<Argument> arguments, State state, SourceFile source) {
        if(arguments.isEmpty() || arguments.size() > 2) return null;
        String raw = InvocationArguments.text(arguments.get(0).getDefinition());
        String name = variableLookupName(raw);
        if(raw.startsWith("${")) {
            String indirect = expand(raw, state, source, new HashSet<>());
            String resolved = variableLookupName(indirect);
            if(resolved != null) name = resolved;
            else if(indirect == null && (name == null || state.containsKey(key(name)) || state.unknownGlobals
                    || definition(Token.fromString(name), source, state) != null)) return null;
        }
        if(name == null) return null;
        String normalized = key(name);
        if(state.containsKey(normalized)) return state.get(normalized);
        Object found = elementValue(name, state, source);
        if(found != null || arguments.size() == 1 || state.unknownGlobals || state.filesMayHaveChanged
                || definition(Token.fromString(name), source, state) != null) return found;
        return elementValue(InvocationArguments.text(arguments.get(1).getDefinition()), state, source);
    }

    private static String variableLookupName(String raw) {
        if(raw == null || !raw.startsWith("$") && !raw.startsWith("\\$")) return null;
        try {
            String name = ScopeVariableNames.create(Token.fromString(raw)).getName();
            return name.matches(scalarReference) ? name : null;
        } catch(lu.uni.serval.ikora.core.exception.MalformedVariableException invalid) {
            return null;
        }
    }

    private static Object copyContainer(KeywordCall call, String parameter, State state, SourceFile source) {
        String[] input = readArguments(call.getArgumentList(), List.of(parameter, "deepcopy"));
        if(input == null || input[0] == null) return null;
        Boolean deep = input[1] == null ? Boolean.FALSE : constantCondition(input[1], state, source);
        if(deep == null) return null;
        Object value = collectionValue(input[0], state, source);
        if(deep) {
            if(!(parameter.equals("list_") && value instanceof List<?> || parameter.equals("dictionary") && value instanceof KnownDictionary))
                return null;
            Object copy = deepCopy(value, state, new IdentityHashMap<>(), 0);
            return copy == unsupportedCopy ? null : copy;
        }
        if(parameter.equals("list_") && value instanceof List<?> list) return new ArrayList<>(list);
        if(parameter.equals("dictionary") && value instanceof KnownDictionary map)
            return KnownDictionary.fresh(new LinkedHashMap<>(map.values));
        return null;
    }

    private static final Object unsupportedCopy = new Object();

    private static Object deepCopy(Object value, State state, Map<Object, Object> copies, int depth) {
        if(value instanceof Map<?, ?> raw) value = new KnownDictionary(raw, raw);
        if(!(value instanceof List<?> || value instanceof KnownDictionary)) return value;
        Object identity = value instanceof KnownDictionary map ? map.identity : value;
        if(copies.containsKey(identity)) return copies.get(identity);
        if(depth >= LOOP_LIMIT || copies.size() >= InvocationArguments.LIST_LIMIT) return unsupportedCopy;
        copies.put(identity, unsupportedCopy);
        Object result;
        if(value instanceof KnownDictionary map) {
            Map<Object, Object> contents = new LinkedHashMap<>();
            for(var entry : state.current(map).values.entrySet()) {
                Object item = deepCopy(entry.getValue(), state, copies, depth + 1);
                if(item == unsupportedCopy) return item;
                contents.put(entry.getKey(), item);
            }
            result = KnownDictionary.fresh(contents);
        } else {
            List<?> list = (List<?>) value;
            List<?> updated = state.globalLists.get(list);
            List<Object> contents = new ArrayList<>();
            for(Object entry : updated == null ? list : updated) {
                Object item = deepCopy(entry, state, copies, depth + 1);
                if(item == unsupportedCopy) return item;
                contents.add(item);
            }
            result = contents;
        }
        copies.put(identity, result);
        return result;
    }

    private static boolean isDictionaryGetter(Keyword keyword) {
        return isCollectionsKeyword(keyword, "getfromdictionary");
    }

    private static boolean isCollectionsKeyword(Keyword keyword, String name) {
        return isLibraryKeyword(keyword, "Collections", name);
    }

    private static boolean isLibraryKeyword(Keyword keyword, String libraryName, String name) {
        if(!(keyword instanceof LibraryKeywordInfo library)) return false;
        String actual = library.getLibraryName();
        String prefix = "robot.libraries.";
        return (actual.equalsIgnoreCase(libraryName) || actual.length() == prefix.length() + libraryName.length()
                && actual.regionMatches(true, 0, prefix, 0, prefix.length())
                && actual.regionMatches(true, prefix.length(), libraryName, 0, libraryName.length()))
                && library.getNormalizedName().equals(name);
    }

    private record JsonInput(Path file, Charset charset) {}

    private static JsonInput locateJsonInput(KeywordCall call, State state, SourceFile source, boolean directLoad) {
        String[] input = readArguments(call.getArgumentList(),
                directLoad ? List.of("file_name", "encoding") : List.of("path", "encoding", "encoding_errors"));
        if(input == null || input[0] == null) return null;
        if(input[1] != null && !Set.of("utf-8", "utf8").contains(input[1].toLowerCase(Locale.ROOT))
                || !directLoad && input[2] != null && !input[2].equals("strict")) return null;
        String path = expand(input[0], state, source, new HashSet<>());
        // JSONLibrary's omitted encoding uses Python's runtime default.
        Charset charset = directLoad && input[1] == null ? StandardCharsets.US_ASCII : StandardCharsets.UTF_8;
        return locateSnapshotInput(path, state, source, !directLoad, charset);
    }

    private static JsonInput locateSnapshotInput(String path, State state, SourceFile source, boolean normalized, Charset charset) {
        // An earlier opaque step may have rewritten the file.
        if(state.unknownGlobals || state.filesMayHaveChanged || source.getProject().getRootFolder().isInMemory()) return null;
        if(path == null || path.isEmpty() || path.startsWith("~")) return null;
        try {
            Project project = source.getProject();
            Path root = project.getRootFolder().asFile().toPath().toRealPath();
            Path candidate = project.getExecutionDirectory().toPath().resolve(path).toAbsolutePath();
            // OperatingSystem.Get File normalizes the path. JSONLibrary passes it straight to open().
            if(normalized) candidate = candidate.normalize();
            Path file = candidate.toRealPath();
            return file.startsWith(root) && Files.isRegularFile(file) ? new JsonInput(file, charset) : null;
        } catch(IOException | InvalidPathException unavailable) {
            return null;
        }
    }

    private static byte[] readSnapshotBytes(JsonInput input) {
        if(input == null) return null;
        try(var stream = Files.newInputStream(input.file())) {
            byte[] contents = stream.readNBytes(ModeledText.LIMIT + 1);
            return contents.length <= ModeledText.LIMIT ? contents : null;
        } catch(IOException unavailable) { return null; }
    }

    private static String readSnapshotText(JsonInput input) {
        byte[] bytes = readSnapshotBytes(input);
        if(bytes == null) return null;
        try { return input.charset().newDecoder().decode(ByteBuffer.wrap(bytes)).toString().replace("\r\n", "\n"); }
        catch(IOException invalid) { return null; }
    }

    private static Object parseJsonInput(KeywordCall call, boolean evaluate, State state, SourceFile source) {
        String[] input = readArguments(call.getArgumentList(),
                evaluate ? List.of("expression", "modules", "namespace") : List.of("json_string"));
        if(input == null || input[0] == null) return null;
        String name = input[0];
        if(evaluate) {
            if(input[1] != null && !input[1].equals("json") || input[2] != null) return null;
            // Recognize this exact form without running Python.
            var match = jsonLoads.matcher(name);
            if(!match.matches()) return null;
            name = "${" + match.group(1) + "}";
        }
        if(name.matches("\\$\\{[^{}]+}") && state.get(key(name)) instanceof JsonInput data) return readJsonInput(data);
        return parseJsonText(expand(name, state, source, new HashSet<>()));
    }

    private static Object readJsonInput(JsonInput data) {
        if(data == null) return null;
        try(var stream = Files.newInputStream(data.file())) {
            byte[] bytes = stream.readNBytes(JSON_FILE_LIMIT + 1);
            if(bytes.length > JSON_FILE_LIMIT) return null;
            return parseJsonText(data.charset().newDecoder().decode(ByteBuffer.wrap(bytes)).toString());
        } catch(IOException invalidJson) {
            return null;
        }
    }

    private static Object parseJsonText(String contents) {
        if(contents == null || contents.length() > JSON_FILE_LIMIT) return null;
        try {
            Object value = jsonValue.readValue(contents);
            if(value instanceof Map<?, ?> map) return KnownDictionary.fresh(map);
            if(value instanceof List<?> list && list.size() <= InvocationArguments.LIST_LIMIT) return new ArrayList<>(list);
            return scalar(value);
        } catch(IOException invalidJson) {
            return null;
        }
    }

    static Object readJsonLiteral(String contents) {
        if(contents.length() > ModeledText.LIMIT) return null;
        try { return jsonValue.readValue(contents); }
        catch(IOException invalid) { return null; }
    }

    private static List<Object> lookupJsonPath(KeywordCall call, State state, SourceFile source) {
        String[] inputs = readArguments(call.getArgumentList(), List.of("json_object", "json_path", "fail_on_empty"));
        if(inputs == null || inputs[0] == null || inputs[1] == null) return null;
        if(inputs[2] != null && constantCondition(inputs[2], state, source) == null) return null;
        String path = expand(inputs[1], state, source, new HashSet<>());
        if(path == null || path.length() < 2 || !path.startsWith("$")) return null;
        KnownDictionary document = dictionary(inputs[0], state, source);
        Object value = document == null ? knownList(inputs[0], state, source) : document.values;
        var component = jsonPathComponent.matcher(path).region(1, path.length());
        while(value != null && component.lookingAt()) {
            String field = component.group(1) != null ? component.group(1) : component.group(3);
            if("*".equals(field) || "where".equals(component.group(1)) || "wherenot".equals(component.group(1))) return null;
            if(field != null && value instanceof Map<?, ?> map && map.containsKey(field)) value = map.get(field);
            else if(component.group(4) != null && value instanceof List<?> list) {
                int index = listPosition(list, component.group(4));
                if(index < 0) return null;
                value = list.get(index);
            } else return null;
            if(component.end() == path.length())
                return new ArrayList<>(Collections.singletonList(value));
            component.region(component.end(), path.length());
        }
        return null;
    }

    private static boolean applyDictionaryWrite(KeywordCall call, State state, SourceFile source) {
        Keyword keyword = call.getKeyword().orElse(null);
        boolean pop = isCollectionsKeyword(keyword, "popfromdictionary");
        boolean keep = isCollectionsKeyword(keyword, "keepindictionary");
        boolean remove = isCollectionsKeyword(keyword, "removefromdictionary");
        if(!pop && !keep && !remove && !isCollectionsKeyword(keyword, "settodictionary")) return false;
        List<Argument> args = call.getArgumentList();
        if(args.isEmpty()) return false;
        String target = InvocationArguments.text(args.get(0).getDefinition());
        if(target.startsWith("dictionary=")) target = target.substring("dictionary=".length());
        KnownDictionary dictionary = collectionValue(target, state, source) instanceof KnownDictionary map ? map : null;
        if(dictionary == null) return call.getTokens().asList().stream().noneMatch(t -> t.getText().contains("${{"))
                && isKeywordArguments(target, call);
        List<Argument> updates = args.subList(1, args.size());
        if(remove || keep || pop) {
            Map<Object, Object> values = new LinkedHashMap<>(dictionary.values);
            Set<String> names = new HashSet<>();
            String[] popInputs = pop ? readArguments(args, List.of("dictionary", "key", "default")) : null;
            if(pop && (popInputs == null || popInputs[1] == null)) return false;
            List<String> keys = pop ? List.of(popInputs[1])
                    : updates.stream().map(update -> InvocationArguments.text(update.getDefinition())).toList();
            for(String nameText : keys) {
                String name = expand(nameText, state, source, new HashSet<>());
                if(name == null) return false;
                names.add(name);
            }
            if(keep) values.keySet().retainAll(names);
            else values.keySet().removeAll(names);
            state.dictionaryBases.putIfAbsent(dictionary.identity, dictionary.values);
            state.dictionaryWrites.put(dictionary.identity, Collections.unmodifiableMap(values));
            return true;
        }
        if(updates.stream().map(a -> InvocationArguments.text(a.getDefinition())).anyMatch(t -> t.startsWith("dictionary=")))
            return false;
        Map<String, Object> entries = createDictionary(updates, state, source, true, false);
        if(entries == null && updates.size() == 2) {
            String keyText = InvocationArguments.text(updates.get(0).getDefinition());
            String name = expand(keyText, state, source, new HashSet<>());
            String value = InvocationArguments.text(updates.get(1).getDefinition());
            if(name != null && !name.contains("=") && value.matches(scalarReference))
                entries = Collections.singletonMap(name, null);
            else if(keyText.matches(scalarReference) && state.containsKey(key(keyText)) && !value.contains("=")) {
                Object selector = state.get(key(keyText));
                if(selector != null && !(selector instanceof KeywordChoices choices && !choices.dataDriven)) return false;
                Object written = elementValue(value, state, source);
                Map<Object, Object> partial = new LinkedHashMap<>();
                Set<Object> newKeys = new HashSet<>();
                Object priorKeys = dictionary.values.get(POSSIBLE_DICTIONARY_KEYS);
                if(priorKeys instanceof Set<?> keys) newKeys.addAll(keys);
                Set<?> possibleKeys = selector instanceof KeywordChoices choices ? choices.names : dictionary.values.keySet();
                for(Object possible : possibleKeys) {
                    if(!(possible instanceof String)) continue;
                    if(!dictionary.values.containsKey(possible)) newKeys.add(possible);
                    else partial.put(possible, alternativeDictionaryValue(dictionary.values.get(possible), written));
                }
                if(selector == null) partial.put(POSSIBLE_DICTIONARY_KEYS, null);
                else if(!newKeys.isEmpty() && (priorKeys != null || !dictionary.values.containsKey(POSSIBLE_DICTIONARY_KEYS)))
                    partial.put(POSSIBLE_DICTIONARY_KEYS, Set.copyOf(newKeys));
                writeDictionary(dictionary, partial, state);
                return true;
            }
        }
        if(entries == null) return false;
        writeDictionary(dictionary, entries, state);
        return true;
    }

    private static Token itemAssignment(Assignment assignment) {
        for(Variable variable : assignment.getLeftHandOperand())
            for(Token token : variable.getTokens())
                if(token.getText().indexOf('[') >= 0 && itemAssignmentToken.matcher(token.getText()).matches()) return token;
        return null;
    }

    private static boolean applyItemWrite(Variable target, Token original, Object value, State state, SourceFile source) {
        String name = target.getDefinitionToken().getText();
        if(!original.getText().startsWith(name) || unsafe(original.getText())) return false;
        var index = item.matcher(original.getText()).region(name.length(), original.getText().length());
        if(!index.lookingAt()) return false;
        while(index.end() < original.getText().length() && original.getText().charAt(index.end()) == '[') {
            index.region(index.end(), original.getText().length());
            if(!index.lookingAt()) return false;
        }
        if(!original.getText().substring(index.end()).strip().matches("=?")) return false;
        Object parent = collectionValue(original.getText().substring(0, index.start()), state, source);
        Object key = subscript(index.group(1), parent, state, source, new HashSet<>());
        if(key == unknownIndex) return false;
        if(parent instanceof List<?> originalList && key instanceof String selector && !(originalList instanceof BoundList)) {
            @SuppressWarnings("unchecked") List<Object> list = state.writableList((List<Object>) originalList);
            int position = listPosition(list, selector);
            if(position >= 0) list.set(position, acyclicListItem(list, value));
            else {
                var slice = sliceBounds.matcher(selector);
                if(!(value instanceof List<?> replacement) || !slice.matches()
                        || slice.group(3) != null && !slice.group(3).equals("1")) return false;
                int start = assignmentSliceBound(slice.group(1), 0, list.size());
                int stop = Math.max(start, assignmentSliceBound(slice.group(2), list.size(), list.size()));
                if(list.size() - (stop - start) + replacement.size() > InvocationArguments.LIST_LIMIT) return false;
                List<Object> inserted = new ArrayList<>();
                for(Object item : replacement) inserted.add(acyclicListItem(list, item));
                list.subList(start, stop).clear();
                list.addAll(start, inserted);
            }
            state.markListMutation(list);
            return true;
        }
        if(!(parent instanceof KnownDictionary dictionary) || !(value instanceof String)
                || !(key == null || key instanceof String || key instanceof Number || key instanceof Boolean)) return false;
        writeDictionary(dictionary, Collections.singletonMap(StaticVariableLookup.mappingKey(dictionary.values, key), value), state);
        return true;
    }

    private static int assignmentSliceBound(String bound, int fallback, int length) {
        if(bound == null) return fallback;
        long index = Long.parseLong(bound);
        return (int)Math.min(length, Math.max(0, index < 0 ? index + length : index));
    }

    private static void writeDictionary(KnownDictionary dictionary, Map<?, ?> entries, State state) {
        if(entries.isEmpty()) return;
        Map<Object, Object> values = new LinkedHashMap<>(dictionary.values);
        values.putAll(entries);
        state.dictionaryBases.putIfAbsent(dictionary.identity, dictionary.values);
        state.dictionaryWrites.put(dictionary.identity, Collections.unmodifiableMap(values));
    }

    private static Object lookupDictionary(List<Argument> args, State state, SourceFile source) {
        String[] input = readArguments(args, List.of("dictionary", "key", "default"));
        if(input == null || input[0] == null || input[1] == null) return null;
        Object container = collectionValue(input[0], state, source);
        String key = expand(input[1], state, source, new HashSet<>());
        Object fallback = input[2] == null ? null : elementValue(input[2], state, source);
        if(container instanceof DictionaryChoices choices && key != null)
            return agreedProjection(choices.options.stream()
                    .map(map -> state.current(map).values.containsKey(key) || mayContainDictionaryKey(state.current(map), key)
                            ? collectionItem(map, key, state) : fallback).toList());
        if(!(container instanceof KnownDictionary dictionary)) return null;
        if(key == null) return input[2] == null && input[1].matches(scalarReference)
                && !dictionary.values.containsKey(POSSIBLE_DICTIONARY_KEYS)
                && !dictionary.values.isEmpty() && dictionary.values.size() <= LOOP_LIMIT
                ? new DictionaryOptions(new ArrayList<>(dictionary.values.values())) : null;
        if(dictionary.values.containsKey(key)) return dictionary.values.get(key);
        return mayContainDictionaryKey(dictionary, key) ? null : fallback;
    }

    private static boolean mayContainDictionaryKey(KnownDictionary dictionary, String key) {
        if(!dictionary.values.containsKey(POSSIBLE_DICTIONARY_KEYS)) return false;
        Object possible = dictionary.values.get(POSSIBLE_DICTIONARY_KEYS);
        return !(possible instanceof Set<?> keys) || keys.contains(key);
    }

    private static Object alternativeDictionaryValue(Object previous, Object value) {
        if(Objects.equals(previous, value)) return previous;
        if(!(value instanceof String text)) return null;
        Set<String> names = new TreeSet<>();
        if(previous instanceof String string) names.add(string);
        else if(previous instanceof KeywordChoices choices && !choices.dataDriven) names.addAll(choices.names);
        else return null;
        names.add(text);
        return names.size() <= LOOP_LIMIT ? new KeywordChoices(Set.copyOf(names), false) : null;
    }

    private static List<String> splitString(List<Argument> args, State state, SourceFile source, boolean fromRight) {
        String[] input = readArguments(args, List.of("string", "separator", "max_split"));
        if(input == null || input[0] == null) return null;
        String text = expand(input[0], state, source, new HashSet<>());
        if(text == null) return null;
        int maximum = -1;
        if(input[2] != null) {
            try { maximum = Integer.parseInt(listIndex(input[2], state, source)); }
            catch(NumberFormatException invalid) { return null; }
        }
        String separator = input[1] == null ? null : expand(input[1], state, source, new HashSet<>());
        if(input[1] != null && separator == null) return null;
        if(!fromRight) return splitText(text, separator, maximum);
        var reversed = splitText(reverseText(text), separator == null ? null : reverseText(separator), maximum);
        if(reversed == null) return null;
        Collections.reverse(reversed);
        return reversed.stream().map(StaticScalarValues::reverseText).toList();
    }

    private static String reverseText(String text) { return new StringBuilder(text).reverse().toString(); }

    private static List<String> splitText(String text, String separator, int maximum) {
        boolean whitespace = separator == null;
        String pattern;
        if(whitespace) {
            // Python str.split(None, n) skips leading whitespace even when n is zero.
            pattern = "(?U)[\\s\\x1c-\\x1f]+";
            text = text.replaceFirst("^" + pattern, "");
            if(text.isEmpty()) return new ArrayList<>();
        } else {
            if(separator.isEmpty()) return null;
            pattern = Pattern.quote(separator);
        }
        var matcher = Pattern.compile(pattern).matcher(text);
        List<String> parts = new ArrayList<>();
        int start = 0;
        while((maximum < 0 || parts.size() < maximum) && matcher.find()) {
            parts.add(text.substring(start, matcher.start()));
            if(parts.size() > InvocationArguments.LIST_LIMIT) return null;
            start = matcher.end();
        }
        if(!whitespace || start < text.length()) parts.add(text.substring(start));
        return parts.size() <= InvocationArguments.LIST_LIMIT ? parts : null;
    }

    private static Object lookupList(List<Argument> args, State state, SourceFile source) {
        String[] input = readArguments(args, List.of("list_", "index"));
        if(input == null || input[0] == null || input[1] == null) return null;
        Object container = collectionValue(input[0], state, source);
        if(!(container instanceof List<?> values)) return null;
        Object found = listItem(values, listIndex(input[1], state, source));
        return found instanceof String ? found : collectionBinding(found, state);
    }

    private static boolean applyListWrite(KeywordCall call, State state, SourceFile source) {
        Keyword keyword = call.getKeyword().orElse(null);
        List<Argument> args = call.getArgumentList();
        boolean appendMethod = keyword instanceof CallMethod && args.size() == 3
                && InvocationArguments.text(args.get(1).getDefinition()).equals("append")
                && !InvocationArguments.text(args.get(2).getDefinition()).contains("=");
        boolean append = appendMethod || isCollectionsKeyword(keyword, "appendtolist");
        boolean remove = isCollectionsKeyword(keyword, "removevaluesfromlist");
        boolean reverse = isCollectionsKeyword(keyword, "reverselist");
        boolean sort = isCollectionsKeyword(keyword, "sortlist");
        if(isCollectionsKeyword(keyword, "removefromlist")) return removeListItem(args, state, source) != null;
        boolean insert = isCollectionsKeyword(keyword, "insertintolist");
        if(!append && !remove && !reverse && !sort && !insert
                && !isCollectionsKeyword(keyword, "setlistvalue")) return false;
        if(args.isEmpty()) return false;
        List<Object> values;
        if(reverse || sort) {
            if(args.size() != 1) return false;
            values = writableListReference(InvocationArguments.text(args.get(0).getDefinition()), state, source);
            if(values == null || values instanceof BoundList) return false;
            values = state.writableList(values);
            if(reverse) Collections.reverse(values);
            else {
                if(values.stream().anyMatch(value -> !(value instanceof String text) || text.chars().anyMatch(c -> c >= 128)))
                    return false;
                values.sort(Comparator.comparing(String.class::cast));
            }
        } else if(append || remove) {
            String name = InvocationArguments.text(args.get(0).getDefinition());
            values = writableListReference(name, state, source);
            List<Object> extra = listParts(args.subList(appendMethod ? 2 : 1, args.size()), state, source, append);
            if(values == null || values instanceof BoundList || extra == null
                    || values.size() + extra.size() > EXACT_LOOP_LIMIT) return false;
            values = state.writableList(values);
            if(remove) {
                if(extra.contains(null) || values.stream().anyMatch(v -> !(v instanceof String))) return false;
                values.removeAll(extra);
            } else for(Object item : extra) values.add(acyclicListItem(values, item));
        } else {
            String[] input = readArguments(args, List.of("list_", "index", "value"));
            if(input == null || Arrays.asList(input).contains(null)) return false;
            values = writableListReference(input[0], state, source);
            if(values == null || values instanceof BoundList) return false;
            int index = insert ? sliceIndex(input[1], -1, values.size(), state, source)
                    : listPosition(values, listIndex(input[1], state, source));
            if(index < 0) return false;
            values = state.writableList(values);
            if(insert) {
                if(values.size() == InvocationArguments.LIST_LIMIT) return false;
                values.add(index, acyclicListItem(values, elementValue(input[2], state, source)));
            } else values.set(index, expand(input[2], state, source, new HashSet<>()));
        }
        state.markListMutation(values);
        return true;
    }

    private static CollectionMutation removeListItem(List<Argument> args, State state, SourceFile source) {
        String[] input = readArguments(args, List.of("list_", "index"));
        if(input == null || input[0] == null || input[1] == null) return null;
        List<Object> values = writableListReference(input[0], state, source);
        if(values == null || values instanceof BoundList) return null;
        int position = listPosition(values, listIndex(input[1], state, source));
        return position < 0 ? null : removeListItem(values, position, state);
    }

    private static CollectionMutation removeListItem(List<Object> values, int position, State state) {
        List<Object> writable = state.writableList(values);
        Object value = writable.remove(position);
        state.markListMutation(writable);
        return new CollectionMutation(value);
    }

    private record CollectionMutation(Object value) {}

    private static CollectionMutation applyCollectionMethod(KeywordCall call, State state, SourceFile source) {
        List<Argument> args = call.getArgumentList();
        if(args.size() < 2 || args.size() > 4 || !(call.getKeyword().orElse(null) instanceof CallMethod)) return null;
        String method = InvocationArguments.text(args.get(1).getDefinition());
        String receiver = InvocationArguments.text(args.get(0).getDefinition());
        if(method.equals("setdefault") && args.size() >= 3
                && collectionValue(receiver, state, source) instanceof KnownDictionary dictionary) {
            String name = InvocationArguments.text(args.get(2).getDefinition());
            String fallback = args.size() == 4 ? InvocationArguments.text(args.get(3).getDefinition()) : null;
            if(name.contains("=") || fallback != null && fallback.contains("=")) return null;
            if(!(elementValue(name, state, source) instanceof String key)) return null;
            if(dictionary.values.containsKey(key)) return new CollectionMutation(dictionary.values.get(key));
            if(dictionary.values.containsKey(POSSIBLE_DICTIONARY_KEYS)) return null;
            Object value = fallback == null ? null : elementValue(fallback, state, source);
            if(value instanceof KnownDictionary || value instanceof Map<?, ?> || value instanceof List<?>) return null;
            Map<Object, Object> values = new LinkedHashMap<>(dictionary.values);
            values.put(key, value);
            state.dictionaryBases.putIfAbsent(dictionary.identity, dictionary.values);
            state.dictionaryWrites.put(dictionary.identity, Collections.unmodifiableMap(values));
            return new CollectionMutation(value);
        }
        if(method.equals("pop")) {
            if(args.size() >= 3 && collectionValue(receiver, state, source) instanceof KnownDictionary dictionary) {
                String raw = InvocationArguments.text(args.get(2).getDefinition());
                if(raw.contains("=") || !(elementValue(raw, state, source) instanceof String key)
                        || dictionary.values.containsKey(POSSIBLE_DICTIONARY_KEYS)) return null;
                if(!dictionary.values.containsKey(key)) {
                    if(args.size() != 4) return null;
                    String fallback = InvocationArguments.text(args.get(3).getDefinition());
                    return fallback.contains("=") ? null : new CollectionMutation(elementValue(fallback, state, source));
                }
                Map<Object, Object> values = new LinkedHashMap<>(dictionary.values);
                Object value = values.remove(key);
                state.dictionaryBases.putIfAbsent(dictionary.identity, dictionary.values);
                state.dictionaryWrites.put(dictionary.identity, Collections.unmodifiableMap(values));
                return new CollectionMutation(value);
            }
            if(args.size() > 3) return null;
            List<Object> values = writableListReference(receiver, state, source);
            if(values == null || values.isEmpty() || values instanceof BoundList) return null;
            Object index = args.size() == 2 ? -1L : elementValue(InvocationArguments.text(args.get(2).getDefinition()), state, source);
            if(!(index instanceof Long number)) return null;
            int position = listPosition(values, number.toString());
            if(position < 0) return null;
            return removeListItem(values, position, state);
        }
        if(!method.equals("popitem") || args.size() != 2
                || !(collectionValue(receiver, state, source) instanceof KnownDictionary dictionary)
                || dictionary.values.isEmpty() || dictionary.values.size() > InvocationArguments.LIST_LIMIT
                || dictionary.values.keySet().stream().anyMatch(key -> !(key instanceof String))
                || !(dictionary.values.size() == 1 || dictionary.values instanceof LinkedHashMap<?, ?>
                        || state.dictionaryWrites.containsKey(dictionary.identity))) return null;
        Map<Object, Object> values = new LinkedHashMap<>(dictionary.values);
        Object last = new ArrayList<>(values.keySet()).get(values.size() - 1);
        Object value = values.remove(last);
        state.dictionaryBases.putIfAbsent(dictionary.identity, dictionary.values);
        state.dictionaryWrites.put(dictionary.identity, Collections.unmodifiableMap(values));
        return new CollectionMutation(Arrays.asList(last, value));
    }

    @SuppressWarnings("unchecked")
    private static List<Object> writableListReference(String text, State state, SourceFile source) {
        Object value = collectionValue(text, state, source);
        return value instanceof List<?> list ? (List<Object>)list : null;
    }

    private static Object acyclicListItem(List<?> destination, Object item) {
        if(!(item instanceof List<?> || item instanceof KnownDictionary || item instanceof Map<?, ?>)) return item;
        // Runtime collection graphs can be cyclic. Keep other elements readable, while making
        // this edge unknown before an ordinary Java collection hash or equality sees the cycle.
        Deque<Object> pending = new ArrayDeque<>();
        Set<Object> visited = Collections.newSetFromMap(new IdentityHashMap<>());
        pending.add(item);
        while(!pending.isEmpty()) {
            Object candidate = pending.removeLast();
            if(candidate == destination) return null;
            if(!visited.add(candidate)) continue;
            if(visited.size() > InvocationArguments.LIST_LIMIT * 4) return null;
            Collection<?> children;
            if(candidate instanceof List<?> list) children = list;
            else if(candidate instanceof KnownDictionary dict) children = dict.values.values();
            else if(candidate instanceof Map<?, ?> map) children = map.values();
            else continue;
            for(Object child : children)
                if(child instanceof List<?> || child instanceof KnownDictionary || child instanceof Map<?, ?>) pending.add(child);
        }
        return item;
    }

    private static String listIndex(String text, State state, SourceFile source) {
        String index = expand(text, state, source, new HashSet<>());
        return index == null ? literalReference(text, state, source) : index;
    }

    private static String numericIndex(String text, State state, SourceFile source) {
        String value = literalReference(text, state, source);
        return value != null && value.matches(integerLiteral) ? value : null;
    }

    private static Object listItem(List<?> values, String token) {
        int index = listPosition(values, token);
        return index < 0 ? null : values.get(index);
    }

    private static int listPosition(List<?> values, String token) {
        if(token == null) return -1;
        try {
            int index = Integer.parseInt(token.strip());
            if(index < 0) index += values.size();
            return index < 0 || index >= values.size() ? -1 : index;
        } catch(NumberFormatException invalid) { return -1; }
    }

    private static String[] readArguments(List<Argument> args, List<String> names) {
        return readArguments(args, names, false);
    }

    private static String[] readArguments(List<Argument> args, List<String> names, boolean evaluate) {
        String[] input = new String[names.size()];
        int position = 0;
        boolean named = false;
        for(Argument argument : args) {
            String text = InvocationArguments.text(argument.getDefinition());
            int equal = text.indexOf('=');
            int index = equal < 0 ? -1 : names.indexOf(text.substring(0, equal));
            if(index >= 0) { named = true; text = text.substring(equal + 1); }
            else if(named || position == input.length) return null;
            else index = position++;
            if(evaluate && index == 0 && text.contains(".loads(") && text.contains("\\\"")) {
                String unescaped = text.replace("\\\"", "\"");
                if(literalJson.matcher(unescaped).matches()) text = unescaped;
            }
            boolean groupExpansion = false;
            if(evaluate && index == 0 && text.contains(".expand(") && text.contains("\\\\")) {
                var match = robotGroupExpansion.matcher(text);
                if(match.matches() && !unsafe(match.group("prefix"))) {
                    text = text.replace("\\\\", "\\");
                    groupExpansion = true;
                }
            }
            if(input[index] != null || unsafe(text) && !groupExpansion) return null;
            input[index] = text;
        }
        return input;
    }

    private static Object elementValue(String text, State state, SourceFile source) {
        if(scalarReferencePattern.matcher(text).matches() && state.get(key(text)) instanceof ImportLiteral literal) return literal;
        Object container = collectionValue(text, state, source);
        if(container instanceof List<?> list) return trackList(list, state);
        return container != null ? container : expand(text, state, source, new HashSet<>());
    }

    private static Object returnCells(List<String> cells, State state, SourceFile source) {
        if(cells.isEmpty() || cells.size() > InvocationArguments.LIST_LIMIT) return null;
        if(cells.size() == 1 && !cells.get(0).startsWith("@{")) return elementValue(cells.get(0), state, source);
        List<Object> values = new ArrayList<>();
        for(String cell : cells) {
            if(cell.startsWith("@{")) {
                Object expanded = cell.equals("@{EMPTY}") && !state.containsKey(key(cell)) && !state.unknownGlobals
                        && definition(Token.fromString(cell), source, state) == null ? List.of()
                        : collectionValue("$" + cell.substring(1), state, source);
                if(!(expanded instanceof List<?> list)) return null;
                values.addAll(list);
            } else values.add(elementValue(cell, state, source));
            if(values.size() > InvocationArguments.LIST_LIMIT) return null;
        }
        return trackList(values, state);
    }

    private static Object trackList(List<?> list, State state) {
        // Keep the original identity so a container reference follows mutations after branch copies.
        for(var alias : state.globalLists.entrySet())
            if(alias.getValue() == list && alias.getKey() instanceof List<?>) return alias.getKey();
        state.globalLists.put(list, state.writableList(list));
        return list;
    }

    private static List<Object> listParts(List<Argument> args, State state, SourceFile source, boolean containers) {
        return listParts(args, state, source, containers, false);
    }

    private static List<Object> listParts(List<Argument> args, State state, SourceFile source, boolean containers,
                                          boolean stringifyPrimitives) {
        if(args.size() > InvocationArguments.LIST_LIMIT) return null;
        List<Object> values = new ArrayList<>();
        for(Argument argument : args) {
            String text = InvocationArguments.text(argument.getDefinition());
            if(text.startsWith("@{")) {
                Object expanded = listExpansion("$" + text.substring(1), state, source);
                if(!(expanded instanceof List<?> items)) return null;
                values.addAll(items);
            } else {
                if(unsafe(text)) return null;
                Object value = containers ? elementValue(text, state, source) : expand(text, state, source, new HashSet<>());
                if(value == null && stringifyPrimitives) value = literalReference(text, state, source);
                values.add(value);
            }
            if(values.size() > InvocationArguments.LIST_LIMIT) return null;
        }
        return values;
    }

    private static Object conditionalValue(List<Argument> args, State state, SourceFile source) {
        List<String> values = args.stream().map(a -> InvocationArguments.text(a.getDefinition())).toList();
        if(values.stream().anyMatch(v -> v.startsWith("@{") || v.startsWith("&{"))) return null;
        Object alternatives = null;
        for(int i = 0; i + 1 < values.size(); i += 2) {
            Boolean condition = constantCondition(values.get(i), state, source);
            if(condition == null) {
                String raw = values.get(i);
                var inputs = ValueResolver.findVariables(Token.fromString(raw));
                if(opaquePythonCall(raw) || inputs.isEmpty() || inputs.stream().anyMatch(variable ->
                        !state.containsKey(key(variable.getText())) && definition(variable, source, state) == null))
                    return null;
            }
            if(!Boolean.FALSE.equals(condition)) {
                Object value = elementValue(values.get(i + 1), state, source);
                if(Boolean.TRUE.equals(condition) && alternatives == null) return value;
                if(!(value instanceof String)) return null;
                alternatives = alternatives == null ? value : alternativeDictionaryValue(alternatives, value);
                if(alternatives == null || Boolean.TRUE.equals(condition)) return alternatives;
            }
            if(i + 3 == values.size()) {
                Object fallback = elementValue(values.get(i + 2), state, source);
                return alternatives == null ? fallback : alternativeDictionaryValue(alternatives, fallback);
            }
        }
        return null;
    }

    private static Boolean constantCondition(String input, State state, SourceFile source) {
        String raw = input.strip();
        if(raw.equals("True")) return true;
        if(raw.equals("False")) return false;
        // Loop conditions frequently compare a known numeric iterator with a literal.
        var numeric = numericCondition.matcher(raw);
        if(numeric.matches() && state.get(key("${" + numeric.group(1) + "}")) instanceof Number value
                && value.toString().matches(integerLiteral))
            return compareIntegers(Long.parseLong(value.toString()), numeric.group(2), Long.parseLong(numeric.group(3)));
        var stringVariable = variableComparison.matcher(raw);
        if(stringVariable.matches()) {
            String value = expand("${" + stringVariable.group(1) + "}", state, source, new HashSet<>());
            String expected = expandQuoted(stringVariable.group(3), state, source, new HashSet<>());
            if(value != null && expected != null) return value.equals(expected) == stringVariable.group(2).equals("==");
        }
        var logical = logicalCondition.matcher(input);
        // Match a collection comparison separately, since it is also a complete left operand.
        if(!logical.matches()) logical = emptyCollectionLogical.matcher(input);
        if(logical.matches() && !logical.group(3).matches(".*\\b" + (logical.group(2).equals("or") ? "and" : "or") + "\\b.*")) {
            Boolean left = constantCondition(logical.group(1), state, source);
            boolean decisive = logical.group(2).equals("or");
            if(left != null && left == decisive) return left;
            Boolean right = constantCondition(logical.group(3), state, source);
            return left != null || right != null && right == decisive ? right : null;
        }
        var empty = emptyCollectionCondition.matcher(input);
        if(empty.matches() && !state.containsKey(key("${EMPTY}"))
                && definition(Token.fromString("${EMPTY}"), source, state) == null) {
            Object value = collectionValue(empty.group(1), state, source);
            boolean list = empty.group(3).equals("@");
            if(value instanceof List<?> items && list) return items.isEmpty() == empty.group(2).equals("==");
            if(value instanceof KnownDictionary map && !list && !map.values.containsKey(POSSIBLE_DICTIONARY_KEYS))
                return map.values.isEmpty() == empty.group(2).equals("==");
        }
        var variable = pythonBooleanCondition.matcher(raw);
        if(variable.matches()) {
            String name = "${" + variable.group(2) + "}";
            Object value = state.get(key(name));
            if(value == null) value = numericOrBooleanReference(name, state, source);
            boolean noneComparison = variable.group(3) != null;
            if(value instanceof Boolean flag && !noneComparison) return flag != (variable.group(1) != null);
            if(value != null && noneComparison)
                return (value == NoneValue.INSTANCE) ^ (variable.group(4) != null) ^ (variable.group(1) != null);
        }
        var scalarCondition = scalarBooleanCondition.matcher(input);
        if(scalarCondition.matches() && state.get(key(scalarCondition.group(2))) instanceof Boolean flag)
            return flag != (scalarCondition.group(1) != null);
        var size = collectionSizeCondition.matcher(input);
        if(size.matches()) {
            List<Object> list = knownList("${" + size.group(1) + "}", state, source);
            if(list != null) return (list.size() == Integer.parseInt(size.group(3))) == size.group(2).equals("==");
        }
        String text = expand(input, state, source, new HashSet<>());
        var membership = dictionaryMembership.matcher(text == null ? "" : text);
        if(membership.matches()) {
            String operand = "${" + membership.group(3) + "}";
            String needle = unquote(membership.group(1));
            String haystack = expand(operand, state, source, new HashSet<>());
            if(haystack != null) return haystack.contains(needle) != (membership.group(2) != null);
            KnownDictionary map = dictionary(operand, state, source);
            if(map != null && (map.values.containsKey(needle) || !mayContainDictionaryKey(map, needle)))
                return map.values.containsKey(needle) != (membership.group(2) != null);
        }
        if(text == null) text = literalReference(input, state, source);
        if(text == null) return null;
        text = text.strip();
        if(Set.of("True", "not False", "not None").contains(text)) return true;
        if(Set.of("False", "None", "not True").contains(text)) return false;
        if(text.matches(integerLiteral)) return Long.parseLong(text) != 0;
        var strings = stringComparison.matcher(text);
        if(strings.matches()) return strings.group(2).equals(strings.group(5)) == strings.group(3).equals("==");
        var literalIn = literalMembership.matcher(text);
        if(literalIn.matches()) {
            String haystack = quotedContent(literalIn.group(3));
            if(haystack != null) return haystack.contains(unquote(literalIn.group(1))) != (literalIn.group(2) != null);
            String container = literalIn.group(3).strip();
            Object values = LiteralExpressions.evaluate(container);
            if(values == null && container.startsWith("{") && container.endsWith("}"))
                values = LiteralExpressions.evaluate("[" + container.substring(1, container.length() - 1) + "]");
            if(values instanceof List<?> list)
                return list.contains(unquote(literalIn.group(1))) != (literalIn.group(2) != null);
        }
        var comparison = integerComparison.matcher(text);
        if(comparison.matches())
            return compareIntegers(Long.parseLong(comparison.group(1)), comparison.group(2), Long.parseLong(comparison.group(3)));
        return primitiveCondition(text, state, source);
    }

    private static Boolean primitiveCondition(String input, State state, SourceFile source) {
        return LiteralExpressions.condition(input, name -> {
            String reference = "${" + name + "}";
            Object value = numericOrBooleanReference(reference, state, source);
            if(value instanceof Byte || value instanceof Short || value instanceof Integer) return ((Number) value).longValue();
            if(value instanceof Long || value instanceof Boolean) return value;
            Object local = state.get(key(reference));
            return local instanceof String ? local : null;
        });
    }

    private static String quotedContent(String expression) {
        if(quotedString.matcher(expression).matches()) return unquote(expression);
        if(expression.length() < 6 || expression.contains("\\")) return null;
        String marker = expression.substring(0, 3);
        if(!(marker.equals("\"\"\"") || marker.equals("'''")) || !expression.endsWith(marker)) return null;
        String contents = expression.substring(3, expression.length() - 3);
        return contents.contains(marker) || contents.endsWith(marker.substring(0, 1)) ? null : contents;
    }

    private static boolean compareIntegers(long left, String operator, long right) {
        return switch(operator) {
            case "==" -> left == right;
            case "!=" -> left != right;
            case "<" -> left < right;
            case "<=" -> left <= right;
            case ">" -> left > right;
            default -> left >= right;
        };
    }

    private record DictionaryOptions(List<?> values) {}
    private record ListChoices(Set<List<?>> options) {}
    private record DictionaryChoices(List<KnownDictionary> options) {}
    public record KeywordChoices(Set<String> names, boolean dataDriven) {}

    private static KeywordChoices dictionaryKeywordOptions(Object value, String index, State state) {
        if(!(value instanceof DictionaryOptions options)) return null;
        Set<String> candidates = new TreeSet<>();
        for(Object option : options.values) {
            if(!(option instanceof List<?>) || !(collectionItem(option, index, state) instanceof String name) || name.isBlank()) return null;
            candidates.add(name);
        }
        return new KeywordChoices(Collections.unmodifiableSet(candidates), true);
    }

    public static KeywordChoices keywordChoices(KeywordCall call) {
        if(SuiteAnalysisContext.analysisBudgetExhausted()) return null;
        String text = call.getDefinitionToken().getText();
        var indexed = indexedScalar.matcher(text);
        boolean lookup = indexed.matches();
        if(!lookup && !scalarReferencePattern.matcher(text).matches() && !text.contains("}[")) return null;
        var pending = computing.get();
        if(!pending.add(call)) return null;
        try {
            State state = SuiteAnalysisContext.scalarValues(call, () -> new Result(before(call))).state.copy();
            if(lookup) {
                Object value = state.get(key(indexed.group(1)));
                if(value instanceof ListChoices lists) {
                    Set<String> names = new TreeSet<>();
                    for(List<?> option : lists.options) {
                        Object entry = listItem(option, listIndex(indexed.group(2), state, call.getSourceFile()));
                        if(!(entry instanceof String target)) return null;
                        names.add(target);
                    }
                    return new KeywordChoices(names, false);
                }
                return dictionaryKeywordOptions(value, indexed.group(2), state);
            }
            Object value = state.get(key(text));
            if(value instanceof KeywordChoices choices) return choices;
            for(Token variable : ValueResolver.findVariables(call.getDefinitionToken())) {
                int start = text.indexOf(variable.getText()) + variable.getText().length();
                var field = item.matcher(text).region(start, text.length());
                if(!field.lookingAt() || field.group(1).contains("${")) continue;
                KnownDictionary dictionary = dictionary(variable.getText(), state, call.getSourceFile());
                if(dictionary == null || !(dictionary.values.get(field.group(1)) instanceof KeywordChoices choices)) continue;
                Set<String> names = new TreeSet<>();
                for(String choice : choices.names) {
                    State path = state.copy();
                    writeDictionary(dictionary, Map.of(field.group(1), choice), path);
                    String name = expand(text, path, call.getSourceFile(), new HashSet<>());
                    if(name == null || name.isBlank()) return null;
                    names.add(name);
                }
                return new KeywordChoices(names, false);
            }
            return null;
        } finally { pending.remove(call); if(pending.isEmpty()) computing.remove(); }
    }

    private static String literalReference(String name, State state, SourceFile source) {
        if(!collectionReference.matcher(name).matches() || unsafe(name)) return null;
        if(state.containsKey(key(name))) {
            Object value = state.get(key(name));
            return value instanceof Boolean || value instanceof Number && value.toString().matches(integerLiteral)
                    ? (value instanceof Boolean flag ? (flag ? "True" : "False") : value.toString()) : null;
        }
        if(state.unknownGlobals || shadowed(state, key(name))) return null;
        StaticVariableLookup.Definition found = definition(Token.fromString(name), source, state);
        if(found != null) {
            if(found.isData()) return found.scalarText();
            String declared = global(Token.fromString(name), found);
            if(declared == null && found.declaration.getVariable() instanceof ScalarVariable
                    && found.declaration.getValues().size() == 1)
                declared = InvocationArguments.text(found.declaration.getValues().get(0).getDefinition());
            if("${true}".equalsIgnoreCase(declared)) return "True";
            if("${false}".equalsIgnoreCase(declared)) return "False";
            return null;
        }
        String bare = StaticVariableLookup.normalize(name);
        return switch(bare) {
            case "true" -> "True";
            case "false" -> "False";
            case "none", "null" -> "None";
            default -> name.substring(2, name.length() - 1).matches(integerLiteral)
                    ? name.substring(2, name.length() - 1) : null;
        };
    }

    private static Map<String, Object> createDictionary(List<Argument> args, State state, SourceFile source, boolean allowPairs, boolean containers) {
        Map<String, Object> values = new LinkedHashMap<>();
        String pending = null;
        for(Argument argument : args) {
            String text = InvocationArguments.text(argument.getDefinition());
            int equal = text.indexOf('=');
            if(text.startsWith("&{") && text.endsWith("}") && pending == null) {
                KnownDictionary sourceMap = dictionary("$" + text.substring(1), state, source);
                if(sourceMap == null || sourceMap.values.keySet().stream().anyMatch(key -> !(key instanceof String))) return null;
                sourceMap.values.forEach((key, value) -> values.put((String) key, value));
                allowPairs = false;
                continue;
            }
            if(unsafe(text)) return null;
            if(equal >= 0) {
                if(pending != null || equal == 0) return null;
                allowPairs = false;
                String key = expand(text.substring(0, equal), state, source, new HashSet<>());
                String input = text.substring(equal + 1);
                Object value = containers ? elementValue(input, state, source) : expand(input, state, source, new HashSet<>());
                if(key == null || value == null && !text.substring(equal + 1).matches("\\$\\{[^{}.]+}")) return null;
                values.put(key, value);
            } else {
                if(!allowPairs) return null;
                Object part = containers && pending != null ? elementValue(text, state, source) : expand(text, state, source, new HashSet<>());
                if(part == null && (pending == null || !scalarReferencePattern.matcher(text).matches())) return null;
                if(pending == null) {
                    if(!(part instanceof String name)) return null;
                    pending = name;
                } else { values.put(pending, part); pending = null; }
            }
        }
        return pending == null ? values : null;
    }

    /** These BuiltIn wrappers only delegate variable effects to their nested calls. */
    private static boolean isVariablePreservingWrapper(Keyword keyword) {
        return keyword instanceof RunKeyword || keyword instanceof RunKeywords || keyword instanceof RunKeywordIf
                || keyword instanceof RunKeywordUnless || keyword instanceof RepeatKeyword
                || keyword instanceof WaitUntilKeywordSucceeds || keyword instanceof RunKeywordAndIgnoreError
                || keyword instanceof RunKeywordAndReturnStatus || keyword instanceof RunKeywordAndContinueOnFailure
                || keyword instanceof RunKeywordAndExpectError;
    }

    private static boolean isLocalScalarDeclaration(Step step) {
        if(!(step instanceof ControlBlock)) return false;
        ControlBlock declaration = (ControlBlock) step;
        return declaration.getKind() == ControlBlock.Kind.VAR && declaration.getDeclaration() != null
                && declaration.getDeclaration().getVariable() instanceof ScalarVariable
                && isUntypedLocal(declaration);
    }

    private static boolean isUntypedLocal(ControlBlock declaration) {
        return declaration.getVariableScope().equals("LOCAL") && isUntypedVariable(declaration);
    }

    private static boolean knownVariableScope(ControlBlock declaration) {
        return Set.of("LOCAL", "TEST", "SUITE", "SUITES", "GLOBAL").contains(declaration.getVariableScope());
    }

    private static boolean isUntypedVariable(ControlBlock declaration) {
        return declaration.getTokens().asList().stream().noneMatch(t -> t.getText().contains("${{")
                        || t.getText().matches("^[$@&]\\{.+: .+}$"));
    }

    /** Follow supported returns without executing the user keyword. */
    private static Object returnedValue(KeywordCall call, UserKeyword user) {
        if(SuiteAnalysisContext.current() == null || user.getTearDown().filter(fixture -> !isNoOperation(fixture)).isPresent()) return null;
        Set<UserKeyword> pending = returning.get();
        if(pending.size() >= 16 || !pending.add(user)) return null;
        try(SuiteAnalysisContext context = SuiteAnalysisContext.forCall(call, user)) {
            State state = new State();
            state.unknownGlobals = SuiteAnalysisContext.globalsAreUnknown();
            state.hiddenCollections.addAll(SuiteAnalysisContext.changedCollections());
            state.filesMayHaveChanged = SuiteAnalysisContext.filesMayHaveChanged();
            state.putAll(SuiteAnalysisContext.scopedValues());
            for(Argument parameter : user.getArguments()) state.put(key(parameter.getDefinitionToken().getText()), null);
            state.putAll(SuiteAnalysisContext.valuesFor(user));
            if(user.getSetup().isPresent() && !isNoOperation(user.getSetup().get())) {
                KeywordCall setup = user.getSetup().get().getCall().orElse(null);
                if(setup == null || !(setup.getKeyword().orElse(null) instanceof SetLocalVariable)
                        || !applyScopeWrite(setup, state, user.getSourceFile(), false)) return null;
            }
            if(user.getSteps().stream().anyMatch(StaticScalarValues::requiresReturnFlow))
                return agreedReturn(user, state);
            for(Step step : user.getSteps()) {
                if(step instanceof ControlBlock && ((ControlBlock) step).getKind() == ControlBlock.Kind.RETURN) {
                    NodeList<Argument> values = step.getArgumentList();
                    return returnCells(values.stream().map(argument -> InvocationArguments.text(argument.getDefinition())).toList(),
                            state, user.getSourceFile());
                }
                if(!isLocalScalarDeclaration(step) && step.getKeywordCall().isEmpty()) return null;
                int invalidations = state.invalidations;
                update(step, state, user.getSourceFile());
                if(state.invalidations != invalidations) return null;
            }
            NodeList<Value> values = user.getDeclaredReturnValues();
            return returnCells(values.stream().map(InvocationArguments::text).toList(), state, user.getSourceFile());
        } finally { pending.remove(user); if(pending.isEmpty()) returning.remove(); }
    }

    private static boolean isNoOperation(TestProcessing fixture) {
        return fixture.getCall().filter(call -> call.getArgumentList().isEmpty())
                .flatMap(KeywordCall::getKeyword).filter(NoOperation.class::isInstance).isPresent();
    }

    private static boolean requiresReturnFlow(Step step) {
        if(step instanceof ForLoop) return true;
        if(step instanceof ControlBlock block)
            return block.getKind() != ControlBlock.Kind.RETURN && !isLocalScalarDeclaration(step);
        return transfer(step) == Exit.RETURN || step.getKeywordCall().filter(StaticScalarValues::wrapperCanReturn).isPresent();
    }

    private static Object agreedReturn(UserKeyword user, State state) {
        if(!user.getSteps().stream().allMatch(StaticScalarValues::supportsReturnFlow)) return null;
        SourceFile source = user.getSourceFile();
        List<Object> returns = new ArrayList<>();
        for(Flow path : flow(user.getSteps(), state, source, true)) {
            Object value = path.value;
            if(path.exit == Exit.NEXT)
                value = returnCells(user.getDeclaredReturnValues().stream().map(InvocationArguments::text).toList(), path.state, source);
            if(!(value instanceof String || value instanceof ListChoices))
                value = collectionBinding(value, path.state);
            if(value == null) return null;
            returns.add(value);
        }
        if(returns.isEmpty()) return null;
        Object first = returns.get(0);
        if(returns.stream().allMatch(first::equals)) return first;
        Set<List<?>> lists = new LinkedHashSet<>();
        for(Object value : returns) {
            if(!(value instanceof List<?> list) || !knownListAlternative(list)) return null;
            lists.add(List.copyOf(list));
        }
        return lists.size() <= LOOP_LIMIT ? new ListChoices(lists) : null;
    }

    private static boolean supportsReturnFlow(Step step) {
        if(!(step instanceof ControlBlock block)) return true;
        return switch(block.getKind()) {
            case IF, ELSE_IF, ELSE, FOR, WHILE, TRY, EXCEPT, FINALLY, GROUP ->
                    block.getSteps().stream().allMatch(StaticScalarValues::supportsReturnFlow);
            case VAR -> knownVariableScope(block) && isUntypedVariable(block) && block.getDeclaration() != null;
            case BREAK, CONTINUE, RETURN -> true;
            default -> false;
        };
    }

    private static boolean knownListAlternative(List<?> list) {
        return knownListAlternative(list, 0);
    }

    private static boolean knownListAlternative(List<?> list, int depth) {
        return depth < LOOP_LIMIT && list.size() <= InvocationArguments.LIST_LIMIT
                && list.stream().allMatch(item -> item instanceof String || item instanceof KnownDictionary
                        || item instanceof List<?> nested && knownListAlternative(nested, depth + 1));
    }

    private static boolean contains(SourceNode node, SourceNode target) {
        Deque<SourceNode> pending = new ArrayDeque<>(); Set<SourceNode> visited = new HashSet<>(); pending.add(node);
        while(!pending.isEmpty()) {
            SourceNode next = pending.removeFirst();
            if(next == target) return true;
            if(visited.add(next)) pending.addAll(next.getAstChildren());
        }
        return false;
    }

    private static String key(String name) {
        if(name.startsWith("@{") || name.startsWith("&{")) name = "$" + name.substring(1);
        return ValueResolver.getGenericVariableName(name);
    }

    record KnownDictionary(Object identity, Map<?, ?> values) {
        static KnownDictionary fresh(Map<?, ?> values) {
            return values == null ? null : new KnownDictionary(new Object(), values);
        }

        @Override public boolean equals(Object other) {
            return other instanceof KnownDictionary map && identity == map.identity && values.equals(map.values);
        }

        @Override public int hashCode() { return 31 * System.identityHashCode(identity) + values.hashCode(); }
    }

    // A passed list is readable in the callee. A mutation invalidates its facts rather than
    // changing the caller's cached bindings or assuming separately passed lists cannot alias.
    private static final class BoundList extends ArrayList<Object> {
        BoundList(List<?> values) { super(values); }
    }

    private static final class State extends HashMap<String, Object> {
        final Map<Object, Map<?, ?>> dictionaryWrites = new IdentityHashMap<>(2);
        final Map<Object, List<Object>> globalLists = new IdentityHashMap<>(2);
        final Set<Object> localDictionaries = Collections.newSetFromMap(new IdentityHashMap<>(2));
        boolean unknownGlobals;
        boolean filesMayHaveChanged;
        boolean globalListMutated;
        final Map<String, List<String>> origins = new HashMap<>();
        List<String> searchOrder = List.of();
        final Map<String, String> environment = new HashMap<>();
        boolean unknownEnvironment;
        final Set<Object> hiddenCollections = Collections.newSetFromMap(new IdentityHashMap<>(2));
        final Set<Object> mutatedLists = Collections.newSetFromMap(new IdentityHashMap<>(2));
        final Map<Object, Map<?, ?>> dictionaryBases = new IdentityHashMap<>(2);
        final Map<String, Object> scopedValues = new HashMap<>();
        Set<String> scopedWrites;
        Set<String> definiteScopedWrites;
        Map<Step, List<SuiteAnalysisContext.Snapshot>> completedLoops;
        boolean scopeIncomplete;
        int invalidations;
        State copy() {
            State copy = new State();
            Map<List<?>, List<Object>> lists = new IdentityHashMap<>(2);
            forEach((name, value) -> copy.put(name, value instanceof ArrayList<?> list && !(list instanceof BoundList)
                    ? lists.computeIfAbsent(list, ArrayList::new) : value));
            globalLists.forEach((identity, list) -> copy.globalLists.put(identity,
                    list instanceof ArrayList<?> ? lists.computeIfAbsent(list, ArrayList::new) : list));
            copy.dictionaryWrites.putAll(dictionaryWrites);
            copy.dictionaryBases.putAll(dictionaryBases);
            copy.hiddenCollections.addAll(hiddenCollections);
            copy.mutatedLists.addAll(mutatedLists);
            copy.localDictionaries.addAll(localDictionaries);
            copy.unknownGlobals = unknownGlobals;
            copy.filesMayHaveChanged = filesMayHaveChanged;
            copy.globalListMutated = globalListMutated;
            copy.scopedValues.putAll(scopedValues);
            if(scopedWrites != null) {
                copy.scopedWrites = new HashSet<>(scopedWrites);
                copy.definiteScopedWrites = new HashSet<>(definiteScopedWrites);
            }
            copy.completedLoops = completedLoops;
            copy.scopeIncomplete = scopeIncomplete;
            copy.origins.putAll(origins);
            copy.searchOrder = searchOrder;
            copy.environment.putAll(environment);
            copy.unknownEnvironment = unknownEnvironment;
            copy.invalidations = invalidations;
            return copy;
        }
        KnownDictionary current(KnownDictionary map) {
            Map<?, ?> updated = dictionaryWrites.get(map.identity);
            return updated == null ? map : new KnownDictionary(map.identity, updated);
        }
        @SuppressWarnings("unchecked")
        List<Object> writableList(List<?> values) {
            List<?> current = globalLists.get(values);
            if(current == null) current = values;
            if(current instanceof ArrayList<?>) return (List<Object>) current;
            List<?> immutable = current;
            List<Object> writable = new ArrayList<>(immutable);
            // Multiple aliases can refer to an immutable declared list until the first write.
            globalLists.replaceAll((identity, list) -> list == values || list == immutable ? writable : list);
            globalLists.put(values, writable);
            replaceAll((name, value) -> value == values ? writable : value);
            scopedValues.replaceAll((name, value) -> value == values ? writable : value);
            return writable;
        }
        // A callee can still read independent file variables after a collection changes.
        Set<Object> changedCollections() {
            Set<Object> changed = Collections.newSetFromMap(new IdentityHashMap<>(2));
            changed.addAll(hiddenCollections);
            changed.addAll(mutatedLists);
            changed.addAll(dictionaryWrites.keySet());
            return Collections.unmodifiableSet(changed);
        }
        void markListMutation(List<?> list) {
            // List-choice snapshots do not preserve identities across alternate paths.
            replaceAll((name, value) -> value instanceof ListChoices ? null : value);
            scopedValues.values().removeIf(ListChoices.class::isInstance);
            globalLists.forEach((identity, values) -> {
                if(values == list) {
                    globalListMutated = true;
                    mutatedLists.add(identity);
                }
            });
        }
        void forgetDictionary(KnownDictionary map) {
            Map<Object, Object> unknown = new LinkedHashMap<>();
            current(map).values.keySet().forEach(k -> unknown.put(k, null));
            dictionaryBases.putIfAbsent(map.identity, map.values);
            dictionaryWrites.put(map.identity, unknown);
        }
        void overwrite(String name) { keySet().removeIf(key -> key.startsWith(name + "[")); put(name, null); origins.remove(name); }
        void noteScopedWrite(String name) {
            if(scopedWrites != null) {
                scopedWrites.add(name);
                definiteScopedWrites.add(name);
            }
        }
        void retainAgreements(List<State> paths) {
            filesMayHaveChanged |= paths.stream().anyMatch(path -> path.filesMayHaveChanged);
            if(paths.isEmpty()) return;
            if(definiteScopedWrites != null) {
                Set<String> definite = new HashSet<>(paths.get(0).definiteScopedWrites == null
                        ? Set.of() : paths.get(0).definiteScopedWrites);
                for(State path : paths) {
                    if(path.definiteScopedWrites == null) definite.clear();
                    else definite.retainAll(path.definiteScopedWrites);
                }
                definiteScopedWrites = definite;
            }
            List<String> order = paths.get(0).searchOrder;
            searchOrder = paths.stream().allMatch(path -> path.searchOrder.equals(order)) ? order : List.of();
            Set<String> environmentNames = new HashSet<>();
            paths.forEach(path -> environmentNames.addAll(path.environment.keySet()));
            Map<String, String> mergedEnvironment = new HashMap<>();
            for(String name : environmentNames) {
                String value = paths.get(0).environment.get(name);
                mergedEnvironment.put(name, paths.stream().allMatch(path -> Objects.equals(path.environment.get(name), value)) ? value : null);
            }
            environment.clear();
            environment.putAll(mergedEnvironment);
            unknownEnvironment |= paths.stream().anyMatch(path -> path.unknownEnvironment);
            unknownGlobals |= paths.stream().anyMatch(path -> path.unknownGlobals);
            Set<String> scoped = new HashSet<>(scopedValues.keySet());
            paths.forEach(path -> scoped.addAll(path.scopedValues.keySet()));
            scopedValues.clear();
            for(State path : paths) {
                if(scopedWrites != null && path.scopedWrites != null) scopedWrites.addAll(path.scopedWrites);
                scopeIncomplete |= path.scopeIncomplete;
                mutatedLists.addAll(path.mutatedLists);
                hiddenCollections.addAll(path.hiddenCollections);
                globalListMutated |= path.globalListMutated;
            }
            for(var entry : globalLists.entrySet())
                if(paths.stream().anyMatch(path -> !Objects.equals(entry.getValue(), path.globalLists.get(entry.getKey())))) {
                    if(entry.getValue() instanceof ArrayList<?>) Collections.fill(entry.getValue(), null);
                    else entry.setValue(new ArrayList<>(Collections.nCopies(entry.getValue().size(), null)));
                }
            for(State path : paths)
                path.dictionaryBases.forEach(dictionaryBases::putIfAbsent);
            for(var entry : dictionaryBases.entrySet()) {
                Object identity = entry.getKey();
                List<Map<?, ?>> values = new ArrayList<>();
                Set<Object> keys = new LinkedHashSet<>();
                for(State path : paths) {
                    Map<?, ?> map = path.dictionaryWrites.getOrDefault(identity, entry.getValue());
                    values.add(map);
                    keys.addAll(map.keySet());
                }
                Map<Object, Object> joined = new LinkedHashMap<>();
                for(Object key : keys) {
                    Object first = values.get(0).get(key);
                    boolean agrees = values.stream().allMatch(map -> map.containsKey(key) && Objects.equals(first, map.get(key)));
                    joined.put(key, agrees ? first : null);
                }
                dictionaryWrites.put(identity, joined);
            }
            Set<String> keys = new HashSet<>(keySet());
            paths.forEach(path -> keys.addAll(path.keySet()));
            for(String name : keys) {
                Object value = paths.get(0).get(name);
                if((value instanceof KnownDictionary || value instanceof DictionaryChoices)
                        && paths.stream().anyMatch(path -> !Objects.equals(value, path.get(name)))) {
                    put(name, dictionaryAlternatives(paths.stream().map(path -> path.get(name)).toList()));
                    if(get(name) == null) origins.put(name, List.of("undecidable_branch"));
                    continue;
                }
                if(value instanceof List<?> || value instanceof ListChoices) {
                    if(value instanceof List<?> && paths.stream().allMatch(path -> Objects.equals(value, path.get(name)))) {
                        if(!Objects.equals(get(name), value)) put(name, value);
                        continue;
                    }
                    Set<List<?>> lists = new LinkedHashSet<>();
                    for(State path : paths) {
                        Object option = path.get(name);
                        if(option instanceof List<?> list && knownListAlternative(list)) lists.add(List.copyOf(list));
                        else if(option instanceof ListChoices choices) lists.addAll(choices.options);
                        else { lists.clear(); break; }
                    }
                    put(name, lists.isEmpty() || lists.size() > LOOP_LIMIT ? null
                            : new ListChoices(lists));
                } else if(paths.stream().anyMatch(path -> !Objects.equals(value, path.get(name)) || !path.containsKey(name))) {
                    Set<String> names = new TreeSet<>();
                    for(State path : paths) {
                        Object option = path.get(name);
                        if(option instanceof String text) names.add(text);
                        else if(option instanceof KeywordChoices choices && !choices.dataDriven) names.addAll(choices.names);
                        else { names.clear(); break; }
                    }
                    put(name, names.size() > 1 && names.size() <= LOOP_LIMIT
                            ? new KeywordChoices(Collections.unmodifiableSet(names), false) : null);
                }
                else put(name, value);
                if(get(name) == null && paths.stream().anyMatch(path -> path.get(name) != null))
                    origins.put(name, List.of("undecidable_branch"));
                else if(get(name) == null && paths.get(0).origins.containsKey(name))
                    origins.put(name, paths.get(0).origins.get(name));
            }
            for(String name : scoped)
                if(get(name) != null && paths.stream().allMatch(path -> path.scopedValues.containsKey(name)))
                    scopedValues.put(name, get(name));
        }
        void invalidate() {
            invalidations++;
            scopeIncomplete |= scopedWrites != null;
            replaceAll((name, value) -> null);
            dictionaryWrites.clear();
            dictionaryBases.clear();
            localDictionaries.clear();
            globalLists.clear();
            scopedValues.clear();
            unknownGlobals = true;
            searchOrder = List.of();
            environment.clear();
            unknownEnvironment = true;
        }

        void forgetUnknownUserEffects() {
            var locals = new HashMap<String, Object>();
            forEach((name, value) -> {
                if(!scopedValues.containsKey(name) && immutableSetupValue(value)) locals.put(name, value);
            });
            invalidate();
            putAll(locals);
            filesMayHaveChanged = true;
        }
    }

    public static Result observedLoopEntry(Map<String, Object> arguments, Map<String, Object> scope, String iterator, long row) {
        var entry = new State();
        entry.filesMayHaveChanged = SuiteAnalysisContext.filesMayHaveChanged();
        entry.putAll(scope);
        entry.scopedValues.putAll(scope);
        entry.putAll(arguments);
        entry.put(iterator, row);
        return new Result(entry);
    }

    /** Opaque, read-only result shared only within one test's analysis. */
    public static final class Result {
        private final State state;
        private Result(State state) { this.state = state; }
    }
}
