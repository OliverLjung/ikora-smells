"""Let install_from_config populate and copy cached package directories."""
import copy
import json
from pathlib import Path
import shutil
import tempfile
from ikora_dependencies.cache_lifecycle import claim_derived, touch_derived


def _tree(root, core):
    if root.is_symlink() or not root.is_dir():
        raise ValueError('Cached library must be a regular directory')
    files, modes, directories = {}, {}, {}
    for path in [root, *root.rglob('*')]:
        if path.is_symlink():
            raise ValueError('Cached library contains a symlink')
        name = path.relative_to(root).as_posix()
        if path.is_file():
            files[name] = core.file_hash(path)
            modes[name] = path.stat().st_mode & 0o777
        elif path.is_dir():
            directories[name] = path.stat().st_mode & 0o777
        else:
            raise ValueError('Cached library contains a special file')
    return {'files': files, 'modes': modes, 'directories': directories}


def _entry(item, installer, request, report, core, adapter, api):
    document = api['settings']([item], request, core)
    key_document = copy.deepcopy(document)
    key_document['libraries'][0]['target'] = '__library_cache_target__'
    key = core.digest(['function-local-source-cache-v2', core.file_hash(__file__),
                       installer['sha256'], installer['path'], key_document,
                       item['sha256'], item['version'], report['environmentKey'], report['selectedPython']])
    cache, snapshot = Path(request['cache']).resolve(), Path(request['snapshot']).resolve()
    destination = cache / 'library-directories' / key
    claim_derived(cache, destination)
    marker = destination / 'complete.json'
    populated = False
    with core.cache_lock(destination.with_suffix('.lock')):
        if marker.is_file():
            saved = json.loads(marker.read_text())
            if destination.is_symlink() or _tree(destination / 'files', core) != saved['state']:
                raise ValueError('Cached library directory was modified')
        else:
            archive = cache / 'archives' / (item['sha256'] + '.tar.gz')
            if archive.is_symlink() or not archive.is_file() or core.file_hash(archive) != item['sha256']:
                raise ValueError('Verified library archive is missing or was modified')
            with tempfile.TemporaryDirectory(prefix='.ikora-library-cache-', dir=snapshot) as directory:
                stage = Path(directory)
                if not stage.resolve().is_relative_to(snapshot):
                    raise ValueError('Library cache preparation escapes its snapshot')
                target = stage / 'target'
                config = copy.deepcopy(document)
                config['libraries'][0].update(source=str(archive), target=target.relative_to(snapshot).as_posix())
                # The supplied function handles this local tar.gz file, using
                # a generated config whose parent is still the real snapshot.
                api['invoke'](installer, api['body'], config, request, report, core, adapter, key + '-populate')
                package = target.joinpath(*adapter.relative_path(item['package']).parts)
                if not package.resolve().is_relative_to(stage.resolve()):
                    raise ValueError('Installed package escapes its cache preparation target')
                state = _tree(package, core)
                if not state['files']:
                    raise ValueError('Library installer produced no files for package: ' + item['package'])
                if destination.exists():
                    raise ValueError('Incomplete library directory cache entry requires manual cleanup')
                source = destination / 'files'
                source.mkdir(parents=True)
                # Persist only this clean, installer-created package, never
                # files already tracked under the snapshot's keyword folder.
                shutil.copytree(package, source.joinpath(*adapter.relative_path(item['package']).parts))
                saved = {'schema': 2, 'state': _tree(source, core), 'package': item['package'],
                         'sourceLayout': 'parent_containing_package'}
                core.atomic_json(marker, saved)
                populated = True
        touch_derived(destination)
    return {'name': item['name'], 'package': item['package'], 'version': item['version'],
            'cacheKey': key, 'cacheDirectory': str(destination), 'sourceDirectory': str(destination / 'files'),
            'cachePopulationPerformed': populated, 'sourceLayout': 'parent_containing_package'}


def install(plan, request, report, archive_report, core, adapter, api):
    installer, items = plan['installer'], plan['items']
    report['stage'] = 'prepare_library_directory_cache'
    provenance = dict(installer, invocation='function', entryPoint='install_from_config', command=None,
                      configParent='snapshot', sourceMode='cached_directories', libraryCaches=[],
                      cachedArchiveRequests=0, cachePopulationPerformed=False,
                      directoryCopyPerformed=False, installationPerformed=False)
    provenance.pop('file', None)
    archive_report['installer'] = provenance
    caches = []
    for item in items:
        entry = _entry(item, installer, request, report, core, adapter, api)
        caches.append(entry)
        provenance['libraryCaches'].append(entry)
        provenance['cachePopulationPerformed'] |= entry['cachePopulationPerformed']
    targets = sorted(set(item['target'] for item in items))
    snapshot = Path(request['snapshot']).resolve()
    if any(not adapter.relative_path(target).parts for target in targets):
        raise ValueError('Library installer targets must be subdirectories')
    before = api['state'](snapshot, targets, core, adapter)
    provenance['inputTargetHash'] = core.digest(before)
    provenance['cacheKey'] = core.digest([entry['cacheKey'] for entry in caches])
    document = api['settings'](items, request, core)
    for row, entry in zip(document['libraries'], caches):
        # The actual installer copies source/package to target/package.
        row['source'] = entry['sourceDirectory']
    report['stage'] = 'run_library_installer'
    log_key = core.digest([provenance['cacheKey'], request['commit'], targets, 'directory-install'])
    provenance['installationLog'] = api['invoke'](installer, api['body'], document, request, report, core, adapter, log_key)
    provenance.update(directoryCopyPerformed=True, cachedDirectorySources=len(caches), installationPerformed=True)
    for entry in caches:
        destination = Path(entry['cacheDirectory'])
        saved = json.loads((destination / 'complete.json').read_text())
        if _tree(destination / 'files', core) != saved['state']:
            raise ValueError('Library installer modified a cached source directory')
    after = api['state'](snapshot, targets, core, adapter)
    archive_report['dependencyPaths'] = [str(snapshot / target) for target in targets]
    archive_report['installedPaths'] = sorted(name for name, value in after['files'].items() if before['files'].get(name) != value)
    archive_report['deletedPaths'] = sorted(set(before['files']) - set(after['files']))
    archive_report['installationPerformed'] = provenance['cachePopulationPerformed']
    archive_report['layout'] = 'repository_installer'
    report['stage'] = 'complete'
