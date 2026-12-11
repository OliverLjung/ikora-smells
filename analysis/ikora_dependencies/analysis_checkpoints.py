"""Durable commit results. Logs are evidence of activity, never completion markers."""
import hashlib
import json
import math
import os
from pathlib import Path
import sys
import uuid


def atomic_json(path, value, *, indent=None):
    path=Path(path); path.parent.mkdir(parents=True,exist_ok=True)
    temporary=path.with_name(path.name+'.tmp-'+uuid.uuid4().hex)
    try:
        with temporary.open('w',encoding='utf-8') as stream:
            json.dump(value,stream,ensure_ascii=False,allow_nan=False,indent=indent)
            if indent is not None:
                stream.write('\n')
            stream.flush(); os.fsync(stream.fileno())
        os.replace(temporary,path)
    finally:
        temporary.unlink(missing_ok=True)


def clean(value):
    if isinstance(value,dict): return {str(k):clean(v) for k,v in value.items()}
    if isinstance(value,(tuple,list)): return [clean(v) for v in value]
    if hasattr(value,'item'): value=value.item()
    if isinstance(value,float) and not math.isfinite(value): return None
    return value


def identity(root, jar, rows, reference, variables, inventory, config_path=None, catalog_directory=None):
    root=Path(root)
    if config_path is None:
        def config_path(value):
            return root / Path(value).expanduser()
    paths=[root/'test_smell_analysis.py',root/'dependency_helper.py',Path(jar),
           config_path('dependency-settings.yaml'),config_path('dependency-requirements.txt')]
    paths+=sorted((root/'ikora_dependencies').glob('*.py'))
    if inventory: paths.append(Path(inventory))
    for name,value in os.environ.items():
        if name.endswith(('FILEPATH','_FILE','_SETTINGS','_REQUIREMENTS')):
            path=config_path(value)
            if path.is_file(): paths.append(path)
    if catalog_directory is not None and Path(catalog_directory).is_dir():
        paths += sorted(path for path in Path(catalog_directory).iterdir()
                        if path.is_file() and path.name.endswith('-catalog.json'))
    files=[(str(p),hashlib.sha256(p.read_bytes()).hexdigest()) for p in paths if p.is_file()]
    env={k:v for k,v in os.environ.items() if k.startswith(('IKORA_','PIP_','ARTIFACTORY_','ROBOT_')) and k!='IKORA_CACHE_LEASE'}
    value=dict(schema=1,files=files,rows=clean(rows),reference=reference,variables=variables,
               config=env,python=sys.executable,version=sys.version)
    # Store only the digest: config may contain credentials.
    return hashlib.sha256(json.dumps(value,sort_keys=True).encode()).hexdigest()


def read_result(prefix, key):
    try:
        result=json.loads(Path(prefix).with_suffix('.result.json').read_text(encoding='utf-8'))
        if result.get('identity')==key and result.get('schema')==1:
            return result
    except (OSError,ValueError): pass
    return None


def save_result(prefix,key,successes,failures):
    atomic_json(Path(prefix).with_suffix('.result.json'),dict(schema=1,identity=key,
                successes=clean(successes),failures=clean(failures)), indent=2)


def mark_done(prefix):
    path=Path(prefix).with_suffix('.result.json')
    result=json.loads(path.read_text(encoding='utf-8'))
    atomic_json(Path(prefix).with_suffix('.done.json'),dict(schema=1,identity=result['identity'],
                resultSha256=hashlib.sha256(path.read_bytes()).hexdigest(),
                successRows=len(result['successes']),failedRows=len(result['failures'])), indent=2)


def is_done(prefix,key):
    try:
        done=json.loads(Path(prefix).with_suffix('.done.json').read_text(encoding='utf-8'))
        return done.get('identity')==key and done.get('resultSha256')==hashlib.sha256(Path(prefix).with_suffix('.result.json').read_bytes()).hexdigest()
    except (OSError,ValueError): return False
