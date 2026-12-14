package lu.uni.serval.ikora.core.builder;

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

import com.fasterxml.jackson.databind.*;
import lu.uni.serval.ikora.core.BuildConfiguration;
import lu.uni.serval.ikora.core.analytics.resolver.ValueResolver;
import lu.uni.serval.ikora.core.parser.ImportPathResolver;
import lu.uni.serval.ikora.core.error.ErrorManager;
import lu.uni.serval.ikora.core.libraries.LibraryMetadataReader;
import lu.uni.serval.ikora.core.model.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/** Mandatory process-isolated Libdoc generation; one instance per linked build. */
public final class AutoLibraryMetadata implements AutoCloseable {
    private static final class LibdocFailure extends IOException {
        final JsonNode diagnostic;
        LibdocFailure(String message, JsonNode diagnostic) { super(message); this.diagnostic = diagnostic; }
    }
    private LibdocFailure processFailure(String category, String message) {
        return new LibdocFailure(message, json.createObjectNode().put("category", category));
    }
    private final BuildConfiguration config;
    private final ErrorManager errors;
    private final ObjectMapper json = new ObjectMapper();
    private final List<Map<String,Object>> report = new ArrayList<>();
    private final Map<Library, Map<String,Object>> reportRows = new IdentityHashMap<>();
    private Path cache;
    private RuntimeLibraryImports runtimeImports;
    private String bridge;
    private String bridgeHash;
    private String interpreter, robotVersion;
    private boolean linking;
    private ReviewedKeywordTypes reviewedTypes;
    private List<String> reportedSourceRoots = Collections.emptyList(), reportedSourceDirectories = Collections.emptyList();
    private boolean temporaryWorkspace;

    AutoLibraryMetadata(BuildConfiguration config, ErrorManager errors) { this.config = config; this.errors = errors; }

    /** Import only the explicitly declared variable module, in the same bounded process as Libdoc. */
    public static JsonNode readVariableFile(VariableFile file, BuildConfiguration config, Map<String, Object> arguments) throws IOException {
        return readVariableFile(file.getSourceFile(), file.getResolvedName(), config, arguments);
    }

    public static JsonNode readVariableFile(SourceFile source, String variablePath, BuildConfiguration config,
                                            Map<String, Object> arguments) throws IOException {
        AutoLibraryMetadata bridge = new AutoLibraryMetadata(config, new ErrorManager());
        Path cache = config.getLibdocCacheDirectory().toPath().toAbsolutePath().normalize();
        Path work = createWorkspace(cache, "variables-");
        try {
            try(InputStream input = AutoLibraryMetadata.class.getResourceAsStream("/lu/uni/serval/ikora/core/builder/auto_libdoc.py")) {
                if(input == null) throw new IOException("Embedded variable bridge is missing");
                bridge.bridge = new String(input.readAllBytes(), StandardCharsets.UTF_8);
            }
            File execution = config.getExecutionDirectory();
            if(execution == null) execution = source.getProject().getRootFolder().asFile();
            Set<String> paths = new LinkedHashSet<>();
            paths.add(source.getSource().asFile().getAbsoluteFile().getParent());
            for(File path : config.getImportSearchPaths()) paths.add((path.isAbsolute() ? path : new File(execution, path.toString())).getAbsolutePath());
            paths.add(source.getProject().getRootFolder().asFile().getAbsolutePath());
            Map<String, Object> request = new LinkedHashMap<>(arguments);
            request.put("mode", "variables"); request.put("path", variablePath);
            request.put("executionDirectory", execution.getAbsolutePath()); request.put("searchPaths", new ArrayList<>(paths));
            if(config.getLibdocDependencyPaths() != null) {
                List<String> dependencies = new ArrayList<>();
                for(File path : config.getLibdocDependencyPaths()) dependencies.add(path.getAbsolutePath());
                request.put("dependencyPaths", dependencies);
            }
            return bridge.execute(request, work).path("variables");
        } finally {
            try(var files = Files.walk(work)) {
                for(Path path : files.sorted(Comparator.reverseOrder()).collect(java.util.stream.Collectors.toList())) Files.deleteIfExists(path);
            } catch(IOException ignored) { }
        }
    }

    void enrich(Project project, LibraryResources resources, RuntimeLibraryImports runtimeImports) {
        if(project == null) return;
        this.runtimeImports = runtimeImports;
        linking = true;
        List<Library> imports = discover(project, runtimeImports.resources());
        runtimeImports.libraries().stream().filter(library -> library.getResolvedName() != null).forEach(imports::add);
        enrich(project, resources, imports);
    }

    void enrich(Project project, LibraryResources resources, Collection<Library> imports) {
        if(reviewedTypes == null) reviewedTypes = ReviewedKeywordTypes.load(config.getLibraryCatalogsDirectory());
        if(imports.isEmpty()) return;
        Path work = null;
        try {
            cache = config.getLibdocCacheDirectory().toPath().toAbsolutePath().normalize();
            File execution = config.getExecutionDirectory();
            if(execution == null) execution = project.getRootFolder().isInMemory()
                    ? new File(System.getProperty("user.dir")) : project.getRootFolder().asFile();
            execution = execution.getAbsoluteFile();
            Set<String> paths = new LinkedHashSet<>();
            for(File path : config.getImportSearchPaths()) paths.add((path.isAbsolute() ? path : new File(execution, path.toString())).toPath().toAbsolutePath().normalize().toString());
            if(!project.getRootFolder().isInMemory()) paths.add(project.getRootFolder().asFile().getAbsolutePath());
            paths.add(execution.toString());
            Map<String,Object> context = new LinkedHashMap<>();
            context.put("executionDirectory", execution.toString());
            context.put("searchPaths", new ArrayList<>(paths));
            Set<Path> sourceRoots = new LinkedHashSet<>();
            for(File path : config.getLibdocSourcePaths())
                sourceRoots.add((path.isAbsolute() ? path : new File(execution, path.toString())).toPath().toAbsolutePath().normalize());
            for(Map.Entry<String,String> variable : config.getImportVariables().entrySet())
                if(variable.getKey().replaceAll("[^A-Za-z]", "").equalsIgnoreCase("GLOBALKEYWORDSDIR")) {
                    File path = new File(variable.getValue());
                    sourceRoots.add((path.isAbsolute() ? path : new File(execution, path.toString())).toPath().toAbsolutePath().normalize());
                }
            Set<String> sourceDirectories = new TreeSet<>();
            for(Library library : imports) if(library.getResolvedName() != null) {
                try {
                    Path path = Path.of(library.getResolvedName());
                    if(path.isAbsolute() && path.toString().endsWith(".py") && Files.isRegularFile(path))
                        sourceDirectories.add(path.getParent().toString());
                } catch(InvalidPathException ignored) { }
            }
            for(Path root : sourceRoots) if(Files.isDirectory(root)) {
                sourceDirectories.add(root.toString());
                Files.walkFileTree(root, new SimpleFileVisitor<Path>() {
                    @Override public FileVisitResult preVisitDirectory(Path dir, java.nio.file.attribute.BasicFileAttributes attrs) {
                        return Set.of(".git", ".venv", "venv", "__pycache__", "node_modules", ".tox").contains(dir.getFileName().toString())
                                ? FileVisitResult.SKIP_SUBTREE : FileVisitResult.CONTINUE;
                    }
                    @Override public FileVisitResult visitFile(Path file, java.nio.file.attribute.BasicFileAttributes attrs) {
                        if(attrs.isRegularFile() && file.toString().endsWith(".py")) {
                            sourceDirectories.add(file.getParent().toString());
                            if(file.getFileName().toString().equals("__init__.py") && file.getParent().getParent() != null)
                                sourceDirectories.add(file.getParent().getParent().toString());
                        }
                        return FileVisitResult.CONTINUE;
                    }
                });
            }
            reportedSourceRoots = sourceRoots.stream().map(Path::toString).toList();
            reportedSourceDirectories = new ArrayList<>(sourceDirectories);
            context.put("sourceDirectories", reportedSourceDirectories);
            context.put("sourceRoots", reportedSourceRoots);
            if(config.getLibdocDependencyPaths() != null) {
                List<String> dependencies = new ArrayList<>();
                for(File path : config.getLibdocDependencyPaths()) dependencies.add(path.getAbsolutePath());
                context.put("dependencyPaths", dependencies);
                if(config.getLibdocDependencyEnvironmentKey() != null)
                    context.put("dependencyEnvironmentKey", config.getLibdocDependencyEnvironmentKey());
            }
            context.put("cacheDirectory", cache.toString());
            context.put("excludedFiles", config.getLibdocReport() == null ? Collections.emptyList() : Collections.singletonList(config.getLibdocReport().getAbsolutePath()));
            List<Map<String,Object>> requests = new ArrayList<>();
            Map<String,Library> libraries = new LinkedHashMap<>();
            for(Library library : imports) {
                Map<String,Object> row = appendRow(library);
                if(library.getResolvedName() == null) { row.put("status", "unresolved_import"); continue; }
                if(resources.hasExplicitMetadata(library.getResolvedName())) {
                    row.put("status", "explicit_metadata");
                    row.put("keywords", resources.getKeywordCount(library.getResolvedName()));
                    continue;
                }
                String identifier=library.getResolvedName();
                if((identifier.toLowerCase(Locale.ROOT).endsWith(".py") || identifier.contains("/") || identifier.contains("\\"))
                        && Files.notExists(Path.of(identifier))) {
                    row.put("status","unresolved_import");
                    row.put("importFailure",Map.of("category","library_file_not_found","hint","check_library_import_path"));
                    errors.registerLibraryError(library.getName(),"Library file does not exist at its resolved import path");
                    continue;
                }
                Map<String,Object> request;
                boolean declarationsOnly = false;
                try {
                    request = ImportPathResolver.libraryArguments(library, config);
                } catch(IllegalArgumentException error) {
                    try {
                        request = ImportPathResolver.libraryArguments(library, config, true);
                        request.put("staticDeclarationOnly", true);
                        declarationsOnly = true;
                    } catch(IllegalArgumentException unknownAlias) {
                        row.put("status", "unresolved_arguments");
                        errors.registerSymbolError(library.getSource(), unknownAlias.getMessage(), Range.fromToken(library.getDefinitionToken()));
                        continue;
                    }
                }
                String id = Integer.toString(requests.size());
                request.put("id", id);
                request.put("library", identifier);
                requests.add(request);
                libraries.put(id, library);
                row.put("id", id);
                row.put("status", "pending");
                if(declarationsOnly) row.put("constructorArgumentsResolved", false);
            }
            if(requests.isEmpty()) return;
            work = createWorkspace(cache, "work-");
            temporaryWorkspace |= !work.getParent().equals(cache);
            if(bridge == null) {
                try(InputStream input = AutoLibraryMetadata.class.getResourceAsStream("/lu/uni/serval/ikora/core/builder/auto_libdoc.py")) {
                    if(input == null) throw new IOException("Embedded Libdoc bridge is missing");
                    bridge = new String(input.readAllBytes(), StandardCharsets.UTF_8);
                    bridgeHash = hash(bridge.getBytes(StandardCharsets.UTF_8));
                }
            }
            Map<String,Object> probeRequest = new LinkedHashMap<>(context);
            probeRequest.put("mode", "probe"); probeRequest.put("libraries", requests);
            JsonNode probe = execute(probeRequest, work);
            interpreter = probe.path("interpreter").asText(); robotVersion = probe.path("robot").asText();
            Map<String, JsonNode> fingerprints = new HashMap<>();
            for(JsonNode item : probe.path("libraries")) fingerprints.put(item.path("id").asText(), item);
            for(Map<String,Object> request : requests) {
                String id = (String)request.get("id");
                Library library = libraries.get(id);
                Map<String,Object> row = reportRows.get(library);
                JsonNode fingerprint = fingerprints.get(id);
                if(fingerprint == null) throw new IOException("Libdoc probe omitted an import");
                if(fingerprint.has("error")) {
                    row.put("status", "unresolved_arguments"); row.put("error", fingerprint.get("error").asText());
                    errors.registerSymbolError(library.getSource(), fingerprint.get("error").asText(), Range.fromToken(library.getDefinitionToken()));
                    continue;
                }
                if(fingerprint.has("alias")) {
                    library.setResolvedAlias(fingerprint.get("alias").asText());
                    row.put("alias",library.getImportAlias());
                }
                Map<String,Object> identity = new LinkedHashMap<>(context);
                identity.remove("cacheDirectory"); identity.remove("excludedFiles");
                identity.put("library", request.get("library")); identity.put("arguments", request.get("arguments"));
                identity.put("staticDeclarationOnly", request.getOrDefault("staticDeclarationOnly", false));
                identity.put("environment", probe.path("environment").asText());
                identity.put("source", fingerprint.path("source").asText()); identity.put("bridge", bridgeHash);
                String key = hash(json.writeValueAsBytes(identity));
                row.put("cacheKey", key);
                Path saved = cache.resolve("specs").resolve(key + ".xml");
                boolean cacheable = fingerprint.path("cacheable").asBoolean(false);
                Map<String, Keyword.Type> classifications = reviewedTypes.forLibrary(project, library.getResolvedName());
                List<LibraryInfo> metadata = null;
                if(cacheable && !config.isLibdocRefresh() && Files.isRegularFile(saved)) {
                    try { metadata = read(saved, resources, classifications); row.put("status", "cache_hit"); }
                    catch(IOException invalid) { row.put("cacheRebuilt", true); }
                }
                if(metadata == null) {
                    try {
                        Map<String,Object> generate = new LinkedHashMap<>(context);
                        generate.putAll(request); generate.put("mode", "generate");
                        Path output = work.resolve("metadata.xml");
                        generate.put("output", output.toString());
                        JsonNode generated = execute(generate, work);
                        metadata = read(output, resources, classifications);
                        row.put("status", "generated"); row.put("version", generated.path("version").asText());
                        if(cacheable) {
                            try { publish(output, saved); }
                            catch(IOException error) { row.put("status", "generated_uncached"); row.put("cacheWriteError", error.getClass().getSimpleName()); }
                        } else row.put("status", "generated_uncached");
                    } catch(IOException | RuntimeException failure) {
                        if(failure instanceof LibdocFailure libdoc && libdoc.diagnostic != null
                                && libdoc.diagnostic.path("category").asText().equals("java_spawn_helper_failed"))
                            throw failure; // A broken Java helper affects every remaining launch in this build.
                        if(Boolean.TRUE.equals(request.get("staticDeclarationOnly")) && failure instanceof LibdocFailure
                                && ((LibdocFailure)failure).diagnostic != null
                                && ((LibdocFailure)failure).diagnostic.path("category").asText().equals("argument_dependent_api")) {
                            row.put("status", "unresolved_arguments"); row.put("importFailure", ((LibdocFailure)failure).diagnostic);
                            errors.registerSymbolError(library.getSource(), "Library keyword API requires statically known constructor arguments", Range.fromToken(library.getDefinitionToken()));
                            continue;
                        }
                        row.put("status", failure instanceof LibdocFailure && ((LibdocFailure)failure).diagnostic != null
                                && ((LibdocFailure)failure).diagnostic.path("category").asText().equals("import_name_case_mismatch")
                                ? "unresolved_import" : "failed"); row.put("error", failure.getMessage());
                        if(failure instanceof LibdocFailure && ((LibdocFailure) failure).diagnostic != null)
                            row.put("importFailure", ((LibdocFailure) failure).diagnostic);
                        errors.registerLibraryError(library.getName(), "Automatic Libdoc: " + failure.getMessage());
                        continue;
                    }
                }
                if(metadata.size() != 1) throw new IOException("Libdoc must describe exactly one library");
                if(metadata.get(0) instanceof LibraryMetadataReader.CompleteLibraryInfo) {
                    List<String> invalid = ((LibraryMetadataReader.CompleteLibraryInfo)metadata.get(0)).invalidKeywords;
                    if(!invalid.isEmpty()) row.put("invalidKeywords", invalid);
                }
                LibraryInfo info = metadata.get(0); info.setName(library.getResolvedName());
                if(Boolean.TRUE.equals(request.get("staticDeclarationOnly"))) row.put("argumentHandling", "static_declarations_without_constructor");
                if(!classifications.isEmpty()) row.put("reviewedClassifications", info.getKeywords().stream()
                        .map(Keyword::getName).filter(name -> classifications.containsKey(ValueResolver.getGenericVariableName(name)))
                        .sorted().toList());
                resources.bindMetadata(library, info);
                runtimeImports.registerPythonImports(info);
                row.put("keywords", info.getKeywords().size());
                if(info.getKeywords().isEmpty()) row.put("warnings", Collections.singletonList("library_has_no_keywords"));
            }
        } catch(IOException | RuntimeException failure) {
            for(Library library : imports) {
                Map<String,Object> row = reportRows.get(library);
                if(row == null) row = appendRow(library);
                if(!row.containsKey("status") || row.get("status").equals("pending")) {
                    row.put("status", "failed"); row.put("error", failure.getMessage());
                    if(failure instanceof LibdocFailure && ((LibdocFailure) failure).diagnostic != null)
                        row.put("importFailure", ((LibdocFailure) failure).diagnostic);
                    errors.registerLibraryError(library.getName(), "Automatic Libdoc: " + failure.getMessage());
                }
            }
        } finally {
            if(work != null) try(java.util.stream.Stream<Path> files = Files.walk(work)) {
                for(Path file : files.sorted(Comparator.reverseOrder()).collect(java.util.stream.Collectors.toList())) Files.deleteIfExists(file);
            } catch(IOException ignored) { /* Metadata has already been bound; temporary cleanup must not lose analysis. */ }
        }
    }

    private List<LibraryInfo> read(Path file, LibraryResources resources, Map<String, Keyword.Type> classifications) throws IOException {
        try(InputStream input = Files.newInputStream(file)) {
            return new LibraryMetadataReader(resources, classifications).read(input);
        }
    }

    private static Path createWorkspace(Path cache, String prefix) throws IOException {
        try {
            Files.createDirectories(cache);
            return Files.createTempDirectory(cache, prefix);
        } catch(IOException cacheFailure) {
            try {
                return Files.createTempDirectory("ikora-libdoc-" + prefix);
            } catch(IOException temporaryFailure) {
                temporaryFailure.addSuppressed(cacheFailure);
                throw temporaryFailure;
            }
        }
    }

    private void publish(Path source, Path target) throws IOException {
        Files.createDirectories(target.getParent());
        Path temporary = Files.createTempFile(target.getParent(), ".publish-", ".tmp");
        try {
            Files.copy(source, temporary, StandardCopyOption.REPLACE_EXISTING);
            try { Files.move(temporary, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING); }
            catch(AtomicMoveNotSupportedException error) { Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING); }
        } finally { Files.deleteIfExists(temporary); }
    }

    private JsonNode execute(Map<String,Object> request, Path work) throws IOException {
        Path program = work.resolve("bridge.py");
        if(Files.notExists(program)) Files.writeString(program, bridge, StandardCharsets.UTF_8);
        String marker = "ikora:" + UUID.randomUUID() + " ";
        Process process;
        List<String> command = new ArrayList<>(); command.add(config.getLibdocPython());
        if(config.getLibdocDependencyPaths() != null) command.add("-I");
        Collections.addAll(command, "-B", "-u", program.toString(), "--pipe", marker);
        try { process = new ProcessBuilder(command)
                .directory(work.toFile()).redirectError(ProcessBuilder.Redirect.DISCARD).start(); }
        catch(IOException error) {
            String detail = Objects.toString(error.getMessage(), "");
            if(detail.contains("Failed to exec spawn helper") || detail.contains("jspawnhelper")) {
                throw processFailure("java_spawn_helper_failed",
                        "Cannot start configured Python executable: Java spawn helper failed. "
                                + "Restart the workflow if Java was updated.");
            }
            var code = java.util.regex.Pattern.compile("\\berror[=:]\\s*(\\d+)").matcher(detail);
            throw processFailure("spawn_failed", "Cannot start configured Python executable"
                    + (code.find() ? " (OS error " + code.group(1) + ")" : ""));
        }
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(config.getLibdocTimeoutSeconds());
        FutureTask<JsonNode> exchange = new FutureTask<>(() -> exchange(process, request, marker));
        Thread reader = new Thread(exchange, "ikora-libdoc-response");
        reader.setDaemon(true);
        reader.start();
        try {
            JsonNode result = exchange.get(deadline - System.nanoTime(), TimeUnit.NANOSECONDS);
            if(result == null) {
                String exit = process.waitFor(deadline - System.nanoTime(), TimeUnit.NANOSECONDS)
                        ? " (exit " + process.exitValue() + ")" : "";
                throw processFailure("no_response", "Python metadata process returned no response" + exit);
            }
            acknowledge(process, result.path("pid").asLong(-1));
            if(!process.waitFor(deadline - System.nanoTime(), TimeUnit.NANOSECONDS))
                throw processFailure("timeout", "Python metadata process timed out");
            if(result.path("schema").asInt() != 1) throw new IOException("Unsupported Python metadata response");
            if(process.exitValue() != 0 || result.has("error")) {
                JsonNode diagnostic = result.get("importFailure");
                String identifiers = "";
                if(diagnostic != null) for(String field : List.of("module", "symbol"))
                    if(diagnostic.has(field)) identifiers += "; " + field + "=" + diagnostic.get(field).asText();
                String operation = "variables".equals(request.get("mode")) ? "Python variable import" : "Libdoc generation";
                throw new LibdocFailure(operation + " failed (" + result.path("error").asText("process_error")
                        + "; " + result.path("reason").asText("unknown") + identifiers + ")", diagnostic);
            }
            return result;
        } catch(TimeoutException error) {
            throw processFailure("timeout", "Python metadata process timed out");
        } catch(ExecutionException error) {
            throw processFailure("no_response", "Python metadata process returned no response");
        } catch(InterruptedException error) {
            terminate(process); Thread.currentThread().interrupt(); throw new IOException("Python metadata process interrupted", error);
        } finally {
            if(process.isAlive()) terminate(process);
            exchange.cancel(true);
            try { process.getOutputStream().close(); } catch(IOException ignored) { }
        }
    }

    private JsonNode exchange(Process process, Map<String,Object> request, String marker) throws IOException {
        OutputStream input = process.getOutputStream();
        input.write(json.writeValueAsBytes(request));
        input.write('\n');
        input.flush();
        try(var output = new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
            for(String line; (line = output.readLine()) != null;)
                if(line.startsWith(marker)) return json.readTree(line.substring(marker.length()));
        }
        return null;
    }

    private void acknowledge(Process process, long bridgePid) throws IOException {
        Set<Long> keep = new HashSet<>();
        ProcessHandle current = ProcessHandle.of(bridgePid).orElseThrow(() ->
                processFailure("no_response", "Metadata bridge exited before acknowledgement"));
        while(true) {
            keep.add(current.pid());
            if(current.pid() == process.pid()) break;
            current = current.parent().orElseThrow(() -> new IOException("Metadata bridge is outside its process tree"));
        }
        // Keep Windows virtual environment launchers and the bridge alive until acknowledgement.
        process.descendants().filter(child -> !keep.contains(child.pid())).forEach(child -> {
            try { child.destroyForcibly(); } catch(RuntimeException ignored) { }
        });
        process.getOutputStream().write('\n');
        process.getOutputStream().flush();
    }

    private static void terminate(Process process) {
        process.descendants().forEach(child -> { try { child.destroyForcibly(); } catch(RuntimeException ignored) { } });
        process.destroyForcibly();
        try { process.waitFor(2, TimeUnit.SECONDS); } catch(InterruptedException error) { Thread.currentThread().interrupt(); }
    }

    static String hash(byte[] bytes) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(bytes);
            return HexFormat.of().formatHex(digest);
        } catch(java.security.NoSuchAlgorithmException error) { throw new IllegalStateException(error); }
    }

    private Map<String,Object> appendRow(Library library) {
        Map<String,Object> row = new LinkedHashMap<>();
        report.add(row);
        reportRows.put(library, row);
        row.put("library", library.getName()); row.put("source", library.getSource().getAbsolutePath());
        row.put("resolvedLibrary", library.getResolvedName());
        if(library.getImportAlias() != null) row.put("alias",library.getImportAlias());
        if(!library.getSourceFile().getSettings().getLibraries().contains(library)) {
            row.put("importKind", "runtime_library");
            row.put("enclosingKeyword", RuntimeLibraryImports.owner(library));
        }
        row.put("line", library.getDefinitionToken().getLine());
        row.put("column", library.getDefinitionToken().getStartOffset()); return row;
    }

    private static List<Library> discover(Project project, Collection<SourceFile> runtimeResources) {
        List<SourceFile> files = new ArrayList<>(project.getSourceFiles());
        Deque<SourceFile> pending = new ArrayDeque<>();
        for(SourceFile file : files) if(file != null && !file.getTestCases().isEmpty()) pending.add(file);
        if(pending.isEmpty()) for(SourceFile file : files) if(file != null) pending.add(file);
        if(!project.getRootFolder().isInMemory()) {
            Path root = project.getRootFolder().asFile().toPath().toAbsolutePath().normalize();
            Map<Path, List<SourceFile>> filesByPath = new HashMap<>();
            for(SourceFile file : files)
                if(file != null && !file.getSource().isInMemory()) {
                    Path path = Path.of(file.getPath()).toAbsolutePath().normalize();
                    filesByPath.computeIfAbsent(path, ignored -> new ArrayList<>()).add(file);
                }
            for(SourceFile suite : new ArrayList<>(pending)) {
                if(suite.getSource().isInMemory()) continue;
                Path directory = Path.of(suite.getPath()).toAbsolutePath().getParent();
                while(directory != null && directory.startsWith(root)) {
                    Path init = directory.resolve("__init__.robot");
                    pending.addAll(filesByPath.getOrDefault(init, List.of()));
                    directory = directory.getParent();
                }
            }
        }
        pending.addAll(runtimeResources);
        Set<SourceFile> visited = Collections.newSetFromMap(new IdentityHashMap<>());
        List<Library> result = new ArrayList<>();
        while(!pending.isEmpty()) {
            SourceFile file = pending.removeFirst(); if(!visited.add(file)) continue;
            for(Library library : file.getSettings().getLibraries())
                if(!library.getName().equalsIgnoreCase(Library.BUILTIN)
                        && !Library.BUILTIN.equalsIgnoreCase(library.getResolvedName())) result.add(library);
            for(Resources resource : file.getSettings().getResources()) resource.getTarget().ifPresent(pending::add);
        }
        return result;
    }

    @Override public void close() {
        if(!linking) return;
        try {
            Path output = config.getLibdocReport() == null
                    ? config.getLibdocCacheDirectory().toPath().resolve("reports").resolve(UUID.randomUUID() + ".json")
                    : config.getLibdocReport().toPath();
            Files.createDirectories(output.toAbsolutePath().getParent());
            List<Map<String,Object>> publicRows = new ArrayList<>();
            for(Map<String,Object> row : report) { Map<String,Object> copy = new LinkedHashMap<>(row); copy.remove("id"); publicRows.add(copy); }
            Map<String,Object> data = new LinkedHashMap<>();
            data.put("schema", 1); data.put("python", interpreter == null ? config.getLibdocPython() : interpreter);
            data.put("robotVersion", robotVersion); data.put("libraries", publicRows);
            if(temporaryWorkspace) data.put("temporaryWorkspace", true);
            if(reviewedTypes != null && !reviewedTypes.hashes().isEmpty())
                data.put("reviewedCatalogSha256", reviewedTypes.hashes());
            data.put("sourceRoots", reportedSourceRoots); data.put("sourceDirectories", reportedSourceDirectories);
            json.writerWithDefaultPrettyPrinter().writeValue(output.toFile(), data);
        } catch(IOException error) {
            if(config.getLibdocReport() != null || !temporaryWorkspace)
                errors.registerLibraryError("Libdoc", "Cannot write automatic metadata report");
        }
    }
}
