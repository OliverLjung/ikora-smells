package lu.uni.serval.ikora.core.analytics.resolver;

import java.nio.ByteBuffer;
import java.io.ByteArrayOutputStream;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Shared bounded string operations used by Robot keywords and literal expressions. */
final class ModeledText {
    static final int LIMIT = 2048;
    private static final Pattern SIMPLE_REGEX = Pattern.compile("\\^?[A-Za-z0-9 _/.-]*(?:[+*])?\\$?");
    // At most one repeated atom and no nested quantifiers or variable-width lookbehind.
    private static final Pattern BOUNDED_CAPTURE = Pattern.compile(
            "(?:[A-Za-z0-9 <>_-]|\\\\[\\[\\]])*\\(\\.[+*]\\??\\)(?:[A-Za-z0-9 <>_-]|\\\\[\\[\\]])*");
    private static final Pattern BOUNDED_CLASS = Pattern.compile("(?:\\(\\?<=([A-Za-z0-9_ =-]+)\\))?\\[[A-Za-z0-9_.-]+][+*]");
    private static final Pattern LITERAL_GROUPS = Pattern.compile("(?:\\([A-Za-z0-9 _-]+\\)){2,8}");
    private static final Pattern GROUP_REFERENCE = Pattern.compile("\\\\([1-9])(?![0-9])");
    private static final Pattern HTML_REFERENCE = Pattern.compile("&(#(?:[xX][0-9a-fA-F]{1,6}|[0-9]{1,7})|amp|lt|gt|quot|apos|nbsp);");
    private static final Pattern LINE_BREAK = Pattern.compile("\\r\\n|[\\n\\r\\u000b\\u000c\\u001c-\\u001e\\u0085\\u2028\\u2029]");
    private static final Pattern ARGUMENT_ESCAPE = Pattern.compile("\\$\\{\\\\n}|\\\\[nrt]");

    private ModeledText() {}

    record Regex(String pattern) {}
    record RegexMatch(List<String> groups) {}

    static Matcher regex(String text, String pattern) {
        if(text.length() > LIMIT || pattern.length() > 128
                || text.chars().anyMatch(c -> c < 32 && c != '\n' && c != '\t' || c >= 127)) return null;
        String body = pattern.startsWith("(") && pattern.endsWith(")") ? pattern.substring(1, pattern.length() - 1) : pattern;
        if((body.isEmpty() || !SIMPLE_REGEX.matcher(body).matches() || body.matches("\\^?[+*]\\$?"))
                && !BOUNDED_CAPTURE.matcher(pattern).matches() && !BOUNDED_CLASS.matcher(pattern).matches()
                && !LITERAL_GROUPS.matcher(pattern).matches()) return null;
        try { return Pattern.compile(pattern).matcher(text); }
        catch(java.util.regex.PatternSyntaxException invalid) { return null; }
    }

    static String expandMatch(Matcher match, String template) {
        if(GROUP_REFERENCE.matcher(template).replaceAll("").contains("\\")) return null;
        Matcher references = GROUP_REFERENCE.matcher(template);
        StringBuilder result = new StringBuilder();
        while(references.find()) {
            int group = Integer.parseInt(references.group(1));
            if(group > match.groupCount()) return null;
            references.appendReplacement(result, Matcher.quoteReplacement(match.group(group) == null ? "" : match.group(group)));
            if(result.length() > LIMIT) return null;
        }
        references.appendTail(result);
        return result.length() <= LIMIT ? result.toString() : null;
    }

    static String htmlUnescape(String text) {
        Matcher references = HTML_REFERENCE.matcher(text);
        StringBuilder result = new StringBuilder();
        int start = 0;
        for(int amp; (amp = text.indexOf('&', start)) >= 0;) {
            if(!references.region(amp, text.length()).lookingAt()) return null;
            String name = references.group(1);
            int point = switch(name) {
                case "amp" -> '&'; case "lt" -> '<'; case "gt" -> '>'; case "quot" -> '"';
                case "apos" -> '\''; case "nbsp" -> 160;
                default -> name.length() > 2 && (name.charAt(1) == 'x' || name.charAt(1) == 'X')
                        ? Integer.parseInt(name.substring(2), 16) : Integer.parseInt(name.substring(1));
            };
            // Python HTML decoding remaps or discards control and noncharacter references.
            if(point < 32 || point >= 127 && point < 160 || !Character.isValidCodePoint(point)
                    || point >= 0xd800 && point <= 0xdfff || point >= 0xfdd0 && point <= 0xfdef
                    || (point & 0xffff) >= 0xfffe) return null;
            result.append(text, start, amp).appendCodePoint(point);
            start = references.end();
        }
        return result.append(text, start, text.length()).toString();
    }

    // Default CSV dialect, one physical line per input string.
    private static final Pattern CSV_FIELD = Pattern.compile("\"((?:[^\"\r\n]++|\"\")*+)\"|([^,\"\r\n]*)");

    static List<String> csvRow(String row) {
        List<String> fields = new ArrayList<>();
        if(row.isEmpty()) return fields;
        Matcher field = CSV_FIELD.matcher(row);
        int start = 0;
        while(true) {
            if(fields.size() == InvocationArguments.LIST_LIMIT || !field.region(start, row.length()).lookingAt())
                throw new IllegalArgumentException();
            fields.add(field.group(1) == null ? field.group(2) : field.group(1).replace("\"\"", "\""));
            if(field.end() == row.length()) return fields;
            if(row.charAt(field.end()) != ',') throw new IllegalArgumentException();
            start = field.end() + 1;
        }
    }

    static java.util.Map<String, List<String>> queryParameters(String query) {
        var result = new java.util.LinkedHashMap<String, List<String>>();
        if(query.contains(";")) return null; // Separator semantics differ between Python versions.
        String[] pairs = query.replace('+', ' ').split("&", -1);
        if(pairs.length > InvocationArguments.LIST_LIMIT) return null;
        for(String pair : pairs) {
            int equal = pair.indexOf('=');
            if(equal < 0 || equal == pair.length() - 1) continue;
            String key = percentDecode(pair.substring(0, equal)), value = percentDecode(pair.substring(equal + 1));
            if(key == null || value == null) return null;
            result.computeIfAbsent(key, ignored -> new ArrayList<>()).add(value);
        }
        return result;
    }

    static Bytes base32(String encoded) {
        if(encoded.length() % 8 != 0 || !encoded.matches("[A-Z2-7]*={0,6}")) return null;
        int end = encoded.indexOf('=');
        if(end < 0) end = encoded.length();
        if(!List.of(0, 1, 3, 4, 6).contains(encoded.length() - end)) return null;
        var bytes = new ByteArrayOutputStream();
        int buffer = 0, bits = 0;
        for(int i = 0; i < end; i++) {
            char c = encoded.charAt(i);
            buffer = (buffer << 5) | (c >= 'A' ? c - 'A' : c - '2' + 26);
            bits += 5;
            if(bits >= 8) {
                bits -= 8;
                bytes.write(buffer >> bits);
            }
        }
        return new Bytes(bytes.toByteArray());
    }

    static Bytes base85(String text) {
        if(text.length() > LIMIT) return null;
        String alphabet = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz!#$%&()*+-;<=>?@^_`{|}~";
        var result = new java.io.ByteArrayOutputStream();
        for(int start = 0; start < text.length(); start += 5) {
            int count = Math.min(5, text.length() - start);
            long value = 0;
            for(int index = 0; index < 5; index++) {
                int digit = index < count ? alphabet.indexOf(text.charAt(start + index)) : 84;
                if(digit < 0) return null;
                value = value * 85 + digit;
            }
            if(value > 0xffff_ffffL) return null;
            for(int index = 0; index < count - 1; index++) result.write((int) (value >>> (24 - 8 * index)));
        }
        return new Bytes(result.toByteArray());
    }

    static String percentDecode(String text) {
        StringBuilder result = new StringBuilder();
        int start = 0;
        for(int percent; (percent = text.indexOf('%', start)) >= 0;) {
            result.append(text, start, percent);
            var bytes = new ByteArrayOutputStream();
            start = percent;
            do {
                if(start + 2 >= text.length()) return null;
                int high = hexDigit(text.charAt(start + 1)), low = hexDigit(text.charAt(start + 2));
                if(high < 0 || low < 0) return null;
                bytes.write(high * 16 + low);
                start += 3;
            } while(start < text.length() && text.charAt(start) == '%');
            String decoded = new Bytes(bytes.toByteArray()).utf8();
            if(decoded == null) return null;
            result.append(decoded);
        }
        return result.append(text, start, text.length()).toString();
    }

    private static int hexDigit(char digit) {
        return digit < 128 ? Character.digit(digit, 16) : -1;
    }

    static List<String> splitQuotedWords(String text) {
        if(text.indexOf('\\') >= 0) return null;
        List<String> words = new ArrayList<>();
        StringBuilder word = new StringBuilder();
        char quote = 0;
        boolean started = false;
        for(char character : text.toCharArray()) {
            if(quote != 0) {
                if(character == quote) quote = 0;
                else word.append(character);
            } else if(character == '\'' || character == '"') {
                quote = character;
                started = true;
            } else if(" \t\r\n".indexOf(character) >= 0) {
                if(started) {
                    words.add(word.toString());
                    word.setLength(0);
                    started = false;
                }
            } else {
                word.append(character);
                started = true;
            }
        }
        if(quote != 0) return null;
        if(started) words.add(word.toString());
        return words.size() <= InvocationArguments.LIST_LIMIT ? words : null;
    }

    static String substitute(String text, String pattern, String replacement) {
        Matcher match = regex(text, pattern);
        return match == null || replacement.contains("\\") || (long) text.length() * replacement.length() > LIMIT * 2
                ? null : match.replaceAll(Matcher.quoteReplacement(replacement));
    }

    /** Match a bounded shell glob. A null result means the pattern is outside this model. */
    static Boolean simpleGlob(String text, String pattern) {
        int star = pattern.indexOf('*');
        if(pattern.indexOf('?') >= 0 || pattern.indexOf('[') >= 0 || pattern.indexOf('\\') >= 0
                || star != pattern.lastIndexOf('*')) return null;
        if(star < 0) return pattern.equals(text);
        return text.length() >= pattern.length() - 1
                && text.startsWith(pattern.substring(0, star)) && text.endsWith(pattern.substring(star + 1));
    }

    static List<String> lines(String text) {
        if(text.length() > LIMIT) return null;
        if(text.isEmpty()) return List.of();
        List<String> result = new ArrayList<>(List.of(LINE_BREAK.split(text, -1)));
        if(result.get(result.size() - 1).isEmpty()) result.remove(result.size() - 1);
        return result.size() > InvocationArguments.LIST_LIMIT ? null : result;
    }

    static String argumentEscapes(String raw) {
        if(raw.indexOf('\\') < 0) return raw;
        return ARGUMENT_ESCAPE.matcher(raw).replaceAll(match -> switch(match.group()) {
            case "\\n" -> "\n";
            case "\\r" -> "\r";
            case "\\t" -> "\t";
            default -> java.util.regex.Matcher.quoteReplacement(match.group());
        });
    }

    static String literalEscapes(String raw) {
        if(!raw.matches("(?:[^\\\\]|\\\\[nrt])*") || ValueResolver.hasVariable(lu.uni.serval.ikora.core.model.Token.fromString(raw)))
            return null;
        return raw.replace("\\n", "\n").replace("\\r", "\r").replace("\\t", "\t");
    }

    static boolean utf8(String encoding) {
        return encoding.equalsIgnoreCase("utf8") || encoding.equalsIgnoreCase("utf-8");
    }

    static final class Bytes {
        private final byte[] value;
        Bytes(byte[] value) { this.value = value.clone(); }
        byte[] copy() { return value.clone(); }
        String utf8() { return decode(StandardCharsets.UTF_8); }

        String decode(String encoding) {
            if(ModeledText.utf8(encoding)) return utf8();
            return encoding.equalsIgnoreCase("ascii") || encoding.equalsIgnoreCase("us-ascii")
                    ? decode(StandardCharsets.US_ASCII) : null;
        }

        private String decode(Charset charset) {
            try { return charset.newDecoder().decode(ByteBuffer.wrap(value)).toString(); }
            catch(CharacterCodingException invalid) { return null; }
        }
    }
}
