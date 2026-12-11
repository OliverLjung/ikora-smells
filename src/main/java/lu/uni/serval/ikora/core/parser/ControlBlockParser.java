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

import lu.uni.serval.ikora.core.error.ErrorManager;
import lu.uni.serval.ikora.core.model.*;
import lu.uni.serval.ikora.core.types.UnresolvedType;
import java.io.IOException;
import java.util.*;

final class ControlBlockParser {
    private ControlBlockParser() {}
    private static String text(Token token) { return token.getText().replaceAll("(?U)\\s", " "); }
    static boolean isStart(Token token) {
        return Arrays.asList("FOR", "IF", "WHILE", "TRY", "EXCEPT", "FINALLY", "GROUP", "VAR", "RETURN", "BREAK", "CONTINUE", "END", "ELSE", "ELSE IF").contains(text(token));
    }
    private static void error(LineReader reader, Token token, String message, ErrorManager errors) {
        errors.registerSyntaxError(reader.getSource(), message, Range.fromToken(token));
    }
    private static SourceNode argumentValue(Token token) {
        return VariableParser.parse(token).map(SourceNode.class::cast).orElseGet(() -> new Literal(token));
    }
    private static ControlBlock create(Token token, ControlBlock.Kind kind, List<Token> values) {
        ControlBlock block = new ControlBlock(token, kind);
        for(Token value: values) block.addArgument(new Argument(argumentValue(value), UnresolvedType.get(), block.getArgumentList().size()));
        return block;
    }
    static Step parse(int indent, LineReader reader, Token first, List<Token> tokens, ErrorManager errors) throws IOException {
        String name = text(first);
        if(name.equals("IF")) return parseIf(indent, reader, first, tokens, Collections.emptyList(), errors);
        if(name.equals("TRY")) return parseTry(indent, reader, first, tokens, errors);
        if(name.equals("GROUP")) {
            ControlBlock group = create(first, ControlBlock.Kind.GROUP, tokens);
            if(tokens.size() > 1) error(reader, first, "GROUP accepts at most one name", errors);
            readBody(indent, reader, group, false, errors);
            if(group.getSteps().isEmpty()) error(reader, first, "GROUP requires a body", errors);
            return group;
        }
        if(name.equals("VAR")) {
            ControlBlock block = create(first, ControlBlock.Kind.VAR, Collections.emptyList());
            Optional<Variable> variable = tokens.isEmpty() ? Optional.empty() : VariableAssignmentParser.parseName(tokens.get(0));
            if(variable.isEmpty()) { error(reader, first, "VAR requires a scalar, list or dictionary variable name", errors); return block; }
            VariableAssignment declaration = new VariableAssignment(variable.get());
            block.setDeclarationSyntax(tokens.get(0).getText());
            List<Token> values = new ArrayList<>();
            Set<String> seen = new HashSet<>();
            for(Token token : tokens.subList(1, tokens.size())) {
                String text = token.getText();
                if(text.startsWith("scope=") || text.startsWith("separator=")) {
                    String[] option = text.split("=", 2);
                    if(!seen.add(option[0])) error(reader, token, "Duplicate VAR option", errors);
                    if(option[0].equals("scope")) {
                        boolean dynamicScope = option[1].contains("${") || option[1].contains("%{");
                        block.setVariableScope(dynamicScope ? option[1] : option[1].toUpperCase(Locale.ROOT));
                        if(!dynamicScope && !Arrays.asList("LOCAL", "TEST", "TASK", "SUITE", "SUITES", "GLOBAL").contains(block.getVariableScope()))
                            error(reader, token, "Invalid VAR scope", errors);
                    } else {
                        block.setValueSeparator(option[1]);
                        if(!(variable.get() instanceof ScalarVariable)) error(reader, token, "VAR separator is only valid for scalars", errors);
                    }
                } else values.add(token);
            }
            VariableAssignmentParser.parseValues(declaration, values.iterator(), reader, errors);
            block.setDeclaration(declaration);
            tokens.forEach(block::addToken);
            return block;
        }
        if(name.equals("WHILE")) {
            ControlBlock loop = create(first, ControlBlock.Kind.WHILE, tokens);
            int options = !tokens.isEmpty() && !tokens.get(0).getText().matches("(?:limit|on_limit|on_limit_message)=.*") ? 1 : 0;
            Set<String> seen = new HashSet<>();
            for(Token token : tokens.subList(options, tokens.size())) {
                String option = token.getText().split("=", 2)[0];
                if(!token.getText().matches("(?:limit|on_limit|on_limit_message)=.*") || !seen.add(option))
                    error(reader, token, "WHILE requires one condition and distinct limit/on_limit/on_limit_message options", errors);
            }
            readBody(indent, reader, loop, false, errors);
            if(loop.getSteps().isEmpty()) error(reader, first, "WHILE requires a body", errors);
            return loop;
        }
        if(name.equals("FOR")) {
            ControlBlock loop = create(first, ControlBlock.Kind.FOR, Collections.emptyList());
            int mode = 0;
            while(mode < tokens.size() && !Arrays.asList("IN", "IN RANGE", "IN ENUMERATE", "IN ZIP").contains(text(tokens.get(mode)))) mode++;
            if(mode == 0 || mode == tokens.size()) {
                error(reader, first, "FOR requires scalar loop variables followed by IN, IN RANGE, IN ENUMERATE or IN ZIP", errors);
            }
            for(int i = 0; i < mode; i++) {
                Optional<Variable> variable = VariableAssignmentParser.parseName(tokens.get(i));
                if(variable.isPresent() && variable.get() instanceof ScalarVariable) loop.addIterator(variable.get());
                else error(reader, tokens.get(i), "FOR loop variable must be a scalar", errors);
            }
            if(mode < tokens.size()) {
                loop.setLoopMode(tokens.get(mode).replace(tokens.get(mode).getStartOffset(), tokens.get(mode).getEndOffset(), text(tokens.get(mode))));
                for(Token value: tokens.subList(mode + 1, tokens.size()))
                    loop.addArgument(new Argument(argumentValue(value), UnresolvedType.get(), loop.getArgumentList().size()));
                if(mode + 1 == tokens.size()) error(reader, first, "FOR requires iteration values", errors);
                if(loop.getLoopMode().equals("IN RANGE") && tokens.size() - mode - 1 > 3
                        && tokens.subList(mode+1,tokens.size()).stream().noneMatch(value -> value.getText().startsWith("@{")))
                    error(reader, first, "IN RANGE accepts one to three range values", errors);
            }
            readBody(indent, reader, loop, false, errors);
            return loop;
        }
        if(name.equals("RETURN")) return create(first, ControlBlock.Kind.RETURN, tokens);
        if(name.equals("BREAK") || name.equals("CONTINUE")) {
            if(!tokens.isEmpty()) error(reader, first, name + " does not accept arguments", errors);
            return create(first, ControlBlock.Kind.valueOf(name), tokens);
        }
        error(reader, first, "Unexpected " + name + " without a matching control block", errors);
        return new InvalidStep(first);
    }
    static ControlBlock parseIf(int indent, LineReader reader, Token first, List<Token> tokens, List<Token> assignment, ErrorManager errors) throws IOException {
        tokens = new ArrayList<>(tokens);
        tokens.removeIf(Token::isComment);
        if(tokens.isEmpty()) {
            error(reader, first, "IF requires a condition", errors);
            return create(first, ControlBlock.Kind.IF, tokens);
        }
        ControlBlock root = create(first, ControlBlock.Kind.IF, tokens.subList(0, 1));
        if(tokens.size() == 1) {
            if(!assignment.isEmpty()) error(reader, first, "Assignment requires inline IF", errors);
            readBody(indent, reader, root, true, errors);
            return root;
        }
        ControlBlock branch = root;
        int start = 1;
        boolean seenElse = false;
        while(start < tokens.size()) {
            int end = start;
            while(end < tokens.size() && !text(tokens.get(end)).equals("ELSE") && !text(tokens.get(end)).equals("ELSE IF")) end++;
            if(start == end) error(reader, first, "Inline IF branch requires a statement", errors);
            else {
                List<Token> statement = new ArrayList<>(assignment);
                statement.addAll(tokens.subList(start, end));
                Token label = statement.remove(0);
                // Inline branches are single statements and cannot open multiline blocks.
                if(Arrays.asList("FOR", "IF", "WHILE", "TRY", "GROUP").contains(label.getText()))
                    error(reader, label, "Inline IF branch cannot contain a control block", errors);
                else branch.addStep(StepParser.parse(indent, reader, label, statement.iterator(), false, errors));
            }
            if(end == tokens.size()) break;
            Token marker = tokens.get(end++);
            if(seenElse) error(reader, marker, "ELSE must be the last IF branch", errors);
            boolean otherwise = marker.getText().equals("ELSE");
            seenElse |= otherwise;
            List<Token> condition = Collections.emptyList();
            if(!otherwise) {
                if(end >= tokens.size()) { error(reader, marker, "ELSE IF requires a condition and statement", errors); break; }
                condition = tokens.subList(end, ++end);
            }
            branch = create(marker, otherwise ? ControlBlock.Kind.ELSE : ControlBlock.Kind.ELSE_IF, condition);
            root.addStep(branch);
            start = end;
            if(start == tokens.size()) error(reader, marker, "Inline IF branch requires a statement", errors);
        }
        return root;
    }
    private static ControlBlock parseTry(int indent, LineReader reader, Token first, List<Token> tokens, ErrorManager errors) throws IOException {
        ControlBlock root = create(first, ControlBlock.Kind.TRY, tokens);
        if(!tokens.isEmpty()) error(reader, first, "TRY does not accept arguments", errors);
        ControlBlock branch = root;
        boolean except = false, otherwise = false, finallySeen = false, catchAll = false;
        while(reader.getCurrent().isValid() && !LexerUtils.isBlock(reader.getCurrent().getText())) {
            if(reader.getCurrent().ignore()) { reader.readLine(); continue; }
            if(!LexerUtils.peek(reader.getCurrent()).first().isDelimiter()) break;
            Tokens line = LexerUtils.tokenize(reader);
            Iterator<Token> iterator = TokenScanner.from(line).skipTypes(Token.Type.DELIMITER, Token.Type.CONTINUATION, Token.Type.COMMENT).iterator();
            if(!iterator.hasNext()) continue;
            Token label = iterator.next();
            List<Token> values = new ArrayList<>(); iterator.forEachRemaining(values::add);
            String name = text(label);
            if(Arrays.asList("END", "EXCEPT", "ELSE", "FINALLY").contains(name)) {
                if(branch.getSteps().isEmpty()) error(reader, label, "TRY branches require a body", errors);
                if(name.equals("END")) {
                    if(!values.isEmpty()) error(reader, label, "END does not accept arguments", errors);
                    if(!except && !finallySeen) error(reader, first, "TRY requires EXCEPT or FINALLY", errors);
                    root.addToken(label); return root;
                }
                if(finallySeen) error(reader, label, "FINALLY must be the last TRY branch", errors);
                if(name.equals("EXCEPT")) {
                    if(otherwise || catchAll) error(reader, label, "EXCEPT cannot follow ELSE or a catch-all EXCEPT", errors);
                    except = true;
                    branch = create(label, ControlBlock.Kind.EXCEPT, Collections.emptyList());
                    int as = -1;
                    for(int i = 0; i < values.size(); i++) if(values.get(i).getText().equals("AS")) as = i;
                    if(as >= 0) {
                        Optional<Variable> variable = as + 2 == values.size() ? VariableParser.parse(values.get(as + 1)) : Optional.empty();
                        if(variable.isPresent() && variable.get() instanceof ScalarVariable) branch.addIterator(variable.get());
                        else error(reader, label, "EXCEPT AS requires one scalar variable at the end", errors);
                        values = new ArrayList<>(values.subList(0, as));
                    }
                    catchAll = values.isEmpty();
                    for(Token value : values) branch.addArgument(new Argument(argumentValue(value), UnresolvedType.get(), branch.getArgumentList().size()));
                } else {
                    if(!values.isEmpty()) error(reader, label, name + " does not accept arguments", errors);
                    if(name.equals("ELSE")) {
                        if(!except || otherwise) error(reader, label, "ELSE requires a preceding EXCEPT and may occur only once", errors);
                        otherwise = true;
                    } else finallySeen = true;
                    branch = create(label, name.equals("ELSE") ? ControlBlock.Kind.ELSE : ControlBlock.Kind.FINALLY, values);
                }
                root.addStep(branch);
            } else branch.addStep(StepParser.parse(indent, reader, label, values.iterator(), false, errors));
        }
        error(reader, first, "Missing END for TRY", errors);
        return root;
    }
    private static void readBody(int indent, LineReader reader, ControlBlock root, boolean conditional, ErrorManager errors) throws IOException {
        ControlBlock branch = root;
        boolean seenElse = false;
        while(reader.getCurrent().isValid() && !LexerUtils.isBlock(reader.getCurrent().getText())) {
            if(reader.getCurrent().ignore()) { reader.readLine(); continue; }
            Tokens peek = LexerUtils.peek(reader.getCurrent());
            // A new keyword/test at column zero is a recovery boundary for a missing END.
            if(!peek.first().isDelimiter()) break;
            Tokens line = LexerUtils.tokenize(reader);
            Iterator<Token> iterator = TokenScanner.from(line).skipTypes(Token.Type.DELIMITER, Token.Type.CONTINUATION, Token.Type.COMMENT).iterator();
            if(!iterator.hasNext()) continue;
            Token label = iterator.next();
            List<Token> values = new ArrayList<>();
            iterator.forEachRemaining(values::add);
            String name = text(label);
            if(name.equals("END")) {
                if(!values.isEmpty()) error(reader, label, "END does not accept arguments", errors);
                root.addToken(label);
                return;
            }
            if(name.equals("ELSE") || name.equals("ELSE IF")) {
                if(!conditional || seenElse) error(reader, label, "Unexpected " + name + " branch", errors);
                if(name.equals("ELSE")) {
                    seenElse = true;
                    if(!values.isEmpty()) error(reader, label, "ELSE does not accept arguments", errors);
                } else if(values.size() != 1) error(reader, label, "ELSE IF requires exactly one condition", errors);
                branch = create(label, name.equals("ELSE") ? ControlBlock.Kind.ELSE : ControlBlock.Kind.ELSE_IF, values);
                root.addStep(branch);
            } else {
                branch.addStep(StepParser.parse(indent, reader, label, values.iterator(), false, errors));
            }
        }
        error(reader, root.getDefinitionToken(), "Missing END for " + root.getName(), errors);
    }
}
