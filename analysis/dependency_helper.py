"""Prepare repository dependencies without starting or calling a JVM.

The resolver, interpreter selector, and manifest adapters live in the adjacent
ikora_dependencies package. The JAR only consumes the prepared library paths.
"""
from pathlib import Path
import json
import os
import re
import signal
import subprocess
import tempfile
import time
import importlib.metadata


ANALYSIS_DIR = Path(__file__).resolve().parent
PROJECT_DIR = ANALYSIS_DIR.parent


def analysis_path(value):
    """Prefer analysis-local inputs and retain existing root configuration."""
    path = Path(value).expanduser()
    if path.is_absolute():
        return path
    local = ANALYSIS_DIR / path
    legacy = PROJECT_DIR / path
    return legacy if not local.exists() and legacy.exists() else local


def load_analysis_environment(path=None):
    """Read only the analysis-side .env; shell values and literal tokens win."""
    path = Path(path) if path is not None else analysis_path('.env')
    if not path.is_file():
        return False
    try:
        from dotenv import load_dotenv
    except ImportError:
        raise RuntimeError('Loading .env requires python-dotenv. Install workflow-requirements.txt in the workflow venv.') from None
    return load_dotenv(path, override=False, interpolate=False, encoding='utf-8-sig')


# The workflow imports this module before reading settings or importing GitPython.
# Explicit paths also work when workers/helpers start in cache directories.
load_analysis_environment()


def _safe_text(value):
    return re.sub(r'https?://[^\s<>]+', '<package-url>', str(value))[-4000:]


def _write_report(path, report):
    temporary = path.with_name(path.name + '.tmp-' + str(os.getpid()))
    temporary.write_text(json.dumps(report, indent=2) + '\n', encoding='utf-8')
    temporary.replace(path)


def _stop_process_tree(process):
    if os.name == 'posix':
        try:
            os.killpg(process.pid, signal.SIGKILL)
        except ProcessLookupError:
            pass
    else:
        subprocess.run(['taskkill', '/PID', str(process.pid), '/T', '/F'],
                       stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL, check=False)
    if process.poll() is None:
        process.kill()
    process.wait()


def inspect_dependency_failure(report_path, *, cache=None):
    """Reinspect candidate metadata without resolving, installing or running Java."""
    import platform
    import sysconfig
    import urllib.parse
    from ikora_dependencies import environment as core
    report = json.loads(Path(report_path).read_text(encoding='utf-8'))
    failure = report.get('resolutionFailure', {})
    package = failure.get('package')
    if not package or not report.get('cutoffUtc') or not report.get('indexSnapshot'):
        raise ValueError('Report has no inspectable dependency resolution failure')
    expected = failure.get('pythonVersion', '').split('.')[:2]
    if expected and expected != platform.python_version().split('.')[:2]:
        raise ValueError('Run inspection with Python ' + '.'.join(expected) + ' to match the failed attempt')
    requirement = core.Requirement(package + failure.get('specifier', ''))
    package = core.canonicalize_name(requirement.name)
    urls = [entry['url'] for entry in report.get('indexes', [])] or [report.get('index')]
    if not all(urls):
        raise ValueError('Report has no configured package index')
    # Reports omit embedded credentials. Recover them only from the current
    # configuration for the exact same index, never switch to another index.
    def public_url(value):
        parsed = urllib.parse.urlsplit(value)
        return urllib.parse.urlunsplit((parsed.scheme.lower(), parsed.netloc.rsplit('@', 1)[-1].lower(),
                                        parsed.path.rstrip('/'), parsed.query, parsed.fragment))
    configured = {public_url(url): url for url in core.configured_indexes({})}
    urls = [configured.get(public_url(url), url) for url in urls]
    cache_path = Path(cache or os.environ.get('IKORA_DEPENDENCY_CACHE', str(Path.home() / '.ikora/environments/v1'))).expanduser().absolute()
    cutoff = core.stamp(report['cutoffUtc'])
    index = core.DatedIndex(urls[0], cutoff, cache_path, report['indexSnapshot']) if len(urls) == 1 else core.CombinedIndex(
        urls, cutoff, cache_path, report['indexSnapshot'])
    if failure.get('sourcesEnabled'):
        index.enable_sources()
    index.project(package, missing_ok=True)
    diagnostic = core.resolution_diagnostic(index, RuntimeError('No matching distribution found for ' + str(requirement)),
                                            metadata_only=True)
    members = index.members if isinstance(index, core.CombinedIndex) else [index]
    return {'schema': 1, 'resolutionDiagnosticsVersion': 2, 'mode': 'candidate_metadata_only',
            'inspectionTimeUtc': core.datetime.now(core.timezone.utc).isoformat(),
            'pythonVersion': platform.python_version(), 'platform': sysconfig.get_platform(),
            'cutoffUtc': report['cutoffUtc'], 'originalFailureReason': failure.get('reason'),
            'diagnostic': diagnostic, 'networkRequests': sum(m.transport.network_requests for m in members),
            'installationPerformed': False, 'resolutionPerformed': False}


class DependencyPreparationLockTimeout(RuntimeError):
    """A busy dependency cache prevented this preparation attempt."""


def prepare_dependencies(repository, commit, reference, snapshot, report_path, *,
                         python, inventory_path=None, settings=None):
    """Return a verified dependency report; raise on failure, preserving its JSON.

    ``settings`` accepts cache/index/pythons/timeout/command_timeout/requirements, with the same
    IKORA_DEPENDENCY_* environment defaults. Paths to
    Python executables deliberately retain POSIX virtualenv symlinks.
    """
    settings = settings or {}

    def setting(name, default=''):
        return settings.get(name, os.environ.get('IKORA_DEPENDENCY_' + name.upper(), default))

    output = Path(report_path).absolute()
    output.parent.mkdir(parents=True, exist_ok=True)
    output.unlink(missing_ok=True)
    try:
        command_timeout = int(setting('command_timeout', '900'))
        timeout = int(setting('timeout', str(max(1800, 2 * command_timeout + 300))))
        if timeout < 1:
            raise ValueError('Dependency timeout must be positive')
        if command_timeout < 1:
            raise ValueError('Dependency command timeout must be positive')
        cache = Path(setting('cache', str(Path.home() / '.ikora/environments/v1'))).expanduser().absolute()
        cache.mkdir(parents=True, exist_ok=True)
        request = {'repository': str(Path(repository).absolute()), 'commit': commit,
                   'reference': reference, 'snapshot': str(Path(snapshot).absolute()), 'cache': str(cache),
                   'workflowDirectory': str(Path.cwd()),
                   'preparationTimeoutSeconds': timeout, 'commandTimeoutSeconds': command_timeout}
        if settings.get('missing_modules'):
            request['missingModules'] = sorted(set(settings['missing_modules']))
            known = importlib.metadata.packages_distributions()
            request['moduleDistributions'] = {module: known[module.split('.')[0]] for module in request['missingModules'] if module.split('.')[0] in known}
            if settings.get('existing_artifacts'):
                request['existingArtifacts']=settings['existing_artifacts']
            if settings.get('pip_only_recovery'):
                request['_pipOnlyRecovery'] = True
        for name, key in [('PIP_REQUIREMENTS_FILEPATH', 'requirementsManifest'),
                          ('ARTIFACTORY_REQUIREMENTS_FILEPATH', 'settingsManifest')]:
            if os.environ.get(name):
                request[key] = os.environ[name]
        inventory = (os.environ.get('PIP_REQUIREMENTS_FALLBACK_FILEPATH')
                     or (str(inventory_path) if inventory_path is not None else setting('requirements')))
        if inventory:
            request['requirementsInventory'] = str(analysis_path(inventory).absolute())
        for name, key in [('index', 'index'), ('pythons', 'pythonCandidates')]:
            value = setting(name)
            if value:
                request[key] = value
        for name, key in [('IKORA_DEPENDENCY_SETTINGS', 'settingsInventory'),
                          ('IKORA_ARTIFACTORY_STORAGE_URL', 'archiveStorageUrl'),
                          ('IKORA_ARCHIVE_INSTALL_MODE', 'archiveInstallMode'),
                          ('IKORA_PINNED_ARCHIVE_POLICY', 'pinnedArchivePolicy'),
                          ('IKORA_ARCHIVE_LAYOUT', 'archiveLayout'),
                          ('IKORA_LIBRARY_INSTALLER', 'libraryInstaller')]:
            if os.environ.get(name):
                value = os.environ[name]
                if key == 'settingsInventory':
                    value = str(analysis_path(value).absolute())
                elif key == 'libraryInstaller':
                    candidate = Path(value).expanduser()
                    local = analysis_path(candidate)
                    if candidate.is_absolute() or local.is_file():
                        value = str(local.absolute())
                request[key] = value
        # One unchanged company installer can be supplied alongside the
        # analysis files. An absolute request bypasses all Git discovery.
        default_installer = analysis_path('install_libary.py')
        if request.get('archiveInstallMode')=='installer' and 'libraryInstaller' not in request and default_installer.is_file():
            request['libraryInstaller'] = str(default_installer.absolute())
        if os.environ.get('IKORA_LIBRARY_INSTALL_COMMAND'):
            request['libraryInstallCommand'] = json.loads(os.environ['IKORA_LIBRARY_INSTALL_COMMAND'])
        default_settings = analysis_path('dependency-settings.yaml')
        if os.environ.get('ARTIFACTORY_REQUIREMENTS_FALLBACK_FILEPATH'):
            request['settingsInventory'] = str(analysis_path(os.environ['ARTIFACTORY_REQUIREMENTS_FALLBACK_FILEPATH']).absolute())
        if 'settingsInventory' not in request and default_settings.is_file():
            request['settingsInventory'] = str(default_settings)
        from ikora_dependencies.cache_lifecycle import owned_temporary
        with owned_temporary(prefix='prepare-', dir=cache) as directory:
            work = Path(directory)
            program = Path(__file__).with_name('ikora_dependencies') / 'environment.py'
            request_path = work / 'request.json'
            progress_path = work / 'progress.json'
            request['progressPath'] = str(progress_path)
            request_path.write_text(json.dumps(request), encoding='utf-8')
            process_log = work / 'process.log'
            started = time.monotonic()
            with process_log.open('wb') as log:
                process = subprocess.Popen([str(python), '-I', '-B', str(program),
                                            str(request_path), str(output)], cwd=work,
                                           stdout=log, stderr=subprocess.STDOUT,
                                           start_new_session=os.name == 'posix',
                                           creationflags=subprocess.CREATE_NEW_PROCESS_GROUP if os.name == 'nt' else 0)
                try:
                    process.wait(timeout=timeout)
                except subprocess.TimeoutExpired:
                    _stop_process_tree(process)
                    try:
                        progress = json.loads(progress_path.read_text(encoding='utf-8'))
                    except (OSError, ValueError):
                        progress = {}
                    stage = progress.get('stage', 'launch_dependency_helper')
                    message = f'Dependency preparation exceeded the overall {timeout}s deadline during {stage}'
                    _write_report(output, {**progress, 'schema': 1, 'status': 'failed', 'stage': stage,
                                           'errorType': 'TimeoutExpired', 'timeoutKind': 'preparation_deadline',
                                           'timeoutSeconds': timeout, 'commandTimeoutSeconds': command_timeout,
                                           'dependencyPreparationSeconds': round(time.monotonic() - started, 2),
                                           'error': message})
                    raise subprocess.TimeoutExpired('dependency preparation (' + stage + ')', timeout) from None
                except BaseException:
                    _stop_process_tree(process)
                    raise
            if not output.is_file():
                detail = _safe_text(process_log.read_text(encoding='utf-8', errors='replace'))
                raise RuntimeError(f'Dependency preparation returned no report (exit {process.returncode}). {detail}')
            result = json.loads(output.read_text(encoding='utf-8'))
            result['dependencyPreparationSeconds'] = round(time.monotonic() - started, 2)
            if os.name == 'posix' and ((result.get('resolutionFailure') or {}).get('reason') == 'command_timeout'
                                      or result.get('errorType') in ('DependencyCommandTimeout', 'TimeoutExpired')):
                # subprocess.run kills its direct child on timeout. Isolated pip build
                # subprocesses can survive it in this helper's private process group.
                _stop_process_tree(process)
            _write_report(output, result)
            if process.returncode or result.get('status') not in ('prepared', 'cache_hit'):
                if result.get('errorType') == 'InsufficientDiskSpace':
                    from ikora_dependencies.cache_lifecycle import InsufficientDiskSpace
                    raise InsufficientDiskSpace(result['error'])
                error_class = (DependencyPreparationLockTimeout
                               if 'Dependency cache lock timed out' in result.get('error', '')
                               or any('Dependency cache lock timed out' in str(value) for value in result.get('indexErrors', {}).values())
                               else RuntimeError)
                raise error_class('Dependency preparation failed during ' + str(result.get('stage', 'unknown'))
                                   + ': ' + _safe_text(result.get('error', 'No error details'))
                                   + '; report: ' + str(output))
            return result
    except Exception as error:
        if not output.is_file():
            _write_report(output, {'schema': 1, 'status': 'failed', 'stage': 'launch_dependency_helper',
                                   'errorType': type(error).__name__, 'error': _safe_text(error)})
        raise


if __name__ == '__main__':
    import argparse
    parser = argparse.ArgumentParser(description='Inspect a failed dependency report without installing packages or running analysis.')
    parser.add_argument('--inspect-failure', type=Path, required=True)
    parser.add_argument('--output', type=Path)
    args = parser.parse_args()
    try:
        result = inspect_dependency_failure(args.inspect_failure)
        output = args.output or args.inspect_failure.with_suffix('.candidate-inspection.json')
        output.parent.mkdir(parents=True, exist_ok=True)
        _write_report(output, result)
        print(json.dumps(result, indent=2))
        print('Inspection saved to ' + str(output))
    except Exception as error:
        parser.exit(1, _safe_text(error) + '\n')
