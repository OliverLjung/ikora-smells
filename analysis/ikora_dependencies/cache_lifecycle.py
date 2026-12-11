"""Bounded reproducible environment and expanded-library caches.

Never deletes wheels, archives, guards, or unmarked temporary directories.
Restart all workers when upgrading from a version without leases.
"""
from contextlib import contextmanager
import ctypes
import errno
import gzip
import json
import logging
import math
import os
from pathlib import Path
import re
import shutil
import socket
import sys
import tempfile
import time
import uuid
from .analysis_checkpoints import atomic_json

HOST=socket.gethostname()
DERIVED_CACHES = ('archive-trees', 'installer-outputs', 'library-directories')


def cache_root():
    return Path(os.environ.get('IKORA_DEPENDENCY_CACHE',str(Path.home()/'.ikora/environments/v1'))).expanduser().resolve()


def process_token(pid):
    """None means proven dead, unknown means retain conservatively."""
    if os.name=='nt':
        kernel=ctypes.WinDLL('kernel32',use_last_error=True)
        kernel.OpenProcess.restype=ctypes.c_void_p
        handle=kernel.OpenProcess(0x1000,False,int(pid))
        if not handle: return None if ctypes.get_last_error()==87 else 'unknown'
        try:
            code=ctypes.c_ulong()
            if not kernel.GetExitCodeProcess(ctypes.c_void_p(handle),ctypes.byref(code)): return 'unknown'
            if code.value!=259: return None
            values=[ctypes.c_ulonglong() for _ in range(4)]
            if not kernel.GetProcessTimes(ctypes.c_void_p(handle),*[ctypes.byref(v) for v in values]): return 'unknown'
            return str(values[0].value)
        finally: kernel.CloseHandle(ctypes.c_void_p(handle))
    try:
        text=Path('/proc/'+str(pid)+'/stat').read_text()
        return text[text.rfind(')')+2:].split()[19]
    except FileNotFoundError: return None
    except OSError: return 'unknown'


def owner(): return dict(pid=os.getpid(),host=HOST,token=process_token(os.getpid()))


def live(value):
    if value.get('host')!=HOST: return True
    current=process_token(value.get('pid',-1))
    return current is not None and (current=='unknown' or value.get('token') in (None,'unknown',current))


def _read(path):
    try: return json.loads(Path(path).read_text(encoding='utf-8'))
    except (OSError,ValueError): return None



def valid_lease(value):
    return (isinstance(value,dict) and value.get('schema')==1 and isinstance(value.get('keys'),list)
            and isinstance(value.get('holders'),list) and bool(value['holders'])
            and all(isinstance(h,dict) and isinstance(h.get('pid'),int) and h['pid']>0 and isinstance(h.get('host'),str)
                    for h in value['holders']))

def lease_live(value):
    return not valid_lease(value) or any(live(holder) for holder in value['holders'])



@contextmanager
def cache_lock(path, timeout=1200):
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


def _lock(cache):
    return cache_lock(Path(cache)/'lifecycle.lock')


@contextmanager
def analysis_lease(cache=None):
    cache=Path(cache or cache_root()).resolve(); path=cache/'leases'/(uuid.uuid4().hex+'.json')
    previous=os.environ.get('IKORA_CACHE_LEASE')
    with _lock(cache): atomic_json(path,dict(schema=1,holders=[owner()],keys=[]))
    os.environ['IKORA_CACHE_LEASE']=str(path)
    try: yield cache
    finally:
        if previous is None: os.environ.pop('IKORA_CACHE_LEASE',None)
        else: os.environ['IKORA_CACHE_LEASE']=previous
        with _lock(cache):
            value=_read(path)
            if value:
                value['holders']=[h for h in value['holders'] if h!=owner()]
                if value['holders'] and lease_live(value): atomic_json(path,value)
                else: path.unlink(missing_ok=True)
        try: maintain(cache)
        except OSError: logging.exception('Cache maintenance incomplete; durable analysis results retained')


_implicit={}
def claim(cache,key):
    """Claim before reading/creating an env; inherited leases protect helper subprocesses."""
    cache=Path(cache).resolve()
    configured=os.environ.get('IKORA_CACHE_LEASE')
    path=Path(configured) if configured else _implicit.get(str(cache))
    if path is None:
        path=cache/'leases'/(uuid.uuid4().hex+'.json'); _implicit[str(cache)]=path
    if path.parent.resolve()!=cache/'leases' or path.is_symlink():
        raise ValueError('Cache lease must be inside the selected cache')
    with _lock(cache):
        value=_read(path)
        if value is not None and not valid_lease(value): raise ValueError('Malformed cache lease; refusing to replace it')
        if value is None: value=dict(schema=1,holders=[],keys=[])
        if owner() not in value['holders']: value['holders'].append(owner())
        if key is not None and key not in value['keys']: value['keys'].append(key)
        atomic_json(path,value)
        if key is None or '/' in key: return
        marker=cache/'env-locks'/(key+'.json')
        state=_read(marker)
        if state:
            state['lastUsed']=time.time(); atomic_json(marker,state)


class InsufficientDiskSpace(OSError):
    """Pause scheduling while retaining completed results."""


def backing_host_path():
    configured = os.environ.get('IKORA_WSL_HOST_DISK_PATH')
    if configured:
        return Path(configured).expanduser()
    if sys.platform.startswith('linux') and 'microsoft' in os.uname().release.lower():
        host = Path('/mnt/c')
        if host.is_mount():
            return host
    return None


def free_space_guard(path=None, *, cache=None):
    path = Path(path or cache_root())
    path.mkdir(parents=True, exist_ok=True)
    configured = os.environ.get('IKORA_MIN_FREE_GB')
    threshold = float(configured if configured is not None else '2') * 1024**3
    if not math.isfinite(threshold) or threshold < 0:
        raise ValueError('IKORA_MIN_FREE_GB must be nonnegative')
    volumes = [(path, threshold)]
    host = backing_host_path()
    if host is not None:
        host_reserve = threshold if configured is not None else max(20 * 1024**3, environment_cache_limit() + threshold)
        volumes.append((host, host_reserve))
    for volume, reserve in volumes:
        free = shutil.disk_usage(volume).free
        if free < reserve:
            reclaim = Path(cache or cache_root()).resolve()
            if reclaim.is_dir() and volume.stat().st_dev == reclaim.stat().st_dev:
                maintain(reclaim, reserve=reserve)
                free = shutil.disk_usage(volume).free
                detail = 'Unused cache entries on this volume were considered for eviction.'
            else:
                detail = f'The dependency cache at {reclaim} cannot reclaim space directly on this volume.'
            if free < reserve:
                raise InsufficientDiskSpace(
                    f'Insufficient free space for analysis on {volume} ({free / 1024**3:.1f} GiB free, '
                    f'{reserve / 1024**3:.1f} GiB required). {detail} Free space or adjust IKORA_MIN_FREE_GB.')



def record_environment(cache,key,legacy=False):
    cache=Path(cache).resolve(); environment=cache/'envs'/key[:32]
    if environment.is_symlink() or environment.resolve().parent!=cache/'envs': raise ValueError('Unsafe environment path')
    complete=_read(environment/'complete.json')
    if not complete or complete.get('environmentKey')!=key: return
    size=sum(p.stat().st_size for p in environment.rglob('*') if p.is_file() and not p.is_symlink())
    state=dict(schema=1,environmentKey=key,complete=complete,
               requirementsLock=(environment/'requirements.lock.txt').read_text(encoding='utf-8'),
               bytes=size,lastUsed=(environment/'complete.json').stat().st_mtime if legacy else time.time())
    with _lock(cache): atomic_json(cache/'env-locks'/(key+'.json'),state)



def environment_cache_limit():
    """Soft budget for venvs and reconstructable expanded libraries."""
    name='IKORA_DEPENDENCY_CACHE_MAX_SIZE'
    if name in os.environ:
        from decimal import Decimal
        value=os.environ[name]
        match=re.fullmatch(r'\s*(\d+(?:\.\d*)?|\.\d+)\s*(B|[KMGTPE]i?B)?\s*',value,re.IGNORECASE)
        if not match or (match.group(2) is None and '.' in match.group(1)):
            raise ValueError(name+' must be a nonnegative byte count or a size such as 8GiB or 500MB')
        unit=(match.group(2) or 'B').upper()
        exponent=0 if unit=='B' else 'KMGTPE'.index(unit[0])+1
        return int(Decimal(match.group(1))*((1024 if 'I' in unit else 1000)**exponent))
    cap=float(os.environ.get('IKORA_ENV_CACHE_MAX_GB','8'))*1024**3
    if not math.isfinite(cap) or cap<0: raise ValueError('IKORA_ENV_CACHE_MAX_GB must be nonnegative')
    return int(cap)

def claim_derived(cache, folder):
    """Protect an expansion until the caller finishes using it outside its build lock."""
    if folder.resolve() != folder.absolute():
        raise ValueError('Unsafe expanded-library cache path')
    claim(cache, f'{folder.parent.name}/{folder.name}')


def _derived_size(folder, *, index):
    marker = folder / '.ikora-cache-size.json'
    saved = _read(marker) if not marker.is_symlink() else None
    if isinstance(saved, dict) and isinstance(saved.get('bytes'), int) and saved['bytes'] >= 0:
        return saved['bytes']
    size = sum(path.stat().st_size for path in (folder / 'files').rglob('*')
               if path.is_file() and not path.is_symlink())
    if index and not marker.is_symlink():
        try:
            atomic_json(marker, {'bytes': size})
        except OSError:
            logging.debug('Could not index an expanded-library cache entry', exc_info=True)
    return size


def touch_derived(folder):
    """Record size once and refresh the LRU timestamp while holding the entry lock."""
    if not (folder / 'files').is_symlink():
        _derived_size(folder, index=True)
    marker = folder / 'complete.json'
    if not marker.is_symlink():
        os.utime(marker, None)


def _derived_entries(cache, active, reserve):
    for kind in DERIVED_CACHES:
        root = cache / kind
        if root.resolve() != root or not root.is_dir():
            continue
        for folder in root.iterdir():
            if not re.fullmatch('[0-9a-f]{64}', folder.name) or folder.resolve() != folder:
                continue
            marker = folder / 'complete.json'
            files = folder / 'files'
            if marker.is_symlink() or not marker.is_file() or files.is_symlink() or not files.is_dir():
                continue
            key = f'{kind}/{folder.name}'
            if (folder / '.ikora-cache-size.json').is_file() or key in active:
                size = _derived_size(folder, index=False)
            else:
                try:
                    with cache_lock(folder.with_suffix('.lock'), timeout=0):
                        size = _derived_size(folder, index=not reserve)
                except TimeoutError:
                    continue
            yield (marker.stat().st_mtime, key, folder, size)


def _sweep_abandoned(cache):
    # Ownership and the associated lease are checked under the lifecycle lock.
    for folder in (list((cache/'checkouts').glob('*')) + list((cache/'archive-trees').glob('unpack-*')) +
                   [p for p in cache.glob('*') if p.name.startswith(('prepare-','select-','resolve-','build-','installer-'))]):
        if folder.is_symlink() or folder.resolve().parent not in (cache, cache/'checkouts', cache/'archive-trees'):
            continue
        owner_marker = folder / '.ikora-owner.json'
        if owner_marker.is_symlink():
            continue
        marker = _read(owner_marker)
        if not isinstance(marker, dict) or marker.get('schema') != 1:
            continue
        creator = marker.get('owner')
        if not isinstance(creator, dict) or not isinstance(creator.get('pid'), int) or creator['pid'] <= 0 or live(creator):
            continue
        lease = _read(marker['lease']) if marker.get('lease') else None
        if lease is not None and lease_live(lease):
            continue
        shutil.rmtree(folder)


def maintain(cache=None, *, reserve=0):
    """Evict unused environments and expanded libraries in least-recently-used order."""
    cache=Path(cache or cache_root()).resolve()
    cap=environment_cache_limit()
    with _lock(cache):
        active=set()
        for path in (cache/'leases').glob('*.json'):
            value=_read(path)
            if not valid_lease(value): return # malformed lease: do not risk deleting an active env
            if lease_live(value): active.update(value.get('keys',[]))
            else: path.unlink(missing_ok=True)
        _sweep_abandoned(cache)
        states=[]
        for marker in (cache/'env-locks').glob('*.json'):
            state=_read(marker)
            if not state: continue
            key=state.get('environmentKey','')
            if not re.fullmatch('[0-9a-f]{64}',key): continue
            folder=cache/'envs'/key[:32]
            if folder.is_symlink() or not folder.exists() or folder.resolve().parent!=cache/'envs': continue
            states.append((state.get('lastUsed',0),key,folder,state.get('bytes',0)))
        states.extend(_derived_entries(cache, active, reserve))
        total=sum(row[3] for row in states)
        for _,key,folder,size in sorted(states):
            if total<=cap and (not reserve or shutil.disk_usage(cache).free >= reserve): break
            if key in active: continue
            try:
                with cache_lock(folder.with_suffix('.lock'),timeout=0):
                    complete=_read(folder/'complete.json')
                    if not isinstance(complete, dict) or ('/' not in key and complete.get('environmentKey') != key):
                        continue
                    shutil.rmtree(folder); total-=size
            except TimeoutError: continue
    # Preserve logs; take a fresh lease snapshot while holding the lifecycle lock.
    with _lock(cache):
        leases=[_read(p) for p in (cache/'leases').glob('*.json')]
        if any(value is None or lease_live(value) for value in leases): return
        for directory in ('logs','installer-logs'):
            for path in (cache/directory).glob('*.log'):
                if path.is_symlink() or time.time()-path.stat().st_mtime<7*86400: continue
                destination=path.with_suffix(path.suffix+'.gz')
                temporary=destination.with_name(destination.name+'.tmp-'+uuid.uuid4().hex)
                try:
                    with path.open('rb') as source,gzip.open(temporary,'wb') as output: shutil.copyfileobj(source,output)
                    os.replace(temporary,destination); path.unlink()
                finally: temporary.unlink(missing_ok=True)



@contextmanager
def owned_checkout(cache=None):
    cache=Path(cache or cache_root()).resolve(); root=cache/'checkouts'; root.mkdir(parents=True,exist_ok=True)
    folder=Path(tempfile.mkdtemp(prefix=str(os.getpid())+'-',dir=root))
    atomic_json(folder/'.ikora-owner.json',dict(schema=1,owner=owner(),lease=os.environ.get('IKORA_CACHE_LEASE')))
    try: yield folder
    finally:
        if folder.resolve().parent!=root or folder.is_symlink(): raise ValueError('Unsafe checkout cleanup')
        shutil.rmtree(folder)


def mark_owned(folder):
    folder=Path(folder)
    atomic_json(folder/'.ikora-owner.json',dict(schema=1,owner=owner(),lease=os.environ.get('IKORA_CACHE_LEASE')))
    return folder


@contextmanager
def owned_temporary(*,prefix,dir):
    with tempfile.TemporaryDirectory(prefix=prefix,dir=dir) as folder:
        mark_owned(folder)
        yield folder


def index_legacy(cache):
    """Explicit offline migration: stop all workers, including old unleased versions."""
    cache=Path(cache).resolve()
    with _lock(cache):
        leases=[_read(path) for path in (cache/'leases').glob('*.json')]
        if any(value is None or lease_live(value) for value in leases):
            raise RuntimeError('Stop all analysis workers before indexing legacy environments')
    for folder in (cache/'envs').glob('*'):
        if folder.is_symlink() or folder.resolve().parent!=cache/'envs' or not re.fullmatch('[0-9a-f]{32}',folder.name): continue
        complete=_read(folder/'complete.json')
        key=complete.get('environmentKey','') if complete else ''
        if not re.fullmatch('[0-9a-f]{64}',key) or key[:32]!=folder.name: continue
        with cache_lock(folder.with_suffix('.lock'),timeout=0):
            if not (cache/'env-locks'/(key+'.json')).exists(): record_environment(cache,key,legacy=True)
        maintain(cache)
        print('Indexed environment '+folder.name,flush=True)


if __name__=='__main__':
    import argparse
    parser=argparse.ArgumentParser(description='Maintain Ikora-owned venvs and expanded-library caches. Keeps original wheels, archives and exact environment locks.')
    parser.add_argument('--cache',type=Path,default=cache_root())
    parser.add_argument('--index-existing-offline',action='store_true',help='After stopping ALL workers: index existing venvs for the 8 GiB soft LRU limit (IKORA_DEPENDENCY_CACHE_MAX_SIZE overrides it)')
    args=parser.parse_args()
    if args.index_existing_offline: index_legacy(args.cache)
    maintain(args.cache)
