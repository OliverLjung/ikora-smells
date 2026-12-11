from ikora_dependencies.cache_lifecycle import InsufficientDiskSpace, owned_temporary, mark_owned
# SPDX-License-Identifier: Apache-2.0
"""Metadata-driven selection of installed Python interpreters; no domain packages."""
import json
import configparser
import os
from pathlib import Path
import re
import shutil
import subprocess
import sys
import tempfile
import venv


PROBE = r'''
import json,sys,platform,sysconfig,importlib.util
from pathlib import Path
def unavailable(reason):
 print(json.dumps({'probeError':reason}))
 sys.exit(0)

if sys.version_info < (3,9): unavailable('unsupported_python')
if importlib.util.find_spec('venv') is None: unavailable('missing_venv')
try:
 import ensurepip
except ImportError: unavailable('missing_ensurepip')
result={'executable':sys.executable,'version':platform.python_version(),
        'implementation':sys.implementation.name,'platform':sysconfig.get_platform(),
        'bits':64 if sys.maxsize>2**32 else 32,'robot':None}
try:
 import robot
 result['robot']=robot.__version__
except ImportError: pass
try:
 import pip
except ImportError:
 wheel_dir=sysconfig.get_config_var('WHEEL_PKG_DIR')
 directories=[Path(wheel_dir)] if wheel_dir else []
 directories.append(Path(ensurepip.__file__).parent/'_bundled')
 try:
  pattern='pip-'+ensurepip.version()+'-*.whl'
 except (OSError, RuntimeError, TypeError): unavailable('missing_pip_wheel')
 wheels=[wheel for directory in directories for wheel in sorted(directory.glob(pattern))]
 if not wheels: unavailable('missing_pip_wheel')
 sys.path.insert(0,str(wheels[0]))
 import pip
from pip._vendor.packaging.tags import sys_tags
from pip._vendor.packaging.markers import default_environment
result.update(pip=pip.__version__,tags=[str(t) for t in sys_tags()],markers=default_environment(),
              venv=importlib.util.find_spec('venv') is not None)
print(json.dumps(result))
'''


class InterpreterProbeError(ValueError):
    messages = {
        'unsupported_python': 'The dependency preparer requires Python 3.9 or newer.',
        'missing_venv': 'This interpreter has no venv module.',
        'missing_ensurepip': 'This interpreter has no ensurepip module for bootstrapping virtual environments.',
        'missing_pip_wheel': 'This interpreter has no pip and ensurepip could not locate its pip wheel.',
        'probe_failed': 'The interpreter failed the isolated pip and venv probe.',
        'probe_invalid_output': 'The interpreter did not return a valid capability report.',
        'probe_timeout': 'The interpreter probe exceeded 30 seconds.',
        'executable_unavailable': 'The interpreter executable could not be started.',
    }

    def __init__(self, reason):
        self.reason = reason if isinstance(reason, str) and reason in self.messages else 'probe_failed'
        super().__init__(self.messages[self.reason])


def discover(request):
    configured = request.get('pythonCandidates', os.environ.get('IKORA_DEPENDENCY_PYTHONS', ''))
    paths = configured if isinstance(configured, list) else (configured or '').split(os.pathsep)
    paths = [path.strip() for path in paths if path.strip()] or ['python']
    directory = Path(request.get('workflowDirectory', Path.cwd()))
    result, seen = [], set()
    for path in paths:
        path = os.path.expanduser(path)
        if os.path.dirname(path):
            executable = os.path.abspath(directory / path)
        else:
            executable = shutil.which(path) or path
        # Preserve a venv's executable path so the probe finds pyvenv.cfg.
        identity = (os.path.normcase(os.path.realpath(executable)),
                    os.path.normcase(os.path.realpath(os.path.dirname(executable))))
        if identity not in seen:
            seen.add(identity)
            result.append(executable)
    return result


def probe(executable):
    try:
        response = subprocess.run([executable, '-I', '-c', PROBE], capture_output=True, timeout=30)
    except subprocess.TimeoutExpired:
        raise InterpreterProbeError('probe_timeout') from None
    except OSError:
        raise InterpreterProbeError('executable_unavailable') from None
    if response.returncode:
        raise InterpreterProbeError('probe_failed')
    try:
        result = json.loads(response.stdout)
    except ValueError:
        raise InterpreterProbeError('probe_invalid_output') from None
    if not isinstance(result, dict):
        raise InterpreterProbeError('probe_invalid_output')
    if 'probeError' in result:
        raise InterpreterProbeError(result['probeError'])
    if not {'executable', 'version', 'implementation', 'platform', 'bits', 'robot', 'pip', 'tags', 'markers', 'venv'} <= result.keys():
        raise InterpreterProbeError('probe_invalid_output')
    return result


def score(candidate, roots, constraints, projects, core):
    counts = {'missing': 0, 'pythonIncompatible': 0, 'sourceOnly': 0, 'wheel': 0, 'inactive': 0}
    details = []
    for value, _ in roots:
        req = core.Requirement(value)
        if req.marker and not req.marker.evaluate(candidate['markers']):
            counts['inactive'] += 1
            continue
        specs = [req.specifier]
        for text, _ in constraints:
            constraint = core.Requirement(text)
            if core.canonicalize_name(constraint.name) == core.canonicalize_name(req.name) and (
                    not constraint.marker or constraint.marker.evaluate(candidate['markers'])):
                specs.append(constraint.specifier)
        files = projects[core.canonicalize_name(req.name)]['files']
        prereleases = any(spec.prereleases for spec in specs)
        offered = []
        for file in files:
            if core.is_yanked(file) and not core.permits_yanked(specs):
                continue
            parser = core.parse_wheel_filename if file['filename'].endswith('.whl') else core.parse_sdist_filename
            parsed = parser(file['filename'])
            if all(spec.contains(parsed[1], prereleases=prereleases) for spec in specs):
                offered.append((file, parsed))
        # Compare the same newest declared version across candidates. This is
        # evidence for ranking, not a substitute for pip's transitive solver.
        newest = max((parsed[1] for _, parsed in offered), default=None)
        latest = [(f, p) for f, p in offered if p[1] == newest]
        compatible = []
        for file, parsed in latest:
            try:
                if not file.get('requires-python') or candidate['version'] in core.SpecifierSet(file['requires-python']):
                    compatible.append((file, parsed))
            except ValueError:
                pass
        wheels = [f for f, p in compatible if f['filename'].endswith('.whl') and
                  any(str(tag) in candidate['tags'] for tag in p[3])]
        sources = [f for f, _ in compatible if not f['filename'].endswith('.whl')]
        category = ('missing' if not latest else 'pythonIncompatible' if not compatible else
                    'wheel' if wheels else 'sourceOnly' if sources else 'pythonIncompatible')
        counts[category] += 1
        details.append({'package': core.canonicalize_name(req.name), 'latestDeclaredVersion': str(newest) if newest else None,
                        'compatibility': category})
    return counts, details


def rank_key(candidate):
    counts = candidate['compatibility']
    return (counts['missing'] + counts['pythonIncompatible'], counts['sourceOnly'],
            0 if candidate['preferred'] else 1, tuple(-int(v) for v in candidate['version'].split('.')),
            candidate['executable'].casefold())


def project_python_requirements(checkout):
    declarations = []
    pyproject = Path(checkout) / 'pyproject.toml'
    if pyproject.is_file():
        try:
            import tomllib
        except ImportError:
            from pip._vendor import tomli as tomllib
        value = tomllib.loads(pyproject.read_text(encoding='utf-8')).get('project', {}).get('requires-python')
        if value:
            declarations.append({'source': 'pyproject.toml:project.requires-python', 'specifier': value})
    setup = Path(checkout) / 'setup.cfg'
    if setup.is_file():
        configuration = configparser.ConfigParser(interpolation=None)
        configuration.read(setup, encoding='utf-8')
        value = configuration.get('options', 'python_requires', fallback='').strip()
        if value:
            declarations.append({'source': 'setup.cfg:options.python_requires', 'specifier': value})
    return declarations


def tooling_python(candidate, robot_version, index_urls, snapshot, cache, core):
    # Reuse a ready interpreter; otherwise create an owned, immutable measuring
    # environment. Robot/pip are measurement tools, not historical runtime deps.
    if candidate['robot'] == robot_version and core.Version(candidate['pip']) >= core.Version('22.3'):
        return candidate['executable'], [], 0
    import pip
    requested = {'robotframework': robot_version, 'pip': pip.__version__}
    identity = {key: candidate[key] for key in ('executable', 'version', 'implementation', 'platform', 'bits', 'tags')}
    key = core.digest([identity, requested, index_urls, core.credential_fingerprint()])
    destination = Path(cache) / 'interpreters' / key[:24]
    marker = destination / 'controller.json'
    with core.cache_lock(destination.with_suffix('.lock')):
        if marker.is_file():
            saved = json.loads(marker.read_text())
            current = probe(str(core.python_in(destination)))
            if current['robot'] != robot_version or current['pip'] != saved['pipVersion']:
                raise ValueError('Cached interpreter controller was modified')
            return str(core.python_in(destination)), saved['artifacts'], 0
        index = core.DatedIndex(index_urls[0], core.datetime.now(core.timezone.utc), cache, snapshot) if len(index_urls) == 1 else core.CombinedIndex(
            index_urls, core.datetime.now(core.timezone.utc), cache, snapshot)
        artifacts = []
        for name, version in requested.items():
            choices = []
            for file in index.project(name)['files']:
                parsed = core.parse_wheel_filename(file['filename'])
                permitted = parsed[1] == core.Version(version) if name != 'pip' else (
                    parsed[1] >= core.Version('22.3') and (core.Version(version) < core.Version('22.3') or parsed[1] <= core.Version(version)))
                if permitted and any(str(t) in candidate['tags'] for t in parsed[3]) and (
                        not file.get('requires-python') or candidate['version'] in core.SpecifierSet(file['requires-python'])):
                    choices.append(file)
            if not choices:
                raise ValueError('Selected interpreter cannot run the configured measurement tool: ' + name + '==' + version)
            file = sorted(choices, key=lambda f: (core.parse_wheel_filename(f['filename'])[1], f['filename']), reverse=True)[0]
            version = str(core.parse_wheel_filename(file['filename'])[1])
            core.store_wheel(cache, file)
            artifacts.append({'name': name, 'version': version, 'filename': file['filename'],
                              'sha256': file['hashes']['sha256'], 'uploaded': file['upload-time'], 'index': file['sourceIndex']})
        if destination.exists():
            if destination.is_symlink() or not destination.resolve().is_relative_to(Path(cache).resolve() / 'interpreters'):
                raise ValueError('Interpreter controller path is outside its owned cache')
            shutil.rmtree(destination)
        subprocess.run([candidate['executable'], '-I', '-m', 'venv', str(destination)], check=True, capture_output=True, timeout=120)
        locked = destination / 'measurement.lock.txt'
        locked.write_text('\n'.join(a['name'] + ' @ ' + core.cached_wheel(cache, a).as_uri() + ' --hash=sha256:' + a['sha256'] for a in artifacts) + '\n')
        env = {k: v for k, v in os.environ.items() if not k.upper().startswith('PIP_')}
        env.update(PIP_CONFIG_FILE=os.devnull, PIP_DISABLE_PIP_VERSION_CHECK='1')
        core.execute([str(core.python_in(destination)), '-I', '-m', 'pip', 'install', '--no-index', '--no-deps', '--require-hashes',
                      '-r', str(locked)], destination / 'install.log', env)
        core.atomic_json(marker, {'key': key, 'artifacts': artifacts,
                                  'pipVersion': next(a['version'] for a in artifacts if a['name'] == 'pip')})
        members = index.members if isinstance(index, core.CombinedIndex) else [index]
        return str(core.python_in(destination)), artifacts, sum(m.transport.network_requests for m in members)


def can_try_alternative(report, error):
    resolution = report.get('resolutionFailure', {})
    if resolution.get('reason') == 'resolution_too_deep':
        return True
    counts = resolution.get('candidateCounts', {})
    if counts.get('pythonMismatch') or counts.get('wheelTagMismatch'):
        return True
    text = str(error).lower()
    # A missing transitive version can be conditional on Python markers, so
    # failure for one interpreter does not establish failure for all of them.
    # Build-requirement hooks can also import APIs removed in newer Python;
    # pip reports these as subprocess errors rather than metadata failures.
    return any(token in text for token in ('no matching distribution', 'metadata-generation-failed', 'unsupported python', 'requires a different python',
                                           'distutils.', 'ensurepip', 'compiler', 'failed to build one or more wheels',
                                           'getting requirements to build wheel'))


def prepare_auto(request, report, core):
    import robot
    report.update(stage='discover_interpreters', policy=core.POLICY)
    core.record_progress(request, report['stage'])
    declarations = project_python_requirements(Path(request['snapshot']))
    cache = Path(request['cache']).resolve()
    cache.mkdir(parents=True, exist_ok=True)
    candidates, unavailable = [], []
    for path in discover(request):
        try:
            candidate = probe(path)
            if not all(candidate['version'] in core.SpecifierSet(d['specifier']) for d in declarations):
                unavailable.append({'executable': path, 'reason': 'project_requires_python', 'version': candidate['version']})
                continue
            candidate['preferred'] = os.path.normcase(os.path.abspath(candidate['executable'])) == os.path.normcase(os.path.abspath(sys.executable))
            candidates.append(candidate)
        except InterpreterProbeError as error:
            unavailable.append({'executable': path, 'reason': error.reason, 'message': str(error)})
        except (OSError, ValueError, subprocess.SubprocessError) as error:
            unavailable.append({'executable': path, 'reason': type(error).__name__})
    if not candidates:
        report['interpreterSelection'] = {'projectRequiresPython': declarations, 'unavailable': unavailable,
                                         'outcome': 'no_compatible_available_interpreter'}
        raise ValueError('No installed Python interpreter satisfies the project metadata and preparer capabilities')
    ranked = len(candidates) > 1
    indexes, snapshot, network = [], None, 0
    if ranked or candidates[0]['robot'] != robot.__version__ or core.Version(candidates[0]['pip']) < core.Version('22.3'):
        options = []
        repository = Path(request['repository']).resolve()
        roots, constraints, _, inventory, inferred = core.requirement_inputs(request, options, for_selection=True)
        indexes = core.configured_indexes(request, options)
        snapshot = core.snapshot_boundary(repository, request['reference'])
    if ranked:
        core.record_progress(request, 'rank_interpreters')
        cutoff = core.stamp(core.git(repository, 'show', '-s', '--format=%cI', request['commit']).decode().strip())
        index = core.DatedIndex(indexes[0], cutoff, cache, snapshot) if len(indexes) == 1 else core.CombinedIndex(indexes, cutoff, cache, snapshot)
        projects = {}
        for value, _ in roots:
            requirement = core.Requirement(value)
            name = core.canonicalize_name(requirement.name)
            if name not in projects and (not requirement.marker or any(requirement.marker.evaluate(c['markers']) for c in candidates)):
                info = index.project(name, missing_ok=True)
                files = [] if name in inferred and not info['availableBeforeCutoff'] else info['files'] + info.get('sourceFiles', [])
                projects[name] = {'files': files}
        for candidate in candidates:
            pins, _ = core.inventory_constraints(inventory, index, candidate['markers'])
            candidate['compatibility'], candidate['evidence'] = score(candidate, roots, constraints + pins, projects, core)
        candidates.sort(key=rank_key)
        network = sum(m.transport.network_requests for m in (index.members if isinstance(index, core.CombinedIndex) else [index]))
    strategy = 'metadata ranking followed by pip verification' if ranked else 'single configured interpreter followed by pip verification'
    selection = {'strategy': strategy, 'candidates': [
        {k: c[k] for k in ('executable', 'version', 'implementation', 'platform', 'bits', 'preferred', 'compatibility', 'evidence') if k in c}
        for c in candidates], 'unavailable': unavailable, 'attempts': [], 'measurementRobotVersion': robot.__version__,
        'projectRequiresPython': declarations}
    first_failure = None
    for position, candidate in enumerate(candidates):
        attempt = {'interpreter': candidate['executable'], 'version': candidate['version']}
        result = {}
        preparation_started = False
        try:
            if candidate['preferred'] and core.Version(candidate['pip']) >= core.Version('22.3'):
                preparation_started = True
                core.prepare_fixed(request, result)
                executable, artifacts, controller_requests = sys.executable, [], 0
            else:
                core.record_progress(request, 'prepare_interpreter_tools')
                executable, artifacts, controller_requests = tooling_python(candidate, robot.__version__, indexes, snapshot, cache, core)
                network += controller_requests
                preparation_started = True
                work = Path(tempfile.mkdtemp(prefix='select-', dir=cache))
                mark_owned(work)
                try:
                    child_request = dict(request, _selectionChild=True)
                    core.atomic_json(work / 'request.json', child_request)
                    response = subprocess.run([executable, '-I', '-B', core.__file__, str(work / 'request.json'), str(work / 'report.json')],
                                              capture_output=True, timeout=request.get('preparationTimeoutSeconds', 1800))
                    if not (work / 'report.json').is_file():
                        raise ValueError('Selected interpreter returned no dependency report')
                    result = json.loads((work / 'report.json').read_text())
                    if response.returncode or result.get('status') not in ('prepared', 'cache_hit'):
                        if result.get('errorType') == 'InsufficientDiskSpace':
                            raise InsufficientDiskSpace(result['error'])
                        raise RuntimeError(result.get('error', 'Selected interpreter dependency preparation failed'))
                finally:
                    if work.is_symlink() or not work.resolve().is_relative_to(cache):
                        raise ValueError('Selection work directory is outside its owned cache')
                    shutil.rmtree(work)
            attempt.update(status='verified', controllerPython=executable, controllerNetworkRequests=controller_requests)
            selection['attempts'].append(attempt)
            selection.update(selectedPython=executable, measurementArtifacts=artifacts)
            report.update(result, interpreterSelection=selection, selectedPython=executable)
            report['networkRequests'] = report.get('networkRequests', 0) + network
            return
        except InsufficientDiskSpace:
            raise
        except (OSError, ValueError, RuntimeError, subprocess.SubprocessError) as error:
            attempt.update(status='failed', reason=result.get('resolutionFailure', {}).get('reason', type(error).__name__),
                           message=re.sub(r'https?://[^\s<>]+', '<package-url>', str(error))[-1000:])
            if result.get('stage'):
                attempt['stage'] = result['stage']
            details = result.get('details')
            if not details and isinstance(error, subprocess.CalledProcessError):
                details = error.output
            if details:
                if isinstance(details, bytes):
                    details = details.decode('utf-8', errors='replace')
                attempt['details'] = re.sub(r'https?://[^\s<>]+', '<package-url>', str(details))[-12000:]
            selection['attempts'].append(attempt)
            if first_failure is None or (not first_failure[0] and result):
                first_failure = (result, error)
            if position == 0 and preparation_started and not can_try_alternative(result, error):
                break
    result, error = first_failure
    report.update(result, interpreterSelection=selection)
    selection['outcome'] = 'no_verified_available_interpreter'
    report['stage'] = result.get('stage', 'interpreter_selection_failed')
    raise error from None
