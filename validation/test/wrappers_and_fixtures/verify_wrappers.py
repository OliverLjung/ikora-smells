"""Verify the wrapper and fixture dispatch fixtures against Robot and Ikora."""
from pathlib import Path
import os
import subprocess
import sys
from robot.api import get_model

here = Path(__file__).resolve().parent
root = next(p for p in Path(__file__).resolve().parents if (p / "pom.xml").is_file())
out = root / 'target' / 'wrappers-fixtures-verification'
out.mkdir(parents=True, exist_ok=True)
classes = root / 'target' / 'classes'
jar = root / 'target' / 'ikora-smells-0.1.20-SNAPSHOT-all.jar'
suite = here / 'wrappers.robot'
if not classes.is_dir() or not jar.is_file():
    raise SystemExit('Build target/classes and the standalone all-JAR first.')

def run(args):
    env = os.environ.copy()
    env.pop('IKORA_PROBE_MISSING', None)
    return subprocess.run(args, cwd=root, stdout=subprocess.PIPE, stderr=subprocess.STDOUT,
                          text=True, encoding='utf-8', errors='replace', timeout=60, env=env)

result = run([sys.executable, '-B', '-m', 'robot', '--outputdir', str(out), '--log', 'NONE',
              '--report', 'NONE', str(suite)])
print(result.stdout)
if result.returncode or '[ ERROR ]' in result.stdout:
    raise SystemExit('Robot execution or import failed.')
cp = os.pathsep.join(map(str, [classes, jar]))
result = run(['javac', '-encoding', 'UTF-8', '-cp', cp, '-d', str(out), str(here.parent / 'expression_resolution' / 'Probe.java')])
if result.returncode:
    raise SystemExit(result.stdout)
cp = os.pathsep.join([str(out), cp])
result = run(['java', f'-Dikora.libdoc.python={sys.executable}',
              f'-Dikora.libdoc.cache={out / "cache"}', '-cp', cp, 'Probe', str(suite)])
print(result.stdout)
if result.returncode:
    raise SystemExit(f'Ikora failed: {result.returncode}')
model = get_model(str(suite))
names = {test.name for section in model.sections if section.__class__.__name__ == 'TestCaseSection'
         for test in section.body}
observed = {line.split('\t')[1] for line in result.stdout.splitlines() if line.startswith('UNRESOLVED\t')}
if names != observed:
    raise SystemExit(f'missing={names - observed}, unexpected={observed - names}')
print(f'Confirmed {len(names)} passing Robot tests with unresolved Ikora calls.')
