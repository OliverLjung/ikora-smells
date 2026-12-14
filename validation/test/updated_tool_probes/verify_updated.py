"""Verify updated-tool probes against Robot and the compiled Ikora working tree."""
from pathlib import Path
import os
import subprocess
import sys
from robot.api import get_model

here = Path(__file__).resolve().parent
root = next(p for p in Path(__file__).resolve().parents if (p / "pom.xml").is_file())
out = root / 'target' / 'updated-tool-probe-verification'
out.mkdir(parents=True, exist_ok=True)
classes = root / 'target' / 'classes'
jar = root / 'target' / 'ikora-smells-0.1.20-SNAPSHOT-all.jar'
if not classes.is_dir() or not jar.is_file():
    raise SystemExit('Compile Ikora and build the standalone dependency JAR first.')

def run(args):
    return subprocess.run(args, cwd=root, stdout=subprocess.PIPE, stderr=subprocess.STDOUT,
                          text=True, encoding='utf-8', errors='replace', timeout=60)

robot = run([sys.executable, '-B', '-m', 'robot', '--outputdir', str(out), '--log', 'NONE',
             '--report', 'NONE', str(here)])
print(robot.stdout)
if robot.returncode or '[ ERROR ]' in robot.stdout:
    raise SystemExit('Robot execution or import failed.')
cp = os.pathsep.join(map(str, [classes, jar]))
compiled = run(['javac', '-encoding', 'UTF-8', '-cp', cp, '-d', str(out), str(here.parent / 'expression_resolution' / 'Probe.java')])
if compiled.returncode:
    raise SystemExit(compiled.stdout)
cp = os.pathsep.join([str(out), cp])
count = 0
for suite in sorted(here.glob('*.robot')):
    model = get_model(str(suite))
    names = {test.name for section in model.sections if section.__class__.__name__ == 'TestCaseSection'
             for test in section.body}
    result = run(['java', f'-Dikora.libdoc.python={sys.executable}',
                  f'-Dikora.libdoc.cache={out / "cache"}', '-cp', cp, 'Probe', str(suite)])
    print(result.stdout)
    if result.returncode:
        raise SystemExit(f'Ikora exited {result.returncode} for {suite.name}')
    if any(line.startswith('ERROR\t') for line in result.stdout.splitlines()):
        raise SystemExit(f'Unexpected Ikora diagnostic in {suite.name}')
    observed = {line.split('\t')[1] for line in result.stdout.splitlines() if line.startswith('UNRESOLVED\t')}
    if names != observed:
        raise SystemExit(f'{suite.name}: no longer unresolved={sorted(names - observed)}, unexpected={sorted(observed - names)}')
    count += len(names)
print(f'Confirmed {count} passing Robot tests with unresolved Ikora calls.')
