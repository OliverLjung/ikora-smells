package lu.uni.serval.ikora.core.analytics.resolver;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;

/** Calendar values and locale-independent strftime directives. */
final class ModeledDates {
    private static final java.util.regex.Pattern DURATION = java.util.regex.Pattern.compile(
            "([+-]?[0-9]{1,9}) (days?|hours?|minutes?|seconds?)", java.util.regex.Pattern.CASE_INSENSITIVE);

    private ModeledDates() {}

    static LocalDateTime fromIsoDate(String text) {
        if(text == null || !text.matches("[1-9][0-9]{3}-[0-9]{2}-[0-9]{2}")) return null;
        try { return LocalDate.parse(text).atStartOfDay(); }
        catch(DateTimeException invalid) { return null; }
    }

    static LocalDateTime shift(LocalDateTime date, String duration, boolean subtract) {
        if(date == null || duration == null) return null;
        var match = DURATION.matcher(duration.strip());
        if(!match.matches()) return null;
        long amount = Long.parseLong(match.group(1)) * (subtract ? -1 : 1);
        var shifted = switch(Character.toLowerCase(match.group(2).charAt(0))) {
            case 'd' -> date.plusDays(amount);
            case 'h' -> date.plusHours(amount);
            case 'm' -> date.plusMinutes(amount);
            default -> date.plusSeconds(amount);
        };
        return shifted.getYear() >= 1000 && shifted.getYear() <= 9999 ? shifted : null;
    }

    static LocalDateTime fromPython(List<Object> arguments) {
        if(arguments.size() < 3 || arguments.size() > 7) return null;
        int[] parts = new int[7];
        for(int i = 0; i < arguments.size(); i++) {
            if(!(arguments.get(i) instanceof Long value) || value < 0 || value > 999999) return null;
            parts[i] = value.intValue();
        }
        if(parts[0] < 1000 || parts[0] > 9999) return null;
        try { return LocalDateTime.of(parts[0], parts[1], parts[2], parts[3], parts[4], parts[5], parts[6] * 1000); }
        catch(DateTimeException invalid) { return null; }
    }

    static String format(LocalDateTime date, String pattern) {
        if(date == null || pattern == null || pattern.length() > 128) return null;
        var result = new StringBuilder();
        for(int i = 0; i < pattern.length(); i++) {
            char character = pattern.charAt(i);
            if(character != '%') {
                if(character < 32 || character > 126) return null;
                result.append(character);
                continue;
            }
            if(++i == pattern.length()) return null;
            switch(pattern.charAt(i)) {
                case '%' -> result.append('%');
                case 'Y' -> result.append(date.getYear());
                case 'y' -> result.append(twoDigits(date.getYear() % 100));
                case 'm' -> result.append(twoDigits(date.getMonthValue()));
                case 'd' -> result.append(twoDigits(date.getDayOfMonth()));
                case 'H' -> result.append(twoDigits(date.getHour()));
                case 'M' -> result.append(twoDigits(date.getMinute()));
                case 'S' -> result.append(twoDigits(date.getSecond()));
                case 'f' -> result.append(String.format(Locale.ROOT, "%06d", date.getNano() / 1000));
                default -> { return null; }
            }
        }
        return result.toString();
    }

    private static String twoDigits(int value) {
        return value < 10 ? "0" + value : Integer.toString(value);
    }
}
