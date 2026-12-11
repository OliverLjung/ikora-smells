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

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lu.uni.serval.ikora.core.model.*;
import java.io.*;
import java.util.*;
import java.util.regex.*;

/** Read Robot data without losing physical source coordinates in Markdown. */
public class LineReader implements AutoCloseable {
    private final LineNumberReader reader;
    private final Source source;
    private final SourceFile sourceFile;
    private final boolean markdown;
    private Line current;
    private Pattern fenceClose;
    private int fenceIndent;
    private final Map<Integer,Integer> offsets=new HashMap<>();
    private String section="";
    private final Map<String,String> headers=new HashMap<>(),settings=new HashMap<>();
    private final Map<String,Pattern> prefixPatterns=new HashMap<>();
    private final Map<String,String> prefixTypes=new HashMap<>();
    private final Set<String> prefixes=new TreeSet<>(Comparator.comparingInt(String::length).reversed().thenComparing(Comparator.naturalOrder()));
    private static final Map<String,JsonNode> languages=loadLanguages();

    public LineReader(File file) throws IOException { this(new Source(file),null); }
    public LineReader(String data) { this.source=new Source(data);sourceFile=null;reader=new LineNumberReader(new StringReader(data));markdown=false;addLanguage("en"); }
    public LineReader(SourceFile file) throws IOException { this(file.getSource(),file); }
    LineReader(Source source,SourceFile file) throws IOException {
        this.source=source;sourceFile=file;
        reader=new LineNumberReader(source.isInMemory()?new StringReader(source.asString()):lu.uni.serval.ikora.core.utils.FileUtils.getUnicodeReader(source.asFile()));
        String name=source.getName().toLowerCase(Locale.ROOT);
        markdown=!source.isInMemory() && (name.endsWith(".md")||name.endsWith(".markdown"));
        addLanguage("en");
    }
    private static Map<String,JsonNode> loadLanguages() {
        try(InputStream input=LineReader.class.getResourceAsStream("/robot-languages.json")) {
            Map<String,JsonNode> result=new HashMap<>();
            for(JsonNode language:new ObjectMapper().readTree(input).get("languages")) {
                result.put(language.get("code").asText().toLowerCase(Locale.ROOT),language);
                result.put(language.get("name").asText().toLowerCase(Locale.ROOT),language);
            }
            return result;
        } catch(IOException e) { throw new IllegalStateException("Cannot load Robot language catalog",e); }
    }
    private static String key(String value) { return value.replaceAll("(?U)[\\s_]","").toLowerCase(Locale.ROOT); }
    private void addLanguage(String name) {
        JsonNode language=languages.get(name.strip().toLowerCase(Locale.ROOT));
        if(language==null) throw new IllegalArgumentException("Unknown built-in Robot language: "+name);
        language.get("headers").fields().forEachRemaining(entry -> headers.put(key(entry.getKey()),entry.getValue().asText()));
        language.get("settings").fields().forEachRemaining(entry -> settings.put(key(entry.getKey()),entry.getValue().asText()));
        language.get("prefixes").forEach(value -> {
            String prefix=value.asText();prefixes.add(prefix);
            prefixPatterns.computeIfAbsent(prefix,p -> Pattern.compile("(?iuU)^"+java.util.Arrays.stream(p.split(" ")).map(Pattern::quote).collect(java.util.stream.Collectors.joining("\\s+"))+"\\s+"));
        });
        language.get("prefixTypes").fields().forEachRemaining(entry -> prefixTypes.put(key(entry.getKey()),entry.getValue().asText()));
    }
    public Line readLine() throws IOException {
        String text=reader.readLine();int number=reader.getLineNumber();
        if(markdown && text!=null) {
            if(fenceClose==null) {
                Matcher open=Pattern.compile("(?U)^(\\s*)(`{3,}|~{3,})\\s*(\\S+)").matcher(text);
                if(open.find() && Set.of("robotframework","robot").contains(open.group(3).toLowerCase(Locale.ROOT))) {
                    fenceClose=Pattern.compile("(?U)\\s*"+Pattern.quote(open.group(2).substring(0,1))+"{"+open.group(2).length()+",}\\s*");
                    fenceIndent=open.group(1).length();
                }
                text="";
            } else if(fenceClose.matcher(text).matches()) { fenceClose=null;text=""; }
            else {
                int whitespace=0;while(whitespace<text.length() && (Character.isWhitespace(text.charAt(whitespace)) || Character.isSpaceChar(text.charAt(whitespace)) || text.charAt(whitespace)=='\u0085')) whitespace++;
                int offset=Math.min(whitespace,fenceIndent);offsets.put(number,offset);text=text.substring(offset);
            }
        }
        if(text!=null && section.isEmpty() && text.strip().toLowerCase(Locale.ROOT).startsWith("language:")) {
            String value=text.strip().substring("language:".length()).split("#",2)[0];
            try { for(String language:value.split(",")) addLanguage(language); }
            catch(IllegalArgumentException e) { throw new IOException(e.getMessage(),e); }
            text="";
        }
        current=new Line(text,number,LexerUtils.isComment(text),LexerUtils.isEmpty(text));
        if(current.isValid() && sourceFile!=null) sourceFile.addLine(current);
        return current;
    }
    Tokens canonicalize(Tokens tokens) {
        Tokens result=new Tokens();boolean first=true;int cell=0;
        boolean definitionLine=tokens.getIndentSize()==0 && !tokens.isEmpty() && !tokens.first().isBlock()
                && Set.of("Test Cases","Tasks","Keywords").contains(section);
        for(Token token:tokens) {
            String text=token.getText();
            if(first && !token.isDelimiter() && !token.isComment()) {
                first=false;
                if(token.isBlock()) {
                    String name=text.replaceAll("^\\*+|\\*+$","").strip();
                    String canonical=headers.get(key(name));
                    section=canonical==null?name:canonical;
                    if(canonical!=null) text="*** "+canonical+" ***";
                } else if(section.equals("Settings")) text=settings.getOrDefault(key(text),text);
                else if(tokens.getIndentSize()>0 && text.startsWith("[") && text.endsWith("]")) {
                    String label=text.substring(1,text.length()-1);text="["+settings.getOrDefault(key(label),label)+"]";
                }
            }
            if(!token.isDelimiter() && !token.isComment()) {
                if(definitionLine && cell==1 && text.startsWith("[") && text.endsWith("]")) {
                    String label=text.substring(1,text.length()-1);text="["+settings.getOrDefault(key(label),label)+"]";
                }
                cell++;
            }
            int offset=offsets.getOrDefault(token.getLine(),0);
            result.add(offset==0 && text.equals(token.getText()) ? token : new Token(text,token.getLine(),token.getStartOffset()+offset,token.getEndOffset()+offset,token.getType()));
        }
        return result;
    }
    Token localizedBddName(Token token) {
        String text=token.getText();
        for(String prefix:prefixes) {
            if(Set.of("given","when","then","and","but").contains(prefix.toLowerCase(Locale.ROOT)) && !Gherkin.getCleanName(token).getText().equals(text)) continue;
            Matcher match=prefixPatterns.get(prefix).matcher(text);
            if(match.find()) return token.extract(match.end());
        }
        return token;
    }
    Gherkin localizedGherkin(Token original,Token clean) {
        String prefix=original.getText().substring(0,original.getText().length()-clean.getText().length()).strip();
        String kind=prefixTypes.getOrDefault(key(prefix),"GIVEN");
        Token sourceToken=new Token(prefix,original.getLine(),original.getStartOffset(),clean.getStartOffset(),original.getType());
        return new Gherkin(Token.fromString(kind)) { @Override public Token getToken() { return sourceToken; } };
    }
    public Line getCurrent() { return current; }
    public Source getSource() { return source; }
    @Override public void close() throws IOException { reader.close(); }
}
