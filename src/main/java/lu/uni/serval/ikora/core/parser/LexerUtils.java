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
package lu.uni.serval.ikora.core.parser;

import lu.uni.serval.ikora.core.model.Token;
import lu.uni.serval.ikora.core.model.Tokens;
import lu.uni.serval.ikora.core.utils.StringUtils;
import org.apache.commons.lang3.tuple.Pair;

import java.io.IOException;

public class LexerUtils {
    private LexerUtils(){}

    public static Tokens tokenize(LineReader reader) throws IOException {
        Tokens tokens = reader.canonicalize(tokenize(reader.getCurrent()));

        while (reader.readLine().isValid()) {
            Line line = reader.getCurrent();

            if (ignore(line.getText())) {
                continue;
            }

            Tokens nextTokens = reader.canonicalize(tokenize(line));

            if (!isContinuation(nextTokens)) {
                break;
            }

            tokens.addAll(nextTokens);
        }

        return tokens;
    }

    static Tokens peek(Line line) {
        return tokenize(line);
    }

    static boolean isBlock(String value) {
        return isBlock(value, "(.+)");
    }

    static boolean isBlock(String value, String name){
        if(value == null) return false;
        if(value.startsWith("|")) value = value.replaceFirst("^\\|(?U)\\s*", "");
        value = java.util.regex.Pattern.compile("(?U)\\s{2,}|\\t|\\s+\\|(?:\\s+|$)").split(value, 2)[0];
        value = value.replaceAll("(?U)\\s+", "");
        name = name.replace(" ", "");
        String regex = String.format("(?U)^\\*+(\\s*)%s(\\s*)(\\**)(\\s*)", name);
        return StringUtils.matchesIgnoreCase(value, regex);
    }

    static boolean isEmpty(String line) {
        if(isPipe(line)) return tokenizePipe(new Line(line, 0, false, false)).asList().stream().allMatch(Token::isDelimiter);
        return line == null || line.matches("(?U)\\s*");
    }

    static boolean isComment(String line){
        if(isPipe(line)) return tokenizePipe(new Line(line, 0, false, false)).asList().stream()
                .filter(t -> !t.isDelimiter()).findFirst().map(Token::isComment).orElse(false);
        return line != null && line.replaceFirst("(?U)^\\s+", "").startsWith("#");
    }

    static boolean ignore(String line){
        return isEmpty(line) || isComment(line);
    }

    static Pair<Token, Token> getKeyValuePair(Token token){
        int current = 0;
        int breakPosition = 0;
        boolean escape = false;

        for(char c: token.getText().toCharArray()){
            if(!escape && c == '='){
                break;
            }

            if(c == '\\'){
                breakPosition = ++current;
                escape = true;
                continue;
            }

            breakPosition = ++current;
            escape = false;
        }

        return Pair.of(token.extract(0, breakPosition), token.extract(Math.min(token.length(), ++breakPosition)));
    }

    private static boolean isContinuation(Tokens tokens){
        for(Token token: tokens){
            if(token.isDelimiter()) {
                continue;
            }

            return token.isContinuation();
        }

        return false;
    }

    private static Tokens tokenize(Line line){
        if(isPipe(line.getText())) return tokenizePipe(line);
        Tokens tokens = new Tokens();
        final String text = line.getText();
        final State state = new State();

        for(char c: text.toCharArray()){
            if(state.comment) {
                ++state.current;
                continue;
            }

            if(c != ' ' && c != '\t' && c != '\n' && c != '\r'
                    && (Character.isWhitespace(c) || Character.isSpaceChar(c) || c == '\u0085')) {
                ++state.spaces;
            } else switch (c){
                case '#':
                    if (!state.escape && (state.isNewToken() || text.substring(state.start, state.current).matches("(?U)\\s*"))){
                        tokens.add(createToken(line.getNumber(), state.start, text.substring(state.start, state.current)));
                        state.reset();
                        state.comment = true;
                    }
                    state.spaces = state.tabs = 0;
                    break;
                case ' ':
                    ++state.spaces;
                    break;
                case '\t':
                    ++state.tabs;
                    break;
                case '\n':
                case '\r':
                    tokens.add(createToken(line.getNumber(), state.start, text.substring(state.start, state.current)));
                    state.reset();
                    break;
                case '\\':
                    state.escape = true;
                default:
                    if(state.isNewToken()){
                        tokens.add(createToken(line.getNumber(), state.start, text.substring(state.start, state.current)));
                        state.start =  state.current;
                    }

                    state.spaces = state.tabs = 0;
            }

            if(c != '\\') state.escape = false;
            ++state.current;
        }

        if(state.current > state.start) tokens.add(createToken(line.getNumber(), state.start, text.substring(state.start, state.current)));

        return tokens;
    }

    private static boolean isPipe(String line) {
        return line != null && line.startsWith("|") && (line.length() == 1
                || Character.isWhitespace(line.charAt(1)) || Character.isSpaceChar(line.charAt(1)) || line.charAt(1) == '\u0085');
    }
    private static Tokens tokenizePipe(Line line) {
        Tokens tokens = new Tokens();
        String text = line.getText();
        java.util.regex.Matcher separator = java.util.regex.Pattern.compile("(?U)(?:^|\\s+)\\|(?:\\s+|$)").matcher(text);
        if(!separator.find()) return tokens;
        int position = separator.end(); // The framing pipe is not indentation.
        while(position < text.length()) {
            separator.region(position, text.length());
            boolean found = separator.find();
            int end = found ? separator.start() : text.length();
            String cell = text.substring(position, end);
            if(cell.trim().startsWith("#")) {
                tokens.add(new Token(text.substring(position), line.getNumber(), position, text.length(), Token.Type.COMMENT));
                break;
            }
            if(cell.isEmpty() && found) tokens.add(new Token("|", line.getNumber(), end, end + 1, Token.Type.DELIMITER));
            else tokens.add(createToken(line.getNumber(), position, cell));
            if(!found) break;
            position = separator.end();
        }
        return tokens;
    }

    private static Token createToken(int line, int offset, String text){
        String trimmed = text.replaceAll("(?U)^\\s+|\\s+$", "");

        Token.Type type;
        String value;

        if(trimmed.isEmpty() || trimmed.equals("\\")){
            value = text;
            type = Token.Type.DELIMITER;
        }
        else{
            value = trimmed;

            if(isBlock(value)){
                type = Token.Type.BLOCK;
            }
            else if(value.startsWith("#")){
                type = Token.Type.COMMENT;
            }
            else if(StringUtils.matchesIgnoreCase(value,"^:(\\s?)FOR")){
                type = Token.Type.FOR_LOOP;
            }
            else if(StringUtils.matchesIgnoreCase(value, "(?U)^((\\$|@|&)\\{)(.*)(\\})(\\s?)(=?)")
                    || value.matches("^[$@&]\\{.+}\\[.+](?:\\s*=)?$")){
                type = Token.Type.ASSIGNMENT;
            }
            else if(StringUtils.matchesIgnoreCase(value, "^\\.\\.\\.$")){
                type = Token.Type.CONTINUATION;
            }
            else{
                type = Token.Type.TEXT;
            }
        }

        return new Token(value, line, offset, offset + value.length(), type);
    }

    private static class State{
        int start = 0;
        int current = 0;
        int spaces = 0;
        int tabs = 0;
        boolean escape = false;
        boolean comment = false;

        void reset(){
            spaces = 0;
            tabs = 0;
            start = current;
        }

        boolean isNewToken(){
            return spaces > 1 || tabs > 0;
        }
    }
}
