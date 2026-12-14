"""Exercise build and test-size calculation on recursive and cyclic-data controls."""
from pathlib import Path
import os, subprocess, sys
here = Path(__file__).resolve().parent
root = next(p for p in Path(__file__).resolve().parents if (p / "pom.xml").is_file())
out = root / 'target' / 'size-controls-verification'
out.mkdir(parents=True, exist_ok=True)
classes = root / 'target' / 'classes'
jar = root / 'target' / 'ikora-smells-0.1.20-SNAPSHOT-all.jar'
if not classes.is_dir() or not jar.is_file(): raise SystemExit('Compile Ikora and build the standalone JAR first.')
def run(args):
    return subprocess.run(args, cwd=root, stdout=subprocess.PIPE, stderr=subprocess.STDOUT,
                          text=True, encoding='utf-8', errors='replace', timeout=60)
cp = os.pathsep.join(map(str, [classes, jar]))
r = run(['javac', '-encoding', 'UTF-8', '-cp', cp, '-d', str(out), str(root / 'validation' / 'test' / 'expression_resolution' / 'Probe.java')])
if r.returncode: raise SystemExit(r.stdout)
cp = os.pathsep.join([str(out), cp])
for index, suite in enumerate(sorted(here.glob('*.robot'))):
    try:
        r = run([sys.executable, '-B', '-m', 'robot', '--outputdir', str(out / str(index)), '--log', 'NONE', '--report', 'NONE', str(suite)])
        if r.returncode or '[ ERROR ]' in r.stdout: raise SystemExit(f'Robot failed for {suite.name}:\n{r.stdout}')
        r = run(['java', f'-Dikora.libdoc.python={sys.executable}', f'-Dikora.libdoc.cache={out / "cache"}', '-cp', cp, 'Probe', str(suite)])
    except subprocess.TimeoutExpired as error:
        raise SystemExit(f'{suite.name}: a process timed out: {error.cmd}') from error
    if r.returncode: raise SystemExit(f'{suite.name}: build or calculation failed:\n{r.stdout}')
    has_unresolved = 'UNRESOLVED\t' in r.stdout
    if has_unresolved != suite.name.startswith('08_'):
        raise SystemExit(f'{suite.name}: unexpected unresolved calls:\n{r.stdout}')
    print(f'{suite.name}: Robot PASS; test-size calculation completed; unresolved={has_unresolved}', flush=True)
print('Completed all 12 size controls.')
