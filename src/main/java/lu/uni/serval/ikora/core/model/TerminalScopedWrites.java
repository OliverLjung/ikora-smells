package lu.uni.serval.ikora.core.model;

import java.util.*;
import java.util.regex.Pattern;
import lu.uni.serval.ikora.core.analytics.resolver.InvocationArguments;
import lu.uni.serval.ikora.core.analytics.resolver.ValueResolver;
import lu.uni.serval.ikora.core.libraries.builtin.keywords.*;

/** Proof for counted loops whose earlier writes are overwritten and cannot be read. */
final class TerminalScopedWrites {
    private static final String NAME = "[A-Za-z_]\\w*";
    private static final String INTEGER = "(?:0|[1-9]\\d{0,8})";
    private static final String OPERAND = "(?:\\$" + NAME + "|" + INTEGER + ")";
    private static final Pattern SCALAR = Pattern.compile("\\$\\{(" + NAME + ")}");
    private static final Pattern CONSTANT = Pattern.compile("\\$\\{(" + INTEGER + ")}");
    private static final Pattern UPPER_BOUND = Pattern.compile("\\$(" + NAME + ")\\s*<\\s*(" + INTEGER + ")");
    private static final Pattern ARITHMETIC = Pattern.compile(OPERAND + "(?:\\s*[-+*]\\s*" + OPERAND + ")*");
    private static final Pattern REFERENCE = Pattern.compile("\\$(" + NAME + ")");
    private static final Pattern ROBOT_REFERENCE = Pattern.compile("\\$\\{(" + NAME + ")}");

    record Plan(Set<String> writes, Map<Step, Project.TerminalLoop> loops) {}

    private TerminalScopedWrites() {}

    static Plan prove(UserKeyword user, Project project, Set<String> reads, Set<UserKeyword> active) {
        if(active.size() >= 64 || !active.add(user)) return null;
        try {
            if(user.getSetup().isPresent() || user.getTearDown().isPresent()
                    || ValueResolver.hasVariable(user.getDefinitionToken())) return null;
            var locals = new HashMap<String, Long>();
            for(Argument parameter : user.getArguments()) {
                var name = SCALAR.matcher(parameter.getDefinitionToken().getText());
                if(!name.matches() || parameter.getTokens().asList().stream()
                        .anyMatch(token -> token.getText().contains(":") || token.getText().contains("="))) return null;
                locals.put(normalize(name.group(1)), null);
            }
            Set<String> writes = new HashSet<>();
            Map<Step, Project.TerminalLoop> loops = new IdentityHashMap<>();
            for(Step step : user.getSteps()) {
                if(step instanceof Assignment assignment) {
                    if(!assignment(assignment, locals)) return null;
                } else if(step instanceof ControlBlock block && block.getKind() == ControlBlock.Kind.WHILE) {
                    var loop = countedLoop(block, locals, project, reads, active, writes);
                    if(loop == null) return null;
                    loops.put(block, loop);
                } else if(step instanceof ForLoop || step instanceof ControlBlock block && block.getKind() == ControlBlock.Kind.FOR) {
                    var loop = rangeLoop(step, locals, project, reads, active, writes);
                    if(loop == null) return null;
                    loops.put(step, loop);
                } else if(!scopeStep(step, locals, project, reads, active, writes)) return null;
            }
            return writes.isEmpty() ? null : new Plan(Set.copyOf(writes), Map.copyOf(loops));
        } finally {
            active.remove(user);
        }
    }

    private static Project.TerminalLoop countedLoop(ControlBlock block, Map<String, Long> locals,
                                                    Project project, Set<String> reads, Set<UserKeyword> active,
                                                    Set<String> writes) {
        var bound = UPPER_BOUND.matcher(singleInput(block));
        var body = block.getSteps();
        if(!bound.matches() || body.size() < 2 || !(body.get(body.size() - 1) instanceof Assignment advance)) return null;
        String counter = bound.group(1);
        String key = normalize(counter);
        Long first = locals.get(key);
        long end = Long.parseLong(bound.group(2));
        var update = advance.getKeywordCall().orElse(null);
        if(first == null || end <= first || end - first > 16 || !key.equals(assignmentName(advance))
                || update == null || !(update.getKeyword().orElse(null) instanceof Evaluate)
                || !singleInput(update).matches(Pattern.quote("$" + counter) + "\\s*\\+\\s*1")) return null;

        if(!loopBody(body.subList(0, body.size() - 1), counter, locals, project, reads, active, writes)) return null;
        // Later local expressions must not assume an old constant after this loop.
        locals.put(key, null);
        return new Project.TerminalLoop(key, first, end - 1, (int) (end - first));
    }

    private static Project.TerminalLoop rangeLoop(Step step, Map<String, Long> locals, Project project,
                                                  Set<String> reads, Set<UserKeyword> active, Set<String> writes) {
        Variable iterator;
        List<String> input;
        String mode;
        if(step instanceof ControlBlock block) {
            if(block.getIterators().size() != 1) return null;
            mode = block.getLoopMode();
            iterator = block.getIterators().get(0);
            input = block.getArgumentList().stream().map(a -> InvocationArguments.text(a.getDefinition())).toList();
        } else if(step instanceof ForLoop loop) {
            mode = loop.getInToken().getText();
            iterator = loop.getIterator();
            List<? extends SourceNode> cells = loop.getInterval() instanceof NodeList<?> list ? list : List.of(loop.getInterval());
            input = cells.stream().map(InvocationArguments::text).toList();
        } else return null;
        var variable = SCALAR.matcher(iterator.getName());
        if(!variable.matches() || locals.containsKey(normalize(variable.group(1))) || input.isEmpty()
                || iterator.getTokens().asList().stream().anyMatch(token -> token.getText().contains(":"))) return null;
        String key = normalize(variable.group(1));
        Project.TerminalLoop loop;
        if(mode.equals("IN RANGE") && input.size() <= 2 && input.stream().allMatch(value -> value.matches(INTEGER))) {
            long first = input.size() == 1 ? 0 : Long.parseLong(input.get(0));
            long end = Long.parseLong(input.get(input.size() - 1));
            if(end <= first || end - first > 16) return null;
            loop = new Project.TerminalLoop(key, first, end - 1, (int) (end - first));
        } else if(mode.equals("IN") && input.size() <= 16 && input.stream().allMatch(value -> CONSTANT.matcher(value).matches())) {
            long first = Long.parseLong(input.get(0).substring(2, input.get(0).length() - 1));
            String finalCell = input.get(input.size() - 1);
            loop = new Project.TerminalLoop(key, first, Long.parseLong(finalCell.substring(2, finalCell.length() - 1)), input.size());
        } else return null;
        locals.put(key, null);
        return loopBody(step.getSteps(), variable.group(1), locals, project, reads, active, writes)
                ? loop : null;
    }

    private static boolean loopBody(List<Step> body, String counter, Map<String, Long> locals, Project project,
                                    Set<String> reads, Set<UserKeyword> active, Set<String> writes) {
        var loopLocals = new HashMap<>(locals);
        Set<String> loopWrites = new HashSet<>();
        for(Step step : body) {
            if(step instanceof Assignment assignment) {
                if(!assignment(assignment, loopLocals)) return false;
            } else if(step instanceof ControlBlock branch && branch.getKind() == ControlBlock.Kind.IF) {
                if(!branch(branch, counter, loopLocals, project, reads, active, loopWrites)) return false;
            } else if(!scopeStep(step, loopLocals, project, reads, active, loopWrites)) return false;
        }
        writes.addAll(loopWrites);
        return !loopWrites.isEmpty();
    }

    private static boolean branch(ControlBlock branch, String counter, Map<String, Long> locals, Project project,
                                  Set<String> reads, Set<UserKeyword> active, Set<String> writes) {
        if(!singleInput(branch).matches(Pattern.quote("$" + counter)
                + "(?:\\s*%\\s*[1-9]\\d{0,8})?\\s*(?:==|!=|<=|>=|<|>)\\s*" + INTEGER)) return false;
        var body = branch.getSteps();
        if(body.isEmpty() || !(body.get(body.size() - 1) instanceof ControlBlock other)
                || other.getKind() != ControlBlock.Kind.ELSE) return false;
        Set<String> left = new HashSet<>(), right = new HashSet<>();
        for(Step step : body.subList(0, body.size() - 1))
            if(!scopeStep(step, locals, project, reads, active, left)) return false;
        for(Step step : other.getSteps())
            if(!scopeStep(step, locals, project, reads, active, right)) return false;
        if(!left.equals(right)) return false;
        writes.addAll(left);
        return true;
    }

    private static boolean scopeStep(Step step, Map<String, Long> locals, Project project, Set<String> reads,
                                     Set<UserKeyword> active, Set<String> writes) {
        if(step instanceof ControlBlock declaration && declaration.getKind() == ControlBlock.Kind.VAR
                && declaration.getDeclaration() != null && declaration.getVariableScope().equals("TEST")) {
            var name = SCALAR.matcher(declaration.getDeclaration().getVariable().getName());
            if(!name.matches() || declaration.getArgumentList().size() != 1) return false;
            String variable = normalize(name.group(1));
            if(reads.contains(variable) || !plainValue(singleInput(declaration), locals)) return false;
            writes.add(variable);
            return true;
        }
        if(!(step instanceof KeywordCall call)) return false;
        Keyword target = call.getKeyword().orElse(null);
        if(target instanceof RunKeyword) {
            if(!call.hasOnlySuiteTarget(target) || call.getArgumentList().isEmpty()
                    || !(call.getArgumentList().get(0).getDefinition() instanceof KeywordCall nested)) return false;
            call = nested;
            target = ValueResolver.hasVariable(nested.getDefinitionToken())
                    ? ScopedVariableReads.literalTarget(nested, nested.getName()) : nested.getKeyword().orElse(null);
        }
        if(target == null && !ValueResolver.hasVariable(call.getDefinitionToken())
                && call.hasOnlySuiteTarget(null) && call.getAllPotentialKeywords(Link.Import.STATIC).isEmpty()) return true;
        if(!(target instanceof UserKeyword callee) || !call.hasOnlySuiteTarget(callee)
                || call.getArgumentList().size() != callee.getArguments().size()) return false;
        for(Argument argument : call.getArgumentList()) {
            String text = InvocationArguments.text(argument.getDefinition());
            var variable = SCALAR.matcher(text);
            if(!CONSTANT.matcher(text).matches() && !(variable.matches() && locals.containsKey(normalize(variable.group(1)))))
                return false;
        }
        Plan nested = project.terminalScopePlan(callee, reads, active);
        if(nested == null) return false;
        writes.addAll(nested.writes());
        return true;
    }

    private static boolean assignment(Assignment assignment, Map<String, Long> locals) {
        String name = assignmentName(assignment);
        KeywordCall call = assignment.getKeywordCall().orElse(null);
        if(name == null || locals.containsKey(name) || call == null
                || !call.hasOnlySuiteTarget(call.getKeyword().orElse(null))) return false;
        String value = singleInput(call);
        var constant = CONSTANT.matcher(value);
        if(call.getKeyword().orElse(null) instanceof SetVariable) {
            if(constant.matches()) locals.put(name, Long.parseLong(constant.group(1)));
            // A plain literal can name a subsequently wrapped user keyword.
            else if(call.getArgumentList().size() != 1 || !value.matches("[\\w ]+")) return false;
            return true;
        }
        if(!(call.getKeyword().orElse(null) instanceof Evaluate) || !ARITHMETIC.matcher(value).matches()) return false;
        if(!REFERENCE.matcher(value).results().allMatch(ref -> locals.containsKey(normalize(ref.group(1))))) return false;
        locals.put(name, null);
        return true;
    }

    private static String assignmentName(Assignment assignment) {
        if(assignment.getLeftHandOperand().size() != 1) return null;
        var target = SCALAR.matcher(assignment.getLeftHandOperand().get(0).getName());
        return target.matches() ? normalize(target.group(1)) : null;
    }

    private static boolean plainValue(String value, Map<String, Long> locals) {
        var refs = ROBOT_REFERENCE.matcher(value);
        String raw = refs.replaceAll("");
        return !raw.matches("(?s).*[\\$%{}\\\\@&].*")
                && refs.reset().results().allMatch(ref -> locals.containsKey(normalize(ref.group(1))));
    }

    private static String singleInput(Step step) {
        return step.getArgumentList().size() == 1
                ? InvocationArguments.text(step.getArgumentList().get(0).getDefinition()).strip() : "";
    }

    private static String normalize(String name) {
        return ValueResolver.getGenericVariableName("$" + '{' + name + '}');
    }
}
