package lu.uni.serval.ikora.core.model;

import java.util.*;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.regex.Pattern;
import lu.uni.serval.ikora.core.analytics.resolver.InvocationArguments;
import lu.uni.serval.ikora.core.analytics.resolver.ValueResolver;
import lu.uni.serval.ikora.core.libraries.builtin.keywords.*;

/** Summaries for acyclic counted loops with affine forwarding and direct scalar effects. */
public final class CountedLoopSummary {
    private static final String NAME = "[A-Za-z_]\\w*";
    private static final String INTEGER = "(0|[1-9]\\d{0,8})";
    private static final Pattern VARIABLE = Pattern.compile("\\$\\{(" + NAME + ")}");
    private static final Pattern NUMBER = Pattern.compile("\\$\\{" + INTEGER + "}");
    private static final Pattern WHILE = Pattern.compile("\\$(" + NAME + ")\\s*<\\s*" + INTEGER);
    private static final Pattern CONDITION = Pattern.compile("\\$(" + NAME + ")\\s*(?:%\\s*([1-9]\\d?))?\\s*(==|!=|<|<=|>|>=)\\s*" + INTEGER);
    private static final Pattern TERM = Pattern.compile("(?:(\\$" + NAME + "|" + INTEGER + ")(?:\\s*\\*\\s*" + INTEGER + ")?)");
    private static final int MAX_ROWS = 16;
    private static final int MIN_SUMMARY_LEAVES = 4096;
    private static final int MAX_OBSERVED_LEAVES = 100_000;

    record Linear(long coefficient, long offset) {
        static final Linear IDENTITY = new Linear(1, 0);
        static final Linear ZERO = new Linear(0, 0);
        long at(long value) { return Math.addExact(Math.multiplyExact(coefficient, value), offset); }
        Linear after(Linear input) { return new Linear(Math.multiplyExact(coefficient, input.coefficient), at(input.offset)); }
        Linear plus(Linear other) {
            return new Linear(Math.addExact(coefficient, other.coefficient), Math.addExact(offset, other.offset));
        }
    }

    record Condition(int modulus, String operator, long value) {
        boolean test(long input) {
            long actual = modulus == 0 ? input : input % modulus;
            return switch(operator) {
                case "==" -> actual == value;
                case "!=" -> actual != value;
                case "<" -> actual < value;
                case "<=" -> actual <= value;
                case ">" -> actual > value;
                default -> actual >= value;
            };
        }
    }

    record Selection(KeywordCall call, Keyword keyword) {}
    record Edge(Plan target, Linear input, KeywordCall invocation, List<Selection> calls, List<Selection> after,
                ControlBlock loop, String iterator, long row) {}
    record Choice(Selection assignment, Selection target, UserKeyword body, Selection noOperation) {}
    record Dispatch(Condition condition, Selection wrapper, Choice yes, Choice no) {}
    record Publication(String accumulator, String published, String prefix) {
        Map<String, Object> values(long value) { return Map.of(accumulator, value, published, prefix + value); }
    }

    record Plan(UserKeyword owner, String parameter, List<Selection> prologue, List<Edge> edges,
                Dispatch dispatch, Publication publication, Linear added, Linear largestInput, int modulus, int leaves) {}

    private final Plan plan;
    private final long input;
    private final Map<String, Object> incomingScope;
    private final Map<String, Object> outgoingScope;

    private CountedLoopSummary(Plan plan, long input, Map<String, Object> incomingScope, Map<String, Object> outgoingScope) {
        this.plan = plan;
        this.input = input;
        this.incomingScope = incomingScope;
        this.outgoingScope = outgoingScope;
    }

    static CountedLoopSummary bind(Plan plan, Map<String, Object> bindings, Map<String, Object> scope) {
        if(plan == null || plan.leaves < MIN_SUMMARY_LEAVES || plan.leaves > MAX_OBSERVED_LEAVES
                || !(bindings.get(plan.parameter) instanceof Number number)
                || !(number instanceof Long || number instanceof Integer) || number.longValue() < 0) return null;
        long input = number.longValue();
        try {
            plan.largestInput.at(input);
            Map<String, Object> writes = Map.of();
            if(plan.publication != null) {
                if(!(scope.get(plan.publication.accumulator) instanceof Number seed)
                        || !(seed instanceof Long || seed instanceof Integer) || seed.longValue() < 0) return null;
                writes = plan.publication.values(Math.addExact(seed.longValue(), plan.added.at(input)));
            }
            return new CountedLoopSummary(plan, input, scope, writes);
        } catch(ArithmeticException overflow) {
            return null;
        }
    }

    public Map<String, Object> writes() { return outgoingScope; }

    public int work() {
        Set<UserKeyword> seen = new HashSet<>();
        Deque<Plan> pending = new ArrayDeque<>();
        pending.add(plan);
        int work = 0;
        while(!pending.isEmpty()) {
            Plan next = pending.removeFirst();
            if(!seen.add(next.owner)) continue;
            work += next.owner.getSteps().size() + next.edges.size();
            next.edges.forEach(edge -> pending.addLast(edge.target));
        }
        return work;
    }

    public void visit(Consumer<UserKeyword> included, BiConsumer<KeywordCall, Keyword> selected, boolean observeInputs) {
        visit(plan, input, incomingScope, SuiteAnalysisContext.snapshot().getInvocation(), included, selected,
                observeInputs ? null : new HashSet<>());
    }

    private static Map<String, Object> visit(Plan plan, long input, Map<String, Object> scope, KeywordCall invocation, Consumer<UserKeyword> included,
                                              BiConsumer<KeywordCall, Keyword> selected, Set<List<Object>> visited) {
        if(visited != null && !visited.add(List.of(plan.owner, input % plan.modulus))) return scope;
        included.accept(plan.owner);
        try(var frame = visited == null ? SuiteAnalysisContext.forObservedBindings(invocation, plan.owner, plan.parameter, input, scope)
                : SuiteAnalysisContext.restore(SuiteAnalysisContext.snapshot())) {
            emit(plan.prologue, selected);
            if(plan.dispatch != null) {
                Dispatch dispatch = plan.dispatch;
                Choice choice = dispatch.condition.test(input) ? dispatch.yes : dispatch.no;
                emit(List.of(choice.assignment, dispatch.wrapper, choice.target), selected);
                included.accept(choice.body);
                try(var target = visited == null ? SuiteAnalysisContext.forObservedBindings(choice.target.call, choice.body, null, 0, scope)
                        : SuiteAnalysisContext.restore(SuiteAnalysisContext.snapshot())) {
                    emit(List.of(choice.noOperation), selected);
                }
            }
            if(plan.edges.isEmpty() && plan.publication != null && visited == null) {
                var next = new HashMap<>(scope);
                long old = ((Number) scope.get(plan.publication.accumulator)).longValue();
                next.putAll(plan.publication.values(Math.addExact(old, plan.added.at(input))));
                return next;
            }
            for(Edge edge : plan.edges) {
                try(var iteration = visited == null && edge.loop != null
                        ? SuiteAnalysisContext.forObservedIteration(edge.loop, edge.iterator, edge.row, scope)
                        : SuiteAnalysisContext.restore(SuiteAnalysisContext.snapshot())) {
                    emit(edge.calls, selected);
                    scope = visit(edge.target, edge.input.at(input), scope, edge.invocation, included, selected, visited);
                    emit(edge.after, selected);
                }
            }
            return scope;
        }
    }

    private static void emit(List<Selection> calls, BiConsumer<KeywordCall, Keyword> selected) {
        if(selected != null) calls.forEach(call -> selected.accept(call.call, call.keyword));
    }

    static Plan prove(UserKeyword user, Project project, Set<UserKeyword> active) {
        if(active.size() >= 32 || !active.add(user)) return null;
        try {
            if(user.getSetup().isPresent() || user.getTearDown().isPresent() || user.getArguments().size() != 1
                    || ValueResolver.hasVariable(user.getDefinitionToken())) return null;
            Argument argument = user.getArguments().get(0);
            String parameter = variable(argument.getName());
            if(parameter == null || argument.getTokens().asList().stream()
                    .anyMatch(token -> token.getText().contains(":") || token.getText().contains("="))) return null;
            var steps = user.getSteps();
            if(steps.size() == 3 && steps.get(0) instanceof Assignment) return publication(user, parameter, steps);
            if(steps.size() == 2 && steps.get(0) instanceof ControlBlock block && block.getKind() == ControlBlock.Kind.IF)
                return dispatch(user, parameter, block, steps.get(1));
            if(steps.size() == 2 && steps.get(0) instanceof Assignment assignment && steps.get(1) instanceof KeywordCall wrapper
                    && selected(wrapper, RunKeyword.class) != null) return wrapper(user, parameter, project, active, assignment, wrapper);
            return loop(user, parameter, project, active, steps);
        } catch(ArithmeticException overflow) {
            return null;
        } finally {
            active.remove(user);
        }
    }

    private static Plan loop(UserKeyword user, String parameter, Project project, Set<UserKeyword> active, List<Step> steps) {
        if(steps.isEmpty() || !(steps.get(steps.size() - 1) instanceof ControlBlock loop)) return null;
        List<Selection> prologue = new ArrayList<>();
        List<Selection> epilogue = List.of();
        List<Step> body = loop.getSteps();
        String iterator;
        long start, end;
        if(loop.getKind() == ControlBlock.Kind.FOR && steps.size() == 1 && loop.getLoopMode().equals("IN RANGE")
                && loop.getIterators().size() == 1 && loop.getArgumentList().size() == 1) {
            iterator = variable(loop.getIterators().get(0).getName());
            String bound = input(loop);
            if(!bound.matches(INTEGER) || loop.getIterators().get(0).getTokens().asList().stream()
                    .anyMatch(token -> token.getText().contains(":"))) return null;
            start = 0;
            end = Long.parseLong(bound);
        } else if(loop.getKind() == ControlBlock.Kind.WHILE && steps.size() == 2 && steps.get(0) instanceof Assignment init
                && !body.isEmpty() && body.get(body.size() - 1) instanceof Assignment advance) {
            var bound = WHILE.matcher(input(loop));
            Selection initial = selected(init, SetVariable.class), increment = selected(advance, Evaluate.class);
            if(!bound.matches() || initial == null || increment == null) return null;
            iterator = bound.group(1);
            var value = NUMBER.matcher(input(initial.call));
            if(!iterator.equals(assigned(init)) || !iterator.equals(assigned(advance)) || !value.matches()
                    || !input(increment.call).matches(Pattern.quote("$" + iterator) + "\\s*\\+\\s*1")) return null;
            start = Long.parseLong(value.group(1));
            end = Long.parseLong(bound.group(2));
            prologue.add(initial);
            epilogue = List.of(increment);
            body = body.subList(0, body.size() - 1);
        } else return null;
        if(iterator == null || key(iterator).equals(key(parameter)) || end <= start || end - start > MAX_ROWS
                || body.size() != 2 || !(body.get(0) instanceof Assignment next)) return null;
        Selection evaluate = selected(next, Evaluate.class);
        String forwarded = assigned(next);
        if(evaluate == null || forwarded == null || key(forwarded).equals(key(parameter)) || key(forwarded).equals(key(iterator))) return null;
        List<Edge> edges = new ArrayList<>();
        for(long row = start; row < end; row++) {
            Linear value = linear(input(evaluate.call), Map.of(parameter, Linear.IDENTITY, iterator, new Linear(0, row)));
            KeywordCall child = rowCall(body.get(1), iterator, row);
            Edge edge = edge(project, active, child, child == null ? null : stableTarget(child, child.getName()), forwarded, value,
                    List.of(evaluate), epilogue, loop, key(iterator), row);
            if(edge == null) return null;
            edges.add(edge);
        }
        var publication = edges.get(0).target.publication;
        if(writes(publication, iterator) || writes(publication, forwarded)) return null;
        return composite(user, parameter, prologue, edges);
    }

    private static Plan composite(UserKeyword user, String parameter, List<Selection> prologue, List<Edge> edges) {
        Linear added = Linear.ZERO, max = Linear.IDENTITY;
        Publication publication = edges.get(0).target.publication;
        if(writes(publication, parameter)) return null;
        int modulus = 1, leaves = 0;
        for(Edge edge : edges) {
            Plan child = edge.target;
            if(!Objects.equals(publication, child.publication)) return null;
            added = added.plus(child.added.after(edge.input));
            Linear bound = child.largestInput.after(edge.input);
            max = new Linear(Math.max(max.coefficient, bound.coefficient), Math.max(max.offset, bound.offset));
            modulus *= child.modulus / gcd(modulus, child.modulus);
            leaves += child.leaves;
            if(modulus > 64 || leaves > MAX_OBSERVED_LEAVES) return null;
        }
        return new Plan(user, key(parameter), List.copyOf(prologue), List.copyOf(edges), null, publication, added, max, modulus, leaves);
    }

    private static int gcd(int a, int b) { return b == 0 ? a : gcd(b, a % b); }

    private static KeywordCall rowCall(Step step, String iterator, long row) {
        if(step instanceof KeywordCall call) return call;
        if(!(step instanceof ControlBlock block) || block.getKind() != ControlBlock.Kind.IF) return null;
        Condition condition = condition(block, iterator);
        List<Step> arms = block.getSteps();
        if(condition == null || arms.size() != 2 || !(arms.get(0) instanceof KeywordCall yes)
                || !(arms.get(1) instanceof ControlBlock other) || other.getKind() != ControlBlock.Kind.ELSE
                || other.getSteps().size() != 1 || !(other.getSteps().get(0) instanceof KeywordCall no)) return null;
        return condition.test(row) ? yes : no;
    }

    private static Plan wrapper(UserKeyword user, String parameter, Project project, Set<UserKeyword> active,
                                Assignment assignment, KeywordCall wrapper) {
        Selection set = selected(assignment, SetVariable.class), run = selected(wrapper, RunKeyword.class);
        String alias = assigned(assignment);
        if(set == null || run == null || alias == null || key(alias).equals(key(parameter))
                || !(nested(wrapper) instanceof KeywordCall child)) return null;
        if(!alias.equals(variable(child.getName())) || !input(set.call).matches("[\\w -]+")) return null;
        var target = stableTarget(child, input(set.call));
        Edge edge = edge(project, active, child, target, parameter, Linear.IDENTITY, List.of(), List.of(), null, null, 0);
        return edge == null || writes(edge.target.publication, alias) ? null
                : composite(user, parameter, List.of(set, run), List.of(edge));
    }

    private static Edge edge(Project project, Set<UserKeyword> active, KeywordCall call, Keyword target,
                             String argument, Linear value, List<Selection> preceding, List<Selection> after,
                             ControlBlock loop, String iterator, long row) {
        if(value == null || !(target instanceof UserKeyword user)
                || !Objects.equals(variable(input(call)), argument)) return null;
        Plan nested = project.countedLoopPlan(user, active);
        if(nested == null) return null;
        List<Selection> calls = new ArrayList<>(preceding);
        calls.add(new Selection(call, target));
        return new Edge(nested, value, call, List.copyOf(calls), after, loop, iterator, row);
    }

    private static Plan publication(UserKeyword user, String parameter, List<Step> steps) {
        var assign = (Assignment) steps.get(0);
        Selection evaluate = selected(assign, Evaluate.class);
        String sum = assigned(assign), acc = testVariable(steps.get(1)), published = testVariable(steps.get(2));
        if(evaluate == null || sum == null || acc == null || published == null || key(acc).equals(key(published))
                || key(acc).equals(key(parameter)) || key(published).equals(key(parameter))
                || key(sum).equals(key(parameter)) || key(sum).equals(key(acc)) || key(sum).equals(key(published))
                || !Objects.equals(sum, variable(input(steps.get(1))))) return null;
        var formula = input(evaluate.call).split("\\s*\\+\\s*", -1);
        List<String> terms = new ArrayList<>(List.of(formula));
        if(!terms.remove("$" + acc)) return null;
        Linear added = linear(String.join(" + ", terms), Map.of(parameter, Linear.IDENTITY));
        String text = input(steps.get(2)), suffix = "$" + '{' + sum + '}';
        if(added == null || !text.endsWith(suffix)) return null;
        String prefix = text.substring(0, text.length() - suffix.length());
        if(!prefix.matches("[\\w -]+")) return null;
        Publication publication = new Publication(key(acc), key(published), prefix);
        return new Plan(user, key(parameter), List.of(evaluate), List.of(), null, publication, added, Linear.IDENTITY, 1, 1);
    }

    private static Plan dispatch(UserKeyword user, String parameter, ControlBlock branch, Step step) {
        Condition condition = condition(branch, parameter);
        Selection wrapper = selected(step, RunKeyword.class);
        var arms = branch.getSteps();
        if(condition == null || condition.modulus == 0 || wrapper == null || !(nested(wrapper.call) instanceof KeywordCall child)
                || !child.getArgumentList().isEmpty() || arms.size() != 2 || !(arms.get(0) instanceof Assignment yes)
                || !(arms.get(1) instanceof ControlBlock other) || other.getKind() != ControlBlock.Kind.ELSE
                || other.getSteps().size() != 1 || !(other.getSteps().get(0) instanceof Assignment no)) return null;
        String name = variable(child.getName());
        if(name == null || !name.equals(assigned(yes)) || !name.equals(assigned(no))) return null;
        Choice first = choice(yes, child), second = choice(no, child);
        if(first == null || second == null) return null;
        return new Plan(user, key(parameter), List.of(), List.of(), new Dispatch(condition, wrapper, first, second),
                null, Linear.ZERO, Linear.IDENTITY, condition.modulus, 1);
    }

    private static Choice choice(Assignment assignment, KeywordCall child) {
        Selection set = selected(assignment, SetVariable.class);
        if(set == null || !input(set.call).matches("[\\w -]+")
                || !(stableTarget(child, input(set.call)) instanceof UserKeyword target)
                || !target.getArguments().isEmpty() || target.getSteps().size() != 1
                || target.getSetup().isPresent() || target.getTearDown().isPresent()
                || ValueResolver.hasVariable(target.getDefinitionToken())) return null;
        Selection noop = selected(target.getSteps().get(0), NoOperation.class);
        return noop == null || !noop.call.getArgumentList().isEmpty() ? null : new Choice(set, new Selection(child, target), target, noop);
    }

    private static Condition condition(ControlBlock block, String name) {
        var expression = CONDITION.matcher(input(block));
        if(!expression.matches() || !expression.group(1).equals(name)) return null;
        return new Condition(expression.group(2) == null ? 0 : Integer.parseInt(expression.group(2)),
                expression.group(3), Long.parseLong(expression.group(4)));
    }

    private static Linear linear(String text, Map<String, Linear> variables) {
        Linear total = Linear.ZERO;
        for(String cell : text.split("\\s*\\+\\s*", -1)) {
            var term = TERM.matcher(cell.strip());
            if(!term.matches()) return null;
            String token = term.group(1);
            Linear value = token.startsWith("$") ? variables.get(token.substring(1)) : new Linear(0, Long.parseLong(token));
            if(value == null) return null;
            long multiplier = term.group(3) == null ? 1 : Long.parseLong(term.group(3));
            total = total.plus(new Linear(Math.multiplyExact(multiplier, value.coefficient), Math.multiplyExact(multiplier, value.offset)));
        }
        return total;
    }

    private static Selection selected(Step step, Class<? extends Keyword> type) {
        KeywordCall call = step.getKeywordCall().orElse(null);
        Keyword keyword = call == null ? null : stableTarget(call, call.getName());
        return type.isInstance(keyword) ? new Selection(call, keyword) : null;
    }

    private static Keyword stableTarget(KeywordCall call, String name) {
        return call.resolveStableCandidate(SuiteAnalysisContext.current(), name).orElse(null);
    }

    private static SourceNode nested(KeywordCall wrapper) {
        return wrapper.getArgumentList().size() == 1 ? wrapper.getArgumentList().get(0).getDefinition() : null;
    }

    private static String assigned(Assignment assignment) {
        if(assignment.getLeftHandOperand().size() != 1) return null;
        Variable output = assignment.getLeftHandOperand().get(0);
        return output.getTokens().asList().stream().anyMatch(token -> token.getText().contains(":")) ? null : variable(output.getName());
    }

    private static String testVariable(Step step) {
        if(!(step instanceof ControlBlock block) || block.getKind() != ControlBlock.Kind.VAR
                || !block.getVariableScope().equals("TEST") || block.getDeclaration() == null) return null;
        Variable output = block.getDeclaration().getVariable();
        return output.getTokens().asList().stream().anyMatch(token -> token.getText().contains(":")) ? null : variable(output.getName());
    }

    private static String input(Step step) {
        return step.getArgumentList().size() == 1 ? InvocationArguments.text(step.getArgumentList().get(0).getDefinition()) : "";
    }

    private static String variable(String text) {
        var reference = VARIABLE.matcher(text);
        return reference.matches() ? reference.group(1) : null;
    }

    private static String key(String name) { return ValueResolver.getGenericVariableName("$" + '{' + name + '}'); }

    private static boolean writes(Publication publication, String name) {
        return publication != null && (key(name).equals(publication.accumulator) || key(name).equals(publication.published));
    }
}
