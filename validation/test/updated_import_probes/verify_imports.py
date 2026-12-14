"""Verify the computed runtime resource-import probes."""
from pathlib import Path
import os, subprocess, sys
from robot.api import get_model
here = Path(__file__).resolve().parent
root = next(p for p in Path(__file__).resolve().parents if (p / "pom.xml").is_file())
out = root / 'target' / 'updated-import-probe-verification'
out.mkdir(parents=True, exist_ok=True)
classes = root / 'target' / 'classes'
jar = root / 'target' / 'ikora-smells-0.1.20-SNAPSHOT-all.jar'
if not classes.is_dir() or not jar.is_file(): raise SystemExit('Compile Ikora and build the standalone dependency JAR first.')
def run(args):
    return subprocess.run(args, cwd=root, stdout=subprocess.PIPE, stderr=subprocess.STDOUT,
                          text=True, encoding='utf-8', errors='replace', timeout=60)
cp = os.pathsep.join(map(str, [classes, jar]))
r = run(['javac', '-encoding', 'UTF-8', '-cp', cp, '-d', str(out), str(here.parent / 'expression_resolution' / 'Probe.java')])
if r.returncode: raise SystemExit(r.stdout)
cp = os.pathsep.join([str(out), cp])
count = 0
for index, suite in enumerate(sorted(here.glob('*.robot'))):
    r = run([sys.executable, '-B', '-m', 'robot', '--outputdir', str(out / str(index)), '--log', 'NONE', '--report', 'NONE', str(suite)])
    if r.returncode or '[ ERROR ]' in r.stdout: raise SystemExit(r.stdout)
    names = {t.name for section in get_model(str(suite)).sections if section.__class__.__name__ == 'TestCaseSection' for t in section.body}
    r = run(['java', f'-Dikora.libdoc.python={sys.executable}', f'-Dikora.libdoc.cache={out / "cache"}', '-cp', cp, 'Probe', str(suite)])
    print(r.stdout)
    if r.returncode: raise SystemExit(f'Ikora exited {r.returncode}')
    found = {line.split('\t')[1] for line in r.stdout.splitlines() if line.startswith('UNRESOLVED\t')}
    if names != found: raise SystemExit(f'{suite.name}: expected {names}, observed {found}')
    count += len(names)
print(f'Confirmed {count} passing Robot tests with unresolved Ikora calls.')
