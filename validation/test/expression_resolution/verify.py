"""Run Robot and confirm each fixture still produces an unresolved Ikora call.

Invoke with the Python interpreter in which Robot Framework is installed.
Run `mvn -DskipTests compile` first; the standalone all-JAR supplies dependencies.
"""
from pathlib import Path
import os
import subprocess
import sys
from robot.api import get_model

root = next(p for p in Path(__file__).resolve().parents if (p / "pom.xml").is_file())
fixtures = Path(__file__).resolve().parent
classes = root / 'target' / 'classes'
jar = root / 'target' / 'ikora-smells-0.1.20-SNAPSHOT-all.jar'
if not classes.is_dir() or not jar.is_file():
    raise SystemExit('Build target/classes and the standalone all-JAR first; see README.md.')

def run(command):
    return subprocess.run(command, cwd=root, text=True, encoding='utf-8', errors='replace',
                          stdout=subprocess.PIPE, stderr=subprocess.STDOUT, timeout=60)

temp = root / 'target' / 'generated-fixture-verification'
temp.mkdir(parents=True, exist_ok=True)
robot = run([sys.executable, '-m', 'robot', '--outputdir', str(temp), '--log', 'NONE',
             '--report', 'NONE', str(fixtures / 'candidates.robot'), str(fixtures / 'contexts.robot'), str(fixtures.parent / 'path_imports')])
print(robot.stdout)
if robot.returncode or '[ ERROR ]' in robot.stdout:
    raise SystemExit('Robot execution or import failed.')
cp = os.pathsep.join(map(str, [classes, jar]))
compiled = run(['javac', '-encoding', 'UTF-8', '-cp', cp, '-d', str(temp), str(fixtures / 'Probe.java')])
if compiled.returncode:
    raise SystemExit(compiled.stdout)
cp = os.pathsep.join([str(temp), cp])
count = 0
for suite in [fixtures / 'candidates.robot', fixtures / 'contexts.robot', *sorted((fixtures.parent / 'path_imports').rglob('*.robot'))]:
    model = get_model(str(suite))
    names = {test.name for section in model.sections if section.__class__.__name__ == 'TestCaseSection'
             for test in section.body}
    result = run(['java', f'-Dikora.libdoc.python={sys.executable}',
                  f'-Dikora.libdoc.cache={temp / "cache"}', '-cp', cp, 'Probe', str(suite)])
    print(result.stdout)
    if result.returncode:
        raise SystemExit('Ikora build failed; inspect output.')
    if suite.parent == fixtures and any(line.startswith('ERROR\t') for line in result.stdout.splitlines()):
        raise SystemExit('Unexpected Ikora diagnostic in expression fixtures.')
    if suite.parent != fixtures and not any(line.startswith('ERROR\t') for line in result.stdout.splitlines()):
        raise SystemExit(f'{suite.name}: expected an import or missing keyword diagnostic.')
    observed = {line.split('\t')[1] for line in result.stdout.splitlines() if line.startswith('UNRESOLVED\t')}
    if names != observed:
        raise SystemExit(f'{suite.name}: missing={sorted(names - observed)}, unexpected={sorted(observed - names)}')
    count += len(names)
print(f'Confirmed {count} passing Robot tests with unresolved Ikora calls.')
