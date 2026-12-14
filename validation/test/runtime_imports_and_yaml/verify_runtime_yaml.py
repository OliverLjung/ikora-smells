"""Verify isolated runtime-import, namespace, YAML and expression probes."""
from pathlib import Path
import os, subprocess, sys
try:
    import yaml  # noqa: F401 -- Robot uses PyYAML for .yaml variable files.
    from robot.api import get_model
except ImportError as error:
    raise SystemExit(f'Install Robot Framework 7.5.1 and PyYAML in this Python: {error}')
here = Path(__file__).resolve().parent
root = next(p for p in Path(__file__).resolve().parents if (p / "pom.xml").is_file())
out = root / 'target' / 'runtime-import-yaml-verification'
out.mkdir(parents=True, exist_ok=True)
classes = root / 'target' / 'classes'
jar = root / 'target' / 'ikora-smells-0.1.20-SNAPSHOT-all.jar'
if not classes.is_dir() or not jar.is_file():
    raise SystemExit('Compile Ikora and build the standalone dependency JAR first.')
def run(args):
    return subprocess.run(args, cwd=root, stdout=subprocess.PIPE, stderr=subprocess.STDOUT,
                          text=True, encoding='utf-8', errors='replace', timeout=60)
cp = os.pathsep.join(map(str, [classes, jar]))
r = run(['javac', '-encoding', 'UTF-8', '-cp', cp, '-d', str(out), str(here.parent / 'expression_resolution' / 'Probe.java')])
if r.returncode: raise SystemExit(r.stdout)
cp = os.pathsep.join([str(out), cp])
count = 0
for index, suite in enumerate(sorted((here / 'suites').glob('*.robot'))):
    robot = run([sys.executable, '-B', '-m', 'robot', '--outputdir', str(out / str(index)),
                 '--log', 'NONE', '--report', 'NONE', str(suite)])
    if robot.returncode or '[ ERROR ]' in robot.stdout:
        raise SystemExit(f'Robot failed for {suite.name}:\n{robot.stdout}')
    names = {t.name for section in get_model(str(suite)).sections
             if section.__class__.__name__ == 'TestCaseSection' for t in section.body}
    ikora = run(['java', f'-Dikora.libdoc.python={sys.executable}',
                 f'-Dikora.libdoc.cache={out / "cache"}', '-cp', cp, 'Probe', str(suite)])
    if ikora.returncode:
        raise SystemExit(f'Ikora failed for {suite.name}:\n{ikora.stdout}')
    found = {line.split('\t')[1] for line in ikora.stdout.splitlines() if line.startswith('UNRESOLVED\t')}
    if names != found:
        raise SystemExit(f'{suite.name}: expected {sorted(names)}, observed {sorted(found)}\n{ikora.stdout}')
    print(f'{suite.name}: Robot PASS; Ikora unresolved', flush=True)
    count += len(names)
print(f'Confirmed {count} passing Robot tests with unresolved Ikora calls.')
