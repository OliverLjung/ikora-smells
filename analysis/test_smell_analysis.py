from pathlib import Path
from dependency_helper import (
    ANALYSIS_DIR, PROJECT_DIR, DependencyPreparationLockTimeout, analysis_path, prepare_dependencies,
)
from ikora_dependencies import analysis_checkpoints as checkpoints
from ikora_dependencies.cache_lifecycle import analysis_lease,owned_checkout,free_space_guard,maintain,InsufficientDiskSpace
from io import StringIO
import jpype
import subprocess
import tempfile
import logging
import json
import hashlib
import argparse
import sys
import time
from collections import Counter
import numpy as np
import os
import shutil
import re
import ast
import multiprocessing
import pickle
import signal
from threading import Event
from concurrent.futures import ThreadPoolExecutor, wait, FIRST_COMPLETED
from concurrent.futures.process import BrokenProcessPool

os.environ.setdefault("GIT_PYTHON_GIT_EXECUTABLE", shutil.which("git") or "git")

import pandas as pd
from git import Commit, Repo
from git.exc import AmbiguousObjectName, BadName, BadObject
from robot.api import get_model
from tqdm import tqdm

pd.set_option("display.max_columns", 10_000)

REPO_PATH = Path(os.environ.get("IKORA_REPO_PATH", r"C:\test_repo")).expanduser()
BRANCH = os.environ.get("IKORA_BRANCH", "master")
CWD = Path(os.getcwd()).resolve()
JAR_PATH = (PROJECT_DIR / Path(os.environ.get(
    "IKORA_JAR_PATH", "target/ikora-smells-0.1.20-SNAPSHOT-all.jar"
)).expanduser()).resolve()
DEPENDENCY_REQUIREMENTS = analysis_path("dependency-requirements.txt")

def load_import_variables(path=None):
    configured = path if path is not None else os.environ.get('ROBOT_GLOBAL_VARIABLES')
    path = analysis_path(configured or 'robot-global-variables.json')
    try:
        values = json.loads(path.read_text(encoding='utf-8-sig'))
    except FileNotFoundError:
        if not configured:
            return {}
        raise FileNotFoundError(f'Import variables file not found: {path}. Set ROBOT_GLOBAL_VARIABLES or provide robot-global-variables.json beside the workflow.') from None
    except json.JSONDecodeError as error:
        raise ValueError(f'Invalid import variables JSON in {path} at line {error.lineno}, column {error.colno}') from None
    if not isinstance(values, dict) or any(not isinstance(key, str) or not key.strip() or not isinstance(value, str)
                                            for key, value in values.items()):
        raise ValueError(f'Import variables in {path} must map variable names to path strings')
    return values


IMPORT_VARIABLES = load_import_variables()

def positive_environment_integer(name, default):
    try:
        value = int(os.environ.get(name, str(default)))
        if value > 0:
            return value
    except ValueError:
        pass
    raise ValueError(f'{name} must be a positive integer')


ANALYSIS_WORKERS = positive_environment_integer("IKORA_ANALYSIS_WORKERS", 4)
JVM_MAX_HEAP = os.environ.get("IKORA_JVM_MAX_HEAP", "5g")
JVM_PROCESSORS = positive_environment_integer("IKORA_JVM_PROCESSORS", 2)
_IKORA_WORKERS_MAY_BE_RUNNING = False


def library_catalogs_directory():
    configured = os.environ.get("IKORA_LIBRARY_CATALOGS_DIR")
    path = analysis_path(configured or "library-catalogs").resolve()
    return path if configured or path.exists() else None


def configured_import_directories(snapshot: Path) -> dict:
    """Map repo folders into the private checkout; keep explicit external inputs."""
    root = Path(snapshot).resolve()
    repository = Path(REPO_PATH).resolve()
    result = {}
    for name, folder in IMPORT_VARIABLES.items():
        path = Path(folder).expanduser()
        if path.is_absolute():
            if path.is_relative_to(repository):
                path = path.relative_to(repository)
            elif path.is_relative_to(root):
                path = path.relative_to(root)
            else:
                if name == "GLOBAL_KEYWORDS_DIR":
                    raise ValueError(f"{name} must point inside the repository or private checkout")
                result[name] = path.as_posix()
                continue
        resolved = (root / path).resolve()
        if not resolved.is_relative_to(root):
            if name == "GLOBAL_KEYWORDS_DIR":
                raise ValueError(f"{name} escapes the private checkout")
            result[name] = resolved.as_posix()
            continue
        result[name] = resolved.relative_to(root).as_posix()
    return result


def validated_jar_path(value=None) -> Path:
    """Accept script configuration directly; the environment override is optional."""
    path = Path(JAR_PATH if value is None else value).expanduser()
    if not path.is_absolute():
        path = PROJECT_DIR / path
    path = path.resolve()
    if not path.is_file():
        raise FileNotFoundError(
            f"Ikora JAR not found at resolved path: {path}. "
            "Set JAR_PATH to an existing standalone JAR file. "
            "IKORA_JAR_PATH is an optional alternative, not a requirement."
        )
    return path


def dependency_inventory_path() -> Path | None:
    configured = (os.environ.get("PIP_REQUIREMENTS_FALLBACK_FILEPATH")
                  or os.environ.get("IKORA_DEPENDENCY_REQUIREMENTS"))
    path = analysis_path(configured or DEPENDENCY_REQUIREMENTS)
    if not configured and not path.exists():
        return None
    if not path.is_file():
        raise FileNotFoundError(f"Dependency inventory not found: {path}")
    return path.resolve()


def validate_tooling_python() -> str:
    """Check the isolated interpreter used by the JAR before starting a history run."""
    executable = os.environ.get("IKORA_LIBDOC_PYTHON") or sys.executable
    if jpype.isJVMStarted():
        configured = jpype.JClass("java.lang.System").getProperty("ikora.libdoc.python")
        if configured:
            executable = str(configured)
    probe = (
        "import robot,pip,venv; from pip._vendor.packaging.version import Version; "
        "assert Version(robot.__version__) >= Version('7.5.1'), 'Robot Framework 7.5.1+ is required'; "
        "print(robot.__version__)"
    )
    try:
        result = subprocess.run([executable, "-I", "-c", probe], capture_output=True,
                                text=True, encoding="utf-8", errors="replace", timeout=30)
        if result.returncode == 0:
            return executable
        detail = " ".join(result.stderr.splitlines()[-3:])
    except (OSError, subprocess.TimeoutExpired) as error:
        detail = str(error)
    raise RuntimeError(
        f"Tooling Python is not ready: {executable}. {detail} "
        "The JAR requires Robot Framework 7.5.1+, pip and venv in this interpreter's isolated mode (-I). "
        "User-site installations and PYTHONPATH are ignored. Install the tooling in a virtual environment "
        "and set IKORA_LIBDOC_PYTHON to its python.exe, or run this workflow with that interpreter."
    )


def initialize_java() -> None:
    """Start a JVM in this commit worker (requires pip install JPype1)."""
    global JAR_PATH
    JAR_PATH = validated_jar_path()
    classpath = [str(JAR_PATH)] + [
        str(Path(path).resolve())
        for path in os.environ.get("IKORA_CLASSPATH", "").split(os.pathsep) if path
    ]
    if jpype.isJVMStarted():
        for path in classpath:
            jpype.addClassPath(path)
    else:
        jpype.startJVM(
            "--enable-native-access=ALL-UNNAMED",
            f"-Xmx{JVM_MAX_HEAP}",
            f"-XX:ActiveProcessorCount={JVM_PROCESSORS}",
            "-XX:+UseG1GC",
            classpath=classpath, 
            convertStrings=True
        )
    # Fail before scanning commits if the classpath is incomplete or stale.
    for name in (
        "lu.uni.serval.ikora.core.builder.Builder",
        "lu.uni.serval.ikora.core.analytics.clones.KeywordCloneDetection",
        "lu.uni.serval.ikora.smells.SmellDetector",
        "lu.uni.serval.ikora.smells.SmellConfiguration",
        "lu.uni.serval.ikora.core.model.ControlBlock",
        "lu.uni.serval.ikora.core.analytics.TestSizeCalculator",
        "lu.uni.serval.ikora.core.libraries.SignatureKeyword",
        "lu.uni.serval.ikora.core.libraries.LibraryMetadataReader",
    ):
        jpype.JClass(name)
    manager = jpype.JClass("lu.uni.serval.ikora.core.error.ErrorManager")
    if not hasattr(manager, "getSourceErrors"):
        raise RuntimeError("Loaded Ikora lacks diagnostic accessors. Rebuild the standalone JAR and restart the JVM/workers.")
    build_configuration = jpype.JClass("lu.uni.serval.ikora.core.BuildConfiguration")
    if not hasattr(build_configuration, "setImportVariables"):
        raise RuntimeError("Loaded Ikora lacks Java import resolution. Rebuild the standalone JAR and restart the JVM/workers.")
    if not hasattr(build_configuration, "getLibdocPython") or hasattr(build_configuration, "setAutoLibraryMetadata"):
        raise RuntimeError("Loaded Ikora lacks mandatory automatic Libdoc support. Rebuild the standalone JAR and restart the JVM/workers.")
    if not hasattr(build_configuration, "setLibdocDependencyPaths"):
        raise RuntimeError("Loaded Ikora lacks dependency isolation. Rebuild the standalone JAR and restart the JVM/workers.")
    builder = jpype.JClass("lu.uni.serval.ikora.core.builder.Builder")
    location = builder.class_.getProtectionDomain().getCodeSource().getLocation().toURI()
    loaded = Path(str(jpype.JClass("java.io.File")(location).getAbsolutePath())).resolve()
    if loaded != JAR_PATH:
        raise RuntimeError(f"Ikora loaded from {loaded}, expected {JAR_PATH}. Restart the JVM; classpath changes cannot replace loaded classes.")
    logging.info("Ikora runtime: jar=%s sha256=%s", loaded, hashlib.sha256(loaded.read_bytes()).hexdigest())


def checkout_repo_at_commit(
    repo_path: str | Path,
    commit_hash: str,
    destination: str | Path,
) -> Path:
    """
    Create a separate checkout at a commit without changing the original repo.
    """
    destination = Path(destination).resolve()
    destination.mkdir(parents=True, exist_ok=True)
    git_executable = os.environ.get("GIT_PYTHON_GIT_EXECUTABLE", "git")

    subprocess.run(
        [git_executable, "clone", "--shared", "--no-checkout", str(Path(repo_path).resolve()), str(destination)],
        capture_output=True,
        check=True,
    )
    subprocess.run(
        [git_executable, "-C", str(destination), "checkout", "--detach", commit_hash],
        capture_output=True,
        check=True,
    )

    return destination


def get_robot_files_at_commit(
    commit: Commit,
) -> list[str]:
    """
    Return paths to all .robot files that exist at `commit`.

    Paths are relative to the repository root.
    """
    robot_files = []

    for item in commit.tree.traverse():
        if item.type == "blob" and item.path.lower().endswith((".robot", ".robot.md")):
            robot_files.append(item.path)

    return robot_files

def get_file_content_at_commit(
    commit: Commit,
    file_path: str,
) -> str:
    """
    Return the contents of `file_path` as it existed at `commit`.
    """
    blob = commit.tree / file_path
    return blob.data_stream.read().decode("utf-8", errors="replace")


def robot_source_model(content,path):
    if str(path).lower().endswith(('.md','.markdown')):
        from robot.running.builder.parsers import MarkdownParser,ColumnOffsetUpdater
        text,offsets=MarkdownParser()._read_markdown_data(StringIO(content))
        model=get_model(StringIO(text))
        if offsets: ColumnOffsetUpdater(offsets).visit(model)
        return model
    return get_model(StringIO(content))

def robot_test_locations(file_content, file_path):
    """Yield the name and source lines of each test in a Robot suite."""
    model = robot_source_model(file_content, file_path)
    for section in model.sections:
        if section.__class__.__name__ != "TestCaseSection":
            continue
        for test in section.body:
            if test.__class__.__name__ == "TestCase":
                yield test.name, test.lineno, test.end_lineno


def python_keyword_declarations(tree):
    """Possible static exports, not proof a library is imported or callable."""
    def decorator_name(node):
        if isinstance(node,ast.Call): node=node.func
        return node.id if isinstance(node,ast.Name) else node.attr if isinstance(node,ast.Attribute) else ''
    scopes=[tree]+[node for node in tree.body if isinstance(node,ast.ClassDef)]
    names=set()
    for scope in scopes:
        for function in scope.body:
            if not isinstance(function,(ast.FunctionDef,ast.AsyncFunctionDef)): continue
            decorators=[decorator_name(d) for d in function.decorator_list]
            if 'not_keyword' in decorators: continue
            explicit='keyword' in decorators
            if function.name.startswith('_') and not explicit: continue
            names.add(function.name)
            for decorator in function.decorator_list:
                if isinstance(decorator,ast.Call) and decorator_name(decorator)=='keyword':
                    values=decorator.args[:1]+[v.value for v in decorator.keywords if v.arg=='name']
                    names.update(v.value for v in values if isinstance(v,ast.Constant) and isinstance(v.value,str))
            for statement in scope.body:
                if isinstance(statement,ast.Assign) and isinstance(statement.value,ast.Constant) and isinstance(statement.value.value,str):
                    if any(isinstance(t,ast.Attribute) and t.attr=='robot_name' and isinstance(t.value,ast.Name) and t.value.id==function.name for t in statement.targets):
                        names.add(statement.value.value)
    return names

def resolution_context(build, libraries):
    """Index known definitions and import provenance once per build, without execution."""
    key=lambda name: re.sub(r'[\s_]', '', name).casefold()
    definitions,graph={},{}
    python_definitions={}; python_complete=True
    parsed_sources=set(); source_models={}; roots=set(); complete=True
    embedded=False
    for project in build.getProjects():
        for file in project.getSourceFiles():
            if file is None: continue
            source=str(file.getSource().getAbsolutePath())
            parsed_sources.add(source); source_models[source]=file
            dependencies=set()
            for resource in file.getSettings().getResources():
                target=resource.getTarget()
                if target.isPresent(): dependencies.add(str(target.get().getSource().getAbsolutePath()))
            graph[source]=dependencies
        for keyword in project.getUserKeywords():
            name=str(keyword.getName()); source=str(keyword.getSource().getAbsolutePath())
            embedded |= bool(re.search(r'[$@&]\{',name))
            for spelling in [name,Path(source).stem+'.'+name]:
                definitions.setdefault(key(spelling),set()).add(source)
        if not project.getRootFolder().isInMemory():
            roots.add(Path(str(project.getRootFolder().getAbsolutePath())))
    # Unimported resources are deliberately absent from the JAR's active graph.
    # Index their declarations for diagnostics only; never make them callable.
    def index_error(error):
        nonlocal complete,python_complete
        complete=False;python_complete=False
    for root in roots:
        for directory,dirs,files in os.walk(root,onerror=index_error):
            dirs[:]=[name for name in dirs if name not in {'.git','.venv','venv','node_modules','__pycache__','.cache'}
                     and not (Path(directory)/name).is_symlink()]
            for name in files:
                path=Path(directory)/name
                if path.is_symlink():
                    complete=False;python_complete=False
                    continue
                if path.suffix.lower()=='.py':
                    try:
                        tree=ast.parse(path.read_text(encoding='utf-8-sig'))
                        for spelling in python_keyword_declarations(tree):
                            for qualified in [spelling,path.stem+'.'+spelling]:
                                python_definitions.setdefault(key(qualified),set()).add(str(path))
                    except (OSError,ValueError,SyntaxError,UnicodeError): python_complete=False
                    continue
                if path.suffix.lower() not in {'.robot','.resource','.md','.markdown'} or str(path) in parsed_sources: continue
                try:
                    for section in robot_source_model(path.read_text(encoding='utf-8-sig'),path).sections:
                        if type(section).__name__!='KeywordSection': continue
                        for keyword in section.body:
                            if type(keyword).__name__!='Keyword': continue
                            if not isinstance(keyword.name,str):
                                complete=False
                                continue
                            embedded |= bool(re.search(r'[$@&]\{',keyword.name))
                            for spelling in [keyword.name,path.stem+'.'+keyword.name]:
                                definitions.setdefault(key(spelling),set()).add(str(path))
                except (OSError,ValueError):
                    complete=False
    failures=[row for row in libraries if row.get('status') not in
              {'generated','generated_uncached','cache_hit','explicit_metadata'}]
    return dict(source_models=source_models,call_index={},python_definitions=python_definitions,pythonDefinitionIndexComplete=python_complete,definitions=definitions,graph=graph,closures={},failures=failures,embedded=embedded,
                completeDefinitionIndex=complete)


def classify_unresolved_call(record, context, suite_source):
    """Add evidence without inferring a provider merely because some library failed."""
    if record['resolution_reason'] == 'analysis_failed':
        record['assessment'] = 'analysis_failed'
        return
    if record.get('dynamic_origin') == 'budget_exhausted':
        record.update(resolution_reason='analysis_limit', assessment='budget_exhausted')
        return
    record['assessment']='unverified_static_resolution_failure'
    if record['resolution_reason']!='keyword_not_found': return
    key=lambda name: re.sub(r'[\s_]', '', name).casefold()
    names=record.get('resolved_keywords') or [record['keyword']]
    if len(names)!=1: return
    name=names[0]
    if suite_source not in context['closures']:
        visible=set(); pending=[suite_source]
        while pending:
            source=pending.pop()
            if source in visible: continue
            visible.add(source); pending.extend(context['graph'].get(source,()))
        context['closures'][suite_source]=visible
    visible=context['closures'][suite_source]
    candidates=context['definitions'].get(key(name),set())
    if candidates and not candidates.intersection(visible):
        record.update(resolution_reason='not_in_import_closure',candidate_definitions=sorted(candidates))
        return
    failures=[row for row in context['failures'] if row.get('source') in visible]
    providers=[]
    for row in failures:
        identifier=row.get('resolvedLibrary') or row['library']
        namespaces=[row['alias']] if row.get('alias') else [Path(identifier).stem,identifier]
        if any(key(name).startswith(key(namespace)+'.') for namespace in namespaces):
            providers.append(dict(library=row['library'],status=row.get('status'),
                                  category=row.get('importFailure',{}).get('category'),source=row.get('source')))
    if providers:
        record.update(resolution_reason='defining_library_unavailable',provider_libraries=providers)
    elif failures:
        # Unqualified names cannot identify their provider without an API.
        record.update(resolution_reason='library_metadata_incomplete',unavailable_libraries=[
            dict(library=row['library'],status=row.get('status'),category=row.get('importFailure',{}).get('category'))
            for row in failures])
    elif context.get('python_definitions',{}).get(key(name)):
        record.update(resolution_reason='defined_in_unimported_library',
                      candidate_definitions=sorted(context['python_definitions'][key(name)]),
                      evidence_scope='Python AST declaration candidates; export status and runtime import visibility are unverified')
    elif not context['failures'] and context.get('pythonDefinitionIndexComplete',True) and not context['embedded'] and context.get('completeDefinitionIndex',True) and not candidates:
        record.update(resolution_reason='no_definition_at_commit',
                      evidence_scope='parsed Robot and Python declarations and successfully loaded library APIs; dynamic exports and runtime additions remain unverified')



def suite_closure(context, source):
    if source not in context['closures']:
        visible=set(); pending=[source]
        while pending:
            current=pending.pop()
            if current in visible: continue
            visible.add(current); pending.extend(context['graph'].get(current,()))
        context['closures'][source]=visible
    return context['closures'][source]



def symbol_resolves_for_test(record, context, test, source):
    """Ask the same contextual JAR lookup used by the smell visitors."""
    if source not in context["call_index"]:
        calls = {}
        pending = [context["source_models"].get(source)]
        keyword_call = jpype.JClass("lu.uni.serval.ikora.core.model.KeywordCall")
        while pending:
            node = pending.pop()
            if node is None:
                continue
            if isinstance(node, keyword_call):
                key = (str(node.getDefinitionToken().getText()), int(node.getRange().getStart().getLine()))
                calls.setdefault(key, []).append(node)
            pending.extend(node.getAstChildren())
        context["call_index"][source] = calls
    name = record["message"].partition(": ")[2]
    calls = context["call_index"][source].get((name, record.get("line")))
    if not calls:
        return False
    frame=jpype.JClass('lu.uni.serval.ikora.core.model.SuiteAnalysisContext').forTest(test)
    try: return bool(calls) and all(call.getKeyword().isPresent() for call in calls)
    finally: frame.close()

def annotate_build_symbols(records, context, suites, snapshot):
    """Contextual declaration evidence, never a replacement for JAR call resolution."""
    counts=Counter()
    for record in records:
        if record['category']!='SymbolError': continue
        source=str((snapshot/record.get('source','')).resolve())
        reaching=[suite for suite in suites if source in suite_closure(context,suite)]
        name=record['message'].partition(': ')[2]
        candidates=context['definitions'].get(re.sub(r'[\s_]','',name).casefold(),set())
        matching=[suite for suite in reaching if len(candidates.intersection(suite_closure(context,suite)))==1]
        java_tests=context.get('java_tests_by_suite',{})
        if java_tests:
            try:
                matching = [suite for suite in reaching for test in java_tests.get(suite, ())
                            if symbol_resolves_for_test(record, context, test, source)]
            except Exception as error:
                matching=[]
                record['suite_resolution_error']=type(error).__name__
                logging.exception('Optional build-symbol classification failed; retaining the raw error')
        # Unique declarations are evidence of namespace visibility. Runtime effects,
        # embedded keywords and invocation-specific values require Java resolution.
        record.update(suite_resolvable=bool(matching), analyzed_suites_reaching_source=len(reaching),
                      suite_resolution_evidence=('JAR suite-context lookup; invocation arguments not bound' if java_tests else
                                                 'unique Robot declaration in import closure; invocation effects unverified'))
        bucket=('not_reachable_from_analyzed_suites' if not reaching else
                'suite_resolvable' if matching else 'definition_in_index_but_unresolved' if candidates else
                'no_definition_in_robot_index')
        record['symbol_bucket']=bucket; counts[bucket]+=1
    return dict(counts)


def unresolved_buckets(calls):
    counts=dict.fromkeys(['Dynamic','Ambiguous','RepoDefect','ToolGap','Unverified','Budget_Exhausted'],0)
    for call in calls:
        reason=call.get('resolution_reason')
        bucket=('Budget_Exhausted' if call.get('dynamic_origin') == 'budget_exhausted' else
                'Dynamic' if reason=='dynamic_target' else 'Ambiguous' if reason=='ambiguous_keyword' else
                'RepoDefect' if call.get('assessment')=='confirmed_repository_defect' else
                'ToolGap' if reason in {'analysis_limit','analysis_failed','suite_context_required'} else 'Unverified')
        counts[bucket]+=1
    return {'Size_Unresolved_Calls_'+name:value for name,value in counts.items()}

def get_test_size(test, calculator, unresolved_calls: list | None = None, diagnostic_context=None,
                  classification=None) -> dict:
    """Map size and optional classification coverage to the workflow results."""
    if classification is not None and hasattr(calculator, "calculateWithClassificationCoverage"):
        coverage = calculator.calculateWithClassificationCoverage(test)
        result = coverage.size()
        snapshot = classification["snapshot"]
        unknown_sites = set()
        library_names = {}
        libraries = {}
        for entry in coverage.resolvedSitesByLibrary().entrySet():
            name = str(entry.getKey())
            label = diagnostic_source(name, snapshot) if Path(name).is_absolute() else name
            library_names[name] = label
            libraries[label] = {"resolved_sites": int(entry.getValue()), "unknown_calls": []}
        sources = {}
        for call in coverage.unclassifiedCalls():
            site = call.site()
            source = str(site.source())
            if source not in sources:
                sources[source] = diagnostic_source(source, snapshot)
            location = (sources[source], int(site.line()), int(site.column()))
            unknown_sites.add(location)
            libraries[library_names[str(call.library())]]["unknown_calls"].append(dict(
                source=location[0], line=location[1], column=location[2], keyword=str(call.keyword()),
            ))
        for library in libraries.values():
            calls = library["unknown_calls"]
            calls.sort(key=lambda call: (call["source"], call["line"], call["column"], call["keyword"]))
            library["unknown_sites"] = len({(call["source"], call["line"], call["column"]) for call in calls})
            library["unknown_keywords"] = sorted({call["keyword"] for call in calls})
        classification.update(resolved_sites=int(coverage.resolvedSites()), unknown_sites=len(unknown_sites), libraries=libraries)
    else:
        result = calculator.calculate(test)
    if unresolved_calls is not None:
        for call in result.getUnresolvedCalls():
            name = str(call.getKeyword())
            record = {"source": str(call.getSource()), "line": int(call.getLine()),
                      "column": int(call.getColumn()), "keyword": name,
                      "resolution_reason": "dynamic_target" if re.search(r"[$@&%]\{", name) else "keyword_not_found"}
            resolved_names = []
            try:
                if hasattr(call, 'getResolutionReason'):
                    record['resolution_reason'] = str(call.getResolutionReason())
                    if hasattr(call, 'getDynamicOrigin') and call.getDynamicOrigin() is not None:
                        record['dynamic_origin'] = str(call.getDynamicOrigin())
                    if hasattr(call, 'getDynamicChain') and call.getDynamicChain() is not None:
                        record['dynamic_chain'] = json.loads(str(call.getDynamicChain()))
                    if hasattr(call, 'getAnalysisError') and call.getAnalysisError() is not None:
                        record['analysis_error'] = str(call.getAnalysisError())
                    resolved_names = [str(value) for value in call.getResolvedKeywords()]
                    if resolved_names and resolved_names != [name]:
                        record['resolved_keywords'] = resolved_names
                if record['resolution_reason'] == 'keyword_not_found':
                    token = jpype.JClass('lu.uni.serval.ikora.core.model.Token').fromString(resolved_names[0] if len(resolved_names) == 1 else name)
                    candidates = test.getSourceFile().findUserKeyword(token)
                    if candidates.isEmpty():
                        qualified = token.splitLibrary()
                        candidates = test.getSourceFile().findUserKeyword(str(qualified.getLeft().getText()), qualified.getRight())
                    if not candidates.isEmpty():
                        record['resolution_reason'] = 'suite_context_required' if candidates.size() == 1 else 'ambiguous_keyword'
                        record['candidate_definitions'] = sorted({str(candidate.getSource().getAbsolutePath()) for candidate in candidates})
                if (diagnostic_context is not None or record.get('dynamic_origin') == 'budget_exhausted'
                        or record['resolution_reason'] == 'analysis_failed'):
                    classify_unresolved_call(record,diagnostic_context,str(test.getSource().getAbsolutePath()))
            except Exception as error:
                record['classification_error']=type(error).__name__
                logging.exception('Could not classify unresolved-call provenance; retaining its original count')
            unresolved_calls.append(record)
    if classification is not None and hasattr(result, "getAnalysisWorkJson"):
        classification["analysis_work"] = json.loads(str(result.getAnalysisWorkJson()))
    return {
        "Test_LOC": int(result.getTestLoc()),
        "Test_SLOC": int(result.getTestSloc()),
        "Inclusive_LOC": int(result.getInclusiveLoc()),
        "Inclusive_SLOC": int(result.getInclusiveSloc()),
        "Size_Unresolved_Calls": int(result.getUnresolvedCallCount()),
    }


def clear_ikora_statement_cache() -> None:
    """Release cached tests only when every submitted metric has completed."""
    if _IKORA_WORKERS_MAY_BE_RUNNING:
        logging.warning("Skipping Ikora cache cleanup: detection workers may still be running")
        return
    try:
        counter = jpype.JClass("lu.uni.serval.ikora.smells.utils.StatementCounter")
        cache_field = counter.class_.getDeclaredField("cache")
        cache_field.setAccessible(True)
        cache_field.get(None).clear()
    except Exception:
        # A cleanup incompatibility must not discard successfully collected data.
        logging.exception("Could not clear Ikora statement cache")


def diagnostic_source(path: str, snapshot: Path) -> str:
    try:
        return Path(path).resolve().relative_to(snapshot.resolve()).as_posix()
    except ValueError:
        return path


def write_build_diagnostics(build, snapshot: Path, prefix: Path, metadata: dict, context=None, suites=()):
    """Persist all Java diagnostics, including errors outside the project's file map."""
    records = []
    def collect(errors, source):
        for error in errors.getAll():
            record = {"category": str(error.getClass().getSimpleName()), "source": source, "message": str(error.getMessage())}
            if hasattr(error, "getRange") and error.getRange() is not None:
                position = error.getRange().getStart()
                record.update(line=int(position.getLine()), column=int(position.getLineOffset()))
            if hasattr(error, "getException"):
                record["exception"] = str(error.getException())
            records.append(record)
    errors = build.getErrors()
    collect(errors.inMemory(), "<IN_MEMORY>")
    for entry in errors.getSourceErrors().entrySet():
        collect(entry.getValue(), diagnostic_source(str(entry.getKey().getAbsolutePath()), snapshot))
    for error in errors.getLibraryErrors():
        records.append({"category": "LibraryError", "message": str(error.getMessage())})
    records.sort(key=lambda r: (r.get("source", ""), r.get("line", -1), r.get("column", -1), r["message"]))
    resource_imports = []
    for project in build.getProjects():
        for file in project.getFiles().values():
            if file is None:
                continue
            for resource in file.getSettings().getResources():
                resolved = resource.isPathResolved()
                resource_imports.append({
                    'source': diagnostic_source(str(file.getSource().getAbsolutePath()), snapshot),
                    'declared': str(resource.getFilePath().getText()),
                    'target': diagnostic_source(str(resource.getFile().getAbsolutePath()), snapshot) if resolved else None,
                    'exists': bool(resource.getFile().isFile()) if resolved else False,
                    'model_present': bool(resource.getTarget().isPresent()) if resolved else False,
                    'parsed': bool(resource.getFile().isFile() and resource.getTarget().isPresent()) if resolved else False,
                })
    resource_imports.sort(key=lambda item: (item['source'], item['declared']))
    symbol_buckets=annotate_build_symbols(records,context,suites,snapshot) if context is not None else {}
    report = {"symbol_buckets":symbol_buckets,"jar": str(JAR_PATH), "jar_sha256": hashlib.sha256(JAR_PATH.read_bytes()).hexdigest() if JAR_PATH.is_file() else None,
              "analysis_timestamp_utc": time.strftime('%Y-%m-%dT%H:%M:%SZ', time.gmtime()),
              "snapshot": str(snapshot), "build_has_errors": not errors.isEmpty(),
              "counts": dict(Counter(r["category"] for r in records)), "metadata": metadata, "diagnostics": records,
              "resource_imports": resource_imports}
    prefix.with_suffix(".build.json").write_text(json.dumps(report, indent=2, ensure_ascii=False), encoding="utf-8")
    logging.info("Ikora build: has_errors=%s diagnostics=%d categories=%s metadata_keywords=%d report=%s",
                 report["build_has_errors"], len(records), report["counts"], metadata["keywords"], prefix.with_suffix(".build.json"))
    for record in records[:20]:
        logging.warning("Ikora diagnostic: %s", record)
    for warning in metadata.get('warnings',[]):
        logging.warning('Library metadata warning: %s',warning)
    for failure in metadata["failures"]:
        logging.warning("Library metadata failed: %s", failure)
    return records


def run_smell_detector(snapshot: Path, new_tests: pd.DataFrame, report_prefix: Path | None = None, build_configuration=None) -> dict:
    """Use snapshot-specific metadata and release resources even when analysis fails."""
    snapshot = Path(snapshot).resolve()
    prefix = report_prefix or CWD / "test_smells_logs" / snapshot.name
    prefix.parent.mkdir(parents=True, exist_ok=True)
    system = jpype.JClass("java.lang.System")
    previous = system.getProperty("ikora.libraryMetadata")
    try:
        metadata = {"libraries": 0, "keywords": 0, "failures": [],
                    "supplement": os.environ.get("IKORA_LIBRARY_METADATA") or previous,
                    "count_scope": "automatic imported library instances"}
        if prefix.with_suffix(".environment.json").is_file():
            metadata["dependencyEnvironment"] = str(prefix.with_suffix(".environment.json"))
        if metadata["supplement"]:
            system.setProperty("ikora.libraryMetadata", str(metadata["supplement"]))
        return _run_smell_detector(snapshot, new_tests, prefix, metadata, build_configuration)
    finally:
        if previous is None:
            system.clearProperty("ikora.libraryMetadata")
        else:
            system.setProperty("ikora.libraryMetadata", previous)
        clear_ikora_statement_cache()


def _run_smell_detector(snapshot: Path, new_tests: pd.DataFrame, report_prefix: Path, metadata: dict, build_configuration=None) -> dict:
    """Build once per snapshot and call Ikora directly, without a CLI process."""
    detector = jpype.JClass("lu.uni.serval.ikora.smells.SmellDetector").all()
    if hasattr(detector, "openSession"):
        with detector.openSession() as session:
            return analyze_snapshot_with_detector(snapshot, new_tests, report_prefix, metadata, build_configuration, session)
    return analyze_snapshot_with_detector(snapshot, new_tests, report_prefix, metadata, build_configuration, detector)


def analyze_snapshot_with_detector(snapshot, new_tests, report_prefix, metadata, build_configuration, detector):
    global _IKORA_WORKERS_MAY_BE_RUNNING
    Builder = jpype.JClass("lu.uni.serval.ikora.core.builder.Builder")
    BuildConfiguration = jpype.JClass("lu.uni.serval.ikora.core.BuildConfiguration")
    SmellConfiguration = jpype.JClass("lu.uni.serval.ikora.smells.SmellConfiguration")
    CloneDetection = jpype.JClass(
        "lu.uni.serval.ikora.core.analytics.clones.KeywordCloneDetection"
    )
    if build_configuration is None:
        build_configuration = BuildConfiguration()
        if not os.environ.get("IKORA_LIBDOC_PYTHON") and jpype.JClass("java.lang.System").getProperty("ikora.libdoc.python") is None:
            build_configuration.setLibdocPython(sys.executable)
    java_file = jpype.JClass("java.io.File")
    catalogs = library_catalogs_directory()
    if catalogs is not None:
        if not hasattr(build_configuration, "setLibraryCatalogsDirectory"):
            raise ValueError("Reviewed library catalogs require an Ikora JAR that supports them")
        build_configuration.setLibraryCatalogsDirectory(java_file(str(catalogs)))
    build_configuration.setExecutionDirectory(java_file(str(snapshot.resolve())))
    build_configuration.setLibdocReport(java_file(str(report_prefix.with_suffix(".libraries.json"))))
    # Company conventions are explicit input variables, not source-file rewrites.
    import_variables = jpype.JClass("java.util.LinkedHashMap")()
    for name, folder in configured_import_directories(snapshot).items():
        import_variables.put(name, (snapshot / folder).resolve().as_posix())
    build_configuration.setImportVariables(import_variables)
    # Explicit snapshot-local Python source roots also work with the isolated -I bridge.
    source_paths = jpype.JClass("java.util.ArrayList")()
    if hasattr(build_configuration, "getLibdocSourcePaths"):
        source_paths.addAll(build_configuration.getLibdocSourcePaths())
    for name, folder in configured_import_directories(snapshot).items():
        if name == "GLOBAL_KEYWORDS_DIR":
            source_paths.add(java_file(str((snapshot / folder).resolve())))
    if hasattr(build_configuration, "setLibdocSourcePaths"):
        build_configuration.setLibdocSourcePaths(source_paths)
    logging.info("Analysis phase=build")
    build = Builder.build(java_file(str(snapshot.resolve())), build_configuration, True)
    if build is None or build.getProjects() is None or build.getProjects().isEmpty():
        raise ValueError(f"Ikora built no projects for {snapshot}")
    errors = build.getErrors()
    try:
        discovery = json.loads(report_prefix.with_suffix(".libraries.json").read_text(encoding="utf-8"))
        metadata["automatic"] = discovery
        metadata["libraries"] = len(discovery["libraries"])
        metadata["keywords"] = sum(row.get("keywords", 0) for row in discovery["libraries"])
        metadata['warnings']=[{'source':row['source'],'library':row['library'],'warning':warning}
                              for row in discovery['libraries'] for warning in row.get('warnings',[])]
        metadata["failures"] = [{"source": row["source"], "error": row.get("error", row["status"])}
                                for row in discovery["libraries"] if row["status"] in {"failed", "unresolved_arguments", "unresolved_import"}]
    except (OSError, ValueError) as error:
        metadata["failures"].append({"source": "automatic metadata report", "error": str(error)})

    configuration = SmellConfiguration()
    logging.info("Analysis phase=clones")
    configuration.setClones(CloneDetection.findClones(build.getProjects()))
    logging.info("Analysis phase=index")
    test_index = {}
    for project in build.getProjects():
        for test in project.getTestCases():
            key = (Path(str(test.getSource().getAbsolutePath())).resolve(), robot_test_name_key(test.getName()))
            test_index.setdefault(key, []).append(test)

    size_calculator = jpype.JClass("lu.uni.serval.ikora.core.analytics.TestSizeCalculator")()
    try:
        diagnostic_context=resolution_context(build,metadata.get('automatic',{}).get('libraries',[]))
    except Exception:
        logging.exception('Could not index optional unresolved-call provenance; retaining Java analysis results')
        diagnostic_context=None
    requested_tests = new_tests.to_dict("records")
    paths = {path: (snapshot / path).resolve() for path in {row["File_Path"] for row in requested_tests}}
    suites = {str(path) for path in paths.values()}
    if diagnostic_context is not None:
        java_tests = {}
        for row in requested_tests:
            path = paths[row["File_Path"]]
            tests = test_index.get((path, robot_test_name_key(row["Test_Name"])), [])
            if tests:
                java_tests.setdefault(str(path), []).extend(tests)
        diagnostic_context["java_tests_by_suite"] = java_tests
    build_records=write_build_diagnostics(build,snapshot,report_prefix,metadata,diagnostic_context,suites)
    symbols_by_source = Counter(
        str((snapshot / row.get("source", "")).resolve()) for row in build_records if row["category"] == "SymbolError"
    ) if diagnostic_context is not None else {}
    reachable_symbol_counts = {}
    output = {"files": [], "errors": []}
    unresolved_report = []
    classification_reports = []
    trace_sources = {}

    def normalize_work_sites(entries):
        for entry in entries:
            for step in (entry, *entry.get("topConsumers", [])):
                if "source" in step:
                    source = step["source"]
                    if source not in trace_sources:
                        trace_sources[source] = diagnostic_source(source, snapshot)
                    step["source"] = trace_sources[source]
    for index, requested in enumerate(requested_tests, start=1):
        path = paths[requested["File_Path"]]
        name = requested["Test_Name"]
        classification = {"test": str(name), "version": requested.get("Test_Version", None),
                          "source": diagnostic_source(str(path), snapshot), "snapshot": snapshot}
        classification_reports.append(classification)
        try:
            matches = test_index.get((path, robot_test_name_key(name)), [])
            if len(matches) != 1:
                raise ValueError(f"Expected one Java test for {name!r}, got {len(matches)}")
            # Preserve the cleanup guard if a metric call is interrupted.
            earlier_workers_pending = _IKORA_WORKERS_MAY_BE_RUNNING
            _IKORA_WORKERS_MAY_BE_RUNNING = True
            logging.info("Analysis %d/%d phase=smells file=%s test=%s", index, len(requested_tests),
                         requested["File_Path"], name)
            if hasattr(detector, "computeMetricsRetainingFailures"):
                results = detector.computeMetricsRetainingFailures(matches[0], configuration)
                for failure in results.getFailures().entrySet():
                    logging.error("Smell metric unavailable: file=%s test=%s metric=%s\n%s",
                                  path, name, failure.getKey().name(), failure.getValue())
            else:
                results = detector.computeMetrics(matches[0], configuration)
            metrics = {}
            smells = []
            for result in results:
                smell_type = str(result.getType().name())
                metrics[smell_type] = {
                    "count": float(result.getRawValue()),
                    "density": float(result.getNormalizedValue()),
                }
                for node in result.getNodes():
                    smells.append({
                        "type": smell_type,
                        "sourcePath": str(node.getSource().getAbsolutePath()),
                    })
            # Verify the expected metric set as well as Java worker completion.
            if set(metrics) != set(TEST_SMELLS):
                raise ValueError(f"Incomplete smell metrics: {sorted(set(TEST_SMELLS) - set(metrics))}")
            _IKORA_WORKERS_MAY_BE_RUNNING = earlier_workers_pending
            # Size collection is supplementary: never discard valid smell
            # metrics because a source range or optional Java API is missing.
            size = dict.fromkeys(SIZE_COLUMNS + CLASSIFICATION_COLUMNS, np.nan)
            size["Size_Build_Has_Errors"] = int(not errors.isEmpty())
            size["Size_Collection_Failed"] = 0
            unresolved_calls = []
            unresolved_record = {"test": str(name), "source": diagnostic_source(str(path), snapshot),
                                 "calls": unresolved_calls}
            try:
                logging.info("Analysis %d/%d phase=size file=%s test=%s", index, len(requested_tests),
                             requested["File_Path"], name)
                size_started = time.monotonic()
                size.update(get_test_size(matches[0], size_calculator, unresolved_calls, diagnostic_context, classification))
                size_elapsed = time.monotonic() - size_started
                if "resolved_sites" in classification:
                    size.update(zip(CLASSIFICATION_COLUMNS, (classification["resolved_sites"], classification["unknown_sites"])))
                size.update(unresolved_buckets(unresolved_calls))
                size["Size_Collection_Failed"] = int(any(call.get('resolution_reason') == 'analysis_failed'
                                                         for call in unresolved_calls))
                if diagnostic_context is not None:
                    if path not in reachable_symbol_counts:
                        reachable_symbol_counts[path] = sum(symbols_by_source[source]
                                                           for source in suite_closure(diagnostic_context, str(path)))
                    size['Size_Build_Symbol_Errors_Reachable'] = reachable_symbol_counts[path]
                passes = classification.get("analysis_work")
                if passes is not None:
                    normalize_work_sites(passes)
                    unresolved_record["analysis_work"] = passes
                    unresolved_record["size_analysis_seconds"] = size_elapsed
                    logging.info("Size work budget file=%s test=%s seconds=%.3f passes=%s",
                                 requested["File_Path"], name, size_elapsed, passes)
            except Exception as error:
                size["Size_Collection_Failed"] = 1
                unresolved_record["analysis_error"] = str(error)
                logging.exception(
                    "Size collection failed; retaining smell metrics: snapshot=%s file=%s test=%s",
                    snapshot, path, name,
                )
            for call in unresolved_calls:
                try:
                    call["source"] = diagnostic_source(call["source"], snapshot)
                    normalize_work_sites(call.get("dynamic_chain", []))
                    if 'candidate_definitions' in call:
                        call['candidate_definitions'] = [diagnostic_source(source, snapshot) for source in call['candidate_definitions']]
                except Exception as error:
                    call["provenance_error"] = type(error).__name__
                    logging.exception("Unresolved-call provenance failed; retaining call")
            unresolved_report.append(unresolved_record)
            if unresolved_calls:
                logging.warning("Unresolved calls: file=%s test=%s count=%d details=%s", requested["File_Path"], name, len(unresolved_calls), unresolved_calls[:10])
            output["files"].append({"tests": [{
                "name": name, "sourcePath": str(path), "smells": smells, "metrics": metrics, "size": size,
            }]})
        except (jpype.JException, ValueError) as error:
            logging.exception("Java smell detection failed: file=%s test=%s", path, name)
            output["errors"].append({
                "name": name, "sourcePath": str(path),
                "type": type(error).__name__, "message": str(error),
            })
    logging.info("Analysis phase=reports")
    report_prefix.with_suffix(".unresolved.json").write_text(json.dumps(unresolved_report, indent=2, ensure_ascii=False), encoding="utf-8")
    write_unresolved_summary(unresolved_report, report_prefix)
    write_classification_coverage(classification_reports, report_prefix)
    logging.info("Analyzed %d tests; failed=%d tests_with_unresolved_calls=%d", len(output["files"]), len(output["errors"]), sum(bool(row["calls"]) for row in unresolved_report))
    return output


def resolve_result_path(path, sources):
    path = str(path)
    if path not in sources:
        sources[path] = Path(path).resolve()
    return sources[path]


def index_smell_results(output):
    tests, errors, sources = {}, {}, {}
    successful = (test for group in output["files"] for test in group["tests"])
    for rows, index in ((output["errors"], errors), (successful, tests)):
        for row in rows:
            source = resolve_result_path(row["sourcePath"], sources)
            index.setdefault((source, row["name"]), []).append(row)
    return tests, errors, sources


def parse_test_smells(output: dict, file_path, test_name, result_index=None):
    """Extract one test's counts from the batch response, or report its failure."""
    tests, errors, sources = index_smell_results(output) if result_index is None else result_index
    source_path = resolve_result_path(file_path, sources)
    key = (source_path, test_name)
    failures = errors.get(key)
    if failures:
        error = failures[0]
        raise ValueError(f"{error['type']}: {error['message']}")
    matching_tests = tests.get(key, [])
    if len(matching_tests) != 1:
        raise ValueError(f"Expected one result for {test_name!r}, got {len(matching_tests)}")

    # Raw values count traversed occurrences; node sets count distinct locations.
    # Densities use each check's own denominator, not test-file line counts.
    # Preserve Java NaN for undefined densities instead of treating it as zero.
    metrics = matching_tests[0]["metrics"]
    counts = dict.fromkeys(SMELL_LOCATIONS, 0)
    for smell_type in TEST_SMELLS:
        counts[smell_type] = metrics[smell_type]["count"]
        counts[f"{smell_type}_Density"] = metrics[smell_type]["density"]
    for smell in matching_tests[0]["smells"]:
        source = smell["sourcePath"]
        if resolve_result_path(source, sources) == source_path:
            counts["Num_Smells_Test_File"] += 1
        elif Path(source).suffix.lower() in {".robot", ".resource", ".md", ".markdown"}:
            counts["Num_Smells_Resources_File"] += 1
        else:
            counts["Num_Smells_Other_File"] += 1

    counts.update(matching_tests[0]["size"])
    return [counts[column] for column in METRIC_COLUMNS]


TEST_SMELLS = [
    "ARMY_OF_CLONES", "COMPLICATED_SETUP_SCENARIOS", "CONDITIONAL_ASSERTION",
    "HARDCODED_ENVIRONMENT_CONFIGURATIONS", "HARD_CODED_VALUES", "HIDING_TEST_DATA",
    "LACK_OF_ENCAPSULATION", "LONG_TEST_STEPS", "MIDDLE_MAN", "MISSING_ASSERTION",
    "MISSING_DOCUMENTATION", "NARCISSISTIC", "NOISY_LOGGING", "ON_THE_FLY",
    "OVER_CHECKING", "SAME_DOCUMENTATION", "SENSITIVE_LOCATOR", "SNEAKY_CHECKING",
    "STINKY_SYNCHRONIZATION_SYNDROME",
]
SMELL_LOCATIONS = [
    "Num_Smells_Test_File", "Num_Smells_Resources_File", "Num_Smells_Other_File",
]

DENSITY_COLUMNS = [f"{smell}_Density" for smell in TEST_SMELLS]
SIZE_COLUMNS = [
    "Test_LOC", "Test_SLOC", "Inclusive_LOC", "Inclusive_SLOC",
    "Size_Unresolved_Calls", "Size_Build_Has_Errors",
    "Size_Collection_Failed", "Size_Build_Symbol_Errors_Reachable",
    *['Size_Unresolved_Calls_'+name for name in ['Dynamic','Ambiguous','RepoDefect','ToolGap','Unverified','Budget_Exhausted']],
]
CLASSIFICATION_COLUMNS = ["Classification_Resolved_Library_Call_Sites", "Classification_Unknown_Library_Call_Sites"]
METRIC_COLUMNS = TEST_SMELLS + SMELL_LOCATIONS + DENSITY_COLUMNS + SIZE_COLUMNS + CLASSIFICATION_COLUMNS

metadata_columns = ["Test_Name", "Test_Version", "File_Path", "Commit", "Start_Line", "End_Line"]
execution_key_columns = ["Test_Name", "Test_Version", "Commit"]
result_columns = metadata_columns + METRIC_COLUMNS


def write_classification_coverage(reports: list, prefix: Path) -> None:
    """Summarize distinct per-test sites by library and list UNKNOWN targets."""
    libraries = {}
    tests = []
    for report in reports:
        test = {key: value for key, value in report.items() if key != "snapshot"}
        test["status"] = "collected" if "resolved_sites" in test else "unavailable"
        tests.append(test)
        for name, coverage in test.get("libraries", {}).items():
            summary = libraries.setdefault(name, dict(resolved_test_sites=0, unknown_test_sites=0,
                                                      tests_with_unknown_sites=0, unknown_keywords=set()))
            summary["resolved_test_sites"] += coverage["resolved_sites"]
            summary["unknown_test_sites"] += coverage["unknown_sites"]
            summary["tests_with_unknown_sites"] += bool(coverage["unknown_sites"])
            summary["unknown_keywords"].update(coverage["unknown_keywords"])
    for library in libraries.values():
        library["unknown_keywords"] = sorted(library["unknown_keywords"])
    checkpoints.atomic_json(prefix.with_suffix(".classification-coverage.json"), {
        "tests_with_coverage": sum(test["status"] == "collected" for test in tests),
        "tests_without_coverage": sum(test["status"] == "unavailable" for test in tests),
        "libraries": dict(sorted(libraries.items())),
        "tests": tests,
    }, indent=2)


def write_unresolved_summary(reports: list, prefix: Path) -> None:
    """Group shared unresolved call sites without changing per-test counts."""
    sites = {}
    assessments = set()
    for report in reports:
        seen = set()
        for call in report["calls"]:
            assessment = call.get("assessment")
            assessments.add(assessment if assessment in {"budget_exhausted", "analysis_failed"}
                            else "unverified_static_resolution_failures")
            key = (call["source"], call["line"], call["column"], call["keyword"])
            if key in seen:
                continue
            seen.add(key)
            entry = sites.setdefault(key, {**call, "affected_tests": 0})
            entry["affected_tests"] += 1
    ranked = sorted(sites.values(), key=lambda row: (
        -row["affected_tests"], row["source"], row["line"], row["column"], row["keyword"],
    ))
    summary = {
        "tests_with_size_results": sum("analysis_error" not in row for row in reports),
        "tests_with_unresolved_calls": sum(bool(row["calls"]) for row in reports),
        "unique_unresolved_sites": len(ranked),
        "assessment": (next(iter(assessments)) if len(assessments) == 1 else
                       "mixed_resolution_failures" if assessments else "no_reported_unresolved_calls"),
        "unresolved_calls_are_proven_repository_defects": False,
        "sites": ranked,
    }
    try:
        libraries=json.loads(prefix.with_suffix('.libraries.json').read_text(encoding='utf-8')).get('libraries',[])
        summary['library_warning_counts']=dict(Counter(warning for row in libraries for warning in row.get('warnings',[])))
    except (OSError,ValueError):
        summary['library_warning_counts']={}
    checkpoints.atomic_json(prefix.with_suffix('.unresolved-summary.json'), summary, indent=2)
    for site in ranked[:10]:
        logging.warning("Shared unresolved call: %s", site)


def summarize_unresolved_reports(directory: Path) -> int:
    """Summarize existing private reports without a JVM or another analysis run."""
    if not directory.is_dir():
        raise FileNotFoundError(f"Log directory not found: {directory}")
    count = 0
    for path in sorted(directory.glob("*.unresolved.json")):
        prefix = path.with_name(path.name.removesuffix(".unresolved.json"))
        write_unresolved_summary(json.loads(path.read_text(encoding="utf-8")), prefix)
        count += 1
    return count


def save_csv(frame: pd.DataFrame, path: Path) -> Path:
    """Parent-only atomic replacement, retaining results if a destination is locked."""
    path = Path(path)
    path.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.NamedTemporaryFile(
        dir=path.parent, prefix=f"{path.stem}.recovery-", suffix=".csv", delete=False,
    ) as stream:
        temporary = Path(stream.name)
    preserve_temporary = False
    try:
        frame.to_csv(temporary)
        with temporary.open('r+b') as completed_stream:
            os.fsync(completed_stream.fileno())
        for attempt in range(3):
            try:
                os.replace(temporary, path)
                return path
            except PermissionError:
                if attempt < 2:
                    time.sleep(0.2)
        recovery = path.with_name(f"{path.stem}.recovery{path.suffix}")
        try:
            os.replace(temporary, recovery)
        except PermissionError:
            # Even the regular recovery file can be open in Excel. Retain the
            # already completed unique CSV rather than discarding these rows.
            recovery = temporary
            preserve_temporary = True
        message = f"Access denied replacing {path}; results saved to {recovery}."
        logging.error(message)
        print(message, file=sys.stderr)
        return recovery
    finally:
        if not preserve_temporary:
            temporary.unlink(missing_ok=True)


def save_failure_csv(frame: pd.DataFrame, path: Path) -> Path | None:
    """Clear a stale failure report after the last failed execution recovers."""
    return save_csv(frame, path) if not frame.empty or path.exists() else None


def concat_rows(first: pd.DataFrame, *others: pd.DataFrame) -> pd.DataFrame:
    """Keep all rows/columns without empty or all-NA columns influencing dtypes."""
    frames = (first, *others)
    columns = first.columns
    for frame in others:
        columns = columns.union(frame.columns, sort=False)
    populated = [frame.dropna(axis=1, how="all") for frame in frames if len(frame.index)]
    if not populated:
        return first.reindex(columns=columns).reset_index(drop=True).copy()
    return pd.concat(populated, ignore_index=True).reindex(columns=columns)


def robot_test_name_key(name):
    return re.sub(r"[\s_]", "", str(name)).casefold()


def locate_execution_tests(rows, commit):
    """Find the requested tests in one snapshot and report missing or ambiguous names."""
    locations = {robot_test_name_key(name): [] for name in rows.loc[rows["File_Path"].isna(), "Test_Name"]}
    if not locations:
        return rows, []
    for path in get_robot_files_at_commit(commit):
        for name, start, end in robot_test_locations(get_file_content_at_commit(commit, path), path):
            key = robot_test_name_key(name)
            if key in locations:
                locations[key].append((path, start, end))

    found, failures = [], []
    for row in rows.to_dict("records"):
        if pd.notna(row["File_Path"]):
            found.append(row)
            continue
        matches = locations[robot_test_name_key(row["Test_Name"])]
        if len(matches) == 1:
            row["File_Path"], row["Start_Line"], row["End_Line"] = matches[0]
            found.append(row)
        else:
            error = ("Test name is ambiguous: " + ", ".join(f"{path}:{line}" for path, line, _ in sorted(matches))
                     if matches else "Test name was not found in the selected commit")
            failures.append({**row, "Error": error})
    return pd.DataFrame(found, columns=metadata_columns), failures


def update_failure_rows(previous, failures, successes):
    """Keep the latest outstanding failure for each test version and commit."""
    combined = concat_rows(previous, failures)
    keys = execution_key_columns
    if combined.empty:
        return combined
    combined = combined.drop_duplicates(subset=keys, keep='last')
    if not successes.empty:
        recovered = pd.MultiIndex.from_frame(successes[keys].astype(str))
        outstanding = pd.MultiIndex.from_frame(combined[keys].astype(str))
        combined = combined.loc[~outstanding.isin(recovered)]
    return combined


def apply_dependency_environment(configuration, prepared):
    paths = jpype.JClass("java.util.ArrayList")()
    java_file = jpype.JClass("java.io.File")
    for path in prepared['dependencyPaths']:
        paths.add(java_file(path))
    configuration.setLibdocDependencyPaths(paths)
    if hasattr(configuration, 'setLibdocDependencyEnvironmentKey'):
        configuration.setLibdocDependencyEnvironmentKey(prepared.get('environmentKey'))
    if prepared.get('selectedPython'):
        configuration.setLibdocPython(prepared['selectedPython'])


def metadata_failure_details(prefix):
    """Detect a subprocess outage, independent of ordinary library import errors."""
    try:
        rows = json.loads(prefix.with_suffix('.libraries.json').read_text(encoding='utf-8'))['libraries']
    except (OSError, ValueError, KeyError):
        return None
    attempts = [row for row in rows if row.get('status') in
                {'failed', 'generated', 'generated_uncached', 'cache_hit', 'explicit_metadata'}]
    failures = Counter()
    legacy_errors = {
        'python metadata process timed out': 'timeout',
        'cannot start configured python executable': 'spawn_failed',
        'python metadata process returned no response': 'no_response',
    }
    for row in attempts:
        if row.get('status') != 'failed':
            continue
        kind = (row.get('importFailure') or {}).get('category')
        if kind in {'timeout', 'spawn_failed', 'java_spawn_helper_failed', 'no_response'}:
            failures[kind] += 1
        elif not kind:
            message = (row.get('error') or '').lower()
            for fragment, legacy_kind in legacy_errors.items():
                if fragment in message:
                    failures[legacy_kind] += 1
                    break
    failed = sum(failures.values())
    return (failed, len(attempts), failures) if 10 * failed > len(attempts) else None


def probe_metadata_interpreter(executable):
    try:
        subprocess.run([executable, '-I', '-c', 'pass'], timeout=30, check=True, capture_output=True)
    except OSError as error:
        raise RuntimeError(f'Library metadata unusable: Python launch probe failed ({type(error).__name__}, '
                           f'OS error {error.errno})') from None
    except subprocess.TimeoutExpired:
        raise RuntimeError('Library metadata unusable: Python launch probe timed out') from None
    except subprocess.CalledProcessError as error:
        raise RuntimeError(f'Library metadata unusable: Python launch probe exited with status {error.returncode}') from None


def run_with_metadata_health_check(snapshot, tests, prefix, configuration, prepared, prepare_again):
    output = analyze_with_dependency_recovery(snapshot, tests, prefix, configuration, prepared, prepare_again)
    failure = metadata_failure_details(prefix)
    if failure is None:
        return output
    failed, attempted, kinds = failure
    logging.warning('Python metadata subprocess failed for %d/%d imports (%s); retrying once',
                    failed, attempted, dict(kinds))
    if kinds.keys() - {'timeout'}:
        probe_metadata_interpreter(configuration.getLibdocPython())
    previous = configuration.getLibdocTimeoutSeconds()
    try:
        if kinds['timeout']:
            configuration.setLibdocTimeoutSeconds(max(60, previous * 2))
        output = analyze_with_dependency_recovery(snapshot, tests, prefix, configuration, prepared, prepare_again)
    finally:
        if kinds['timeout']:
            configuration.setLibdocTimeoutSeconds(previous)
    failure = metadata_failure_details(prefix)
    if failure:
        failed, attempted, kinds = failure
        hint = ' Restart the workflow if Java was updated.' if kinds['java_spawn_helper_failed'] else ''
        raise RuntimeError(f'Library metadata unusable: {failed}/{attempted} imports after retry ({dict(kinds)}).{hint}')
    return output


def prepare_with_lock_retry(*args, **kwargs):
    try:
        return prepare_dependencies(*args, **kwargs)
    except DependencyPreparationLockTimeout:
        logging.warning('Dependency cache was busy; retrying preparation once')
        return prepare_dependencies(*args, **kwargs)


def analyze_with_dependency_recovery(snapshot, tests, prefix, configuration, prepared, prepare_again):
    """Retry actual missing imports, without hiding failures or guessing aliases.

    Each candidate uses the same dated solver and verified wheel contents.
    Failed recovery preserves the original analysis and its diagnostics.
    """
    from robot.libraries import STDLIBS
    baseline=prepared.get('environmentKey')
    accepted=[]
    state_path=prefix.with_suffix('.recovery-state.json')
    try:
        state=json.loads(state_path.read_text(encoding='utf-8'))
        if baseline and state.get('baselineEnvironmentKey')==baseline and state.get('modules'):
            report_path=prefix.with_suffix('.recovery-resumed.environment.json')
            resumed=prepare_again(state['modules'],report_path)
            verified={item['module'] for item in resumed.get('inferredModules',[]) if item.get('status')=='verified_wheel_contents'}
            if set(state['modules']).issubset(verified):
                accepted=list(state['modules']); prepared.clear(); prepared.update(resumed)
                checkpoints.atomic_json(prefix.with_suffix('.environment.json'), json.loads(report_path.read_text(encoding='utf-8')), indent=2)
    except FileNotFoundError:
        pass  # No recovery state on a normal first analysis.
    except (OSError,ValueError,RuntimeError):
        logging.exception('Could not resume dependency recovery; retrying normal analysis')
    apply_dependency_environment(configuration, prepared)
    output = run_smell_detector(snapshot, tests, prefix, configuration)
    attempted=set(accepted)
    for attempt in range(8):
        try:
            report = json.loads(prefix.with_suffix('.libraries.json').read_text(encoding='utf-8'))
        except (OSError, ValueError):
            break
        missing = set()
        for row in report.get('libraries', []):
            failure = row.get('importFailure', {})
            if row.get('status') == 'failed' and failure.get('category') == 'missing_module':
                module = failure.get('module', '')
                if row.get('library') in STDLIBS and module==row['library']:
                    # Robot standard-library names are not PyPI distribution guesses.
                    continue
                if re.fullmatch(r'[A-Za-z_][A-Za-z0-9_]*(?:\.[A-Za-z_][A-Za-z0-9_]*)*', module) and module.split('.')[0] not in sys.stdlib_module_names:
                    missing.add(module)
        remaining = sorted(missing - attempted)
        if not remaining:
            break
        module = remaining[0]
        attempted.add(module)
        recovery_report = prefix.with_suffix(f'.recovery-{attempt + 1:02}.environment.json')
        try:
            recovered = prepare_again(accepted + [module], recovery_report)
        except Exception:
            logging.exception('Dependency import recovery failed for module=%s; report=%s', module, recovery_report)
            continue
        verified = {item['module'] for item in recovered.get('inferredModules', [])
                    if item.get('status') == 'verified_wheel_contents'}
        if not set(accepted+[module]).issubset(verified):
            logging.warning('Dependency import recovery has no verified mapping for module=%s', module)
            continue
        accepted.append(module)
        checkpoints.atomic_json(prefix.with_suffix('.recovery-state.json'),dict(schema=1,baselineEnvironmentKey=baseline,modules=accepted,stage='prepared_pending_analysis',environmentKey=recovered.get('environmentKey')), indent=2)
        if prepared is not recovered:
            prepared.clear(); prepared.update(recovered)
        apply_dependency_environment(configuration, recovered)
        checkpoints.atomic_json(prefix.with_suffix('.environment.json'), json.loads(recovery_report.read_text(encoding='utf-8')), indent=2)
        output = run_smell_detector(snapshot, tests, prefix, configuration)
        checkpoints.atomic_json(prefix.with_suffix('.recovery-state.json'),dict(schema=1,baselineEnvironmentKey=baseline,modules=accepted,stage='analysis_complete',environmentKey=recovered.get('environmentKey')), indent=2)
    if len(attempted) == 8:
        logging.warning('Reached the per-commit dependency recovery limit; remaining import failures are retained in %s',
                        prefix.with_suffix('.libraries.json'))
    return output


def record_environment_analysis_coverage(path, output):
    """Count analyzed rows under approximate reconstruction, without claiming actual impact."""
    report=json.loads(path.read_text(encoding='utf-8'))
    tests=[test for file in output.get('files',[]) for test in file.get('tests',[])]
    archive_approximation=bool(report.get('archiveDependencies',{}).get('historicalApproximationUsed'))
    report['analysisCoverage']={
        'testsAnalyzed':len(tests),
        'testsWithUnresolvedCalls':sum(test.get('size',{}).get('Size_Unresolved_Calls',0)>0 for test in tests),
        'testsWithUnknownResolutionCoverage':sum(bool(test.get('size',{}).get('Size_Collection_Failed',0)) for test in tests),
        'testsAnalyzedInArchiveApproximationEnvironment':len(tests) if archive_approximation else 0,
        'actualTestsAffectedByArchiveApproximationKnown':False,
        'unresolvedCallsAreProvenRepositoryDefects':False}
    checkpoints.atomic_json(path, report, indent=2)


def _analyze_commit(commit_hash: str, new_tests_in_commit: pd.DataFrame, history_reference: str | None = None, jar_path: str | None = None, inventory_path: str | None = None):
    """Worker: private JVM/checkout/log; return Python data only, never write CSVs."""
    global JAR_PATH
    if jar_path is not None:
        JAR_PATH = Path(jar_path)
    log_dir = CWD / "test_smells_logs"
    log_dir.mkdir(exist_ok=True)
    logging.basicConfig(
        filename=log_dir / f"{commit_hash}.log", level=logging.INFO, format="%(asctime)s %(levelname)s %(message)s", force=True,
    )
    successes, failures = [], []
    try:
        logging.info("Analysis phase=java_startup")
        initialize_java()
        with owned_checkout() as directory:
            logging.info("Analysis phase=checkout")
            snapshot = checkout_repo_at_commit(REPO_PATH, commit_hash, Path(directory) / "repo")
            if new_tests_in_commit["File_Path"].isna().any():
                with Repo(snapshot) as repository:
                    selected, location_failures = locate_execution_tests(new_tests_in_commit, repository.head.commit)
                failures.extend(location_failures)
                new_tests_in_commit = selected
                if new_tests_in_commit.empty:
                    return (pd.DataFrame(columns=result_columns),
                            pd.DataFrame(failures, columns=metadata_columns + ["Error"]))
            configuration = jpype.JClass("lu.uni.serval.ikora.core.BuildConfiguration")()
            if not os.environ.get("IKORA_LIBDOC_PYTHON") and jpype.JClass("java.lang.System").getProperty("ikora.libdoc.python") is None:
                configuration.setLibdocPython(sys.executable)
            java_file = jpype.JClass("java.io.File")
            logging.info("Analysis phase=dependency_preparation commit=%s", commit_hash)
            inventory = dependency_inventory_path() if inventory_path is None else (Path(inventory_path) if inventory_path else None)
            prepared = prepare_with_lock_retry(
                REPO_PATH, commit_hash, history_reference or BRANCH, snapshot,
                (log_dir / commit_hash).with_suffix(".environment.json"),
                python=str(configuration.getLibdocPython()), inventory_path=inventory)
            def prepare_again(modules, report_path):
                result = prepare_with_lock_retry(REPO_PATH, commit_hash, history_reference or BRANCH, snapshot,
                                              report_path, python=str(configuration.getLibdocPython()),
                                              inventory_path=inventory,
                                              settings={'missing_modules': modules, 'pip_only_recovery': True,
                                                        'existing_artifacts': prepared.get('artifacts',[])})
                # The real installer already populated this snapshot. Repeating
                # extraction just to add a pip dependency can fail on existing
                # targets or overwrite its files unnecessarily.
                archive = prepared.get('archiveDependencies')
                if archive:
                    reused = dict(archive, networkRequests=0, downloads=0, installationPerformed=False,
                                  reusedFromCurrentSnapshot=True)
                    result['archiveDependencies'] = reused
                    result['dependencyPaths'] = list(dict.fromkeys(result['dependencyPaths'] + archive['dependencyPaths']))
                    report_path.write_text(json.dumps(result, indent=2), encoding='utf-8')
                return result
            output = run_with_metadata_health_check(snapshot, new_tests_in_commit, log_dir / commit_hash,
                                                      configuration, prepared, prepare_again)
            try:
                record_environment_analysis_coverage((log_dir/commit_hash).with_suffix('.environment.json'),output)
            except (OSError,ValueError):
                logging.exception('Could not annotate environment coverage; keeping analysis results')
            result_index = index_smell_results(output)
            for _, new_test in new_tests_in_commit.iterrows():
                metadata = new_test[metadata_columns].to_dict()
                try:
                    metrics = parse_test_smells(
                        output, snapshot / new_test["File_Path"], new_test["Test_Name"], result_index,
                    )
                    successes.append({**metadata, **dict(zip(METRIC_COLUMNS, metrics))})
                except Exception as error:
                    logging.exception("Failed test=%s commit=%s", new_test["Test_Name"], commit_hash)
                    failures.append({**metadata, "Error": f"{type(error).__name__}: {error}"})
            logging.info("Analysis phase=checkout_cleanup")
    except InsufficientDiskSpace:
        raise
    except Exception as error:
        logging.exception("Failed batch for commit=%s", commit_hash)
        # Retain any results already collected if final checkout cleanup fails.
        completed = {tuple(row[name] for name in execution_key_columns) for row in successes + failures}
        for row in new_tests_in_commit[metadata_columns].to_dict("records"):
            if tuple(row[name] for name in execution_key_columns) not in completed:
                failures.append({**row, "Error": f"{type(error).__name__}: {error}"})
    return (pd.DataFrame(successes, columns=result_columns),
            pd.DataFrame(failures, columns=metadata_columns + ["Error"]))



def analyze_commit(commit_hash, new_tests_in_commit, history_reference=None, jar_path=None, inventory_path=None):
    prefix=CWD/'test_smells_logs'/commit_hash
    key=checkpoints.identity(ANALYSIS_DIR,jar_path or JAR_PATH,
                             new_tests_in_commit[metadata_columns].to_dict('records'),
                             history_reference,IMPORT_VARIABLES,inventory_path,config_path=analysis_path,
                             catalog_directory=library_catalogs_directory())
    cached=checkpoints.read_result(prefix,key)
    if cached is not None and not (cached['failures'] and checkpoints.is_done(prefix,key)):
        return (pd.DataFrame(cached['successes'],columns=result_columns),
                pd.DataFrame(cached['failures'],columns=metadata_columns+['Error']))
    with analysis_lease():
        free_space_guard()
        free_space_guard(CWD)
        successes,failures=_analyze_commit(commit_hash,new_tests_in_commit,history_reference,jar_path,inventory_path)
        logging.info("Analysis phase=checkpoint")
        checkpoints.save_result(prefix,key,successes.to_dict('records'),failures.to_dict('records'))
        logging.info("Analysis phase=cache_cleanup")
    return successes,failures

def load_pending_tests(tests_df: pd.DataFrame) -> pd.DataFrame:
    """Read execution input and select test, version, and commit keys still pending."""
    setting = os.environ.get("TEST_EXECUTIONS_TO_ANALYZE", "").strip()
    if not setting:
        raise ValueError("Set TEST_EXECUTIONS_TO_ANALYZE in analysis/.env to a CSV file")
    path = analysis_path(setting)
    if not path.is_file():
        raise FileNotFoundError(f"TEST_EXECUTIONS_TO_ANALYZE CSV not found: {path}")
    rows = pd.read_csv(path, dtype=str, keep_default_na=False, encoding="utf-8-sig")
    missing = [column for column in execution_key_columns if column not in rows.columns]
    if missing:
        raise ValueError(f"{path} is missing required columns: {', '.join(missing)}")
    rows = rows[execution_key_columns].copy()
    for column in execution_key_columns:
        blank = rows[column].str.strip().eq("")
        if blank.any():
            raise ValueError(f"{path} has a blank {column} in data row {blank.idxmax() + 1}")
    if rows.empty:
        return pd.DataFrame(columns=metadata_columns)

    commits = {}
    with Repo(REPO_PATH) as repository:
        for revision in rows["Commit"].str.strip().unique():
            try:
                commits[revision] = repository.commit(revision).hexsha
            except (AmbiguousObjectName, BadName, BadObject, ValueError):
                raise ValueError(f"{path} contains an unknown or ambiguous Git commit: {revision!r}") from None
    rows["Commit"] = rows["Commit"].str.strip().map(commits)
    rows = rows.drop_duplicates()
    completed = pd.MultiIndex.from_frame(tests_df[execution_key_columns])
    selected = pd.MultiIndex.from_frame(rows)
    return rows.loc[~selected.isin(completed)].assign(File_Path=None, Start_Line=None, End_Line=None)[metadata_columns]


class CommitWorkerTimeout(TimeoutError):
    """A commit exceeded its wall-clock deadline."""


def _interrupt_commit_worker(signum, frame):
    raise KeyboardInterrupt


def _commit_worker(request, response):
    if os.name == 'posix':
        os.setsid()
        signal.signal(signal.SIGTERM, _interrupt_commit_worker)
    with request.open('rb') as stream:
        function, args, kwargs = pickle.load(stream)
    try:
        result = True, function(*args, **kwargs)
    except KeyboardInterrupt:
        return
    except Exception as error:
        result = False, error
    with response.open('wb') as stream:
        pickle.dump(result, stream, protocol=pickle.HIGHEST_PROTOCOL)


def _stop_commit_worker(process):
    try:
        if os.name == 'posix':
            # Give Python a chance to clean up separately grouped dependency helpers.
            process.terminate()
            process.join(2)
            if not process.is_alive():
                return
            os.killpg(process.pid, signal.SIGKILL)
        else:
            subprocess.run(['taskkill', '/PID', str(process.pid), '/T', '/F'],
                           stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL, timeout=5)
    except (OSError, subprocess.TimeoutExpired):
        pass
    if process.is_alive():
        process.kill()
    process.join(5)


def _run_in_fresh_process(function, args, kwargs, timeout, stopping):
    # Files keep process start and result transfer independent of a worker's pipe.
    with tempfile.TemporaryDirectory(prefix='ikora-commit-') as directory:
        request = Path(directory) / 'request'
        response = Path(directory) / 'response'
        with request.open('wb') as stream:
            pickle.dump((function, args, kwargs), stream, protocol=pickle.HIGHEST_PROTOCOL)
        process = multiprocessing.get_context("spawn").Process(target=_commit_worker, args=(request, response))
        deadline = time.monotonic() + timeout if timeout else None
        process.start()
        try:
            while process.exitcode is None:
                remaining = deadline - time.monotonic() if deadline is not None else 1
                if stopping.is_set():
                    raise BrokenProcessPool('Commit worker cancelled during workflow shutdown')
                if remaining <= 0:
                    raise CommitWorkerTimeout(f'Commit worker exceeded {timeout} seconds')
                process.join(min(remaining, 1))
            if process.exitcode != 0 or not response.is_file():
                raise BrokenProcessPool(f'Commit worker exited with status {process.exitcode}')
            with response.open('rb') as stream:
                success, value = pickle.load(stream)
            if not success:
                raise value
            return value
        finally:
            if process.is_alive():
                _stop_commit_worker(process)
            if not process.is_alive():
                process.close()


class FreshProcessExecutor(ThreadPoolExecutor):
    """Supervise one isolated JVM per commit with a bounded lifetime."""

    def __init__(self, max_workers, timeout):
        super().__init__(max_workers)
        self.timeout = timeout
        self.stopping = Event()

    def submit(self, function, /, *args, **kwargs):
        return super().submit(_run_in_fresh_process, function, args, kwargs, self.timeout, self.stopping)

    def __exit__(self, exc_type, exc_value, traceback):
        if exc_type is not None:
            self.stopping.set()
        self.shutdown(wait=True, cancel_futures=exc_type is not None)


def create_commit_executor():
    timeout = int(os.environ.get('IKORA_COMMIT_TIMEOUT_SECONDS', '0'))
    if timeout < 0:
        raise ValueError('IKORA_COMMIT_TIMEOUT_SECONDS must be nonnegative')
    return FreshProcessExecutor(ANALYSIS_WORKERS, timeout)



def persist_commit_checkpoint(tests,failed,commit_hash):
    saved=save_csv(tests,CWD/'test_smells.csv')
    failed_saved=save_failure_csv(failed,CWD/'failed_tests.csv')
    primary=(saved==CWD/'test_smells.csv' and (failed_saved is None or failed_saved==CWD/'failed_tests.csv'))
    if primary: checkpoints.mark_done(CWD/'test_smells_logs'/commit_hash)
    return primary

def main() -> None:
    logging.basicConfig(filename=CWD / "test_smells_errors.log", level=logging.ERROR, force=True)
    maintain()
    free_space_guard()
    free_space_guard(CWD)
    key_converters = dict.fromkeys(execution_key_columns, str)

    # Load checkpoints
    if (CWD / "test_smells.csv").is_file():
        tests_df = pd.read_csv(CWD / "test_smells.csv", index_col=0, converters=key_converters)
    else:
        tests_df = pd.DataFrame(columns=result_columns)

    if (CWD / "failed_tests.csv").is_file():
        failed_tests_df = pd.read_csv(CWD / "failed_tests.csv", index_col=0, converters=key_converters)
    else:
        failed_tests_df = pd.DataFrame(columns=metadata_columns + ["Error"])
    failed_tests_df = update_failure_rows(failed_tests_df, pd.DataFrame(columns=metadata_columns + ['Error']), tests_df)

    manifest = load_pending_tests(tests_df)
    
    jobs = iter(manifest.groupby("Commit", sort=False))
    job_count = manifest["Commit"].nunique()
    print(f"Pending: {len(manifest)} test selections across {job_count} commits.")

    if job_count:
        selected_jar = str(validated_jar_path())
        validate_tooling_python()
        inventory_path = dependency_inventory_path()
        selected_inventory = str(inventory_path) if inventory_path is not None else ""
        # Freeze the inventory's history boundary once for all commit workers.
        history_reference = Repo(REPO_PATH).commit(BRANCH).hexsha
        # Spawn never inherits a JVM. Recycling after each task also releases Java caches.
        with create_commit_executor() as pool, tqdm(total=job_count, desc="Analyzing commits") as progress:
            pending = {}
            disk_stop = None

            def submit_next():
                nonlocal disk_stop
                if disk_stop is not None:
                    return
                job = next(jobs, None)
                if job is not None:
                    try:
                        free_space_guard()
                        free_space_guard(CWD)
                    except InsufficientDiskSpace as error:
                        disk_stop = error
                        print(str(error), file=sys.stderr)
                        return
                if job is not None:
                    commit_hash, rows = job
                    pending[pool.submit(analyze_commit, commit_hash, rows, history_reference, selected_jar, selected_inventory)] = (commit_hash, rows)

            for _ in range(ANALYSIS_WORKERS):
                submit_next()
            try:
                while pending:
                    done, _ = wait(pending, return_when=FIRST_COMPLETED)
                    for future in done:
                        commit_hash, rows = pending.pop(future)
                        try:
                            successes, failures = future.result()
                        except InsufficientDiskSpace as error:
                            disk_stop = error
                            print(str(error), file=sys.stderr)
                            continue
                        except CommitWorkerTimeout as error:
                            message = f'{error}; see test_smells_logs/{commit_hash}.log for the last phase'
                            logging.error('Analysis timed out for commit=%s: %s', commit_hash, message)
                            print(f'{commit_hash}: {message}', file=sys.stderr)
                            failures = rows[metadata_columns].assign(Error=message)
                            failed_tests_df = update_failure_rows(failed_tests_df, failures, tests_df)
                            save_failure_csv(failed_tests_df, CWD / 'failed_tests.csv')
                            progress.update(1)
                            continue
                        identity = execution_key_columns
                        replaced = pd.MultiIndex.from_frame(rows[identity])
                        tests_df = concat_rows(tests_df.loc[~pd.MultiIndex.from_frame(tests_df[identity]).isin(replaced)], successes)
                        failed_tests_df = update_failure_rows(failed_tests_df, failures, tests_df)
                        if persist_commit_checkpoint(tests_df,failed_tests_df,commit_hash):
                            (CWD / 'test_smells_logs' / commit_hash).with_suffix('.metadata-retry.json').unlink(missing_ok=True)
                        progress.update(1)
                    for _ in done:
                        submit_next()
            except Exception:
                # Native worker termination may not leave a worker-side traceback.
                logging.exception("Parallel analysis stopped; collected results will be checkpointed")
                raise
            finally:
                for future in pending:
                    future.cancel()
                save_csv(tests_df, CWD / "test_smells.csv")
                save_failure_csv(failed_tests_df, CWD / "failed_tests.csv")

        if disk_stop is not None:
            raise disk_stop

    if not job_count:
        save_failure_csv(failed_tests_df, CWD / 'failed_tests.csv')
    save_csv(tests_df, CWD / "../../data/test_smells.csv")
    save_failure_csv(failed_tests_df, CWD / "../../data/failed_tests.csv")


if __name__ == "__main__":
    multiprocessing.freeze_support()
    parser = argparse.ArgumentParser(description="Analyze Robot test smells across commits.")
    parser.add_argument("--summarize-unresolved", type=Path, metavar="LOG_DIRECTORY",
                        help="Summarize existing unresolved-call reports without rerunning analysis.")
    args = parser.parse_args()
    if args.summarize_unresolved is not None:
        print(f"Summarized {summarize_unresolved_reports(args.summarize_unresolved)} reports.")
    else:
        main()
