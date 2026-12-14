"""Check each independent Robot project and its Ikora unresolved calls."""
from concurrent.futures import ThreadPoolExecutor, as_completed
from pathlib import Path
import os, subprocess, sys
try:
    import yaml  # Robot's YAML variable-file dependency.
    from robot.api import get_model
except ImportError as error:
    raise SystemExit(f'Install Robot Framework and PyYAML: {error}')
here = Path(__file__).resolve().parent
root = next(p for p in Path(__file__).resolve().parents if (p / "pom.xml").is_file())
out = root / 'target' / 'broad-dynamic-projects-verification'
out.mkdir(parents=True, exist_ok=True)
classes = root / 'target' / 'classes'
jar = root / 'target' / 'ikora-smells-0.1.20-SNAPSHOT-all.jar'
if not classes.is_dir() or not jar.is_file(): raise SystemExit('Compile the working tree and build the standalone JAR first.')
def run(args):
    return subprocess.run(args, cwd=root, stdout=subprocess.PIPE, stderr=subprocess.STDOUT,
                          text=True, encoding='utf-8', errors='replace', timeout=60)
cp = os.pathsep.join(map(str, [classes, jar]))
r = run(['javac', '-encoding', 'UTF-8', '-cp', cp, '-d', str(out), str(here.parent / 'expression_resolution' / 'Probe.java')])
if r.returncode: raise SystemExit(r.stdout)
cp = os.pathsep.join([str(out), cp])
projects = [*sorted((here / 'runtime_paths').iterdir()), *sorted((here / 'python_hidden_imports').iterdir())]
def check(project):
    suite = project / 'suite.robot'
    names = {t.name for section in get_model(str(suite)).sections
             if section.__class__.__name__ == 'TestCaseSection' for t in section.body}
    subdir = out / project.parent.name / project.name
    robot = run([sys.executable, '-B', '-m', 'robot', '--outputdir', str(subdir),
                 '--log', 'NONE', '--report', 'NONE', str(project)])
    if robot.returncode or '[ ERROR ]' in robot.stdout:
        return project.name, f'Robot failed:\n{robot.stdout}', 0
    ikora = run(['java', '-XX:ActiveProcessorCount=2', f'-Dikora.libdoc.python={sys.executable}',
                 f'-Dikora.libdoc.cache={out / "cache"}', '-cp', cp, 'Probe', str(project)])
    if ikora.returncode: return project.name, f'Ikora exited {ikora.returncode}:\n{ikora.stdout}', 0
    found = {line.split('\t')[1] for line in ikora.stdout.splitlines() if line.startswith('UNRESOLVED\t')}
    if names != found: return project.name, f'Expected {names}; got {found}:\n{ikora.stdout}', 0
    return project.name, None, len(names)
count = 0
with ThreadPoolExecutor(max_workers=4) as pool:
    futures = {pool.submit(check, project): project for project in projects}
    for future in as_completed(futures):
        project = futures[future]
        try: name, error, number = future.result()
        except subprocess.TimeoutExpired as e: raise SystemExit(f'Timeout for {project}: {e.cmd}') from e
        if error: raise SystemExit(f'{name}: {error}')
        print(f'{name}: Robot PASS; Ikora unresolved', flush=True)
        count += number
matrix = here / 'context_matrix' / 'matrix.robot'
robot = run([sys.executable, '-B', '-m', 'robot', '--outputdir', str(out / 'matrix'), '--log', 'NONE', '--report', 'NONE', str(matrix)])
if robot.returncode or '[ ERROR ]' in robot.stdout: raise SystemExit(robot.stdout)
names = {t.name for section in get_model(str(matrix)).sections if section.__class__.__name__ == 'TestCaseSection' for t in section.body}
ikora = run(['java', f'-Dikora.libdoc.python={sys.executable}', f'-Dikora.libdoc.cache={out / "cache"}', '-cp', cp, 'Probe', str(matrix)])
if ikora.returncode: raise SystemExit(ikora.stdout)
found = {line.split('\t')[1] for line in ikora.stdout.splitlines() if line.startswith('UNRESOLVED\t')}
if names != found: raise SystemExit(f'Matrix expected {names}; got {found}:\n{ikora.stdout}')
count += len(names)
print(f'Confirmed {count} passing Robot tests with unresolved Ikora calls.')
