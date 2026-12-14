import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Objects;
import lu.uni.serval.ikora.core.BuildConfiguration;
import lu.uni.serval.ikora.core.analytics.clones.KeywordCloneDetection;
import lu.uni.serval.ikora.core.analytics.visitor.PathMemory;
import lu.uni.serval.ikora.core.analytics.visitor.TreeVisitor;
import lu.uni.serval.ikora.core.analytics.visitor.VisitorMemory;
import lu.uni.serval.ikora.core.builder.Builder;
import lu.uni.serval.ikora.core.model.KeywordCall;
import lu.uni.serval.ikora.core.model.Source;
import lu.uni.serval.ikora.core.model.TestCase;
import lu.uni.serval.ikora.smells.SmellConfiguration;
import lu.uni.serval.ikora.smells.SmellDetector;

/** Export the same public detector data from either revision. */
class ExportSmells {
    private static Path checkoutRoot;

    public static void main(String[] args) throws Exception {
        Path root = Path.of(args[0]).toRealPath();
        checkoutRoot = Path.of(args[4]).toRealPath();
        var buildConfig = new BuildConfiguration();
        configure(buildConfig, "setLibdocPython", String.class, args[2]);
        configure(buildConfig, "setExecutionDirectory", java.io.File.class, root.toFile());
        buildConfig.setIgnorePath(Arrays.asList(args).subList(5, args.length));
        var build = Builder.build(root.toFile(), buildConfig, true);
        var config = new SmellConfiguration();
        config.setClones(KeywordCloneDetection.findClones(build.getProjects()));
        var detector = SmellDetector.all();
        try(var writer = new PrintWriter(Files.newBufferedWriter(Path.of(args[1]), StandardCharsets.UTF_8))) {
            for(var project : build.getProjects()) {
                for(var file : project.getFiles().values()) {
                    for(var error : build.getErrors().in(file.getSource()).getAll())
                        row(writer, "diagnostic", relative(root, file.getSource()), error.getClass().getSimpleName(),
                                portableMessage(root, error.getMessage()));
                }
                for(var test : project.getTestCases()) {
                    String file = relative(root, test.getSource());
                    String name = test.getName();
                    row(writer, "test", file, name, test.getRange().getStart().getLine());
                    try {
                        var results = detector.computeMetrics(test, config);
                        for(var smell : results) {
                            row(writer, "metric", file, name, smell.getType(), smell.getRawValue(),
                                    smell.getNormalizedValue());
                            for(var node : smell.getNodes()) {
                                var range = node.getRange();
                                var start = range == null ? null : range.getStart();
                                var end = range == null ? null : range.getEnd();
                                row(writer, "location", file, name, smell.getType(), relative(root, node.getSource()),
                                        start == null ? "" : start.getLine(), start == null ? "" : start.getLineOffset(),
                                        end == null ? "" : end.getLine(), end == null ? "" : end.getLineOffset());
                            }
                        }
                    } catch(Exception failure) {
                        row(writer, "failure", file, name,
                                portableMessage(root, Objects.toString(failure)));
                    }
                    if(args.length > 3 && args[3].equals("old")) {
                        try {
                            row(writer, "unresolved", file, name, unresolved(test));
                        } catch(Exception failure) {
                            row(writer, "unresolved_failure", file, name,
                                    portableMessage(root, Objects.toString(failure)));
                        }
                    }
                }
            }
            if(writer.checkError()) throw new java.io.IOException("Cannot write detector results");
        }
    }

    private static int unresolved(TestCase test) {
        class Calls extends TreeVisitor {
            int unresolved;

            @Override
            public void visit(KeywordCall call, VisitorMemory memory) {
                if(call.getKeyword().isEmpty()) ++unresolved;
                super.visit(call, memory);
            }
        }
        var calls = new Calls();
        calls.visit(test, new PathMemory());
        test.getSetup().ifPresent(setup -> calls.visit(setup, new PathMemory()));
        test.getTearDown().ifPresent(teardown -> calls.visit(teardown, new PathMemory()));
        return calls.unresolved;
    }

    private static void configure(BuildConfiguration config, String method, Class<?> type, Object value)
            throws ReflectiveOperationException {
        try {
            config.getClass().getMethod(method, type).invoke(config, value);
        } catch(NoSuchMethodException absentInUpstream) {
            // Upstream has no Python metadata or execution-directory settings.
        }
    }

    private static String relative(Path root, Source source) {
        if(source == null || source.isInMemory()) return "";
        Path file = Path.of(source.getAbsolutePath()).toAbsolutePath().normalize();
        if(!file.startsWith(checkoutRoot)) throw new IllegalStateException("Source is outside the study checkout: " + file);
        return root.relativize(file).toString().replace('\\', '/');
    }

    private static String portableMessage(Path root, String message) {
        return message.replace(root.toString(), ".").replace(checkoutRoot.toString(), "<checkout>");
    }

    private static void row(PrintWriter writer, Object... cells) {
        for(int i = 0; i < cells.length; i++) {
            if(i > 0) writer.print('\t');
            writer.print('"');
            writer.print(cells[i].toString().replace("\"", "\"\""));
            writer.print('"');
        }
        writer.println();
    }
}
