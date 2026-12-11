from ikora_dependencies.cache_lifecycle import claim_derived, owned_temporary, touch_derived
"""Dated, verified generic Artifactory archives declared by settings.yaml."""
import hashlib
import importlib.util
import json
import os
from pathlib import Path, PurePosixPath
import re
import shutil
import tarfile
import tempfile
import urllib.parse
import urllib.error


# Company installers commonly accept either ${name} or Python-style {name}.
VARIABLE = re.compile(r'\$?\{([A-Za-z_][A-Za-z0-9_.-]*)\}')


def version_property(name):
    return re.search(r'(?:^|[_.-])version$', name, re.I) is not None


def relative_path(value):
    if not isinstance(value, str) or not value or '\\' in value or ':' in value:
        raise ValueError('Archive paths must be nonempty repository-relative POSIX paths')
    path = PurePosixPath(value)
    if path.is_absolute() or any(p in ('..', '.git') for p in path.parts):
        raise ValueError('Archive path escapes its installation directory')
    return path


def declarations(data, source, property_conflicts=None):
    # Ignore unrelated settings.yaml files; do not interpret arbitrary YAML as
    # executable configuration or run the repository's installer script.
    if not re.search(r'(?m)^libraries\s*:', data):
        return []
    import yaml
    document = yaml.safe_load(data)
    if not isinstance(document, dict) or not isinstance(document.get('libraries'), list):
        raise ValueError('Archive settings libraries must be a list: ' + source)
    properties = document.get('properties', {})
    if isinstance(properties, list):
        merged = {}
        for item in properties:
            if not isinstance(item, dict):
                raise ValueError('Archive settings properties must contain mappings')
            for key, value in item.items():
                if key in merged and merged[key] != value:
                    if property_conflicts is not None:
                        safe = lambda item: item if version_property(str(key)) and re.fullmatch(r'[0-9][0-9A-Za-z._+-]*', str(item)) else '<redacted>'
                        property_conflicts.append(dict(property=str(key), previous=safe(merged[key]),
                                                       effective=safe(value), manifest=source, policy='last_wins'))
                merged[key] = value
        properties = merged
    if not isinstance(properties, dict):
        raise ValueError('Archive settings properties must be a mapping or list of mappings')

    def expand(value, stack=(), keep=None, keep_versions=False):
        if not isinstance(value, (str, int, float)) or isinstance(value, bool):
            raise ValueError('Archive properties must be scalar strings or numbers')
        def replace(match):
            name = match[1]
            if name == keep:
                return '__IKORA_VERSION__'
            if name in stack:
                raise ValueError('Cyclic archive settings property: ' + name)
            if name not in properties:
                raise ValueError('Unknown archive settings property: ' + name)
            if keep_versions and version_property(name):
                return '${' + name + '}'
            return expand(properties[name], stack + (name,), keep, keep_versions)
        return VARIABLE.sub(replace, str(value))

    result = []
    for item in document['libraries']:
        if not isinstance(item, dict) or not all(isinstance(item.get(k), str) for k in ('name', 'package', 'target', 'source')):
            raise ValueError('Archive library requires name, package, target and source strings')
        url = expand(item['source'])
        parsed_url = urllib.parse.urlsplit(url)
        if parsed_url.scheme not in ('https', 'http') or not parsed_url.hostname:
            raise ValueError('Archive library source must be an HTTP(S) URL')
        if not url.endswith('.tar.gz'):
            raise ValueError('Archive library source must identify a .tar.gz file')
        target = expand(item['target'])
        package = expand(item['package'])
        relative_path(target)
        # package is an identity, not an invented additional extraction prefix.
        relative_path(package)
        symbolic = expand(item['source'], keep_versions=True)
        filename = urllib.parse.urlsplit(symbolic).path.rsplit('/', 1)[-1]
        version_properties = list(dict.fromkeys(name for name in VARIABLE.findall(filename) if version_property(name)))
        if not version_properties:
            version_properties = list(dict.fromkeys(name for name in VARIABLE.findall(symbolic) if version_property(name)))
        if len(version_properties) > 1:
            raise ValueError('Archive source has ambiguous release-version properties')
        if len(version_properties) == 1:
            version = expand(properties[version_properties[0]])
            template = expand(item['source'], keep=version_properties[0])
        else:
            filename = urllib.parse.unquote(urllib.parse.urlsplit(url).path.rsplit('/', 1)[-1])
            version = filename[:-7]
            template = url[:-len(filename)] + '__IKORA_VERSION__.tar.gz'
        path = urllib.parse.urlsplit(template).path
        if '__IKORA_VERSION__' not in path or '__IKORA_VERSION__' in urllib.parse.urlsplit(template).netloc:
            raise ValueError('Historical archive discovery requires a version in the URL path')
        result.append({'name': expand(item['name']), 'package': package, 'target': target,
                       'source': url, 'template': template, 'version': version, 'manifest': source,
                       'versionProperty': version_properties[0] if len(version_properties) == 1 else None})
    return result


def inventory(request, core, property_conflicts=None):
    property_conflicts = [] if property_conflicts is None else property_conflicts
    repository, snapshot, cache = (Path(request[k]).resolve() for k in ('repository', 'snapshot', 'cache'))
    names = core.git(repository, 'ls-tree', '-r', '--name-only', request['commit']).decode().splitlines()
    configured = (core.repository_manifest(request['settingsManifest'])
                  if request.get('settingsManifest') is not None else None)
    matches = lambda name: name == configured if configured is not None else PurePosixPath(name).name in ('settings.yaml', 'settings.yml')
    sources, current = {}, []
    for name in names:
        if not matches(name):
            continue
        path = (snapshot / name).resolve()
        if not path.is_relative_to(snapshot):
            raise ValueError('Settings manifest escapes the analysis checkout')
        data = path.read_bytes()
        entries = declarations(data.decode('utf-8-sig'), name, property_conflicts)
        if entries:
            sources[name] = hashlib.sha256(data).hexdigest()
            for entry in entries:
                entry['manifestSha256'] = sources[name]
            current.extend(entries)
    provided = request.get('settingsInventory')
    if provided:
        path = Path(provided).expanduser().resolve()
        data = path.read_bytes()
        entries = declarations(data.decode('utf-8-sig'), str(path), property_conflicts)
        if not entries:
            raise ValueError('Provided settings inventory contains no archive libraries')
        sha = hashlib.sha256(data).hexdigest()
        for entry in entries:
            entry['manifestSha256'] = sha
            entry['inferredDeclaration'] = True
        for entry in current:
            entry['inferredDeclaration'] = False
        identity = lambda entry: (entry['package'], str(relative_path(entry['target'])))
        current_keys = {identity(entry) for entry in current}
        supplements = [entry for entry in entries if identity(entry) not in current_keys]
        return current + supplements, bool(supplements), {str(path): sha, **sources}
    if current:
        return current, False, sources
    boundary = core.snapshot_boundary(repository, request['reference'])
    key = core.digest(['archive-inventory-v1', boundary, configured, core.file_hash(__file__)])
    saved = cache / 'archive-inventories' / (key + '.json')
    if saved.is_file():
        result = json.loads(saved.read_text())
        property_conflicts.extend(result.get('propertyConflicts', []))
        return result['entries'], True, result['sources']
    patterns = [':(literal)' + configured] if configured is not None else [':(glob)**/settings.yaml', ':(glob)settings.yaml',
                                                          ':(glob)**/settings.yml', ':(glob)settings.yml']
    rows = core.git(repository, 'rev-list', '--objects', boundary, '--', *patterns).decode().splitlines()
    entries, seen = [], set()
    for row in rows:
        sha, _, name = row.partition(' ')
        if not name or not matches(name) or sha in seen:
            continue
        seen.add(sha)
        data = core.git(repository, 'cat-file', 'blob', sha)
        found = declarations(data.decode('utf-8-sig'), name, property_conflicts)
        if found:
            # Historical manifests supply package identities, not credentials.
            # Authentication comes from the current WSL/netrc/token settings.
            for entry in found:
                entry['manifestBlob'] = sha
                entry['manifestSha256'] = hashlib.sha256(data).hexdigest()
                for key in ('source', 'template'):
                    parsed = urllib.parse.urlsplit(entry[key])
                    host = parsed.hostname + (':' + str(parsed.port) if parsed.port else '')
                    entry[key] = urllib.parse.urlunsplit((parsed.scheme, host, parsed.path, '', ''))
            sources[name + '@' + sha] = hashlib.sha256(data).hexdigest()
            entries.extend(found)
    # Prefer the reference revision's settings context for each known template.
    # Older templates remain in the inventory for packages removed since then.
    reference_names = core.git(repository, 'ls-tree', '-r', '--name-only', boundary).decode().splitlines()
    for name in reference_names:
        if not matches(name):
            continue
        blob = core.git(repository, 'rev-parse', boundary + ':' + name).decode().strip()
        data = core.git(repository, 'cat-file', 'blob', blob)
        for entry in declarations(data.decode('utf-8-sig'), name, property_conflicts):
            entry.update(manifestBlob=blob, manifestSha256=hashlib.sha256(data).hexdigest())
            for field in ('source', 'template'):
                parsed = urllib.parse.urlsplit(entry[field])
                host = parsed.hostname + (':' + str(parsed.port) if parsed.port else '')
                entry[field] = urllib.parse.urlunsplit((parsed.scheme, host, parsed.path, '', ''))
            entries.append(entry)
    # Same package/template across many commits needs only one folder query.
    unique = {(e['package'], e['target'], e['template']): e for e in entries}
    result = {'entries': list(unique.values()), 'sources': sources, 'propertyConflicts': property_conflicts}
    with core.cache_lock(saved.with_suffix('.lock')):
        if saved.is_file():
            result = json.loads(saved.read_text())
        else:
            core.atomic_json(saved, result)
    return result['entries'], True, result['sources']


def storage_url(artifact_url, override=None):
    parsed = urllib.parse.urlsplit(artifact_url)
    if parsed.query or parsed.fragment:
        raise ValueError('Archive URLs with query/fragment parameters are unsupported')
    path = parsed.path
    if '/artifactory/' in path:
        prefix, remainder = path.split('/artifactory/', 1)
        base = urllib.parse.urlunsplit((parsed.scheme, parsed.netloc, prefix + '/artifactory/api/storage', '', ''))
    else:
        remainder = path.lstrip('/')
        base = urllib.parse.urlunsplit((parsed.scheme, parsed.netloc, '/api/storage', '', ''))
    if override:
        base = override.rstrip('/')
    return base + '/' + remainder


def metadata(url, transport, missing_ok=False):
    try:
        with transport.open(url, 'application/json') as response:
            return json.load(response)
    except json.JSONDecodeError:
        raise ValueError('Artifactory storage API did not return JSON; check API routing or an SSO login response') from None
    except urllib.error.HTTPError as error:
        if missing_ok and error.code == 404:
            return None
        raise ValueError('Artifactory archive metadata unavailable (HTTP %d); check storage API mapping and permissions' % error.code) from None


def candidate(entry, url, version, transport, request, core, missing_ok=False):
    core.validate_transport_url(url)
    info = metadata(storage_url(url, request.get('archiveStorageUrl')), transport, missing_ok=missing_ok)
    if info is None:
        return None
    sha = info.get('checksums', {}).get('sha256', '').lower()
    if not re.fullmatch(r'[a-f0-9]{64}', sha):
        raise ValueError('Archive metadata has no valid SHA-256 checksum')
    times = [(core.stamp(info[k]), k) for k in ('created', 'lastModified', 'lastUpdated') if info.get(k)]
    if not times:
        raise ValueError('Archive metadata has no verifiable availability timestamp')
    uploaded, field = max(times)
    return dict(entry, source=url, version=str(core.Version(version)), sha256=sha,
                uploaded=uploaded.isoformat(), timestampSource='artifactory-' + field)


def choices(entry, inferred, request, transport, core):
    if not inferred:
        core.Version(entry['version'])
        return [candidate(entry, entry['source'], entry['version'], transport, request, core)]
    template = urllib.parse.urlsplit(entry['template'])
    segments = template.path.split('/')
    position = next(i for i, segment in enumerate(segments) if '__IKORA_VERSION__' in segment)
    folder = '/'.join(segments[:position])
    version_in_folder = position < len(segments) - 1
    listing_url = urllib.parse.urlunsplit((template.scheme, template.netloc, folder, '', ''))
    listing = metadata(storage_url(listing_url, request.get('archiveStorageUrl')), transport)
    if not isinstance(listing.get('children'), list):
        raise ValueError('Artifactory archive folder metadata has no children list')
    parts = re.escape(urllib.parse.unquote(segments[position])).split('__IKORA_VERSION__')
    expression = parts[0] + r'(?P<version>.+)' + parts[1]
    for part in parts[2:]:
        expression += r'(?P=version)' + part
    pattern = re.compile('^' + expression + '$')
    result = []
    for child in listing['children']:
        if bool(child.get('folder')) != version_in_folder:
            continue
        name = urllib.parse.unquote(child.get('uri', '').lstrip('/'))
        if '/' in name or '\\' in name or ':' in name or name in ('.', '..'):
            raise ValueError('Archive folder metadata contains an invalid child path')
        match = pattern.fullmatch(name)
        if not match:
            continue
        try:
            version = core.Version(match['version'])
        except core.InvalidVersion:
            continue
        if version.is_prerelease or version.is_devrelease:
            continue
        path = template.path.replace('__IKORA_VERSION__', urllib.parse.quote(match['version'], safe=''))
        url = urllib.parse.urlunsplit((template.scheme, template.netloc, path, '', ''))
        item = candidate(entry, url, str(version), transport, request, core, missing_ok=version_in_folder)
        if item is not None:
            result.append(item)
    return result


def unpack(archive, destination):
    """Extract regular files/directories only; never follow archive links."""
    hashes, total = {}, 0
    with tarfile.open(archive, 'r:gz') as tar:
        for member in tar:
            if not member.isdir() and not member.isfile():
                raise ValueError('Archive contains a link or special file: ' + member.name)
            relative = relative_path(member.name)
            path = destination.joinpath(*relative.parts)
            if member.isdir():
                path.mkdir(parents=True, exist_ok=True)
                continue
            if str(relative) in hashes:
                raise ValueError('Archive contains duplicate file paths')
            total += member.size
            if total > 2 * 1024 ** 3:
                raise ValueError('Archive expanded content exceeds 2 GiB')
            path.parent.mkdir(parents=True, exist_ok=True)
            with tar.extractfile(member) as source, path.open('xb') as output:
                shutil.copyfileobj(source, output)
            path.chmod(member.mode & 0o777)
            hashes[str(relative)] = hashlib.sha256(path.read_bytes()).hexdigest()
    if not hashes:
        raise ValueError('Archive contains no regular files')
    return hashes


def cached_archive(item, transport, cache, core):
    archive = cache / 'archives' / (item['sha256'] + '.tar.gz')
    downloaded = False
    with core.cache_lock(archive.with_suffix('.lock')):
        if archive.is_symlink():
            raise ValueError('Archive cache entries must not be symlinks')
        archive.parent.mkdir(parents=True, exist_ok=True)
        if archive.is_file() and core.file_hash(archive) != item['sha256']:
            raise ValueError('Cached archive checksum was modified')
        if not archive.is_file():
            partial = archive.with_suffix('.partial')
            try:
                with transport.open(item['source']) as response, partial.open('wb') as output:
                    shutil.copyfileobj(response, output)
                if core.file_hash(partial) != item['sha256']:
                    raise ValueError('Downloaded archive checksum disagrees with Artifactory metadata')
                partial.replace(archive)
                downloaded = True
            finally:
                partial.unlink(missing_ok=True)
        validation = cache / 'archive-validations' / (item['sha256'] + '.json')
        if not validation.is_file():
            total, names = 0, set()
            with tarfile.open(archive, 'r:gz') as tar:
                for member in tar:
                    relative = relative_path(member.name)
                    if not member.isdir() and not member.isfile():
                        raise ValueError('Archive contains a link or special file: ' + member.name)
                    if member.isfile():
                        if str(relative) in names:
                            raise ValueError('Archive contains duplicate file paths')
                        names.add(str(relative))
                        total += member.size
                        if total > 2 * 1024 ** 3:
                            raise ValueError('Archive expanded content exceeds 2 GiB')
            if not names:
                raise ValueError('Archive contains no regular files')
            core.atomic_json(validation, {'sha256': item['sha256'], 'files': len(names)})
    return archive, downloaded


def cached_tree(item, transport, cache, core):
    archive, downloaded = cached_archive(item, transport, cache, core)
    tree = cache / 'archive-trees' / item['sha256']
    claim_derived(cache, tree)
    installed = False
    with core.cache_lock(tree.with_suffix('.lock')):
        if tree.is_symlink() or (tree / 'files').is_symlink():
            raise ValueError('Archive cache entries must not be symlinks')
        marker = tree / 'complete.json'
        if marker.is_file():
            saved = json.loads(marker.read_text())
            hashes = saved.get('files',saved) if saved.get('schema')==2 else saved
            actual = {p.relative_to(tree / 'files').as_posix(): core.file_hash(p)
                      for p in (tree / 'files').rglob('*') if p.is_file() and not p.is_symlink()}
            if actual != hashes or any(p.is_symlink() for p in (tree / 'files').rglob('*')):
                raise ValueError('Cached archive contents were modified')
            if saved.get('schema')==2:
                if os.name!='nt' and saved['modes']!={name:(tree/'files'/name).stat().st_mode & 0o777 for name in hashes}:
                    raise ValueError('Cached archive file modes were modified')
            else:
                # Upgrade verified older caches without another download/extraction.
                with tarfile.open(archive,'r:gz') as tar:
                    for member in tar:
                        if member.isfile():
                            (tree/'files'/str(relative_path(member.name))).chmod(member.mode & 0o777)
                core.atomic_json(marker,{'schema':2,'files':hashes,
                    'modes':{name:(tree/'files'/name).stat().st_mode & 0o777 for name in hashes}})
        else:
            tree.parent.mkdir(parents=True, exist_ok=True)
            with owned_temporary(prefix='unpack-', dir=tree.parent) as directory:
                staging = Path(directory)
                (staging / 'files').mkdir()
                hashes = unpack(archive, staging / 'files')
                if tree.exists():
                    raise ValueError('Incomplete archive cache entry requires manual cleanup')
                tree.mkdir()
                shutil.move(str(staging / 'files'), str(tree / 'files'))
                core.atomic_json(marker, {'schema':2,'files':hashes,
                    'modes':{name:(tree/'files'/name).stat().st_mode & 0o777 for name in hashes}})
            installed = True
        touch_derived(tree)
    return tree / 'files', hashes, downloaded, installed


def package_contents(hashes, package, version):
    """Select the declared package in flat, wrapped, and src-layout archives."""
    package_parts = relative_path(package).parts
    paths = {name: PurePosixPath(name).parts for name in hashes}
    roots = {parts[0] for parts in paths.values()}
    wrappers = {root for root in roots if root.endswith('-' + version) or any(
        root + '/' + marker in hashes for marker in ('PKG-INFO', 'pyproject.toml', 'setup.py', 'setup.cfg'))}
    prefixes = [package_parts, ('src', *package_parts)]
    for wrapper in wrappers:
        prefixes.extend([(wrapper, *package_parts), (wrapper, 'src', *package_parts)])
    matches = [(prefix, {name: hashes[name] for name, parts in paths.items()
                         if parts[:len(prefix)] == prefix and len(parts) > len(prefix)})
               for prefix in dict.fromkeys(prefixes)]
    matches = [(prefix, files) for prefix, files in matches if files]
    if len(matches) > 1:
        raise ValueError('Archive layout contains multiple directories for declared package: ' + package)
    if not matches:
        if wrappers:
            raise ValueError('Distribution archive does not contain the declared package: ' + package)
        return hashes, None
    prefix, selected = matches[0]
    prefix = '/'.join(prefix) + '/'
    if any(name[len(prefix):] in hashes and name[len(prefix):] not in selected for name in selected):
        raise ValueError('Archive layout maps multiple files to the same installation path')
    return selected, prefix


def stage(tree, hashes, snapshot, target, core, allow_overwrite=False, strip_prefix=None):
    destination = snapshot.joinpath(*relative_path(target).parts)
    paths = []
    destinations=set()
    for name, sha in hashes.items():
        prefix=strip_prefix.rstrip('/')+'/' if strip_prefix else ''
        relative=name[len(prefix):] if prefix and name.startswith(prefix) else name
        path = destination.joinpath(*relative_path(relative).parts)
        identity=os.path.normcase(str(path))
        if identity in destinations:
            raise ValueError('Archive layout maps multiple files to the same installation path')
        destinations.add(identity)
        # Check every component: links inside the checkout must not redirect
        # writes even if the symlink points somewhere else inside the checkout.
        for ancestor in (path, *path.parents):
            if ancestor == snapshot:
                break
            if ancestor.is_symlink():
                raise ValueError('Archive installation path contains a symlink')
        if not path.resolve().is_relative_to(snapshot):
            raise ValueError('Archive installation escapes the private checkout')
        if path.exists() and (not path.is_file() or (not allow_overwrite and core.file_hash(path) != sha)):
            raise ValueError('Archive conflicts with existing analysis checkout file: ' + str(path.relative_to(snapshot)))
        paths.append((name, path))
    for name, path in paths:
        if not path.exists() or (allow_overwrite and core.file_hash(path) != hashes[name]):
            path.parent.mkdir(parents=True, exist_ok=True)
            if path.exists() and allow_overwrite:
                path.unlink()
            shutil.copy2(tree / name, path)
    return destination


def prepare_archives(request, report, core):
    report['stage'] = 'read_archive_manifests'
    property_conflicts = []
    entries, inferred, sources = inventory(request, core, property_conflicts)
    mode = request.get('archiveInstallMode', 'builtin')
    if mode not in ('builtin','auto','extract','installer'):
        raise ValueError('Archive install mode must be builtin, installer, auto or extract')
    layout = request.get('archiveLayout', 'target' if mode=='extract' else 'package')
    if layout not in ('target', 'package'):
        raise ValueError('Archive layout must be target or package')
    pin_policy = request.get('pinnedArchivePolicy', 'strict')
    if pin_policy not in ('strict', 'allow_post_commit'):
        raise ValueError('Pinned archive policy must be strict or allow_post_commit')
    mixed = inferred and any(not entry.get('inferredDeclaration', inferred) for entry in entries)
    result = {'source': 'commit_settings_with_inventory' if mixed else 'inventory' if inferred else 'commit_settings', 'sources': sources,
              'declarationPrecedence': 'commit_over_inventory',
              'artifacts': [], 'excluded': [], 'dependencyPaths': [],
              'networkRequests': 0, 'downloads': 0, 'installationPerformed': False,
              'layout': layout, 'historicalApproximationUsed': False, 'propertyConflicts': property_conflicts,
              'installationImplementation':'repository_installer' if mode=='installer' else 'bundled_archive_installer'}
    report['archiveDependencies'] = result
    if not entries:
        return result
    snapshot, repository, cache = (Path(request[k]).resolve() for k in ('snapshot', 'repository', 'cache'))
    if snapshot == repository:
        raise ValueError('Archive dependencies require a private analysis checkout, separate from the source repository')
    installer = None
    if mode == 'installer':
        spec = importlib.util.spec_from_file_location('ikora_library_installer', Path(__file__).with_name('library_installer.py'))
        module = importlib.util.module_from_spec(spec)
        spec.loader.exec_module(module)
        installer = module.discover(request, core)
    if mode == 'installer' and installer is None:
        raise ValueError('Library installer was not found in the commit or reference history')
    plan = {'installer': installer, 'items': []}
    if installer:
        result['layout'] = 'repository_installer'
        result['installer'] = installer
    cutoff = core.stamp(core.git(repository, 'show', '-s', '--format=%cI', request['commit']).decode().strip())
    boundary = core.snapshot_boundary(repository, request['reference'])
    groups = {}
    for entry in entries:
        groups.setdefault((entry['package'], entry['target']), []).append(entry)
    for group in groups.values():
        report['stage'] = 'resolve_archive_dependencies'
        group_inferred = all(entry.get('inferredDeclaration', inferred) for entry in group)
        transports, available, candidates = [], [], []
        try:
            for entry in group:
                # IndexTransport keeps credentials scoped to the source origin.
                transport = core.IndexTransport(entry['source'], cache, boundary)
                transports.append(transport)
                # Use the credential-free URL with its original path for requests.
                clean = dict(entry, source=transport.url.rstrip('/'))
                parsed = urllib.parse.urlsplit(entry['template'])
                clean['template'] = urllib.parse.urlunsplit((parsed.scheme, urllib.parse.urlsplit(transport.url).netloc, parsed.path, '', ''))
                for item in choices(clean, group_inferred, request, transport, core):
                    candidates.append((item, transport))
                    if core.stamp(item['uploaded']) <= cutoff:
                        available.append((item, transport))
            approximate = not available and bool(candidates) and (group_inferred or pin_policy == 'allow_post_commit')
            if approximate:
                available = candidates
            if not available:
                if group_inferred:
                    result['excluded'].append({'package': group[0]['package'], 'reason': 'no_verified_archive_available'})
                    continue
                releases = ', '.join(sorted({f"{item['version']} at {item['uploaded']} ({item['timestampSource']})"
                                             for item, _ in candidates}))
                raise ValueError(f"Pinned archive version has no verified artifact available by the commit date: "
                                 f"{group[0]['package']} (commit cutoff {cutoff.isoformat()}; "
                                 f"Artifactory reports {releases})")
            version = (min if approximate else max)(core.Version(item['version']) for item, _ in available)
            selected = [(item, transport) for item, transport in available if core.Version(item['version']) == version]
            if len({item['sha256'] for item, _ in selected}) > 1 or (not group_inferred and len({e['version'] for e in group}) > 1):
                raise ValueError('Conflicting archive definitions for the same package and target')
            item, transport = selected[0]
            report['stage'] = 'install_archive_dependencies'
            if installer:
                _, downloaded = cached_archive(item, transport, cache, core)
                installed = False
                installation_target = item['target']
                plan['items'].append(item)
            else:
                tree, hashes, downloaded, installed = cached_tree(item, transport, cache, core)
                installation_target = str(PurePosixPath(item['target']) / item['package']) if layout == 'package' else item['target']
                prefix = None
                if mode in ('builtin', 'auto') and layout == 'package':
                    hashes, prefix = package_contents(hashes, item['package'], item['version'])
                target = stage(tree, hashes, snapshot, installation_target, core, strip_prefix=prefix)
                result['dependencyPaths'].append(str(target))
            result['downloads'] += int(downloaded)
            result['installationPerformed'] |= installed
            artifact = {key: item[key] for key in ('name', 'package', 'target', 'version', 'source', 'sha256', 'uploaded', 'timestampSource', 'manifest')}
            artifact['installationTarget'] = installation_target
            if group_inferred:
                artifact['selectionPolicy'] = 'oldest_available_fallback' if approximate else 'latest_available_before_cutoff'
            else:
                artifact['selectionPolicy'] = 'commit_pin_post_cutoff' if approximate else 'commit_pin'
            artifact['inferredDeclaration'] = group_inferred
            artifact['historicalApproximation'] = approximate
            artifact['commitCutoff'] = cutoff.isoformat()
            if approximate:
                artifact['selectionReason'] = ('no_archive_available_before_cutoff' if group_inferred
                                               else 'pinned_archive_available_only_after_cutoff')
                result['historicalApproximationUsed'] = True
            result['artifacts'].append(artifact)
        finally:
            result['networkRequests'] += sum(t.network_requests for t in transports)
    result['dependencyPaths'] = list(dict.fromkeys(result['dependencyPaths']))
    if plan['items']:
        result['_installerPlan'] = plan
    return result
