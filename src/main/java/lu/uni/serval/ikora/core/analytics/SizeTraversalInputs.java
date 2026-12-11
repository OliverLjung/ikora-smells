package lu.uni.serval.ikora.core.analytics;
/* SPDX-License-Identifier: Apache-2.0 */

import lu.uni.serval.ikora.core.analytics.resolver.InvocationArguments;
import lu.uni.serval.ikora.core.analytics.resolver.ValueResolver;
import lu.uni.serval.ikora.core.libraries.builtin.keywords.*;
import lu.uni.serval.ikora.core.model.*;

import java.util.*;
import java.util.regex.Pattern;

/** Finds the leading statements whose traversal is independent of scalar argument values. */
final class SizeTraversalInputs {
    private static final String NAME = "[a-zA-Z_]\\w*";
    private static final Pattern VARIABLE = Pattern.compile("\\$\\{(" + NAME + ")}");
    private static final Pattern SETTER_NAME = Pattern.compile("\\$(?:\\{(" + NAME + ")}|(" + NAME + "))");
    private static final Pattern ATOM = Pattern.compile("[\\w-]+");
    private static final Pattern CONDITION = Pattern.compile("'\\$\\{(" + NAME + ")}'\\s*(?:==|!=)\\s*'[\\w-]+'");
    private static final Pattern ARGUMENT = Pattern.compile("(?:[\\w .-]|=|\\$\\{" + NAME + "})*");

    static boolean hasLiteralRows(ControlBlock loop) {
        return "IN".equals(loop.getLoopMode()) && loop.getIterators().size() == 1
                && VARIABLE.matcher(loop.getIterators().get(0).getName()).matches()
                && loop.getIterators().get(0).getTokens().asList().stream().noneMatch(token -> token.getText().contains(":"))
                && !loop.getArgumentList().isEmpty()
                && loop.getArgumentList().stream().allMatch(arg -> ATOM.matcher(text(arg)).matches());
    }

    private record Proof(Set<String> scalarReads, Set<String> writes, Set<String> assignments, Set<String> indirectSetters) {
        void merge(Proof child) {
            scalarReads.addAll(child.scalarReads);
            writes.addAll(child.writes);
            assignments.addAll(child.assignments);
            indirectSetters.addAll(child.indirectSetters);
        }
    }
    private record Plan(Proof proof, int steps) {}
    private record Key(SourceFile suite, UserKeyword keyword) {}

    private final Map<Key, Optional<Plan>> proofs = new HashMap<>();

    int independentPrefix(SourceFile suite, UserKeyword keyword) {
        var plan = prove(suite, keyword, new HashSet<>());
        return plan == null ? 0 : plan.steps();
    }

    private Plan prove(SourceFile suite, UserKeyword keyword, Set<UserKeyword> active) {
        var key = new Key(suite, keyword);
        var cached = proofs.get(key);
        if(cached != null) return cached.orElse(null);
        if(active.size() >= 32 || !active.add(keyword)) return null;
        var proof = new Proof(new HashSet<>(), new HashSet<>(), new HashSet<>(), new HashSet<>());
        try {
            Set<String> scalarNames = new HashSet<>();
            for(Argument arg : keyword.getArguments()) {
                var name = VARIABLE.matcher(arg.getDefinitionToken().getText());
                if(!name.matches() || arg.getTokens().asList().stream()
                        .anyMatch(token -> token.getText().contains("=") || token.getText().contains(":"))) return null;
                scalarNames.add(normalize(name.group(1)));
            }
            if(keyword.getSetup().isPresent() || keyword.getTearDown().isPresent()
                    || ValueResolver.hasVariable(keyword.getDefinitionToken())) return null;
            int steps = 0;
            for(Step step : keyword.getSteps()) {
                if(!scan(suite, List.of(step), scalarNames, Set.of(), proof, active)
                        || !Collections.disjoint(proof.scalarReads(), proof.writes())
                        || !Collections.disjoint(proof.assignments(), proof.indirectSetters())) break;
                steps++;
            }
            var plan = new Plan(proof, steps);
            proofs.put(key, Optional.of(plan));
            return plan;
        } finally {
            active.remove(keyword);
            proofs.putIfAbsent(key, Optional.empty());
        }
    }

    private boolean scan(SourceFile suite, List<Step> steps, Set<String> scalars, Set<String> iterators,
                         Proof proof, Set<UserKeyword> active) {
        for(Step step : steps) {
            if(step instanceof ControlBlock block) {
                var nested = iterators;
                switch(block.getKind()) {
                    case FOR -> {
                        if(!hasLiteralRows(block)) return false;
                        String name = block.getIterators().get(0).getName();
                        nested = new HashSet<>(iterators);
                        nested.add(normalize(name.substring(2, name.length() - 1)));
                    }
                    case IF, ELSE_IF -> {
                        if(block.getArgumentList().size() != 1) return false;
                        var match = CONDITION.matcher(text(block.getArgumentList().get(0)));
                        if(!match.matches() || !iterators.contains(normalize(match.group(1)))) return false;
                        proof.scalarReads().add(normalize(match.group(1)));
                    }
                    case ELSE -> { }
                    default -> { return false; }
                }
                if(!scan(suite, block.getSteps(), scalars, nested, proof, active)) return false;
                continue;
            }

            if(step instanceof Assignment assignment) {
                for(Variable variable : assignment.getLeftHandOperand()) {
                    var name = VARIABLE.matcher(variable.getName());
                    if(!name.matches()) return false;
                    String assigned = normalize(name.group(1));
                    proof.writes().add(assigned);
                    proof.assignments().add(assigned);
                }
            } else if(!(step instanceof KeywordCall)) return false;
            var call = step.getKeywordCall().orElse(null);
            if(call == null || ValueResolver.hasVariable(call.getDefinitionToken())
                    || !TestSizeCalculator.summarySafeNode(step)) return false;
            var selected = call.resolveStableCandidate(suite, call.getDefinitionToken().getText()).orElse(null);
            if(selected instanceof UserKeyword child) {
                if(child.getArguments().size() != call.getArgumentList().size()) return false;
                for(Argument arg : call.getArgumentList())
                    if(!readScalar(text(arg), scalars, iterators, proof)) return false;
                var childPlan = prove(suite, child, active);
                if(childPlan == null || childPlan.steps() != child.getSteps().size()) return false;
                proof.merge(childPlan.proof());
            } else {
                if(!TestSizeCalculator.selectionIndependentLeaf(call, selected)) return false;
                if(!(selected instanceof Evaluate) && call.getArgumentList().stream().anyMatch(arg -> !ARGUMENT.matcher(text(arg)).matches()
                        && !SETTER_NAME.matcher(text(arg)).matches())) return false;
                if(selected instanceof SetSuiteVariable || selected instanceof SetTestVariable) {
                    if(call.getArgumentList().size() != 2
                            || !readScalar(text(call.getArgumentList().get(1)), scalars, iterators, proof)) return false;
                    var name = SETTER_NAME.matcher(text(call.getArgumentList().get(0)));
                    if(!name.matches()) return false;
                    String assigned = normalize(name.group(1) == null ? name.group(2) : name.group(1));
                    proof.writes().add(assigned);
                    // A braced name can be redirected by a value supplied by an earlier assignment.
                    if(name.group(1) != null) proof.indirectSetters().add(assigned);
                }
            }
        }
        return true;
    }

    private static boolean readScalar(String text, Set<String> scalars, Set<String> iterators, Proof proof) {
        if(ATOM.matcher(text).matches()) return true;
        var name = VARIABLE.matcher(text);
        if(!name.matches()) return false;
        String normalized = normalize(name.group(1));
        if(!scalars.contains(normalized) && !iterators.contains(normalized)) return false;
        proof.scalarReads().add(normalized);
        return true;
    }

    private static String text(Argument arg) { return InvocationArguments.text(arg.getDefinition()); }
    private static String normalize(String name) { return ValueResolver.getGenericVariableName(name); }
}
