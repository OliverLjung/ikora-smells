from ikora_dependencies.cache_lifecycle import claim_derived, owned_temporary, touch_derived
"""Run a repository's manifest-driven installer on verified cached archives."""
import copy
import ast
import hashlib
import importlib.util
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
import json
import os
from pathlib import Path, PurePosixPath
import re
import secrets
import shutil
import subprocess
import tempfile
import threading
import urllib.parse

INSTALLER_NAMES = ('install_libary.py', 'install_libraries.py', 'install_libaries.py')


def dependency_search_paths(snapshot, archive_report):
    """Locate import roots in installer outputs without running setup.py.

    The real installer still owns extraction. Archives can contain a flat
    module, a package, or a distribution wrapper with a src layout.
    """
    snapshot = Path(snapshot).resolve()
    roots = {Path(p).resolve() for p in archive_report.get('dependencyPaths', [])}
    for item in archive_report.get('artifacts', []):
        target = (snapshot / item['installationTarget']).resolve()
        if not target.is_relative_to(snapshot) or target.is_symlink():
            raise ValueError('Archive import root escapes the snapshot')
        roots.add(target)
        names = {item['package'], item['name']}
        package = target / item['package']
        if package.is_dir() and not package.is_symlink():
            roots.add(package)
        if not target.is_dir():
            continue
        for directory, dirs, files in os.walk(target):
            current = Path(directory)
            dirs[:] = sorted(d for d in dirs if d not in {'.git', '__pycache__', '.venv', 'venv', 'tests', 'test'}
                             and not (current / d).is_symlink())
            if len(current.relative_to(target).parts) > 6:
                dirs[:] = []
                continue
            if any(marker in files for marker in ('pyproject.toml', 'setup.py', 'setup.cfg')):
                roots.add(current)
                if (current / 'src').is_dir() and not (current / 'src').is_symlink():
                    roots.add(current / 'src')
            if current.name in names and '__init__.py' in files:
                roots.add(current.parent)
            if any(name + '.py' in files for name in names):
                roots.add(current)
    return [str(p) for p in sorted(roots) if p.is_dir()]


def discover(request, core):
    repository = Path(request['repository'])
    override = request.get('libraryInstaller')
    if override and Path(override).is_absolute():
        path = Path(override).expanduser()
        body = path.read_bytes()
        return {'path': path.name, 'file': str(path), 'commit': None,
                'source': 'provided_installer', 'inferred': True, 'sha256': hashlib.sha256(body).hexdigest()}

    def choose(names):
        if override:
            return override if override in names else None
        for name in INSTALLER_NAMES:
            if name in names:
                return name
        found = [name for name in names if PurePosixPath(name).name in INSTALLER_NAMES]
        if len(found) > 1:
            raise ValueError('Multiple library installers found; set IKORA_LIBRARY_INSTALLER to its repository-relative path')
        return found[0] if found else None

    for commit, inferred in [(request['commit'], False), (core.snapshot_boundary(repository, request['reference']), True)]:
        names = core.git(repository, 'ls-tree', '-r', '--name-only', commit).decode().splitlines()
        path = choose(names)
        if path:
            body = core.git(repository, 'show', commit + ':' + path)
            return {'path': path, 'commit': commit, 'source': 'reference_installer' if inferred else 'commit_installer',
                    'inferred': inferred, 'sha256': hashlib.sha256(body).hexdigest()}
    reference = core.snapshot_boundary(repository, request['reference'])
    patterns = ([':(literal)' + override] if override else
                [pattern for name in INSTALLER_NAMES for pattern in (':(glob)**/' + name, ':(glob)' + name)])
    rows = core.git(repository, 'rev-list', '--objects', reference, '--', *patterns).decode().splitlines()
    path = choose([row.partition(' ')[2] for row in rows if ' ' in row])
    if path:
        commit = core.git(repository, 'log', '-1', '--format=%H', '--diff-filter=AM', reference, '--', path).decode().strip()
        if commit:
            body = core.git(repository, 'show', commit + ':' + path)
            return {'path': path, 'commit': commit, 'source': 'history_installer', 'inferred': True,
                    'sha256': hashlib.sha256(body).hexdigest()}
    if override:
        raise ValueError('Configured library installer was not found in the commit or reference history')
    return None


def _body(installer, request, core):
    body = (Path(installer['file']).read_bytes() if installer.get('file') else
            core.git(Path(request['repository']), 'show', installer['commit'] + ':' + installer['path']))
    if hashlib.sha256(body).hexdigest() != installer['sha256']:
        raise ValueError('Library installer changed during dependency preparation')
    return body


def _document(item, request, core):
    import yaml
    if item.get('manifestBlob'):
        data = core.git(Path(request['repository']), 'cat-file', 'blob', item['manifestBlob'])
    else:
        path = Path(item['manifest'])
        data = (path if path.is_absolute() else Path(request['snapshot']) / path).read_bytes()
    if item.get('manifestSha256') and hashlib.sha256(data).hexdigest() != item['manifestSha256']:
        raise ValueError('Library settings changed during dependency preparation')
    document = yaml.safe_load(data.decode('utf-8-sig'))
    if not isinstance(document, dict):
        raise ValueError('Library installer settings must be a mapping')
    return document


def settings_document(items, request, core):
    """Preserve settings context while replacing selected versions and sources."""
    ordered = sorted(items, key=lambda item: not item.get('inferredDeclaration', False))
    documents = [_document(item, request, core) for item in ordered]
    result = copy.deepcopy(next((document for item, document in zip(ordered, documents)
                                 if not item.get('inferredDeclaration', False)), documents[0]))
    properties, versions, property_priority, version_priority = {}, {}, {}, {}
    for item, document in zip(ordered, documents):
        priority = int(not item.get('inferredDeclaration', False))
        raw = document.get('properties', {})
        values = {k: v for row in raw for k, v in row.items()} if isinstance(raw, list) else dict(raw)
        for key, value in values.items():
            if key in properties and properties[key] != value and key not in versions:
                # Versions are selected independently below. Other conflicting
                # installer inputs cannot safely be merged across manifests.
                if not re.search(r'(?:^|[_.-])version$', key, re.I) and property_priority[key] == priority:
                    raise ValueError('Conflicting installer settings property: ' + key)
            properties[key] = value
            property_priority[key] = priority
        key = item.get('versionProperty')
        if key:
            if key in versions and versions[key] != item['version'] and version_priority[key] == priority:
                raise ValueError('Selected archives require conflicting values for version property: ' + key)
            versions[key] = item['version']
            version_priority[key] = priority
    properties.update(versions)
    result['properties'] = [{key: value} for key, value in properties.items()] if isinstance(result.get('properties'), list) else properties
    result['libraries'] = [{'name': item['name'], 'target': item['target'], 'package': item['package'],
                            'source': item['source']} for item in items]
    return result


def _hashes(root, core):
    result = {}
    for path in root.rglob('*'):
        if path.is_symlink():
            raise ValueError('Library installer output contains a symlink')
        if path.is_file():
            result[path.relative_to(root).as_posix()] = core.file_hash(path)
        elif not path.is_dir():
            raise ValueError('Library installer output contains a special file')
    return result


def _safe_text(text, document):
    text = re.sub(r'https?://[^\s<>]+', '<package-url>', text)
    values = dict(os.environ)
    properties = document.get('properties', {})
    if isinstance(properties, list):
        properties = {key: value for row in properties for key, value in row.items()}
    values.update(properties)
    for key, value in values.items():
        if re.search(r'(?i)(password|token|api[_-]?key|secret)', str(key)) and isinstance(value, str) and len(value) >= 4:
            text = text.replace(value, '<redacted>')
    return text


def _proxy_path(item, token):
    # Keep the original filename and directory suffix for installers that use
    # those components when naming or unpacking their downloads.
    return '/' + token + '/' + item['sha256'] + urllib.parse.urlsplit(item['source']).path


def _invoke_function(installer, body, document, request, report, core, adapter, log_key):
    """Call the real function with config_path.parent exactly the snapshot."""
    import yaml
    snapshot = Path(request['snapshot']).resolve()
    cache = Path(request['cache']).resolve()
    log = cache / 'installer-logs' / (log_key + '.log')
    log.parent.mkdir(parents=True, exist_ok=True)
    with owned_temporary(prefix='installer-call-', dir=cache) as directory:
        work = Path(directory)
        script = work.joinpath(*adapter.relative_path(installer['path']).parts)
        script.parent.mkdir(parents=True, exist_ok=True)
        script.write_bytes(body)
        descriptor, config_name = tempfile.mkstemp(prefix='.ikora-install-', suffix='.yaml', dir=snapshot)
        os.close(descriptor)
        config = Path(config_name)
        try:
            config.write_text(yaml.safe_dump(document, sort_keys=False), encoding='utf-8')
            runner = work / '_ikora_function.py'
            runner.write_text('import json,runpy,sys\nfrom pathlib import Path\n'
                              'script=sys.argv[1];config=Path(sys.argv[2]);sys.path[:0]=json.loads(sys.argv[3])\n'
                              'runpy.run_path(script,run_name="_ikora_company_installer")["install_from_config"](config)\n')
            env = os.environ.copy()
            core.bypass_loopback_proxy(env)
            paths = [str(script.parent), str(snapshot), *report['dependencyPaths']]
            with log.open('wb') as output:
                response = subprocess.run([report['selectedPython'], '-I', '-B', str(runner), str(script), str(config), json.dumps(paths)],
                                          cwd=snapshot, env=env, stdin=subprocess.DEVNULL,
                                          stdout=output, stderr=subprocess.STDOUT,
                                          timeout=int(request.get('libraryInstallerTimeout', 600)))
            if response.returncode:
                detail = _safe_text(log.read_text(encoding='utf-8', errors='replace')[-4000:], document)
                raise RuntimeError('Library installer failed (exit %d): %s; log: %s' % (response.returncode, detail, log))
        finally:
            config.unlink(missing_ok=True)
            if log.is_file():
                log.write_text(_safe_text(log.read_text(encoding='utf-8', errors='replace'), document), encoding='utf-8')
    return str(log)


def _target_state(snapshot, targets, core, adapter):
    files, directories = {}, {}
    for target in targets:
        root = snapshot.joinpath(*adapter.relative_path(target).parts)
        if not root.resolve().is_relative_to(snapshot):
            raise ValueError('Library installer target escapes its snapshot')
        for ancestor in (root, *root.parents):
            if ancestor == snapshot:
                break
            if ancestor.is_symlink():
                raise ValueError('Library installer target contains a symlink')
        if not root.exists():
            continue
        if not root.is_dir():
            raise ValueError('Library installer target is not a directory')
        for path in [root, *root.rglob('*')]:
            if path.is_symlink():
                raise ValueError('Library installer target contains a symlink')
            name = path.relative_to(snapshot).as_posix()
            mode = path.stat().st_mode & 0o777
            if path.is_file():
                files[name] = {'sha256': core.file_hash(path), 'mode': mode}
            elif path.is_dir():
                directories[name] = mode
            else:
                raise ValueError('Library installer target contains a special file')
    return {'files': files, 'directories': directories}


def _replay_delta(destination, delta, snapshot, core, adapter):
    for name in delta['deleted']:
        path = snapshot.joinpath(*adapter.relative_path(name).parts)
        if not path.resolve().is_relative_to(snapshot) or path.is_symlink():
            raise ValueError('Cached installer deletion escapes its snapshot')
        path.unlink(missing_ok=True)
    for name in sorted(delta['deletedDirectories'], key=lambda n: len(PurePosixPath(n).parts), reverse=True):
        path = snapshot.joinpath(*adapter.relative_path(name).parts)
        if path.exists():
            path.rmdir()
    for name in sorted(delta['directories'], key=lambda n: len(PurePosixPath(n).parts)):
        snapshot.joinpath(*adapter.relative_path(name).parts).mkdir(parents=True, exist_ok=True)
    adapter.stage(destination / 'files', delta['files'], snapshot, '.', core, allow_overwrite=True)
    for name, mode in delta['modes'].items():
        snapshot.joinpath(*adapter.relative_path(name).parts).chmod(mode)
    for name in sorted(delta['directories'], key=lambda n: len(PurePosixPath(n).parts), reverse=True):
        snapshot.joinpath(*adapter.relative_path(name).parts).chmod(delta['directories'][name])


def install(plan, request, report, archive_report, core, archive_adapter):
    import yaml
    installer, items = plan['installer'], plan['items']
    body = _body(installer, request, core)
    entry_point = None
    if any(
            isinstance(node, ast.FunctionDef) and node.name == 'install_from_config'
            for node in ast.parse(body).body):
        entry_point = 'install_from_config'
    if entry_point:
        spec = importlib.util.spec_from_file_location('ikora_library_directory_cache', Path(__file__).with_name('library_directory_cache.py'))
        directories = importlib.util.module_from_spec(spec)
        spec.loader.exec_module(directories)
        return directories.install(plan, request, report, archive_report, core, archive_adapter,
                                   {'body': body, 'invoke': _invoke_function, 'settings': settings_document,
                                    'state': _target_state})
    command = request.get('libraryInstallCommand', ['{python}', '{installer}', '--config', '{settings}'])
    if not isinstance(command, list) or not all(isinstance(arg, str) for arg in command) or command[:2] != ['{python}', '{installer}']:
        raise ValueError('Library installer command must be a JSON argument list beginning with {python}, {installer}')
    document = settings_document(items, request, core)
    snapshot = Path(request['snapshot']).resolve()
    targets = sorted(set(item['target'] for item in items))
    if any(not archive_adapter.relative_path(target).parts for target in targets):
        raise ValueError('Library installer targets must be subdirectories, not the checkout root')
    before = _target_state(snapshot, targets, core, archive_adapter)
    input_hash = core.digest(before)
    key = core.digest(['repository-installer-snapshot-v2', core.file_hash(__file__), installer['sha256'], installer['path'], command, entry_point,
                       document, [(i['sha256'], i['version']) for i in items],
                       report['environmentKey'], report['selectedPython'], input_hash])
    cache = Path(request['cache']).resolve()
    destination = cache / 'installer-outputs' / key
    claim_derived(cache, destination)
    marker = destination / 'complete.json'
    provenance = dict(installer, command=None if entry_point else command, entryPoint=entry_point,
                      invocation='function' if entry_point else 'cli', cacheKey=key, installationPerformed=False,
                      settingsSources=archive_report['sources'], cachedArchiveRequests=0,
                      configParent='snapshot', inputTargetHash=input_hash)
    provenance.pop('file', None)
    archive_report['installer'] = provenance
    report['stage'] = 'run_library_installer'
    installed = False
    with core.cache_lock(destination.with_suffix('.lock')):
        if marker.is_file():
            delta = json.loads(marker.read_text())
            if destination.is_symlink() or (destination / 'files').is_symlink() or _hashes(destination / 'files', core) != delta['files']:
                raise ValueError('Cached library installer output was modified')
        else:
            destination.parent.mkdir(parents=True, exist_ok=True)
            with owned_temporary(prefix='installer-', dir=cache) as directory:
                work = Path(directory)
                script = work.joinpath(*archive_adapter.relative_path(installer['path']).parts)
                script.parent.mkdir(parents=True, exist_ok=True)
                script.write_bytes(body)
                token = secrets.token_hex(24)
                paths = {}
                requests = []
                for item in items:
                    path = _proxy_path(item, token)
                    archive = cache / 'archives' / (item['sha256'] + '.tar.gz')
                    if not archive.is_file() or core.file_hash(archive) != item['sha256']:
                        raise ValueError('Verified archive is missing or was modified before installer execution')
                    paths[path] = archive
                class Handler(BaseHTTPRequestHandler):
                    def log_message(self, *_):
                        pass
                    def do_HEAD(self):
                        self.serve(False)
                    def do_GET(self):
                        self.serve(True)
                    def serve(self, body):
                        path = paths.get(self.path)
                        if path is None:
                            self.send_error(404)
                            return
                        requests.append(self.path)
                        self.send_response(200)
                        self.send_header('Content-Length', str(path.stat().st_size))
                        self.send_header('Content-Type', 'application/gzip')
                        self.end_headers()
                        if body:
                            with path.open('rb') as source:
                                shutil.copyfileobj(source, self.wfile)
                server = ThreadingHTTPServer(('127.0.0.1', 0), Handler)
                thread = threading.Thread(target=server.serve_forever, daemon=True)
                thread.start()
                config = copy.deepcopy(document)
                for library, item in zip(config['libraries'], items):
                    library['source'] = 'http://127.0.0.1:%d%s' % (server.server_port, _proxy_path(item, token))
                descriptor, settings_name = tempfile.mkstemp(prefix='.ikora-install-', suffix='.yaml', dir=snapshot)
                os.close(descriptor)
                settings_path = Path(settings_name)
                settings_path.write_text(yaml.safe_dump(config, sort_keys=False), encoding='utf-8')
                runner = work / '_ikora_run_installer.py'
                runner.write_text('import json,runpy,sys\nfrom pathlib import Path\n'
                                  'paths=json.loads(sys.argv[1]);script=sys.argv[2];call=json.loads(sys.argv[3])\n'
                                  'sys.path[:0]=paths;sys.argv=[script,*call["argv"]]\n'
                                  'if call["entry"]:\n'
                                  '    scope=runpy.run_path(script,run_name="_ikora_company_installer")\n'
                                  '    scope[call["entry"]](Path(call["settings"]))\n'
                                  'else: runpy.run_path(script,run_name="__main__")\n')
                replacements = {'python': report['selectedPython'], 'installer': str(script),
                                'settings': str(settings_path), 'root': str(snapshot)}
                arguments = [arg.format(**replacements) for arg in command[2:]]
                invocation = {'entry': entry_point, 'settings': str(settings_path), 'argv': arguments}
                dependency_paths = [str(script.parent), str(snapshot), *report['dependencyPaths']]
                log = cache / 'installer-logs' / (key + '.log')
                log.parent.mkdir(parents=True, exist_ok=True)
                env = os.environ.copy()
                core.bypass_loopback_proxy(env)
                try:
                    with log.open('wb') as output:
                        response = subprocess.run([report['selectedPython'], '-I', '-B', str(runner),
                                                   json.dumps(dependency_paths), str(script), json.dumps(invocation)],
                                                  cwd=snapshot, env=env, stdout=output, stderr=subprocess.STDOUT,
                                                  stdin=subprocess.DEVNULL,
                                                  timeout=int(request.get('libraryInstallerTimeout', 600)))
                    if response.returncode:
                        detail = log.read_text(encoding='utf-8', errors='replace')[-4000:]
                        detail = _safe_text(detail, document)
                        raise RuntimeError('Library installer failed (exit %d): %s' % (response.returncode, detail))
                finally:
                    settings_path.unlink(missing_ok=True)
                    server.shutdown()
                    server.server_close()
                    thread.join(timeout=5)
                    provenance['cachedArchiveRequests'] = len(requests)
                    provenance['installationLog'] = str(log)
                    if log.is_file():
                        text = _safe_text(log.read_text(encoding='utf-8', errors='replace'), document)
                        log.write_text(text, encoding='utf-8')
                output_tree = work / '_ikora_outputs'
                output_tree.mkdir()
                after = _target_state(snapshot, targets, core, archive_adapter)
                for target in targets:
                    prefix = str(archive_adapter.relative_path(target)) + '/'
                    if not any(name.startswith(prefix) for name in after['files']):
                        raise ValueError('Library installer produced no files under its declared target: ' + target)
                changed = {name: state for name, state in after['files'].items() if before['files'].get(name) != state}
                for name in changed:
                    to = output_tree.joinpath(*archive_adapter.relative_path(name).parts)
                    to.parent.mkdir(parents=True, exist_ok=True)
                    shutil.copy2(snapshot / name, to)
                hashes = _hashes(output_tree, core)
                delta = {'files': hashes, 'modes': {name: state['mode'] for name, state in changed.items()},
                         'deleted': sorted(set(before['files']) - set(after['files'])),
                         'directories': {name: mode for name, mode in after['directories'].items()
                                         if before['directories'].get(name) != mode},
                         'deletedDirectories': sorted(set(before['directories']) - set(after['directories']))}
                if destination.exists():
                    raise ValueError('Incomplete library installer cache entry requires manual cleanup')
                destination.mkdir()
                shutil.move(str(output_tree), str(destination / 'files'))
                core.atomic_json(marker, delta)
                installed = True
        touch_derived(destination)
    if not installed:
        _replay_delta(destination, delta, snapshot, core, archive_adapter)
    archive_report['dependencyPaths'] = [str(snapshot / target) for target in targets]
    archive_report['installedPaths'] = sorted(delta['files'])
    archive_report['deletedPaths'] = delta['deleted']
    archive_report['installationPerformed'] = installed
    archive_report['layout'] = 'repository_installer'
    provenance['installationPerformed'] = installed
    report['stage'] = 'complete'
