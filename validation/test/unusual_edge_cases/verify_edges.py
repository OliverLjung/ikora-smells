"""Check isolated escaped-name and suite-initialization fixtures."""
from pathlib import Path
import os, subprocess, sys
from robot.api import get_model
here = Path(__file__).resolve().parent
root = next(p for p in Path(__file__).resolve().parents if (p / "pom.xml").is_file())
out = root / 'target' / 'unusual-edge-verification'
out.mkdir(parents=True, exist_ok=True)
classes = root / 'target' / 'classes'
jar = root / 'target' / 'ikora-smells-0.1.20-SNAPSHOT-all.jar'
if not classes.is_dir() or not jar.is_file():
    raise SystemExit('Build target/classes and the standalone all-JAR first.')
def run(args):
    return subprocess.run(args, cwd=root, stdout=subprocess.PIPE, stderr=subprocess.STDOUT,
                          text=True, encoding='utf-8', errors='replace', timeout=60)
cp = os.pathsep.join(map(str, [classes, jar]))
r = run(['javac', '-encoding', 'UTF-8', '-cp', cp, '-d', str(out), str(here.parent / 'expression_resolution' / 'Probe.java')])
if r.returncode: raise SystemExit(r.stdout)
cp = os.pathsep.join([str(out), cp])
count = 0
targets = list(sorted((here / 'escapes').glob('*.robot'))) + list(sorted((here / 'initialization').iterdir()))
for index, target in enumerate(targets):
    r = run([sys.executable, '-B', '-m', 'robot', '--outputdir', str(out / str(index)),
             '--log', 'NONE', '--report', 'NONE', str(target)])
    if r.returncode or '[ ERROR ]' in r.stdout: raise SystemExit(r.stdout)
    files = [target] if target.is_file() else list(target.glob('*.robot'))
    names = {t.name for f in files for section in get_model(str(f)).sections
             if section.__class__.__name__ == 'TestCaseSection' for t in section.body}
    names.discard('Seed Global Variable')
    r = run(['java', f'-Dikora.libdoc.python={sys.executable}',
             f'-Dikora.libdoc.cache={out / "cache"}', '-cp', cp, 'Probe', str(target)])
    print(r.stdout)
    if r.returncode: raise SystemExit(f'Ikora failed on {target}')
    found = {line.split('\t')[1] for line in r.stdout.splitlines() if line.startswith('UNRESOLVED\t')}
    if names != found: raise SystemExit(f'{target}: expected {names}, found {found}')
    count += len(names)
print(f'Confirmed {count} passing Robot tests with unresolved Ikora calls.')
