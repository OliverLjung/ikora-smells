import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.File;
import java.util.*;
import lu.uni.serval.ikora.core.BuildConfiguration;
import lu.uni.serval.ikora.core.analytics.TestSizeCalculator;
import lu.uni.serval.ikora.core.builder.Builder;

/**
 * Builds every fixture directory listed in expected.json with the Ikora JAR on the classpath and compares the
 * unresolved calls of each test case with the expectation. Mirrors the analysis tool:
 * BuildConfiguration + setExecutionDirectory + Builder.build(dir, cfg, true) + TestSizeCalculator.calculate(test).
 *
 * Usage (Java 17+, single-file source mode):
 *   java -cp <ikora-jar> CheckFixtures.java <tests_to_fix-dir> [fixture-name ...]
 * Optional: environment variable LIBDOC_PYTHON = Python interpreter with Robot Framework installed.
 * Exit code 0 = all expectations met, 1 = at least one failure.
 */
public class CheckFixtures {
    record Call(String line, String keyword, String reason, List<String> resolved, String origin, String chain) {
        @Override public String toString() {
            return "L" + line + " " + keyword + " | " + reason + " | " + resolved
                    + (origin == null ? "" : " | origin=" + origin + " chain=" + chain);
        }
    }

    /** Optional provenance getters (round 13). Absent getter = null, which fails any expected_origin. */
    static String optional(Object call, String getter) {
        try {
            Object value = call.getClass().getMethod(getter).invoke(call);
            return value == null ? null : String.valueOf(value);
        } catch (ReflectiveOperationException e) {
            return null;
        }
    }

    /** Round 15: exception from calculate(test) per test name of the current fixture (class, message, first frame). */
    static final Map<String, String> CRASHES = new HashMap<>();

    public static void main(String[] args) throws Exception {
        File root = new File(args.length > 0 ? args[0] : ".").getAbsoluteFile();
        Set<String> only = new HashSet<>(Arrays.asList(args).subList(Math.min(1, args.length), args.length));
        JsonNode fixtures = new ObjectMapper().readTree(new File(root, "expected.json")).get("fixtures");
        String python = System.getenv("LIBDOC_PYTHON");
        Map<String, int[]> totals = new TreeMap<>();
        int failures = 0;

        for (Iterator<String> names = fixtures.fieldNames(); names.hasNext(); ) {
            String fixture = names.next();
            if (!only.isEmpty() && !only.contains(fixture)) continue;
            CRASHES.clear();
            Map<String, List<Call>> actual = analyze(new File(root, "fixtures").isDirectory() ? new File(root, "fixtures/" + fixture) : new File(root.getParentFile(), "resolution_" + fixture), python);
            System.out.println("##### " + fixture);
            JsonNode tests = fixtures.get(fixture);
            for (Iterator<String> it = tests.fieldNames(); it.hasNext(); ) {
                String test = it.next();
                JsonNode expected = tests.get(test);
                String role = expected.path("role").asText("fix");
                List<Call> calls = actual.remove(test);
                // Round 15: an exception fails every role; must_not_crash passes on any record count.
                String crash = CRASHES.get(test);
                boolean ok = calls != null && crash == null
                        && ("must_not_crash".equals(role) || accepted(expected, calls));
                totals.computeIfAbsent(role, k -> new int[2])[ok ? 0 : 1]++;
                if (!ok) failures++;
                System.out.printf("  %s %-17s %-52s %s%n", ok ? "PASS" : "FAIL", role, test,
                        calls == null ? "TEST NOT FOUND"
                                : crash != null ? "CRASH " + crash
                                : "unresolved=" + calls.size() + " " + calls);
            }
            for (String extra : actual.keySet()) System.out.println("  WARN test without expectation: " + extra);
        }
        System.out.println("===== summary");
        totals.forEach((role, t) -> System.out.printf("  %-17s pass=%d fail=%d%n", role, t[0], t[1]));
        System.out.println(failures == 0 ? "ALL EXPECTATIONS MET" : failures + " FAILING EXPECTATION(S)");
        System.exit(failures == 0 ? 0 : 1);
    }

    static Map<String, List<Call>> analyze(File dir, String python) throws Exception {
        BuildConfiguration cfg = new BuildConfiguration();
        cfg.setExecutionDirectory(dir);
        if (python != null && !python.isBlank()) cfg.setLibdocPython(python);
        // Optional (round 13e): import_variables.json = {"NAME": "<folder relative to the fixture>"}. The analysis tool
        // passes its configured import variables the same way (BuildConfiguration.setImportVariables).
        File importVariables = new File(dir, "import_variables.json");
        if (importVariables.isFile()) {
            JsonNode node = new ObjectMapper().readTree(importVariables);
            Map<String, String> values = new LinkedHashMap<>();
            for (Iterator<String> it = node.fieldNames(); it.hasNext(); ) {
                String name = it.next();
                values.put(name, new File(dir, node.get(name).asText()).getCanonicalPath().replace('\\', '/'));
            }
            cfg.getClass().getMethod("setImportVariables", Map.class).invoke(cfg, values); // reflection: no compile-time dependence
        }
        var build = Builder.build(dir, cfg, true);
        Map<String, List<Call>> out = new LinkedHashMap<>();
        for (var project : build.getProjects()) {
            for (var test : project.getTestCases()) {
                List<Call> calls = new ArrayList<>();
                String name = String.valueOf(test.getName());
                try {
                    for (var c : new TestSizeCalculator().calculate(test).getUnresolvedCalls()) {
                        List<String> resolved = new ArrayList<>();
                        for (var k : c.getResolvedKeywords()) resolved.add(String.valueOf(k));
                        Collections.sort(resolved);
                        calls.add(new Call(String.valueOf(c.getLine()), String.valueOf(c.getKeyword()),
                                String.valueOf(c.getResolutionReason()), resolved,
                                optional(c, "getDynamicOrigin"), optional(c, "getDynamicChain")));
                    }
                } catch (Throwable t) {
                    // Round 15: record the exception for this test instead of aborting the whole run.
                    StackTraceElement[] frames = t.getStackTrace();
                    CRASHES.put(name, t.getClass().getName() + ": " + t.getMessage()
                            + (frames.length > 0 ? " at " + frames[0] : ""));
                }
                out.put(name, calls);
            }
        }
        return out;
    }

    static boolean accepted(JsonNode expected, List<Call> calls) {
        List<JsonNode> alternatives = new ArrayList<>();
        if (expected.has("accept")) expected.get("accept").forEach(alternatives::add);
        else alternatives.add(expected);
        for (JsonNode alternative : alternatives) if (matches(alternative, calls)) return true;
        return false;
    }

    static boolean matches(JsonNode alternative, List<Call> calls) {
        if (calls.size() != alternative.path("unresolved").asInt(-1)) return false;
        if (alternative.has("reasons")) {
            List<String> want = texts(alternative.get("reasons"));
            List<String> got = new ArrayList<>();
            calls.forEach(c -> got.add(c.reason()));
            Collections.sort(got);
            if (!want.equals(got)) return false;
        }
        if (alternative.has("candidates")) {
            List<String> want = texts(alternative.get("candidates"));
            for (Call c : calls) if (!c.resolved().equals(want)) return false;
        }
        if (alternative.has("expected_origin")) {
            // Every dynamic_target record must carry one of the expected provenance codes (round 13, H5).
            JsonNode origin = alternative.get("expected_origin");
            List<String> allowed = origin.isArray() ? texts(origin) : List.of(origin.asText());
            for (Call c : calls) {
                if (!"dynamic_target".equals(c.reason())) continue;
                if (c.origin() == null || !allowed.contains(c.origin())) return false;
                if (c.chain() == null || c.chain().isBlank() || c.chain().equals("[]")) return false;
            }
        }
        if (alternative.has("chain_min_links")) {
            // Round 15 (optional): every dynamic_target chain must have at least N links (counted as statementKind keys).
            int min = alternative.get("chain_min_links").asInt();
            for (Call c : calls) {
                if (!"dynamic_target".equals(c.reason())) continue;
                if (c.chain() == null) return false;
                int links = c.chain().split("statementKind", -1).length - 1;
                if (links < min) return false;
            }
        }
        return true;
    }

    static List<String> texts(JsonNode array) {
        List<String> values = new ArrayList<>();
        array.forEach(v -> values.add(v.asText()));
        Collections.sort(values);
        return values;
    }
}
