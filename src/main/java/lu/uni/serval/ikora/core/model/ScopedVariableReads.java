package lu.uni.serval.ikora.core.model;

import java.util.*;
import java.util.regex.Pattern;
import lu.uni.serval.ikora.core.analytics.resolver.InvocationArguments;
import lu.uni.serval.ikora.core.analytics.resolver.ValueResolver;
import lu.uni.serval.ikora.core.libraries.builtin.keywords.*;
import lu.uni.serval.ikora.core.utils.Ast;

/** Proves which scope inputs can be observed by a directly accessed Robot program. */
final class ScopedVariableReads {
    private static final Pattern REFERENCE = Pattern.compile("\\$\\{([\\w ]+)}|\\$(\\w+)");
    private static final Pattern ARITHMETIC = Pattern.compile("(?:\\$\\w+|[\\d\\s+*/%<>=!().-])+");
    private static final Pattern BARE_SCOPE_NAME = Pattern.compile("\\$([\\w -]+)");

    private ScopedVariableReads() {}

    static Optional<Set<String>> scan(Project project) {
        Set<String> reads = new HashSet<>();
        Deque<SourceNode> pending = new ArrayDeque<>(project.getFiles().values());
        Set<SourceNode> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        try(var context = SuiteAnalysisContext.restore(null)) {
            while(!pending.isEmpty()) {
                SourceNode node = pending.removeLast();
                if(!seen.add(node)) continue;
                if(node instanceof Settings settings && (!settings.getVariableFiles().isEmpty()
                        || settings.getLibraries().stream().anyMatch(library -> !library.getName().equalsIgnoreCase("BuiltIn"))
                        || settings.getResources().stream().anyMatch(resource -> resource.getTarget().isEmpty()))) return Optional.empty();
                if(node instanceof KeywordCall call) {
                    if(!directCall(call) || !references(call, call.getDefinitionToken().getText(), reads)) return Optional.empty();
                } else if(node instanceof Argument argument && !(argument.getDefinition() instanceof KeywordCall)
                        && !references(argument, InvocationArguments.text(argument.getDefinition()), reads)) return Optional.empty();
                pending.addAll(node.getAstChildren());
            }
        }
        return Optional.of(Set.copyOf(reads));
    }

    private static boolean directCall(KeywordCall call) {
        if(call instanceof TemplateCall) return false;
        String text = call.getDefinitionToken().getText();
        if(ValueResolver.hasVariable(call.getDefinitionToken())) {
            // An unassigned no-argument target cannot use an indirect lookup to return a value.
            if(Ast.getParentByType(call, Assignment.class).isPresent()) return false;
            if(call.getArgumentList().isEmpty()) return true;
            return REFERENCE.matcher(text).matches() && literalTarget(call, text) != null;
        }
        var targets = call.getAllPotentialKeywords(Link.Import.STATIC);
        if(targets.isEmpty()) return call.hasOnlySuiteTarget(null);
        return targets.stream().allMatch(target -> target instanceof UserKeyword
                || target instanceof NoOperation || target instanceof Log || target instanceof LogToConsole
                || target instanceof RunKeyword || target instanceof SetVariable || target instanceof SetTestVariable
                || target instanceof SetSuiteVariable || target instanceof SetGlobalVariable || target instanceof SetLocalVariable
                || target instanceof Evaluate && call.getArgumentList().size() == 1
                && ARITHMETIC.matcher(InvocationArguments.text(call.getArgumentList().get(0).getDefinition())).matches());
    }

    static UserKeyword literalTarget(KeywordCall call, String variable) {
        var wrapper = Ast.getParentByType(call, KeywordCall.class).orElse(null);
        if(wrapper == null || !(wrapper.getKeyword().orElse(null) instanceof RunKeyword run)
                || !wrapper.hasOnlySuiteTarget(run)) return null;
        var owner = Ast.getParentByType(wrapper, KeywordDefinition.class).orElse(null);
        if(owner == null || owner.getSteps().indexOf(wrapper) < 1) return null;
        Step preceding = owner.getSteps().get(owner.getSteps().indexOf(wrapper) - 1);
        if(!(preceding instanceof Assignment assignment) || assignment.getLeftHandOperand().size() != 1
                || !assignment.getLeftHandOperand().get(0).matches(Token.fromString(variable))) return null;
        var setter = preceding.getKeywordCall().orElse(null);
        if(setter == null || !(setter.getKeyword().orElse(null) instanceof SetVariable set)
                || !setter.hasOnlySuiteTarget(set) || setter.getArgumentList().size() != 1)
            return null;
        String literal = InvocationArguments.text(setter.getArgumentList().get(0).getDefinition());
        return !ValueResolver.hasVariable(Token.fromString(literal))
                && call.resolveDynamicCandidate(literal).orElse(null) instanceof UserKeyword user ? user : null;
    }

    private static boolean references(SourceNode node, String text, Set<String> reads) {
        // A test's own reads do not affect what a called user keyword observes.
        boolean observedByKeyword = Ast.getParentByType(node, TestCase.class).isEmpty();
        // A scope setter can spell a name with spaces without braces.
        var bare = BARE_SCOPE_NAME.matcher(text);
        if(observedByKeyword && bare.matches()) reads.add(normalize(bare.group(1)));
        var variable = REFERENCE.matcher(text);
        int end = 0;
        while(variable.find()) {
            if(!plain(text.substring(end, variable.start()))) return false;
            String name = variable.group(1) == null ? variable.group(2) : variable.group(1);
            if(observedByKeyword) reads.add(normalize(name));
            end = variable.end();
        }
        return plain(text.substring(end));
    }

    private static String normalize(String name) {
        return ValueResolver.getGenericVariableName("$" + '{' + name + '}');
    }

    private static boolean plain(String text) {
        return text.chars().noneMatch(character -> character == '$' || character == '{'
                || character == '}' || character == '\\' || character == '@' || character == '&');
    }
}
