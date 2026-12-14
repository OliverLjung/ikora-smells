"""Check Robot execution and independently specified cross-file source metrics."""
from pathlib import Path
import os
import subprocess
import sys

HERE = Path(__file__).resolve().parent
ROOT = next(p for p in Path(__file__).resolve().parents if (p / "pom.xml").is_file())
OUT = ROOT / 'target' / 'size-accuracy-verification'
CLASSES = ROOT / 'target' / 'classes'
JAR = ROOT / 'target' / 'ikora-smells-0.1.20-SNAPSHOT-all.jar'
PROBE = HERE.parent / 'acyclic_size_investigation' / 'MetricsProbe.java'
EXPECTED = {
    'resources': {
        'Repeated Resource Calls': (3, 3, 12, 9, 0),
        'Two Resource Entries': (3, 3, 12, 9, 0),
        'No Resource Calls': (2, 2, 2, 2, 0),
    },
    'fixtures': {
        'Default Fixtures': (2, 2, 10, 10, 0),
        'Override Fixtures': (4, 4, 6, 6, 0),
    },
    'templates': {'Two Rows': (3, 3, 7, 7, 0)},
}
if not CLASSES.is_dir() or not JAR.is_file():
    raise SystemExit('Build the working tree and standalone dependency JAR first.')
OUT.mkdir(parents=True, exist_ok=True)
env = os.environ.copy()
env.pop('IKORA_ANALYSIS_WORK_BUDGET', None)
env['PYTHONDONTWRITEBYTECODE'] = '1'

def run(args):
    result = subprocess.run(args, cwd=ROOT, env=env, stdout=subprocess.PIPE,
                            stderr=subprocess.STDOUT, text=True, encoding='utf-8',
                            errors='replace', timeout=60)
    if result.returncode or '[ ERROR ]' in result.stdout:
        raise RuntimeError(f'{args}: exit {result.returncode}\n{result.stdout}')
    return result.stdout

cp = os.pathsep.join(map(str, (CLASSES, JAR)))
run(['javac', '-encoding', 'UTF-8', '-cp', cp, '-d', str(OUT), str(PROBE)])
cp = os.pathsep.join((str(OUT), cp))
for directory, expected in EXPECTED.items():
    suite = HERE / directory / 'suite.robot'
    run([sys.executable, '-m', 'robot', '--output', 'NONE', '--log', 'NONE',
         '--report', 'NONE', '--console', 'quiet', str(suite)])
    output = run(['java', '-XX:ActiveProcessorCount=2', f'-Dikora.libdoc.python={sys.executable}',
                  f'-Dikora.libdoc.cache={OUT / "cache"}', '-cp', cp, 'MetricsProbe', str(suite)])
    found = {}
    for line in output.splitlines():
        if line.startswith('METRICS\t'):
            fields = line.split('\t')
            if fields[1] in found:
                raise AssertionError(f'Duplicate test {fields[1]}')
            found[fields[1]] = tuple(map(int, fields[2:]))
    if found != expected:
        raise AssertionError(f'{suite}: expected {expected}, found {found}\n{output}')
    print(f'{directory}: {len(found)} Robot tests passed and source counts match')
