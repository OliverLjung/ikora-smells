"""Run the expanded functionality probes and check Ikora's observed results."""
from pathlib import Path
import os
import subprocess
import sys
from robot.api import get_model

here = Path(__file__).resolve().parent
root = next(p for p in Path(__file__).resolve().parents if (p / "pom.xml").is_file())
out = root / 'target' / 'expanded-functionality-verification'
out.mkdir(parents=True, exist_ok=True)
classes = root / 'target' / 'classes'
jar = root / 'target' / 'ikora-smells-0.1.20-SNAPSHOT-all.jar'
if not classes.is_dir() or not jar.is_file():
    raise SystemExit('Build target/classes and the standalone all-JAR first.')

def run(args):
    return subprocess.run(args, cwd=root, stdout=subprocess.PIPE, stderr=subprocess.STDOUT,
                          text=True, encoding='utf-8', errors='replace', timeout=60)

robot = run([sys.executable, '-B', '-m', 'robot', '--outputdir', str(out), '--log', 'NONE',
             '--report', 'NONE', str(here)])
print(robot.stdout)
if robot.returncode or '[ ERROR ]' in robot.stdout:
    raise SystemExit('Robot execution or import failed.')
cp = os.pathsep.join(map(str, [classes, jar]))
result = run(['javac', '-encoding', 'UTF-8', '-cp', cp, '-d', str(out), str(here.parent / 'expression_resolution' / 'Probe.java')])
if result.returncode:
    raise SystemExit(result.stdout)
cp = os.pathsep.join([str(out), cp])
counts = {'dispatch': 0, 'priority': 0, 'bad_practice': 0}
for category in counts:
    for suite in sorted((here / category).rglob('*.robot')):
        model = get_model(str(suite))
        names = {test.name for section in model.sections if section.__class__.__name__ == 'TestCaseSection'
                 for test in section.body}
        result = run(['java', f'-Dikora.libdoc.python={sys.executable}',
                      f'-Dikora.libdoc.cache={out / "cache"}', '-cp', cp, 'Probe', str(suite)])
        print(result.stdout)
        if result.returncode:
            raise SystemExit(f'Ikora failed on {suite}: {result.returncode}')
        lines = result.stdout.splitlines()
        observed = {line.split('\t')[1] for line in lines if line.startswith('UNRESOLVED\t')}
        if category != 'bad_practice' and names != observed:
            raise SystemExit(f'{suite.name}: missing={names - observed}, unexpected={observed - names}')
        if category == 'bad_practice' and not any('Found no match to resolve symbol: Missing Never Called' in line for line in lines):
            raise SystemExit(f'{suite.name}: expected diagnostic was not reported')
        counts[category] += len(names)
print(f'Confirmed {sum(counts.values())} passing Robot tests: {counts}')
