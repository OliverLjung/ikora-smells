# SPDX-License-Identifier: Apache-2.0
"""Date-constrained dependency preparation for the external Python workflow.

Only artifacts with verified index upload times and SHA256 hashes are offered
to pip. Source-only dependencies can be built using separately recorded tools.
The resolver never sees post-cutoff target releases. Modern pip/venv, build
tools and Robot Libdoc are measurement tools, not reconstructed dependencies.
"""
import base64
from collections import defaultdict
from contextlib import contextmanager
from datetime import datetime, timezone
from functools import lru_cache
import hashlib
import html
import http.client
import importlib.util
import io
from email.message import Message
from email.parser import BytesParser
import ensurepip
import errno
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from html.parser import HTMLParser
import json
import os
import platform
import netrc
from pathlib import Path, PurePosixPath
import re
import shutil
import shlex
import socket
import ssl
import subprocess
import sys
# Script entry point runs with -I; add only the bundled tool package root.
if not __package__:
    sys.path.insert(0,str(Path(__file__).resolve().parent.parent))
import threading
import tempfile
import time
import urllib.error
import urllib.parse
import urllib.request
import venv
import zipfile
from types import SimpleNamespace

import pip
from pip._vendor.packaging.requirements import Requirement
from pip._vendor.packaging.utils import canonicalize_name, parse_wheel_filename, parse_sdist_filename
from pip._vendor.packaging.tags import sys_tags
from pip._vendor.packaging.specifiers import SpecifierSet
from pip._vendor.packaging.version import InvalidVersion, Version

POLICY = 6
# Change when artifact selection or resolution validity rules change.
RESOLUTION_PLAN_POLICY = 2
# Earlier pip releases compared the raw name in PEP 658 metadata to the
# requirement spelling (pip issue #12038).
METADATA_SAFE_PIP = Version('23.2.1')


def stamp(value):
    result = datetime.fromisoformat(value.replace("Z", "+00:00"))
    if result.tzinfo is None:
        raise ValueError("Timestamp needs an explicit timezone")
    return result.astimezone(timezone.utc)


def digest(value):
    return hashlib.sha256(json.dumps(value, sort_keys=True).encode()).hexdigest()


def atomic_json(path, value):
    from ikora_dependencies.analysis_checkpoints import atomic_json as durable_json
    durable_json(path,value)


def record_progress(request, stage, **details):
    if request.get('progressPath'):
        atomic_json(Path(request['progressPath']), {'stage': stage, **details})


@contextmanager
def cache_lock(path, timeout=None):
    if timeout is None:
        timeout = int(os.environ.get("IKORA_DEPENDENCY_LOCK_TIMEOUT",
                          str(int(os.environ.get("IKORA_DEPENDENCY_TIMEOUT", "4200")) + 300)))
    if timeout < 0:
        raise ValueError("Dependency cache lock timeout must be nonnegative")
    path = Path(path)
    path.parent.mkdir(parents=True, exist_ok=True)
    deadline = time.monotonic() + timeout
    # Keep the guard file: unlinking it could let waiters lock different inodes.
    # Old mkdir-based lock directories are ignored, never removed. All workers
    # must be restarted when upgrading from that protocol.
    guard = path.with_name(path.name + '.guard')
    with guard.open('a+b') as stream:
        if os.name == 'nt':
            import msvcrt
            if os.fstat(stream.fileno()).st_size == 0:
                stream.write(b'\0')
                stream.flush()
            def acquire():
                stream.seek(0)
                msvcrt.locking(stream.fileno(), msvcrt.LK_NBLCK, 1)
            def release():
                stream.seek(0)
                msvcrt.locking(stream.fileno(), msvcrt.LK_UNLCK, 1)
        else:
            import fcntl
            def acquire():
                fcntl.flock(stream.fileno(), fcntl.LOCK_EX | fcntl.LOCK_NB)
            def release():
                fcntl.flock(stream.fileno(), fcntl.LOCK_UN)
        while True:
            try:
                acquire()
                break
            except OSError as error:
                if error.errno not in (errno.EACCES, errno.EAGAIN, errno.EDEADLK):
                    raise
                if time.monotonic() >= deadline:
                    raise TimeoutError("Dependency cache lock timed out (another live worker owns it)") from None
                time.sleep(0.05)
        try:
            yield
        finally:
            release()


def file_hash(path):
    result = hashlib.sha256()
    with Path(path).open("rb") as stream:
        for block in iter(lambda: stream.read(1024 * 1024), b""):
            result.update(block)
    return result.hexdigest()


def wheel_path(cache, artifact):
    name = artifact["filename"]
    if Path(name).name != name or "/" in name or "\\" in name:
        raise ValueError("Invalid cached wheel filename")
    return Path(cache) / "wheels" / artifact["sha256"][:24] / name


def cached_wheel(cache, artifact):
    path = wheel_path(cache, artifact)
    return path if path.is_file() and file_hash(path) == artifact["sha256"] else None


CANDIDATE_WINDOW = 6


def recent_candidate_files(files, bound, tags, limit=CANDIDATE_WINDOW, hints=()):
    """Keep recent releases and candidates for each alternative cited by pip."""
    if len(files) <= limit:
        return files
    versions = set(compatible_versions(files, SpecifierSet(prereleases=True), tags))
    pinned = set(compatible_versions(files, bound, tags)) if bound else set()
    keep = set(sorted(versions, reverse=True)[:limit])
    keep.update(sorted((v for v in versions if not v.is_prerelease), reverse=True)[:limit])
    keep.update(sorted(pinned, reverse=True)[:limit])
    for hint in hints:
        candidates = set(compatible_versions(files, (bound or SpecifierSet()) & SpecifierSet(hint), tags))
        pinned.update(candidates)
        keep.update(sorted(candidates, reverse=True)[:limit])
    if (versions | pinned) <= keep:
        return files
    parser = parse_wheel_filename if files[0]['filename'].endswith('.whl') else parse_sdist_filename
    return [file for file in files if parser(file['filename'])[1] in keep]


def read_wheel_metadata(path):
    with zipfile.ZipFile(path) as wheel:
        entries = [entry for entry in wheel.infolist() if len(PurePosixPath(entry.filename).parts) == 2
                   and entry.filename.endswith('.dist-info/METADATA')]
        if len(entries) != 1:
            raise ValueError('Wheel has no unique core metadata file')
        return wheel.read(entries[0])


def wheel_metadata(file, cache):
    """Use a verified sidecar or read equivalent metadata from the verified wheel."""
    expected = file['metadataSha256']
    url = urllib.parse.urlsplit(file['url'])
    metadata_url = url._replace(path=url.path + '.metadata').geturl()
    deadline = time.monotonic() + 240
    try:
        if cache is not None:
            metadata = dict(file, url=metadata_url, filename=file['filename'] + '.metadata', hashes={'sha256': expected})
            sidecar = cached_wheel(cache, {'filename': metadata['filename'], 'sha256': expected})
            if sidecar:
                data = sidecar.read_bytes()
            else:
                wheel = cached_wheel(cache, {'filename': file['filename'], 'sha256': file['hashes']['sha256']})
                data = read_wheel_metadata(wheel) if wheel else store_wheel(cache, metadata, timeout=45).read_bytes()
        else:
            with file['_client'].transport.open(metadata_url) as response:
                data = response.read()
    except OSError as error:
        cause = error.reason if isinstance(error, urllib.error.URLError) else error
        if isinstance(error, urllib.error.HTTPError):
            recoverable = error.code in (404, 405, 408, 410, 429, 500, 501, 502, 503, 504)
        else:
            recoverable = isinstance(cause, (TimeoutError, ConnectionError)) or (
                isinstance(cause, socket.gaierror) and cause.errno == socket.EAI_AGAIN)
        if not recoverable or cache is None:
            raise
        data = read_wheel_metadata(store_wheel(cache, file, timeout=max(0, deadline - time.monotonic())))
    if hashlib.sha256(data).hexdigest() != expected:
        raise ValueError('Wheel metadata checksum disagrees with the dated index')
    return data


def store_wheel(cache, file, timeout=240):
    artifact = {"filename": file["filename"], "sha256": file["hashes"]["sha256"]}
    path = wheel_path(cache, artifact)
    # A proxy request must finish before pip's 300-second read timeout.
    # Include contention and slow trickling responses in the same budget.
    deadline = time.monotonic() + timeout
    if cached_wheel(cache, artifact):
        return path
    with cache_lock(path.parent.with_suffix(".lock"), timeout=timeout):
        if cached_wheel(cache, artifact):
            return path
        path.parent.mkdir(parents=True, exist_ok=True)
        identity = path.parent / "sha256.json"
        if identity.is_file() and json.loads(identity.read_text(encoding="utf-8")) != artifact["sha256"]:
            raise ValueError("Wheel cache identity collision")
        temporary = path.with_suffix(path.suffix + ".partial")
        try:
            for attempt in range(3):
                try:
                    if time.monotonic() >= deadline:
                        raise TimeoutError("Artifact download deadline exceeded")
                    with file["_client"].transport.open(file["url"]) as response, temporary.open("wb") as output:
                        read = getattr(response, "read1", response.read)
                        while True:
                            if time.monotonic() >= deadline:
                                raise TimeoutError("Artifact download deadline exceeded")
                            block = read(64 * 1024)
                            if not block:
                                break
                            output.write(block)
                        length = getattr(response, 'headers', {}).get('Content-Length')
                        if length is not None and output.tell() != int(length):
                            raise ConnectionError('Artifact response ended before its declared length')
                    break
                except urllib.error.HTTPError as error:
                    if attempt == 2 or error.code not in (408, 429, 500, 502, 503, 504):
                        raise
                except (urllib.error.URLError, TimeoutError, ConnectionError, http.client.IncompleteRead):
                    if attempt == 2 or time.monotonic() >= deadline:
                        raise
                time.sleep(attempt + 1)
            if file_hash(temporary) != artifact["sha256"]:
                raise ValueError("Downloaded wheel checksum disagrees with the dated index")
            os.replace(temporary, path)
            atomic_json(identity, artifact["sha256"])
        finally:
            temporary.unlink(missing_ok=True)
    return path


def git(repo, *arguments):
    return subprocess.check_output([os.environ.get("GIT_PYTHON_GIT_EXECUTABLE", "git"), "-c", "core.quotePath=false", "-C", str(repo), *arguments], timeout=120)


def lines(text):
    # Requirements files use backslash continuation and whitespace-led comments.
    text = text.lstrip("\ufeff").replace("\\\r\n", "").replace("\\\n", "")
    for raw in text.splitlines():
        value = re.split(r"\s+#", raw, 1)[0].strip()
        if value and not value.startswith("#"):
            yield value


def include(value):
    match = re.fullmatch(r"(-r|--requirement|-c|--constraint)(?:\s+|=)?(.+)", value)
    if match:
        return match[1] in {"-c", "--constraint"}, match[2].strip().strip('"\'')
    return None


def index_directive(value):
    match = re.fullmatch(r"(--extra-index-url|--index-url|-i)(?:\s+|=)(.+)", value)
    if match:
        values = shlex.split(match[2])
        if len(values) != 1:
            raise ValueError("Package index directive must specify exactly one URL")
        return {"option": "--index-url" if match[1] == "-i" else match[1], "value": values[0]}
    if value.startswith(("--extra-index-url", "--index-url")):
        raise ValueError("Package index directive is missing its URL")
    return None


def expand_index_url(value):
    def replace(match):
        name = match[1]
        if name not in os.environ:
            raise ValueError("Package index environment variable is not set: " + name)
        return os.environ[name]
    return re.sub(r"\$\{([A-Za-z_][A-Za-z0-9_]*)\}", replace, value)


def relative_include(parent, child):
    if "${" in child or ":" in child or child.startswith(("/", "\\")):
        raise ValueError("Requirements includes must be repository-relative files")
    parts = []
    for part in (PurePosixPath(parent).parent / child.replace("\\", "/")).parts:
        if part == "..":
            if not parts:
                raise ValueError("Requirements include escapes the repository")
            parts.pop()
        elif part != ".":
            parts.append(part)
    return "/".join(parts)


def requirement(value):
    # Hashes are useful for locked requirements; the index hashes and install
    # report independently verify chosen wheels. Never discard a supplied hash.
    hashes = re.findall(r"(?:^|\s)--hash=sha256:([a-fA-F0-9]{64})(?=\s|$)", value)
    base = re.sub(r"(?:^|\s)--hash=sha256:[a-fA-F0-9]{64}(?=\s|$)", "", value).strip()
    req = Requirement(base)
    if req.url or "${" in base:
        raise ValueError("Direct/VCS/local requirements cannot establish an index upload cutoff")
    return req, hashes


def collect_current(snapshot, manifest=None, index_options=None):
    snapshot = Path(snapshot).resolve()
    root = snapshot / "requirements.txt"
    roots = [Path(manifest).resolve()] if manifest is not None else [root] if root.is_file() else sorted(p for p in snapshot.rglob("requirements.txt")
                                                if not {".git", ".venv", "venv", "node_modules"}.intersection(p.relative_to(snapshot).parts))
    requirements, constraints, sources, seen = [], [], {}, set()

    def read(relative, constrained=False):
        key = relative, constrained
        if key in seen:
            return
        seen.add(key)
        path = (snapshot / relative).resolve()
        if not path.is_relative_to(snapshot) or not path.is_file():
            raise ValueError("Missing or external requirements include: " + relative)
        data = path.read_bytes()
        sources[relative] = hashlib.sha256(data).hexdigest()
        for value in lines(data.decode("utf-8-sig")):
            option = index_directive(value)
            if option:
                if index_options is not None:
                    index_options.append(option)
                continue
            child = include(value)
            if child:
                read(relative_include(relative, child[1]), constrained or child[0])
            else:
                req, hashes = requirement(value)
                (constraints if constrained else requirements).append((str(req), hashes))
    for path in roots:
        read(path.relative_to(snapshot).as_posix())
    return requirements, constraints, sources


def supplied_inventory(manifest, index_options=None):
    path = Path(manifest).resolve()
    if not path.is_file():
        raise ValueError("Provided dependency inventory does not exist: " + str(path))
    roots, constraints, sources = collect_current(path.parent, path, index_options)
    inventory = set()
    for value, _ in roots:
        req = Requirement(value)
        extras = "[" + ",".join(sorted(req.extras)) + "]" if req.extras else ""
        marker = "; " + str(req.marker) if req.marker else ""
        inventory.add(canonicalize_name(req.name) + extras + marker)
    if not inventory:
        raise ValueError("Provided dependency inventory contains no package requirements")
    return {"file": str(path), "sourceHashes": sources, "requirements": sorted(inventory),
            "declarations": [{'requirement': value, 'hashes': hashes} for value, hashes in roots + constraints]}


def repository_manifest(value):
    """Validate an explicitly configured path relative to the repository root."""
    from pathlib import PureWindowsPath
    path = Path(value)
    if (not str(value).strip() or path.is_absolute() or PureWindowsPath(value).root or PureWindowsPath(value).drive
            or '..' in str(value).replace('\\', '/').split('/')):
        raise ValueError('Manifest path must be relative to the repository root without parent traversal')
    return Path(str(value).replace('\\', '/')).as_posix()


def requirement_inputs(request, index_options=None, for_selection=False):
    """Supplement commit declarations with inventory-only package identities."""
    current_options, baseline_options = [], []
    snapshot = Path(request['snapshot']).resolve()
    manifest = None
    if request.get('requirementsManifest') is not None:
        manifest = snapshot / repository_manifest(request['requirementsManifest'])
    if manifest is not None and not manifest.is_file():
        roots, constraints, sources = [], [], {}
    else:
        roots, constraints, sources = collect_current(snapshot, manifest, index_options=current_options)
    inventory = None
    if request.get('requirementsInventory'):
        inventory = supplied_inventory(request['requirementsInventory'], baseline_options)
    elif not sources:
        arguments = (Path(request['repository']), request['reference'], Path(request['cache']))
        inventory = (history_inventory(*arguments, manifest=request['requirementsManifest'])
                     if request.get('requirementsManifest') is not None else history_inventory(*arguments))
    inferred = set()
    if inventory is not None:
        inventory['commitRequirements'] = [value for value, _ in roots + constraints]
        # During interpreter ranking retain conditional supplements: their unpinned
        # roots cannot override a commit pin, and markers vary across candidates.
        declared = {canonicalize_name(req.name) for value, _ in roots
                    for req in [Requirement(value)] if req.marker is None or not for_selection and req.marker.evaluate()}
        for value in inventory['requirements']:
            req = Requirement(value)
            name = canonicalize_name(req.name)
            if name not in declared:
                roots.append((value, []))
                inferred.add(name)
    if index_options is not None:
        # Commit-local primary indexes override baseline primary indexes. Extras
        # remain a union, and the existing explicit index override still wins.
        index_options.extend(baseline_options + current_options)
    return roots, constraints, sources, inventory, inferred


def inventory_constraints(inventory, index, markers=None):
    """Keep supplied compatibility pins when dated artifacts exist; commit declarations win."""
    effective, approximations = [], []
    if not inventory or 'declarations' not in inventory:
        return effective, approximations
    active = lambda req: not req.marker or req.marker.evaluate(markers)
    declared = {canonicalize_name(req.name) for text in inventory.get('commitRequirements', [])
                for req in [Requirement(text)] if req.specifier and active(req)}
    for item in inventory['declarations']:
        req = Requirement(item['requirement'])
        if not req.specifier or not active(req) or canonicalize_name(req.name) in declared:
            continue
        info = index.project(req.name, missing_ok=True)
        files = info['files'] + info.get('sourceFiles', [])
        versions = [parse_wheel_filename(f['filename'])[1] if f['filename'].endswith('.whl')
                    else parse_sdist_filename(f['filename'])[1] for f in files]
        if any(req.specifier.contains(version, prereleases=True) for version in versions):
            # Extras belong to the root requirement, not a pip constraint.
            marker = '; ' + str(req.marker) if req.marker else ''
            effective.append((req.name + str(req.specifier) + marker, item['hashes']))
        else:
            approximations.append(dict(requirement=str(req), reason='inventory_constraint_unavailable_before_cutoff',
                                       policy='dated_unpinned_inventory_fallback', historicalApproximation=True))
    return effective, approximations


def history_inventory(repo, reference, cache, manifest=None):
    manifest = repository_manifest(manifest) if manifest is not None else None
    oid = git(repo, "rev-parse", "--verify", reference + "^{commit}").decode().strip()
    key = digest([POLICY, oid, manifest, hashlib.sha256(Path(__file__).read_bytes()).hexdigest()])
    saved = cache / "inventories" / (key + ".json")
    if saved.is_file():
        return json.loads(saved.read_text(encoding="utf-8"))
    patterns = [":(glob)**/*.txt", ":(glob)*.txt"] + ([":(literal)" + manifest] if manifest is not None else [])
    objects = git(repo, "rev-list", "--objects", oid, "--", *patterns).decode().splitlines()
    by_path = defaultdict(set)
    for row in objects:
        sha, separator, name = row.partition(" ")
        if separator and not name.startswith('"'):
            by_path[name].add(sha)
    roots = sorted(p for p in by_path if p == manifest) if manifest is not None else sorted(p for p in by_path if PurePosixPath(p).name == "requirements.txt")
    seen, inventory, sources = set(), set(), []

    def read(path):
        for sha in sorted(by_path.get(path, ())):
            if (path, sha) in seen:
                continue
            seen.add((path, sha))
            data = git(repo, "cat-file", "blob", sha).decode("utf-8-sig")
            sources.append({"path": path, "blob": sha})
            for value in lines(data):
                if index_directive(value):
                    # Historical package inventory is not a credential store.
                    # Use current/supplied directives or configured pip indexes.
                    continue
                child = include(value)
                if child:
                    if not child[0]:
                        target = relative_include(path, child[1])
                        if target not in by_path:
                            raise ValueError("History inventory cannot find include: " + target)
                        read(target)
                else:
                    req, _ = requirement(value)
                    extras = "[" + ",".join(sorted(req.extras)) + "]" if req.extras else ""
                    marker = "; " + str(req.marker) if req.marker else ""
                    inventory.add(canonicalize_name(req.name) + extras + marker)
    for path in roots:
        read(path)
    result = {"referenceCommit": oid, "requirements": sorted(inventory), "sources": sources}
    atomic_json(saved, result)
    return result


def origin(url):
    parsed = urllib.parse.urlsplit(url)
    return parsed.scheme, parsed.hostname, parsed.port or (443 if parsed.scheme == "https" else 80)


def validate_transport_url(url):
    parsed = urllib.parse.urlsplit(url)
    if parsed.scheme != "https" and not (parsed.scheme == "http" and parsed.hostname in {"127.0.0.1", "localhost"}):
        raise ValueError("Package URLs must use HTTPS (HTTP is permitted for loopback tests)")


class ScopedRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        validate_transport_url(newurl)
        result = super().redirect_request(req, fp, code, msg, headers, newurl)
        if result is not None and origin(req.full_url) != origin(newurl):
            for name in ["Authorization", "Cookie", "Proxy-Authorization"]:
                result.remove_header(name)
        return result


class IndexTransport:
    def __init__(self, url, cache=None, snapshot=None):
        self.cache, self.snapshot = Path(cache) if cache is not None else None, snapshot
        self.network_requests, self.metadata_hits = 0, 0
        validate_transport_url(url)
        parsed = urllib.parse.urlsplit(url)
        if parsed.query or parsed.fragment:
            raise ValueError("Package index query/fragment is unsupported")
        host = parsed.hostname + ((":" + str(parsed.port)) if parsed.port else "")
        self.url = urllib.parse.urlunsplit((parsed.scheme, host, parsed.path.rstrip("/") + "/", "", ""))
        self.authorization, self.auth_kind = None, "anonymous"
        username = urllib.parse.unquote(parsed.username) if parsed.username is not None else None
        password = urllib.parse.unquote(parsed.password) if parsed.password is not None else None
        auth_host = os.environ.get("IKORA_ARTIFACTORY_HOST")
        bearer = os.environ.get("IKORA_ARTIFACTORY_TOKEN")
        if username is not None and password is not None:
            self.basic(username, password, "url_basic")
        elif bearer and (parsed.hostname == auth_host or (not auth_host and "/api/pypi/" in parsed.path)):
            self.authorization, self.auth_kind = "Bearer " + bearer, "bearer"
        else:
            configured = os.environ.get("NETRC")
            paths = [Path(configured)] if configured else [Path.home() / ".netrc", Path.home() / "_netrc"]
            for path in paths:
                if path.is_file():
                    try:
                        credentials = netrc.netrc(str(path)).authenticators(parsed.hostname)
                    except (OSError, netrc.NetrcParseError):
                        raise ValueError("Cannot read the configured netrc credentials file") from None
                    if credentials:
                        self.basic(credentials[0], credentials[2], "netrc")
                        break
            provider = (os.environ.get("PIP_KEYRING_PROVIDER") or pip_config("install.keyring-provider") or pip_config("global.keyring-provider")).lower()
            if self.authorization is None and provider in {"import", "subprocess"}:
                credentials = self.keyring_credentials(provider, username)
                if credentials is not None:
                    self.basic(credentials[0], credentials[1], "keyring")
            if self.authorization is None and username is not None:
                self.basic(username, password or "", "url_basic")
        certificate = (os.environ.get("PIP_CERT") or os.environ.get("REQUESTS_CA_BUNDLE") or os.environ.get("SSL_CERT_FILE")
                       or pip_config("install.cert") or pip_config("global.cert") or None)
        context = ssl.create_default_context(cafile=certificate)
        if os.environ.get("PIP_CLIENT_CERT"):
            context.load_cert_chain(os.environ["PIP_CLIENT_CERT"])
        self.opener = urllib.request.build_opener(ScopedRedirect(), urllib.request.HTTPSHandler(context=context))

    def basic(self, username, password, kind):
        self.authorization = "Basic " + base64.b64encode((username + ":" + (password or "")).encode()).decode()
        self.auth_kind = kind

    def keyring_credentials(self, provider, username):
        services = [self.url, urllib.parse.urlsplit(self.url).netloc]
        if provider == "subprocess":
            if not username:
                raise ValueError("Subprocess keyring requires a username in the package index URL")
            executable = shutil.which("keyring")
            if not executable:
                raise ValueError("Configured keyring executable is not available")
            for service in services:
                result = subprocess.run([executable, "get", service, username], capture_output=True, timeout=30)
                if result.returncode == 0 and result.stdout.strip():
                    return username, result.stdout.decode().rstrip("\r\n")
            return None
        program = ("import keyring,json,sys\n"
                   "username=sys.argv[3] or None\n"
                   "for service in sys.argv[1:3]:\n"
                   "    credential=keyring.get_credential(service,username)\n"
                   "    if credential:\n"
                   "        print(json.dumps([credential.username,credential.password]));break\n"
                   "else: print('null')\n")
        result = subprocess.run([sys.executable, "-I", "-c", program, *services, username or ""], capture_output=True, timeout=30)
        if result.returncode != 0:
            raise ValueError("Configured keyring provider could not retrieve index credentials")
        return json.loads(result.stdout.decode())

    def open(self, url, accept=None):
        if accept and self.cache is not None:
            key = digest([self.snapshot, url, self.authorization])
            path = self.cache / "http" / (key + ".json")
            with cache_lock(path.with_suffix(".lock")):
                if path.is_file():
                    saved = json.loads(path.read_text(encoding="utf-8"))
                    self.metadata_hits += 1
                else:
                    try:
                        with self._open(url, accept) as response:
                            saved = {"status": 200, "contentType": response.headers.get("Content-Type", ""),
                                     "body": base64.b64encode(response.read()).decode("ascii")}
                    except urllib.error.HTTPError as error:
                        if error.code != 404:
                            raise
                        saved = {"status": 404}
                    atomic_json(path, saved)
                if saved["status"] == 404:
                    raise urllib.error.HTTPError(url, 404, "Cached index absence", None, None)
                response = io.BytesIO(base64.b64decode(saved["body"]))
                response.headers = Message()
                response.headers["Content-Type"] = saved["contentType"]
                return response
        return self._open(url, accept)

    def _open(self, url, accept=None):
        validate_transport_url(url)
        headers = {"User-Agent": "ikora-date-constrained-dependencies/2"}
        if accept:
            headers["Accept"] = accept
        if self.authorization and origin(url) == origin(self.url):
            headers["Authorization"] = self.authorization
        try:
            self.network_requests += 1
            return self.opener.open(urllib.request.Request(url, headers=headers), timeout=30)
        except urllib.error.HTTPError as error:
            if error.code in {401, 403}:
                raise ValueError("Package index authentication/permission failed (HTTP %d, %s): configure credentials for %s" %
                                 (error.code, self.auth_kind, urllib.parse.urlsplit(self.url).hostname)) from None
            raise


class SimpleHTML(HTMLParser):
    def __init__(self, base):
        super().__init__()
        self.base, self.files = base, []

    def handle_starttag(self, tag, attrs):
        attrs = dict(attrs)
        if tag != "a" or not attrs.get("href"):
            return
        url = urllib.parse.urljoin(self.base, attrs["href"])
        parsed = urllib.parse.urlsplit(url)
        filename = urllib.parse.unquote(parsed.path.rsplit("/", 1)[-1])
        if not filename.endswith((".whl", ".tar.gz", ".zip")):
            return
        hashes = dict(urllib.parse.parse_qsl(parsed.fragment))
        metadata = attrs.get('data-core-metadata', attrs.get('data-dist-info-metadata')) or ''
        self.files.append({"filename": filename, "url": url.split("#", 1)[0], "hashes": hashes,
                           "core-metadata": dict(urllib.parse.parse_qsl(metadata)),
                           "requires-python": attrs.get("data-requires-python"),
                           "upload-time": attrs.get("data-upload-time"), "yanked": "data-yanked" in attrs,
                           "yankedReason": attrs.get("data-yanked") or ""})


class DatedIndex:
    def __init__(self, url, cutoff, cache=None, snapshot=None):
        self.transport = IndexTransport(url, cache, snapshot)
        self.cache = Path(cache) if cache is not None else None
        self.events = set()
        self.timeline_roots = None
        self.timeline_tags = set()
        self.allow_sources = False
        self.url, self.cutoff = self.transport.url, cutoff
        self.projects, self.artifacts, self.errors, self.downloads = {}, {}, {}, {}
        self.activity = {"projectRequests": {}, "linksServed": {}, "artifactRequests": 0}
        self.inflight = {'metadata': 0, 'artifact': 0}
        self.download_history, self.project_history = [], []
        self.lock = threading.RLock()
        self.activity_lock = threading.RLock()

    def storage_metadata(self, file):
        match = re.fullmatch(r"(.*)/api/pypi/([^/]+)/simple/", urllib.parse.urlsplit(self.url).path)
        if not match or origin(file["url"]) != origin(self.url):
            return
        prefix, repository = match.groups()
        path = urllib.parse.urlsplit(file["url"]).path
        api_prefix = prefix + "/api/pypi/" + repository + "/"
        if path.startswith(api_prefix):
            storage_path = repository + "/" + path[len(api_prefix):]
        elif path.startswith(prefix + "/") and not path.startswith(prefix + "/api/"):
            storage_path = path[len(prefix) + 1:]
        else:
            return
        parsed = urllib.parse.urlsplit(self.url)
        url = urllib.parse.urlunsplit((parsed.scheme, parsed.netloc, prefix + "/api/storage/" + storage_path, "", ""))
        try:
            with self.transport.open(url, "application/json") as response:
                info = json.load(response)
        except ValueError as error:
            raise ValueError("Artifactory file metadata is unavailable: " + str(error)) from None
        except urllib.error.HTTPError as error:
            if error.code == 404:
                return
            raise ValueError("Artifactory file metadata request failed (HTTP %d)" % error.code) from None
        sha = info.get("checksums", {}).get("sha256")
        previous = file.get("hashes", {}).get("sha256")
        if sha and previous and sha.lower() != previous.lower():
            raise ValueError("Artifactory storage checksum disagrees with package index")
        if sha:
            file.setdefault("hashes", {})["sha256"] = sha
        times = [(info[k], "artifactory-" + k) for k in ["created", "lastModified"] if info.get(k)]
        if times:
            value, source = max(times, key=lambda x: stamp(x[0]))
            file["upload-time"], file["timestampSource"] = value, source

    def project(self, name, missing_ok=False):
        name = canonicalize_name(name)
        with self.lock:
            if name not in self.projects:
                url = self.url + urllib.parse.quote(name) + "/"
                try:
                    with self.transport.open(url, "application/vnd.pypi.simple.v1+json, text/html;q=0.5") as response:
                        payload = response.read().decode(response.headers.get_content_charset() or "utf-8")
                    if payload.lstrip().startswith("{"):
                        document = json.loads(payload)
                        files = document.get("files")
                        if not isinstance(files, list):
                            raise ValueError("Index JSON contains no package file list")
                    else:
                        parser = SimpleHTML(url)
                        parser.feed(payload)
                        files = parser.files
                        if not files:
                            raise ValueError("Index returned no package links; check for an SSO login page or unsupported index response")
                except urllib.error.HTTPError as error:
                    if error.code != 404:
                        raise ValueError("Package index request failed (HTTP %d): %s" % (error.code, name)) from None
                    self.projects[name] = {"availableBeforeCutoff": False, "files": [], "notFound": True}
                    files = None
                if files is not None:
                    available, dated, offered, sources = False, False, [], []
                    earliest_after_cutoff = None
                    timestamp_sources = defaultdict(int)
                    project_events = set()
                    rejected = defaultdict(int)
                    for original in files:
                        file = dict(original)
                        file.pop('metadataSha256', None)
                        file["hashes"] = dict(file.get("hashes", {}))
                        filename = file.get("filename", "")
                        is_wheel = filename.endswith(".whl")
                        parsed = None
                        if filename.endswith((".whl", ".tar.gz", ".zip")):
                            try:
                                parsed = parse_wheel_filename(filename) if is_wheel else parse_sdist_filename(filename)
                            except (ValueError, InvalidVersion):
                                rejected["invalidFilename"] += 1
                                continue
                            if canonicalize_name(parsed[0]) != name:
                                rejected["projectNameMismatch"] += 1
                                continue
                        file["url"] = urllib.parse.urljoin(url, file["url"]).split("#", 1)[0]
                        validate_transport_url(file["url"])
                        if not file.get("upload-time") or not file["hashes"].get("sha256"):
                            self.storage_metadata(file)
                        uploaded = file.get("upload-time")
                        if not uploaded:
                            rejected["missingTimestamp"] += 1
                            continue
                        dated = True
                        timestamp_source = file.get("timestampSource", "simple-upload-time")
                        timestamp_sources[timestamp_source] += 1
                        if (self.timeline_roots is None or name in self.timeline_roots or not is_wheel
                                or not parsed[3].isdisjoint(self.timeline_tags)):
                            self.events.add(stamp(uploaded))
                        project_events.add(uploaded)
                        if stamp(uploaded) > self.cutoff:
                            rejected["afterCutoff"] += 1
                            if parsed is not None and (earliest_after_cutoff is None or stamp(uploaded) < stamp(earliest_after_cutoff["uploaded"])):
                                earliest_after_cutoff = {"version": str(parsed[1]), "filename": filename,
                                                         "uploaded": uploaded, "timestampSource": timestamp_source}
                            continue
                        available = True
                        if not filename.endswith((".whl", ".tar.gz", ".zip")):
                            rejected["unsupportedFormat"] += 1
                            continue
                        # Keep prereleases visible to pip, which applies the
                        # requirement's opt-in rules (also for transitive pins).
                        sha = file["hashes"].get("sha256", "")
                        if not re.fullmatch(r"[a-fA-F0-9]{64}", sha):
                            rejected["missingOrInvalidHash"] += 1
                            continue
                        file["hashes"]["sha256"] = sha.lower()
                        metadata = file.get('core-metadata', file.get('dist-info-metadata'))
                        if is_wheel and isinstance(metadata, dict):
                            metadata_hash = metadata.get('sha256', '')
                            if isinstance(metadata_hash, str) and re.fullmatch(r'[a-fA-F0-9]{64}', metadata_hash):
                                file['metadataSha256'] = metadata_hash.lower()
                        file.update(sourceIndex=self.url, timestampSource=file.get("timestampSource", "simple-upload-time"), _client=self)
                        self.artifacts[file["url"]] = file
                        (offered if is_wheel else sources).append(file)
                    if files and not dated:
                        if rejected["projectNameMismatch"]:
                            raise ValueError("Package index returned no distribution filenames matching requested project: " + name)
                        raise ValueError("Index provides no upload timestamps; Artifactory requires readable file metadata: " + name)
                    self.projects[name] = {"availableBeforeCutoff": available, "files": offered, "sourceFiles": sources,
                                           "rejected": dict(rejected), "listed": len(files), "events": sorted(project_events),
                                           "earliestAfterCutoff": earliest_after_cutoff, "timestampSources": dict(timestamp_sources)}
            project = self.projects[name]
            if project.get("notFound") and not missing_ok:
                raise ValueError("Package is not present in the configured index: " + name)
            return dict(project, files=project["files"] + project.get("sourceFiles", [])) if self.allow_sources else project

    def enable_sources(self):
        self.allow_sources = True

    def server(self):
        index = self
        tags = set(sys_tags())

        class Handler(BaseHTTPRequestHandler):
            def log_message(self, *_):
                pass

            def send_payload(self, key, data, content_type):
                with index.activity_lock:
                    index.errors.pop(key, None)
                try:
                    self.send_response(200)
                    self.send_header('Content-Type', content_type)
                    self.send_header('Content-Length', str(len(data)))
                    self.end_headers()
                    self.wfile.write(data)
                except (BrokenPipeError, ConnectionResetError, ConnectionAbortedError):
                    self.close_connection = True

            def do_GET(self):
                kind = 'artifact' if self.path.startswith('/packages/') and not self.path.endswith('.metadata') else 'metadata'
                with index.activity_lock:
                    index.inflight[kind] += 1
                try:
                    self.serve_request()
                finally:
                    with index.activity_lock:
                        index.inflight[kind] -= 1

            def serve_request(self):
                download = re.fullmatch(r"/packages/([a-f0-9]{64})/([^/]+)", self.path)
                if download:
                    file = index.downloads.get(download[1])
                    if file is None:
                        self.send_error(404)
                        return
                    metadata_hash = file.get('metadataSha256') if getattr(index, 'wheel_metadata_enabled', True) else None
                    if download[2] == urllib.parse.quote(file['filename']) + '.metadata' and metadata_hash:
                        try:
                            data = wheel_metadata(file, index.cache)
                        except (OSError, ValueError, zipfile.BadZipFile) as error:
                            index.errors[file['filename'] + '.metadata'] = str(error)
                            self.send_error(502, 'Wheel metadata unavailable or invalid')
                            return
                        self.send_payload(file['filename'] + '.metadata', data, 'application/octet-stream')
                        return
                    if download[2] != urllib.parse.quote(file['filename']):
                        self.send_error(404)
                        return
                    with index.activity_lock:
                        index.activity['artifactRequests'] += 1
                    started = False
                    try:
                        path = store_wheel(index.cache, file) if index.cache is not None else None
                        with index.activity_lock:
                            index.download_history.append(file)
                            if path is not None:
                                index.errors.pop(file['filename'], None)
                        with path.open("rb") if path is not None else file["_client"].transport.open(file["url"]) as response:
                            started = True
                            self.send_response(200)
                            self.send_header("Content-Type", "application/octet-stream")
                            if path is not None:
                                self.send_header("Content-Length", str(path.stat().st_size))
                            elif response.headers.get("Content-Length"):
                                self.send_header("Content-Length", response.headers["Content-Length"])
                            self.end_headers()
                            shutil.copyfileobj(response, self.wfile)
                        with index.activity_lock:
                            index.errors.pop(file['filename'], None)
                    except Exception as error:
                        if started and isinstance(error, (BrokenPipeError, ConnectionResetError, ConnectionAbortedError)) and path is not None:
                            self.close_connection = True
                            return
                        index.errors[file["filename"]] = str(error)
                        if not started:
                            self.send_error(502, "Authenticated artifact download failed")
                        self.close_connection = True
                    return
                match = re.fullmatch(r"/simple/([A-Za-z0-9_.-]+)/", self.path)
                if not match:
                    self.send_error(404)
                    return
                try:
                    with index.activity_lock:
                        name = canonicalize_name(match[1])
                        index.project_history.append(name)
                        requests = index.activity["projectRequests"]
                        requests[name] = requests.get(name, 0) + 1
                    project = index.project(name, missing_ok=True)
                    if project.get("notFound"):
                        with index.activity_lock:
                            index.errors.pop(name, None)
                        self.send_error(404)
                        return
                    files = project["files"]
                    sources = project.get('sourceFiles', [])
                    with index.activity_lock:
                        enabled = getattr(index, 'source_projects', None)
                        if (enabled is not None and name not in enabled and sources
                                and next(compatible_versions(files, SpecifierSet(), tags), None) is None):
                            enabled.add(name)
                        if enabled is None or name not in enabled or index.allow_sources:
                            sources = []
                        window = getattr(index, 'candidate_window', None)
                        if window is not None and name not in index.expanded_candidates:
                            hints = getattr(index, 'candidate_hints', {}).get(name, ())
                            recent_wheels = recent_candidate_files(files, window.get(name), tags, index.candidate_limit, hints)
                            recent_sources = recent_candidate_files(sources, window.get(name), tags, index.candidate_limit, hints)
                            if recent_wheels is not files or recent_sources is not sources:
                                index.window_omissions.add(name)
                            files, sources = recent_wheels, recent_sources
                        files = files + sources
                    links = []
                    for file in files:
                        token = digest([file["sourceIndex"], file["url"], file["hashes"]["sha256"]])
                        index.downloads[token] = file
                        url = "http://127.0.0.1:%d/packages/%s/%s" % (self.server.server_port, token, urllib.parse.quote(file["filename"]))
                        index.artifacts[url] = file
                        attr = ' data-requires-python="' + html.escape(file.get("requires-python") or "", quote=True) + '"'
                        metadata_hash = file.get('metadataSha256') if getattr(index, 'wheel_metadata_enabled', True) else None
                        if metadata_hash:
                            attr += f' data-core-metadata="sha256={metadata_hash}" data-dist-info-metadata="sha256={metadata_hash}"'
                        if is_yanked(file):
                            attr += ' data-yanked="' + html.escape(yanked_reason(file), quote=True) + '"'
                        links.append('<a href="' + url + '#sha256=' + file["hashes"]["sha256"] + '"' + attr + '>' + html.escape(file["filename"]) + '</a>')
                    with index.activity_lock:
                        index.activity["linksServed"][name] = len(links)
                    body = ("<!doctype html><html><body>" + "\n".join(links) + "</body></html>").encode()
                    self.send_payload(name, body, 'text/html; charset=utf-8')
                except Exception as error:
                    index.errors[canonicalize_name(match[1])] = str(error)
                    self.send_error(502, "Dated package index failed")
        server = ThreadingHTTPServer(("127.0.0.1", 0), Handler)
        threading.Thread(target=server.serve_forever, daemon=True).start()
        return server


class CombinedIndex(DatedIndex):
    def __init__(self, urls, cutoff, cache=None, snapshot=None):
        self.members = [DatedIndex(url, cutoff, cache, snapshot) for url in urls]
        self.cache = Path(cache) if cache is not None else None
        self.allow_sources = False
        by_origin = defaultdict(dict)
        for member in self.members:
            if member.transport.authorization:
                by_origin[origin(member.url)][member.transport.authorization] = member.transport.auth_kind
        for member in self.members:
            credentials = by_origin[origin(member.url)]
            if member.transport.authorization is None and len(credentials) == 1:
                authorization, kind = next(iter(credentials.items()))
                member.transport.authorization, member.transport.auth_kind = authorization, "shared_index_" + kind
        self.url, self.cutoff = self.members[0].url, cutoff
        self.projects, self.artifacts, self.errors, self.downloads = {}, {}, {}, {}
        self.activity = {"projectRequests": {}, "linksServed": {}, "artifactRequests": 0}
        self.inflight = {'metadata': 0, 'artifact': 0}
        self.download_history, self.project_history = [], []
        self.lock = threading.RLock()
        self.activity_lock = threading.RLock()

    def project(self, name, missing_ok=False):
        name = canonicalize_name(name)
        with self.lock:
            if name not in self.projects:
                found, available, files, sources = False, False, {}, {}
                for member in self.members:
                    result = member.project(name, missing_ok=True)
                    found |= not result.get("notFound", False)
                    available |= result["availableBeforeCutoff"]
                    for file in result["files"]:
                        key = file["filename"]
                        if key in files and files[key]["hashes"]["sha256"] != file["hashes"]["sha256"]:
                            raise ValueError("Configured indexes disagree on the checksum for " + key + "; select one authoritative index")
                        files.setdefault(key, file)
                    for file in result.get("sourceFiles", []):
                        key = file["filename"]
                        if key in sources and sources[key]["hashes"]["sha256"] != file["hashes"]["sha256"]:
                            raise ValueError("Configured indexes disagree on the checksum for " + key)
                        sources.setdefault(key, file)
                self.projects[name] = {"availableBeforeCutoff": available, "files": list(files.values()),
                                       "sourceFiles": list(sources.values()), "notFound": not found}
            project = self.projects[name]
            if project["notFound"] and not missing_ok:
                raise ValueError("Package is not present in any configured index: " + name)
            return dict(project, files=project["files"] + project.get("sourceFiles", [])) if self.allow_sources else project


class DependencyCommandTimeout(RuntimeError):
    def __init__(self, seconds):
        self.timeout = seconds
        super().__init__('Dependency command exceeded %s seconds; inspect installationLog/sourceBuildLog for progress. '
                         'IKORA_DEPENDENCY_COMMAND_TIMEOUT controls this limit; IKORA_DEPENDENCY_TIMEOUT controls the whole preparation.' % seconds)


def command_timeout():
    value = int(os.environ.get('IKORA_DEPENDENCY_COMMAND_TIMEOUT', '900'))
    if value < 1:
        raise ValueError('Dependency command timeout must be positive')
    return value


def pip_progress(log, start):
    phases = (
        ('looking at multiple versions', 'backtracking'),
        ('getting requirements to build wheel', 'getting_build_requirements'),
        ('installing backend dependencies', 'installing_backend_dependencies'),
        ('installing build dependencies', 'installing_build_dependencies'),
        ('preparing metadata', 'preparing_metadata'),
        ('building wheel', 'building_wheel'),
        ('downloading', 'downloading'),
        ('collecting', 'collecting'),
    )
    last_phase = None
    with Path(log).open('rb') as stream:
        size = stream.seek(0, os.SEEK_END) - start
        stream.seek(start)
        remaining = size
        while remaining > 0:
            raw = stream.readline(remaining)
            if not raw:
                break
            remaining -= len(raw)
            line = raw.decode('utf-8', errors='replace').lower()
            for phrase, phase in phases:
                if phrase in line:
                    last_phase = phase
                    break
    return last_phase, size


def execute(arguments, log, env=None):
    with Path(log).open("ab") as output:
        start = output.seek(0, os.SEEK_END)
        limit = command_timeout()
        try:
            result = subprocess.run(arguments, stdout=output, stderr=subprocess.STDOUT, env=env, timeout=limit)
        except subprocess.TimeoutExpired as error:
            failure = DependencyCommandTimeout(limit)
            failure.pip_progress, failure.output_bytes = pip_progress(log, start)
            raise failure from None
    if result.returncode:
        # A wheel-only attempt and its source retry share a log. Earlier
        # expected errors must never replace the current command's failure.
        with Path(log).open("rb") as output:
            output.seek(start)
            text = output.read().decode("utf-8", errors="replace")
        errors = [line.strip() for line in text.splitlines() if line.lstrip().lower().startswith("error:")]
        exceptions = [line.strip() for line in text.splitlines()
                      if re.match(r"\s*(?:[\w.]*Error|[\w.]*Exception):", line)
                      or re.search(r"(?i)\b(?:fatal error:|error: .*executable not found)", line)]
        context = [line.strip() for line in text.splitlines()
                   if re.search(r"WARNING:|Discarding |Could not fetch URL|ProxyError", line)]
        details = " | ".join(context[-2:] + errors[-4:] + exceptions[-2:]) if errors else " ".join(text.splitlines()[-12:])
        details = re.sub(r"https?://[^\s<>]+", "<package-url>", details)
        failure = RuntimeError("Dependency command failed: " + details[-2000:])
        failure.requirements = tuple(resolver_requirements(text))
        failure.requirement_parents = re.findall(
            r'Could not find a version that satisfies the requirement[^\r\n]*?\(from ([A-Za-z0-9][\w.-]*)\)',
            text, re.IGNORECASE)
        raise failure


def python_in(environment):
    return environment / ("Scripts/python.exe" if os.name == "nt" else "bin/python")


@lru_cache(maxsize=32)
def pip_config(name):
    result = subprocess.run([sys.executable, "-I", "-m", "pip", "config", "get", name],
                            stdout=subprocess.PIPE, stderr=subprocess.DEVNULL, timeout=30)
    return result.stdout.decode().strip() if result.returncode == 0 else ""


def configured_indexes(request, options=()):
    explicit = request.get("index") or os.environ.get("IKORA_DEPENDENCY_INDEX")
    if explicit:
        return [expand_index_url(explicit)]
    config = pip_config

    primary = os.environ.get("PIP_INDEX_URL") or config("install.index-url") or config("global.index-url") or "https://pypi.org/simple/"
    extras = shlex.split(os.environ.get("PIP_EXTRA_INDEX_URL") or config("install.extra-index-url") or config("global.extra-index-url") or "")
    for option in options:
        if option["option"] == "--index-url":
            primary = option["value"]
        else:
            extras.append(option["value"])
    return list(dict.fromkeys(expand_index_url(value) for value in [primary, *extras]))


def configured_index(request):
    return configured_indexes(request)[0]


def verify_environment(environment, completed):
    python = python_in(environment)
    if not python.is_file():
        return False
    probe = "import importlib.metadata as m,json,sys;print(json.dumps({'prefix':sys.prefix,'packages':sorted((d.metadata['Name'].lower(),d.version) for d in m.distributions())}))"
    result = json.loads(subprocess.check_output([str(python), "-I", "-c", probe], timeout=30))
    return result["packages"] == completed["installed"] and Path(result["prefix"]).resolve() == environment.resolve()


def snapshot_boundary(repository, reference):
    command = [os.environ.get("GIT_PYTHON_GIT_EXECUTABLE", "git"), "-C", str(repository), "rev-parse", "--verify", reference + "^{commit}"]
    result = subprocess.run(command, capture_output=True, timeout=30)
    return result.stdout.decode().strip() if result.returncode == 0 else reference


def credential_fingerprint():
    configured = os.environ.get("NETRC")
    paths = [Path(configured)] if configured else [Path.home() / ".netrc", Path.home() / "_netrc"]
    return digest({"netrc": [(str(path), file_hash(path)) for path in paths if path.is_file()],
                   "bearer": os.environ.get("IKORA_ARTIFACTORY_TOKEN"), "host": os.environ.get("IKORA_ARTIFACTORY_HOST"),
                   "keyring": os.environ.get("PIP_KEYRING_PROVIDER") or pip_config("install.keyring-provider") or pip_config("global.keyring-provider")})


def environment_identity(artifacts):
    return digest({"python": str(Path(getattr(sys, "_base_executable", sys.executable)).resolve()), "version": sys.version, "platform": platform.platform(), "bootstrapPip": ensurepip.version(),
                   "artifacts": sorted((canonicalize_name(a["name"]), a["version"], a["filename"], a["sha256"]) for a in artifacts)})


def environment_path(cache, key):
    return Path(cache) / "envs" / key[:32]


def completed_environment(cache, key):
    from ikora_dependencies.cache_lifecycle import claim
    claim(cache,key)
    environment = environment_path(cache, key)
    marker = environment / "complete.json"
    if not marker.is_file():
        return None
    completed = json.loads(marker.read_text(encoding="utf-8"))
    if completed.get("environmentKey") != key:
        raise ValueError("Dependency cache identity collision")
    if not verify_environment(environment, completed):
        raise ValueError("Cached dependency environment was modified; stop workers and remove that environment before rebuilding: " + str(environment))
    from ikora_dependencies.cache_lifecycle import record_environment
    if not (Path(cache)/'env-locks'/(key+'.json')).is_file():
        record_environment(cache,key)
    return completed


def install_environment(cache, key, artifacts, report, download_cache=None, *, request=None):
    from ikora_dependencies.cache_lifecycle import claim,free_space_guard,record_environment
    claim(cache,key)
    free_space_guard(cache, cache=cache)
    download_cache = cache if download_cache is None else download_cache
    environment = environment_path(cache, key)
    record_progress(request or {}, 'wait_for_environment')
    with cache_lock(environment.with_suffix(".lock")):
        completed = completed_environment(cache, key)
        if completed is not None:
            return completed, False
        if environment.exists():
            if environment.is_symlink() or not environment.resolve().is_relative_to(Path(cache) / "envs"):
                raise ValueError("Dependency cache path is outside the owned cache")
            shutil.rmtree(environment)
        report["stage"] = "create_environment"
        record_progress(request or {}, report["stage"])
        # Relocatable POSIX interpreters locate their standard library through
        # the original executable. Copying it can leave the build-time prefix
        # (for example /install) as the only search path, breaking ensurepip.
        venv.EnvBuilder(with_pip=True, symlinks=os.name != "nt").create(environment)
        python = str(python_in(environment))
        report["stage"] = "install_environment"
        log = Path(cache) / "logs" / (key + ".install.log")
        log.parent.mkdir(parents=True, exist_ok=True)
        report["installationLog"] = str(log)
        record_progress(request or {}, report["stage"], installationLog=str(log))
        entries = []
        for artifact in artifacts:
            file = cached_wheel(download_cache, artifact)
            if file is None:
                raise ValueError("Verified cached wheel is missing: " + artifact["filename"])
            entries.append(canonicalize_name(artifact["name"]) + " @ " + file.as_uri() + " --hash=sha256:" + artifact["sha256"])
        locked = environment / "requirements.lock.txt"
        locked.write_text("\n".join(entries) + "\n", encoding="utf-8")
        env = {k: v for k, v in os.environ.items() if not k.upper().startswith("PIP_") and k != "PYTHONPATH"}
        env.update(PIP_CONFIG_FILE=os.devnull, PIP_DISABLE_PIP_VERSION_CHECK="1", PIP_NO_INPUT="1", PYTHONNOUSERSITE="1")
        if entries:
            execute([sys.executable, "-I", "-m", "pip", "--python", python, "install", "--no-index", "--no-deps", "--require-hashes", "--only-binary=:all:",
                     "--report", str(environment / "install.json"), "-r", str(locked)], log, env)
        report["stage"] = "verify_installation"
        record_progress(request or {}, report["stage"], installationLog=str(log))
        execute([sys.executable, "-I", "-m", "pip", "--python", python, "check"], log, env)
        probe = "import importlib.metadata as m,json,site;print(json.dumps({'installed':sorted((d.metadata['Name'].lower(),d.version) for d in m.distributions()),'dependencyPaths':site.getsitepackages()}))"
        details = json.loads(subprocess.check_output([python, "-I", "-c", probe], env=env, timeout=30))
        completed = {"environmentKey": key, "installed": details["installed"], "artifacts": artifacts, "dependencyPaths": details["dependencyPaths"]}
        atomic_json(environment / "complete.json", completed)
        record_environment(cache,key)
        return completed, True


def apply_plan(cache, plan, completed, report, installed=False, resolved=False):
    for field in ('inventoryConstraints','inventoryApproximations','historicalApproximationUsed','constraints','inferredModules','effectiveRequirements','sourceProjects','candidateSearch','candidateHints'):
        if field in plan:
            report[field]=plan[field]
    report.update(status="prepared" if installed else "cache_hit", environmentKey=plan["environmentKey"],
                  environment=str(environment_path(cache, plan["environmentKey"])), installed=completed["installed"],
                  artifacts=plan["artifacts"], dependencyPaths=completed["dependencyPaths"], indexes=plan["indexes"],
                  index=plan["indexes"][0]["url"], excluded=plan["excluded"], stage="complete",
                  installationPerformed=installed, resolutionPerformed=resolved,
                  resolutionWindow={"start": plan["start"], "end": plan["end"]})
    if plan.get("sourceBuilds"):
        report["sourceBuilds"] = plan["sourceBuilds"]
        report["buildTooling"] = plan["buildTooling"]
        report["metadataBuildEnvironments"] = plan.get("metadataBuildEnvironments", [])
        report["sourceBuildPolicy"] = "PEP 517 isolated builds; declared and dynamic build dependencies use the commit-date filtered index"


def interval_contains(plan, cutoff):
    return (plan["start"] is None or stamp(plan["start"]) <= cutoff) and (plan["end"] is None or cutoff < stamp(plan["end"]))


def resolver_requirements(error):
    """Extract named requirements from pip's candidate and conflict diagnostics."""
    if hasattr(error, 'requirements'):
        yield from error.requirements
        return
    # Conflict headings can mix file locations with named requirements. Read
    # the names first so pip's detailed causes can supply the final diagnostic.
    for summary in re.findall(r"Cannot install ([^\r\n]+?) because", str(error), re.I):
        for entry in re.split(r"\s+and\s+|,\s+(?=[A-Za-z-])", summary):
            try:
                yield Requirement(entry.strip())
            except ValueError:
                continue
    comparison = r"[=<>!~]+[ \t]*[^\s|;,]+"
    separator = r"(?:[ \t]*,[ \t]*|[ \t]+and[ \t]+)"
    pattern = (r"(?:Could not find a version that satisfies the requirement|No matching distribution found for|Cannot install|"
               r"The user requested(?: \(constraint\))?|depends on)\s+"
               rf"([A-Za-z0-9][\w.\-]*(?:\[[^\]]+\])?(?:[ \t]*{comparison}(?:{separator}{comparison})*)?)")
    for match in re.finditer(pattern, str(error), re.I):
        try:
            yield Requirement(re.sub(r"[ \t]+and[ \t]+", ",", match[1], flags=re.I))
        except ValueError:
            continue


def active_bounds(requirements):
    declared = defaultdict(SpecifierSet)
    for value, _ in requirements:
        req = Requirement(value)
        if not req.marker or req.marker.evaluate():
            declared[canonicalize_name(req.name)] &= req.specifier
    return declared


def required_source_projects(index, requirements):
    """Offer sources up front only where no dated wheel satisfies the active bounds."""
    tags = set(sys_tags())
    result = set()
    for name, specifier in active_bounds(requirements).items():
        project = index.project(name, missing_ok=True)
        wheels = compatible_versions(project.get('files', []), specifier, tags)
        sources = compatible_versions(project.get('sourceFiles', []), specifier, tags)
        if next(wheels, None) is None and next(sources, None) is not None:
            result.add(name)
    return result


def resolution_conflict(error):
    return bool(re.search(r"ResolutionImpossible|conflicting dependencies", str(error), re.I))


def resolution_too_deep(error):
    return bool(re.search(r'\bresolution(?:-too-deep|toodeep(?:error)?)\b', str(error), re.I))


def retain_conflict_candidates(index, requirements, targeted, bounds, tags, source_projects):
    """Keep pip's alternative bounds as hints when they add a hidden candidate."""
    added = False
    for name in targeted:
        known = index.candidate_hints.get(name, set())
        cited = {str(req.specifier) for req in requirements
                 if canonicalize_name(req.name) == name and req.specifier} - known
        if not cited:
            continue
        project = index.projects[name]
        file_groups = [project['files']]
        if name in source_projects:
            file_groups.append(project.get('sourceFiles', []))
        bound, limit = bounds.get(name), index.candidate_limit
        if any(len(recent_candidate_files(files, bound, tags, limit, known | cited))
               > len(recent_candidate_files(files, bound, tags, limit, known)) for files in file_groups):
            index.candidate_hints[name] = known | cited
            added = True
    return added


def source_retry_projects(index, error, requirements=(), *, allow_alternatives=False):
    """Use pip's transitive bounds when looking for dated source-only candidates."""
    if isinstance(error, DependencyCommandTimeout) or index.errors:
        return set()
    candidates = defaultdict(list)
    for req in resolver_requirements(error):
        candidates[canonicalize_name(req.name)].append(req.specifier)
    if allow_alternatives:
        for parent in getattr(error, 'requirement_parents', ()):
            candidates[canonicalize_name(parent)].append(SpecifierSet())
    declared = active_bounds(requirements)
    names = set(candidates)
    if resolution_conflict(error):
        names.update(index.projects)
    tags = set(sys_tags())
    result = set()
    for name in names:
        project = index.projects.get(name, {})
        bounds = candidates[name] or [SpecifierSet()]
        # Pip can cite different rejected versions of a parent. Each of those
        # transitive bounds is an alternative, not another global constraint.
        if allow_alternatives and candidates[name] and name in declared:
            bounds = [*bounds, SpecifierSet()]
        for candidate in bounds:
            specifier = declared[name] & candidate
            sources = compatible_versions(project.get('sourceFiles', []), specifier, tags)
            wheels = compatible_versions(project.get('files', []), specifier, tags)
            if allow_alternatives and candidates[name]:
                needed = bool(set(sources) - set(wheels))
            else:
                needed = next(sources, None) is not None and next(wheels, None) is None
            if needed:
                result.add(name)
                break
    return result



def is_yanked(file):
    value = file.get('yanked', False)
    return isinstance(value, str) or bool(value)


def yanked_reason(file):
    value = file.get('yanked')
    return value if isinstance(value, str) else str(file.get('yankedReason') or '')


def permits_yanked(specifiers):
    """Mirror pip's exact-pin exception for metadata ranking; pip resolves the graph."""
    return any(spec.operator in ('==', '===') and not spec.version.endswith('.*')
               for group in specifiers for spec in group)


def compatible_project_artifacts(project, requirement):
    versions = compatible_versions(project.get('files', []) + project.get('sourceFiles', []),
                                   requirement.specifier, set(sys_tags()))
    return next(versions, None) is not None


def compatible_versions(files, specifier, tags):
    for file in files:
        if is_yanked(file) and not permits_yanked([specifier]):
            continue
        parser = parse_wheel_filename if file['filename'].endswith('.whl') else parse_sdist_filename
        try:
            parsed = parser(file['filename'])
            if parsed[1] not in specifier or (file.get('requires-python') and
                    platform.python_version() not in SpecifierSet(file['requires-python'])):
                continue
        except ValueError:
            continue
        if len(parsed) < 4 or tags.intersection(parsed[3]):
            yield parsed[1]


def resolution_diagnostic(index, error, *, metadata_only=False):
    """Explain a failed attempt without exposing index URLs or credentials."""
    matches = list(resolver_requirements(error))
    req = matches[-1] if matches else None
    if req is None and len(index.activity["projectRequests"]) == 1:
        req = Requirement(next(iter(index.activity["projectRequests"])))
    counts = defaultdict(int, dict.fromkeys(["listed", "eligibleWheels", "eligibleSources", "compatibleOffered", "compatibleSourcesNotOffered",
                                           "versionMismatch", "pythonMismatch", "wheelTagMismatch", "invalidRequiresPython"], 0))
    rejected = defaultdict(int)
    python_rejections = set()
    wheel_rejections = set()
    earliest_after_cutoff = None
    timestamp_sources = defaultdict(int)
    compatible_tags = set(sys_tags())
    members = index.members if isinstance(index, CombinedIndex) else [index]
    if req:
        for member in members:
            project = member.projects.get(canonicalize_name(req.name), {})
            after = project.get("earliestAfterCutoff")
            if after and (earliest_after_cutoff is None or stamp(after["uploaded"]) < stamp(earliest_after_cutoff["uploaded"])):
                earliest_after_cutoff = after
            for source, count in project.get("timestampSources", {}).items():
                timestamp_sources[source] += count
            counts["listed"] += project.get("listed", 0)
            for key, value in project.get("rejected", {}).items():
                rejected[key] += value
            for file in project.get("files", []) + project.get("sourceFiles", []):
                is_wheel = file["filename"].endswith(".whl")
                parsed = (parse_wheel_filename if is_wheel else parse_sdist_filename)(file["filename"])
                counts["eligibleWheels" if is_wheel else "eligibleSources"] += 1
                if parsed[1] not in req.specifier:
                    counts["versionMismatch"] += 1
                    continue
                try:
                    compatible = not file.get("requires-python") or platform.python_version() in SpecifierSet(file["requires-python"])
                except ValueError:
                    counts["invalidRequiresPython"] += 1
                    continue
                if not compatible:
                    counts["pythonMismatch"] += 1
                    python_rejections.add((str(parsed[1]), str(file["requires-python"])))
                elif is_wheel and parsed[3].isdisjoint(compatible_tags):
                    counts["wheelTagMismatch"] += 1
                    wheel_rejections.add((str(parsed[1]), file["filename"], tuple(sorted(str(tag) for tag in parsed[3]))))
                elif not is_wheel and not (index.allow_sources or canonicalize_name(req.name) in getattr(index, "source_projects", ())):
                    if not is_yanked(file) or permits_yanked([req.specifier]):
                        counts["compatibleSourcesNotOffered"] += 1
                else:
                    counts["compatibleOffered"] += 1
    requests = index.activity["projectRequests"]
    project_requests = requests.get(canonicalize_name(req.name), 0) if req else sum(requests.values())
    reason = "compatible_candidates_available" if metadata_only else "pip_rejected_candidates"
    if isinstance(error, DependencyCommandTimeout):
        reason = 'command_timeout'
    elif index.errors:
        reason = "upstream_index_or_download_error"
    elif resolution_too_deep(error):
        reason = 'resolution_too_deep'
    elif not metadata_only and re.search(r'ReadTimeout|ConnectTimeout|timed out|Max retries exceeded', str(error), re.I):
        reason = "network_timeout"
    elif "proxyerror" in str(error).lower():
        reason = "proxy_connection_failed"
    elif req and not project_requests and not metadata_only:
        reason = "local_index_not_reached"
    elif req and not counts["eligibleWheels"] and not counts["eligibleSources"]:
        reason = "no_eligible_artifacts"
    elif req and not counts["compatibleOffered"]:
        reason = "no_compatible_candidates"
    with index.activity_lock:
        inflight = dict(index.inflight)
    return {"reason": reason, "timeoutSeconds": error.timeout if isinstance(error, DependencyCommandTimeout) else None,
            "pipReportedConflict": resolution_conflict(error),
            "pipProgress": getattr(error, 'pip_progress', None), "commandOutputBytes": getattr(error, 'output_bytes', None),
            "package": canonicalize_name(req.name) if req else None,
            "specifier": str(req.specifier) if req else None, "pythonVersion": platform.python_version(),
            "sourcesEnabled": index.allow_sources or bool(getattr(index, "source_projects", ())), "candidateCounts": dict(counts), "filteredOut": dict(rejected),
            "incompatiblePythonVersions": [{"version": version, "requiresPython": specifier}
                                           for version, specifier in sorted(python_rejections, key=lambda item: Version(item[0]))[:20]],
            "incompatibleWheels": [{"version": version, "filename": filename, "tags": list(tags)}
                                   for version, filename, tags in sorted(wheel_rejections, key=lambda item: (Version(item[0]), item[1]))[:20]],
            "earliestAfterCutoff": earliest_after_cutoff, "timestampSources": dict(timestamp_sources),
            "localProjectRequests": project_requests, "totalProjectRequests": sum(requests.values()),
            "linksServed": index.activity["linksServed"].get(canonicalize_name(req.name)) if req else None,
            "artifactRequests": index.activity["artifactRequests"], "inFlightRequests": inflight,
            "upstreamErrors": len(index.errors)}


def bypass_loopback_proxy(env):
    # Pip must reach our local filtered index directly even on corporate hosts
    # whose HTTP(S)_PROXY applies to every address. Keep existing exclusions
    # and upstream proxy settings; change only the child process environment.
    excluded = [host.strip() for key in ("NO_PROXY", "no_proxy")
                for host in env.get(key, "").split(",") if host.strip()]
    value = ",".join(dict.fromkeys([*excluded, "127.0.0.1", "localhost", "::1"]))
    env.update(NO_PROXY=value, no_proxy=value)


def source_builder_python(report):
    # Pip is the controller, not a universal backend. Each source declares its
    # own backend and build requirements; pip installs these in isolation.
    report["buildTooling"] = {"key": digest([str(Path(getattr(sys, "_base_executable", sys.executable)).resolve()), sys.version, platform.platform(), report["resolverPipVersion"], POLICY]),
                              "controllerPip": report["resolverPipVersion"], "artifacts": [], "buildIsolation": True}
    return sys.executable


def build_downloads(index, start):
    artifacts = {}
    for file in index.download_history[start:]:
        artifact = {"filename": file["filename"], "sha256": file["hashes"]["sha256"], "uploaded": file["upload-time"],
                    "index": file["sourceIndex"], "timestampSource": file["timestampSource"]}
        artifacts[(artifact["filename"], artifact["sha256"])] = artifact
    return [artifacts[key] for key in sorted(artifacts)]


def build_environments(temporary, index):
    """Read retained pip build environments without importing their packages."""
    downloaded = defaultdict(list)
    for artifact in build_downloads(index, 0):
        parser = parse_wheel_filename if artifact['filename'].endswith('.whl') else parse_sdist_filename
        identity = parser(artifact['filename'])[:2]
        downloaded[identity].append(artifact)
    result = []
    for environment in sorted(Path(temporary).glob("pip-build-env-*")):
        installed = []
        sites = set(environment.glob("*/Lib/site-packages")) | set(environment.glob("*/lib/python*/site-packages"))
        metadata_files = sorted(metadata for site in sites for metadata in site.glob("*.dist-info/METADATA"))
        for metadata in metadata_files:
            if (metadata.parent / "direct_url.json").exists():
                raise ValueError("Direct URL/local/VCS build dependencies are unsupported by the index-date policy")
            data = BytesParser().parsebytes(metadata.read_bytes())
            name, version = canonicalize_name(data["Name"]), data["Version"]
            matches = downloaded.get((name, Version(version)))
            if not matches:
                raise ValueError("Isolated build dependency has no verified index provenance: " + name + "==" + version)
            installed.append({"name": name, "version": version, "artifacts": matches})
        result.append({"installed": installed})
    return result


def build_interval(index, names):
    members = index.members if isinstance(index, CombinedIndex) else [index]
    events = {stamp(event) for member in members for name in set(names)
              for event in member.projects.get(name, {}).get("events", [])}
    before, after = [e for e in events if e <= index.cutoff], [e for e in events if e > index.cutoff]
    return {"start": max(before).isoformat() if before else None, "end": min(after).isoformat() if after else None}


def build_source_wheel(cache, file, name, version, builder, report, index, proxy, *, request=None):
    identity = [file["hashes"]["sha256"], file["filename"], canonicalize_name(name), version,
                  str(Path(getattr(sys, "_base_executable", sys.executable)).resolve()), sys.version, platform.platform(), report["buildTooling"]["key"],
                  report["indexSnapshot"], report["buildIndexScope"], POLICY]
    window = getattr(index, 'candidate_window', None)
    if window is not None:
        identity.append(['recent_candidates', index.candidate_limit, sorted(index.expanded_candidates),
                         sorted((name, str(bound)) for name, bound in window.items())])
        if index.candidate_hints:
            identity.append(sorted((name, sorted(hints)) for name, hints in index.candidate_hints.items()))
    key = digest(identity)
    marker = Path(cache) / "source-builds" / (key + ".json")
    record_progress(request or {}, 'wait_for_source_build')
    with cache_lock(marker.with_suffix(".lock")):
        if marker.is_file():
            saved = json.loads(marker.read_text(encoding="utf-8"))
            for artifact in saved:
                interval = artifact["buildValidityWindow"]
                if interval_contains(interval, index.cutoff) and cached_wheel(cache, artifact):
                    events = index.members[0].events if isinstance(index, CombinedIndex) else index.events
                    events.update(stamp(value) for value in interval.values() if value)
                    return artifact
        else:
            saved = []
        archive = store_wheel(cache, file)
        work = Path(tempfile.mkdtemp(prefix="build-", dir=cache))
        from ikora_dependencies.cache_lifecycle import mark_owned
        mark_owned(work)
        log = Path(cache) / "logs" / (key + ".build.log")
        log.parent.mkdir(parents=True, exist_ok=True)
        try:
            temporary = work / "tmp"
            temporary.mkdir()
            downloads_start, projects_start = len(index.download_history), len(index.project_history)
            env = {k: v for k, v in os.environ.items() if not k.upper().startswith("PIP_") and k != "PYTHONPATH"}
            env.update(PIP_CONFIG_FILE=os.devnull, PIP_INDEX_URL=proxy, PIP_EXTRA_INDEX_URL="",
                       PIP_CACHE_DIR=str(work / 'pip-cache'), PIP_PREFER_BINARY="1",
                       PIP_DEFAULT_TIMEOUT="300", PIP_RETRIES="2",
                       PIP_NO_INPUT="1", PIP_DISABLE_PIP_VERSION_CHECK="1", PYTHONNOUSERSITE="1",
                       TMP=str(temporary), TEMP=str(temporary), TMPDIR=str(temporary),
                       SOURCE_DATE_EPOCH=str(int(stamp(file["upload-time"]).timestamp())))
            bypass_loopback_proxy(env)
            report["stage"] = "build_source_wheel"
            report["sourceBuildLog"] = str(log)
            record_progress(request or {}, report["stage"], sourceBuildLog=str(log))
            execute([builder, "-I", "-m", "pip", "wheel", "--use-pep517", "--no-deps", "--no-clean", "--no-cache-dir", "--index-url", proxy,
                     "--wheel-dir", str(work), str(archive)], log, env)
            wheels = list(work.glob("*.whl"))
            if len(wheels) != 1:
                raise ValueError("Source build did not produce exactly one wheel")
            built = wheels[0]
            parsed = parse_wheel_filename(built.name)
            if parsed[0] != canonicalize_name(name) or parsed[1] != Version(version):
                raise ValueError("Built wheel name/version disagrees with the dated source")
            source = {"filename": file["filename"], "sha256": file["hashes"]["sha256"], "uploaded": file["upload-time"],
                      "index": file["sourceIndex"], "timestampSource": file["timestampSource"]}
            artifact = {"name": name, "version": version, "filename": built.name, "sha256": file_hash(built),
                        "uploaded": file["upload-time"], "index": file["sourceIndex"], "timestampSource": file["timestampSource"],
                        "sourceArtifact": source, "sourceBuildKey": key,
                        "buildEnvironments": build_environments(temporary, index),
                        "buildDependencyDownloads": build_downloads(index, downloads_start),
                        "buildValidityWindow": build_interval(index, index.project_history[projects_start:])}
            destination = wheel_path(cache, artifact)
            with cache_lock(destination.parent.with_suffix(".lock")):
                destination.parent.mkdir(parents=True, exist_ok=True)
                identity = destination.parent / "sha256.json"
                if identity.is_file() and json.loads(identity.read_text(encoding="utf-8")) != artifact["sha256"]:
                    raise ValueError("Built wheel cache identity collision")
                temporary = destination.with_suffix(".whl.partial")
                shutil.copyfile(built, temporary)
                os.replace(temporary, destination)
                atomic_json(identity, artifact["sha256"])
            saved = [old for old in saved if not interval_contains(old["buildValidityWindow"], index.cutoff)]
            atomic_json(marker, saved + [artifact])
            report["sourceBuildPerformed"] = True
            return artifact
        finally:
            if log.is_file():
                log.write_text(re.sub(r"https?://[^\s<>]+", "<package-url>", log.read_text(encoding="utf-8", errors="replace")), encoding="utf-8")
            if work.is_symlink() or not work.resolve().is_relative_to(Path(cache)):
                raise ValueError("Build work directory is outside its owned cache")
            shutil.rmtree(work)


def wheel_exports_module(path, module):
    """Inspect importable wheel paths without importing package code."""
    wanted = module.replace('.', '/')
    with zipfile.ZipFile(path) as archive:
        for name in archive.namelist():
            parts = PurePosixPath(name).parts
            if len(parts) > 2 and parts[0].endswith('.data') and parts[1] in ('purelib', 'platlib'):
                parts = parts[2:]
            location = '/'.join(parts)
            if (location == wanted + '.py' or location == wanted + '/__init__.py'
                    or location.startswith(wanted + '/') and location.endswith(('.py', '.so', '.pyd'))
                    or location.startswith(wanted + '.') and location.endswith(('.so', '.pyd'))):
                return True
    return False


def module_owner(module, artifacts, cache):
    parts=module.split('.')
    for length in range(max(1,len(parts)-1),0,-1):
        owners=set()
        for artifact in artifacts:
            path=cached_wheel(cache,artifact)
            if path is not None and wheel_exports_module(path,'.'.join(parts[:length])):
                owners.add(canonicalize_name(artifact['name']))
        if owners: return sorted(owners)
    return []


def recover_submodule_constraints(index, cache, inferred, roots, constraints, report):
    recovered = []
    for entry in inferred:
        if '.' not in entry['module'] or 'distribution' not in entry:
            continue
        name = entry['distribution']
        restrictions = [Requirement(value) for value, _ in roots + constraints
                        if canonicalize_name(Requirement(value).name) == canonicalize_name(name)]
        active=[req for req in restrictions if not req.marker or req.marker.evaluate()]
        combined=Requirement(name+','.join(str(req.specifier) for req in active if req.specifier))
        allow_prereleases=any(req.specifier.prereleases for req in active)
        files = index.project(name)['files']
        wheels = [file for file in files if file['filename'].endswith('.whl')
                  and compatible_project_artifacts({'files': [file]}, combined)
                  and (not parse_wheel_filename(file['filename'])[1].is_prerelease or allow_prereleases)
                  and all((req.marker is not None and not req.marker.evaluate())
                          or req.specifier.contains(parse_wheel_filename(file['filename'])[1], prereleases=True)
                          for req in restrictions)]
        wheels.sort(key=lambda file: (parse_wheel_filename(file['filename'])[1],file['filename']), reverse=True)
        attempts=[]
        for file in wheels:
            version=str(parse_wheel_filename(file['filename'])[1])
            found=wheel_exports_module(store_wheel(cache,file),entry['module'])
            attempts.append(dict(version=version,filename=file['filename'],exportsModule=found))
            if found:
                recovered.append((name+'=='+version,[]))
                entry.update(selectedVersion=version, recoveryPolicy='newest_dated_compatible_wheel_exporting_module',
                             inspectedWheels=attempts)
                break
        else:
            entry.update(status='no_compatible_wheel_exports_module',inspectedWheels=attempts)
            report['resolutionFailure']=dict(reason='no_compatible_candidates',package=name,module=entry['module'])
            raise RuntimeError('No dated compatible wheel exports requested submodule while respecting declarations; resolution reason: no_compatible_candidates')
    return recovered


def verify_inferred_modules(cache, artifacts, inferred):
    """Require wheel-file evidence before accepting a module/distribution guess."""
    for entry in inferred:
        if 'distribution' not in entry:
            continue
        matches = [a for a in artifacts if canonicalize_name(a['name']) == canonicalize_name(entry['distribution'])]
        found = False
        for artifact in matches:
            path = cached_wheel(cache, artifact)
            if path is None:
                raise ValueError('Inferred dependency has no verified cached wheel')
            found |= wheel_exports_module(path,entry['module'])
        if not found:
            entry['status'] = 'distribution_does_not_export_module'
            raise ValueError('Candidate distribution does not export requested module: ' + entry['module'])
        entry['status'] = 'verified_wheel_contents'


def prepare_fixed(request, report):
    report["resolverSha256"] = hashlib.sha256(Path(__file__).read_bytes()).hexdigest()
    record_progress(request, 'read_requirements')
    report["stage"] = "validate_snapshot"
    repository, snapshot = Path(request["repository"]).resolve(), Path(request["snapshot"]).resolve()
    commit = git(repository, "rev-parse", "--verify", request["commit"] + "^{commit}").decode().strip()
    if git(snapshot, "rev-parse", "HEAD").decode().strip() != commit:
        raise ValueError("Snapshot does not match the requested commit")
    cutoff_text = git(repository, "show", "-s", "--format=%cI", commit).decode().strip()
    cutoff = stamp(cutoff_text)
    cache = Path(request["cache"]).resolve()
    cache.mkdir(parents=True, exist_ok=True)
    report["stage"] = "read_requirements"
    index_options = []
    roots, constraints, sources, inventory, inferred_roots = requirement_inputs(request, index_options)
    import robot
    if Version(robot.__version__) < Version('7.5.1'):
        raise ValueError('Measurement tooling requires Robot Framework 7.5.1 or newer')
    report.update(schema=1, policy=POLICY, resolutionDiagnosticsVersion=2, commandTimeoutSeconds=command_timeout(), commit=commit, cutoffUtc=cutoff.isoformat(),
                  artifactSelectionPolicy='dated_wheels_with_targeted_source_fallback',
                  source="commit_requirements" if sources else "history_inventory", requirementsSources=sources,
                  basePython=sys.version, analysisRobotVersion=robot.__version__,
                  toolingExceptions=["venv/ensurepip installer", "configured modern Robot Libdoc adapter"],
                  limitations=["Fixed configured Python/platform; not an inferred historical interpreter", "Hashed artifacts with pip prerelease opt-in; isolated build dependencies must satisfy the commit cutoff", "Native compilers/SDKs and compatible historical Python are external prerequisites", "Historical Robot is recorded; metadata uses the modern analysis adapter"])
    if inventory is not None:
        report['source'] = ('commit_requirements_with_inventory' if sources and inferred_roots else
                            'commit_requirements' if sources else
                            'provided_inventory' if request.get('requirementsInventory') else 'history_inventory')
        report["inventory"] = inventory
    report['supplementalRequirements'] = sorted(inferred_roots)
    report['declarationPrecedence'] = 'commit_over_inventory'
    inferred = []
    for module in sorted(set(request.get('missingModules', []))):
        if not re.fullmatch(r'[A-Za-z_][A-Za-z0-9_]*(?:\.[A-Za-z_][A-Za-z0-9_]*)*', module):
            raise ValueError('Invalid missing-module identifier')
        owners=module_owner(module,request.get('existingArtifacts',[]),cache)
        candidates = owners or request.get('moduleDistributions', {}).get(module) or [module.split('.')[0]]
        candidates = sorted(set(candidates))
        if len(candidates) != 1:
            inferred.append(dict(module=module, status='ambiguous_distribution', candidates=candidates))
            continue
        requirement = Requirement(candidates[0])
        if requirement.url or requirement.extras or requirement.specifier or requirement.marker:
            raise ValueError('Inferred distribution must be a plain package name')
        inferred.append(dict(module=module, distribution=requirement.name, status='pending_verification',
                             historicalApproximation=True,
                             mappingEvidence=('verified_existing_wheel_contents' if owners else 'installed_distribution_module_metadata' if module in request.get('moduleDistributions', {})
                                              else 'same_name_candidate')))
        if canonicalize_name(requirement.name) not in {canonicalize_name(Requirement(value).name) for value, _ in roots}:
            roots.append((requirement.name, []))
    report['inferredModules'] = inferred
    report["requirements"] = [r[0] for r in roots]
    report["constraints"] = [r[0] for r in constraints]
    # Every configured index passes through the same authentication/date filter.
    report["stage"] = "query_index"
    index_urls = configured_indexes(request, index_options)
    snapshot = snapshot_boundary(repository, request["reference"])
    report["indexSnapshot"] = snapshot
    report.update(resolverPipVersion=pip.__version__, toolingEnvironmentCreated=False,
                  sourceBuildPerformed=False, buildToolingNetworkRequests=0)
    if request.get("_selectionChild"):
        report['selectionController'] = True
    report["buildIndexScope"] = digest([index_urls, credential_fingerprint()])
    family = digest({"policy": POLICY, "roots": sorted((value, sorted(hashes)) for value, hashes in roots),
                     "constraints": sorted((value, sorted(hashes)) for value, hashes in constraints),
                     "inferredInventory": not bool(sources), "python": sys.executable, "version": sys.version,
                     "supplementalRequirements": sorted(inferred_roots),
                     "platform": platform.platform(), "resolverPip": report['resolverPipVersion'], "indexes": digest(index_urls),
                     "credentials": credential_fingerprint(), "snapshot": snapshot,
                     "inferredModules": inferred,
                     "inventoryDeclarations": inventory.get('declarations',[]) if inventory else [],
                     "resolutionPlanPolicy": RESOLUTION_PLAN_POLICY})
    plans_file = cache / "plans" / (family + ".json")
    report.update(planFamily=family, networkRequests=0, metadataCacheHits=0)
    # Only identical cutoffs queue behind one another; other dates share the
    # immutable artifacts and publish their plans under a short family lock.
    timeout = int(os.environ.get("IKORA_DEPENDENCY_LOCK_TIMEOUT",
                                 str(int(request.get("preparationTimeoutSeconds", 4200)) + 300)))
    def read_plans():
        return json.loads(plans_file.read_text(encoding="utf-8")) if plans_file.is_file() else []
    report["stage"] = "wait_for_resolution_plan"
    record_progress(request, report["stage"])
    with cache_lock(plans_file.with_name(family + "." + digest(cutoff.isoformat()) + ".lock"), timeout=timeout):
        with cache_lock(plans_file.with_suffix(".lock"), timeout=timeout):
            plans = read_plans()
        for plan in plans:
            if not interval_contains(plan, cutoff):
                continue
            report["stage"] = "reuse_environment"
            completed = completed_environment(cache, plan["environmentKey"])
            if completed is not None:
                verify_inferred_modules(cache, plan['artifacts'], inferred)
                apply_plan(cache, plan, completed, report)
                return
            if all(cached_wheel(cache, artifact) for artifact in plan["artifacts"]):
                verify_inferred_modules(cache, plan['artifacts'], inferred)
                started = time.monotonic()
                try:
                    completed, installed = install_environment(cache, plan["environmentKey"], plan["artifacts"], report, request=request)
                finally:
                    report['environmentInstallSeconds'] = round(time.monotonic() - started, 2)
                apply_plan(cache, plan, completed, report, installed=installed)
                return
        report["stage"] = "query_index"
        record_progress(request, report["stage"])
        index = DatedIndex(index_urls[0], cutoff, cache, snapshot) if len(index_urls) == 1 else CombinedIndex(index_urls, cutoff, cache, snapshot)
        index.wheel_metadata_enabled = Version(report['resolverPipVersion']) >= METADATA_SAFE_PIP
        report['wheelMetadataEnabled'] = index.wheel_metadata_enabled
        members = index.members if isinstance(index, CombinedIndex) else [index]
        timeline_roots = {canonicalize_name(Requirement(value).name) for value, _ in roots + constraints}
        timeline_roots.update(canonicalize_name(Requirement(entry['requirement']).name)
                              for entry in (inventory or {}).get('declarations', []))
        timeline_tags = set(sys_tags())
        for member in members:
            member.timeline_roots = timeline_roots
            member.timeline_tags = timeline_tags
        report["index"] = index.url
        report["indexes"] = [{"url": member.url, "authentication": member.transport.auth_kind} for member in members]
        pins, approximations=inventory_constraints(inventory,index)
        if sources and pins: report['source']='commit_requirements_with_inventory'
        report['inventoryApproximations']=approximations
        constraints.extend(recover_submodule_constraints(index,cache,inferred,roots,constraints + pins,report))
        base_constraints = constraints
        pinned_names = {canonicalize_name(Requirement(value).name) for value, _ in pins}
        eligible, excluded = [], []
        for value, hashes in roots:
            req = Requirement(value)
            if req.marker and not req.marker.evaluate():
                continue
            info = index.project(req.name)
            discovered = {canonicalize_name(e['distribution']) for e in inferred if 'distribution' in e}
            enforced = canonicalize_name(req.name) in pinned_names
            if not enforced and canonicalize_name(req.name) in inferred_roots and canonicalize_name(req.name) not in discovered and not info["availableBeforeCutoff"]:
                excluded.append({"name": req.name, "reason": "no_recorded_artifact_before_cutoff"})
            elif not enforced and canonicalize_name(req.name) in inferred_roots and canonicalize_name(req.name) not in discovered and not compatible_project_artifacts(info, req):
                excluded.append({'name': req.name, 'reason': 'no_compatible_artifact_before_cutoff'})
            else:
                eligible.append((value, hashes))
        base_eligible = eligible
        report["excluded"] = excluded
        work = Path(tempfile.mkdtemp(prefix="resolve-", dir=cache))
        from ikora_dependencies.cache_lifecycle import mark_owned
        mark_owned(work)
        server = None
        log = cache / "logs" / (family[:24] + "." + digest(cutoff.isoformat())[:12] + ".resolve.log")
        log.parent.mkdir(parents=True, exist_ok=True)
        try:
            def write_inputs():
                by_name = defaultdict(list)
                for value, hashes in pins:
                    by_name[canonicalize_name(Requirement(value).name)].append((value, hashes))
                effective = []
                for value, hashes in base_eligible:
                    req = Requirement(value)
                    supplements = by_name.get(canonicalize_name(req.name), [])
                    for pin, pin_hashes in supplements:
                        req.specifier &= Requirement(pin).specifier
                        hashes = sorted(set(hashes + pin_hashes))
                    effective.append((str(req) if supplements else value, hashes))
                emitted = {canonicalize_name(Requirement(value).name) for value, _ in effective}
                limits = base_constraints + [pin for name, items in by_name.items() if name not in emitted for pin in items]
                for label, values in [("requirements", effective), ("constraints", limits)]:
                    text = "\n".join(value + "".join(" --hash=sha256:" + sha for sha in hashes) for value, hashes in values)
                    (work / (label + ".txt")).write_text(text + "\n", encoding="utf-8")
                report['inventoryConstraints'] = [value for value, _ in pins]
                report['historicalApproximationUsed'] = bool(approximations)
                report['constraints'] = [value for value, _ in limits]
                report['effectiveRequirements'] = [value for value, _ in effective]
                return effective, limits

            eligible, constraints = write_inputs()
            if eligible:
                report["stage"] = "resolve_and_install"
                report["installationLog"] = str(log)
                server = index.server()
                env = {k: v for k, v in os.environ.items() if not k.upper().startswith("PIP_") and k != "PYTHONPATH"}
                env.update(PIP_CONFIG_FILE=os.devnull, PIP_DISABLE_PIP_VERSION_CHECK="1", PIP_NO_INPUT="1", PYTHONNOUSERSITE="1",
                           PIP_DEFAULT_TIMEOUT="300", PIP_RETRIES="2")
                metadata_temporary = work / "metadata-tmp"
                metadata_temporary.mkdir()
                env.update(TMP=str(metadata_temporary), TEMP=str(metadata_temporary), TMPDIR=str(metadata_temporary))
                proxy = "http://127.0.0.1:%d/simple/" % server.server_port
                env.update(PIP_INDEX_URL=proxy, PIP_EXTRA_INDEX_URL="")
                bypass_loopback_proxy(env)
                report["resolverLoopbackProxyBypass"] = True
                def resolve(executable, source=False, *, narrowed=False):
                    started = time.monotonic()
                    attempt = len(report.get('resolutionAttempts', [])) + 1
                    record_progress(request, report['stage'], installationLog=str(log),
                                    sourceProjectCount=len(source_projects), attempt=attempt)
                    with index.activity_lock:
                        index.activity = {"projectRequests": {}, "linksServed": {}, "artifactRequests": 0}
                    with log.open('a', encoding='utf-8') as output:
                        output.write(f'\n--- pip resolution attempt {attempt} ({"source" if source else "wheels"}) ---\n')
                    try:
                        # The top-level dry-run still bypasses pip's wheel cache. Its
                        # isolated build subprocesses can share cached build tools
                        # within this attempt, with one cutoff and one source scope.
                        pip_env = dict(env, PIP_CACHE_DIR=str(work / f'pip-cache-{attempt}'), PIP_PREFER_BINARY='1')
                        execute([executable, "-I", "-u", "-m", "pip", "install", "--dry-run", "--ignore-installed", "--no-cache-dir",
                                 *( ["--use-pep517", "--no-clean", "--prefer-binary"] if source else ["--only-binary=:all:"] ),
                                 "--index-url", proxy, "--report", str(work / "resolution.json"),
                                 "-r", str(work / "requirements.txt"), "-c", str(work / "constraints.txt")], log, pip_env)
                    except RuntimeError as error:
                        diagnostic = resolution_diagnostic(index, error)
                        diagnostic['elapsedSeconds'] = round(time.monotonic() - started, 2)
                        diagnostic['sourceProjectCount'] = len(source_projects)
                        diagnostic['recentCandidateWindow'] = narrowed
                        diagnostic['narrowedProjectCount'] = len(index.window_omissions)
                        if diagnostic["package"]:
                            for label, values in [("requirementSpecifiers", eligible), ("constraintSpecifiers", constraints)]:
                                diagnostic[label] = [str(Requirement(value).specifier) for value, _ in values
                                                     if canonicalize_name(Requirement(value).name) == diagnostic["package"]]
                        report.setdefault("resolutionAttempts", []).append(diagnostic)
                        raise
                    finally:
                        report['resolutionSeconds'] = round(report.get('resolutionSeconds', 0) + time.monotonic() - started, 2)
                builder = None
                bounds = eligible + constraints
                source_projects = required_source_projects(index, bounds)
                index.candidate_hints = {}
                hint_retries = 0
                discoveries = 0
                search_recent = True
                depth_recovery = False
                index.expanded_candidates = set()
                while True:
                    report['stage'] = 'prepare_resolver_tools'
                    record_progress(request, report['stage'])
                    if source_projects:
                        if builder is None:
                            builder = source_builder_python(report)
                        report["stage"] = "resolve_source_dependencies"
                        index.source_projects = source_projects
                        executable = builder
                    else:
                        executable = sys.executable
                        report['stage'] = 'resolve_and_install'
                    narrowed = search_recent and (bool(source_projects) or depth_recovery)
                    bounds_by_name = active_bounds(bounds)
                    index.candidate_window = bounds_by_name if narrowed else None
                    index.candidate_limit = 2 if depth_recovery else CANDIDATE_WINDOW
                    index.window_omissions = set()
                    try:
                        resolve(executable, source=bool(source_projects), narrowed=narrowed)
                        if not index.window_omissions:
                            index.candidate_window = None
                        report['candidateSearch'] = ('depth_recovery' if narrowed and depth_recovery else
                                                     'recent_with_expansions' if narrowed and index.expanded_candidates else
                                                     'recent_with_hints' if narrowed and index.candidate_hints else
                                                     'recent' if index.window_omissions else 'full')
                        break
                    except RuntimeError as error:
                        if resolution_too_deep(error) and not index.errors and not depth_recovery:
                            if any(recent_candidate_files(files, bounds_by_name.get(name), timeline_tags, limit=2) is not files
                                   for name, project in index.projects.items()
                                   for field in ('files', 'sourceFiles') if field == 'files' or name in source_projects
                                   if (files := project.get(field))):
                                depth_recovery = search_recent = True
                                index.expanded_candidates.clear()
                                continue
                        additional = source_retry_projects(index, error, bounds) - source_projects
                        requirements = list(resolver_requirements(error))
                        conflict = resolution_conflict(error) and not index.errors
                        if not additional and narrowed and index.window_omissions and not index.errors and (
                                conflict or requirements or resolution_too_deep(error)):
                            # Reopen only the specific projects pip cites first. Keep an
                            # unrestricted fallback for conflicts with incomplete details.
                            named = {canonicalize_name(req.name) for req in requirements}
                            targeted = named & index.window_omissions
                            if hint_retries < 2 and retain_conflict_candidates(
                                    index, requirements, targeted, bounds_by_name, timeline_tags, source_projects):
                                hint_retries += 1
                                continue
                            if targeted and len(index.expanded_candidates | targeted) <= 4:
                                index.expanded_candidates.update(targeted)
                            else:
                                search_recent = False
                            continue
                        relaxed = []
                        if not additional and conflict:
                            # Pip can report one conflict at a time. Each retry below
                            # removes at least one supplemental pin.
                            conflicts = {canonicalize_name(req.name) for req in requirements}
                            relaxed = [(value, hashes) for value, hashes in pins
                                       if not hashes and canonicalize_name(Requirement(value).name) in conflicts]
                        if not additional and not relaxed and (conflict or getattr(error, 'requirement_parents', ())):
                            # A compatible wheel can still carry incompatible dependencies.
                            # Inspect source releases of the projects named by pip in that case.
                            additional = source_retry_projects(index, error, bounds, allow_alternatives=True) - source_projects
                        if additional:
                            if discoveries >= 16:
                                raise RuntimeError(f"{error}; source discovery limit reached with pending projects: "
                                                   + ", ".join(sorted(additional))) from error
                            source_projects |= additional
                            discoveries += 1
                            continue
                        if not relaxed:
                            raise
                        pins = [pin for pin in pins if pin not in relaxed]
                        approximations.extend(dict(requirement=value, reason='conflicting_inventory_pin_relaxed',
                                                   historicalApproximation=True) for value, _ in relaxed)
                        eligible, constraints = write_inputs()
                        bounds = eligible + constraints
                        source_projects |= required_source_projects(index, bounds)
                    finally:
                        if source_projects:
                            with index.activity_lock:
                                report['sourceProjects'] = sorted(source_projects)
                if source_projects:
                    report["metadataBuildEnvironments"] = build_environments(metadata_temporary, index)
            resolution = json.loads((work / "resolution.json").read_text(encoding="utf-8")) if eligible else {"install": []}
            artifacts = []
            for item in resolution["install"]:
                url = item["download_info"]["url"].split("#", 1)[0]
                file = index.artifacts.get(url)
                actual = item["download_info"].get("archive_info", {}).get("hashes", {}).get("sha256")
                if file is None or actual != file["hashes"]["sha256"] or stamp(file["upload-time"]) > cutoff:
                    raise ValueError("Selected artifact failed date/hash verification")
                artifact = {"name": item["metadata"]["name"], "version": item["metadata"]["version"],
                            "filename": file["filename"], "sha256": actual, "uploaded": file["upload-time"],
                            "index": file["sourceIndex"], "timestampSource": file["timestampSource"]}
                if file["filename"].endswith(".whl"):
                    path = cached_wheel(cache, artifact) or store_wheel(cache, file)
                    metadata_hash = file.get('metadataSha256') if index.wheel_metadata_enabled else None
                    if metadata_hash and hashlib.sha256(read_wheel_metadata(path)).hexdigest() != metadata_hash:
                        raise ValueError('Selected wheel disagrees with the verified core metadata')
                else:
                    started = time.monotonic()
                    try:
                        artifact = build_source_wheel(cache, file, item["metadata"]["name"], item["metadata"]["version"], builder, report, index, proxy, request=request)
                    finally:
                        report['sourceBuildSeconds'] = round(report.get('sourceBuildSeconds', 0) + time.monotonic() - started, 2)
                if is_yanked(file):
                    artifact['yanked'] = True
                    artifact['yankedReason'] = re.sub(r'https?://[^\s<>]+', '<package-url>', yanked_reason(file))
                if Version(artifact['version']).is_prerelease:
                    artifact['prerelease'] = True
                artifacts.append(artifact)
            events = {event for member in members for event in member.events}
            before = [event for event in events if event <= cutoff]
            after = [event for event in events if event > cutoff]
            key = environment_identity(artifacts)
            plan = {"environmentKey": key, "artifacts": artifacts, "indexes": report["indexes"], "excluded": excluded,
                    "start": max(before).isoformat() if before else None, "end": min(after).isoformat() if after else None}
            plan.update({field:report[field] for field in ('inventoryConstraints','inventoryApproximations','historicalApproximationUsed','constraints','inferredModules','effectiveRequirements')})
            for field in ('sourceProjects', 'candidateSearch'):
                if field in report:
                    plan[field] = report[field]
            if eligible and index.candidate_hints:
                used_hints = {}
                for artifact in artifacts:
                    name = canonicalize_name(artifact['name'])
                    hints = sorted(hint for hint in index.candidate_hints.get(name, ())
                                   if Version(artifact['version']) in SpecifierSet(hint))
                    if hints:
                        used_hints[name] = hints
                if used_hints:
                    plan['candidateHints'] = report['candidateHints'] = used_hints
            source_builds = [a for a in artifacts if a.get("sourceArtifact")]
            if source_builds:
                plan.update(sourceBuilds=source_builds, buildTooling=report["buildTooling"],
                            metadataBuildEnvironments=report.get("metadataBuildEnvironments", []))
            verify_inferred_modules(cache, artifacts, inferred)
            with cache_lock(plans_file.with_suffix(".lock"), timeout=timeout):
                plans = [existing for existing in read_plans() if not interval_contains(existing, cutoff)]
                plans.append(plan)
                atomic_json(plans_file, plans)
            started = time.monotonic()
            try:
                completed, installed = install_environment(cache, key, artifacts, report, request=request)
            finally:
                report['environmentInstallSeconds'] = round(time.monotonic() - started, 2)
            apply_plan(cache, plan, completed, report, installed=installed, resolved=True)
        except RuntimeError as error:
            if report["stage"] in {"resolve_and_install", "resolve_source_dependencies"} and report.get("resolutionAttempts"):
                report["resolutionFailure"] = report["resolutionAttempts"][-1]
                raise RuntimeError(str(error) + "; resolution reason: " + report["resolutionFailure"]["reason"]) from None
            raise
        finally:
            if server:
                server.shutdown()
                server.server_close()
            report["networkRequests"] = sum(member.transport.network_requests for member in members) + report["buildToolingNetworkRequests"]
            report["metadataCacheHits"] = sum(member.transport.metadata_hits for member in members)
            if index.errors:
                report["indexErrors"] = index.errors
            if log.is_file():
                text = log.read_text(encoding="utf-8", errors="replace")
                log.write_text(re.sub(r"https?://[^\s<>]+", "<package-url>", text), encoding="utf-8")
            if work.is_symlink() or not work.resolve().is_relative_to(cache):
                raise ValueError("Resolution work directory is outside the owned cache")
            shutil.rmtree(work)


def prepare(request, report):
    from ikora_dependencies.cache_lifecycle import claim
    record_progress(request, 'validate_snapshot')
    claim(request['cache'],None)  # Protect the snapshot before discovery or archive work starts.
    if 'preparationTimeoutSeconds' in request:
        os.environ['IKORA_DEPENDENCY_TIMEOUT'] = str(request['preparationTimeoutSeconds'])
    if 'commandTimeoutSeconds' in request:
        os.environ['IKORA_DEPENDENCY_COMMAND_TIMEOUT'] = str(request['commandTimeoutSeconds'])
    if request.get("_selectionChild"):
        return prepare_fixed(request, report)
    report["stage"] = "validate_snapshot"
    repository, snapshot = Path(request["repository"]).resolve(), Path(request["snapshot"]).resolve()
    commit = git(repository, "rev-parse", "--verify", request["commit"] + "^{commit}").decode().strip()
    if git(snapshot, "rev-parse", "HEAD").decode().strip() != commit:
        raise ValueError("Snapshot does not match the requested commit")
    if request.get('_pipOnlyRecovery'):
        selector_spec = importlib.util.spec_from_file_location('ikora_recovery_selection', Path(__file__).with_name('interpreter_selection.py'))
        selector = importlib.util.module_from_spec(selector_spec)
        selector_spec.loader.exec_module(selector)
        selector.prepare_auto(request, report, SimpleNamespace(**globals()))
        report['archivePreparation'] = 'reused_current_snapshot'
        return
    archive_spec = importlib.util.spec_from_file_location("ikora_archive_manifests", Path(__file__).with_name("archive_manifests.py"))
    archives = importlib.util.module_from_spec(archive_spec)
    archive_spec.loader.exec_module(archives)
    cache = Path(request["cache"]).resolve()
    cache.mkdir(parents=True, exist_ok=True)
    record_progress(request, 'prepare_archives')
    started = time.monotonic()
    try:
        archive_report = archives.prepare_archives(request, report, SimpleNamespace(**globals()))
    finally:
        report['archivePreparationSeconds'] = round(time.monotonic() - started, 2)
    installer_plan = archive_report.pop('_installerPlan', None)
    spec = importlib.util.spec_from_file_location("ikora_interpreter_selection", Path(__file__).with_name("interpreter_selection.py"))
    selector = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(selector)
    try:
        selector.prepare_auto(request, report, SimpleNamespace(**globals()))
        if installer_plan:
            record_progress(request, 'run_repository_installer')
            installer_spec = importlib.util.spec_from_file_location('ikora_library_installer', Path(__file__).with_name('library_installer.py'))
            installer = importlib.util.module_from_spec(installer_spec)
            installer_spec.loader.exec_module(installer)
            installer.install(installer_plan, request, report, archive_report, SimpleNamespace(**globals()), archives)
    finally:
        report["archiveDependencies"] = archive_report
        report["networkRequests"] = report.get("networkRequests", 0) + archive_report["networkRequests"]
        if report.get("status") in ("prepared", "cache_hit"):
            installer_spec = importlib.util.spec_from_file_location('ikora_library_installer_paths', Path(__file__).with_name('library_installer.py'))
            installer_paths = importlib.util.module_from_spec(installer_spec)
            installer_spec.loader.exec_module(installer_paths)
            archive_report['dependencyPaths'] = installer_paths.dependency_search_paths(snapshot, archive_report)
            report["dependencyPaths"] = list(dict.fromkeys(report["dependencyPaths"] + archive_report["dependencyPaths"]))


def main():
    request_path, output = map(Path, sys.argv[1:3])
    report = {}
    try:
        prepare(json.loads(request_path.read_text(encoding="utf-8")), report)
    except Exception as error:
        # Raw pip output/URLs may contain repository credentials. Keep failures
        # concise; pip diagnostics live in the separately sanitized local log.
        report.update(status="failed", errorType=type(error).__name__, error=re.sub(r"https?://[^\s<>]+", "<package-url>", str(error)))
        if isinstance(error, subprocess.CalledProcessError) and error.output:
            output_text = error.output.decode("utf-8", errors="replace") if isinstance(error.output, bytes) else str(error.output)
            report["details"] = re.sub(r"https?://[^\s<>]+", "<package-url>", output_text[-12000:])
    atomic_json(output, report)
    raise SystemExit(1 if report["status"] == "failed" else 0)


if __name__ == "__main__":
    main()
