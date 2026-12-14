"""Verify Python runtime-import and default-budget fixtures in isolation."""
from concurrent.futures import ThreadPoolExecutor, as_completed
from pathlib import Path
import os, subprocess, sys
try:
    import yaml  # Robot's variable-file dependency.
    from robot.api import get_model
except ImportError as error:
    raise SystemExit(f'Install Robot Framework 7.5.1 and PyYAML: {error}')
here = Path(__file__).resolve().parent
root = next(p for p in Path(__file__).resolve().parents if (p / "pom.xml").is_file())
out = root / 'target' / 'deep-budget-python-nov27-verification'
out.mkdir(parents=True, exist_ok=True)
classes = root / 'target' / 'classes'
jar = root / 'target' / 'ikora-smells-0.1.20-SNAPSHOT-all.jar'
if not classes.is_dir() or not jar.is_file():
    raise SystemExit('Compile the working tree and build the standalone JAR first.')
env = os.environ.copy()
env.pop('IKORA_ANALYSIS_WORK_BUDGET', None)
env['PYTHONDONTWRITEBYTECODE'] = '1'
def run(args):
    return subprocess.run(args, cwd=root, env=env, stdout=subprocess.PIPE, stderr=subprocess.STDOUT,
                          text=True, encoding='utf-8', errors='replace', timeout=60)
cp = os.pathsep.join(map(str, [classes, jar]))
r = run(['javac', '-encoding', 'UTF-8', '-cp', cp, '-d', str(out), str(here.parent / 'expression_resolution' / 'Probe.java')])
if r.returncode: raise SystemExit(r.stdout)
cp = os.pathsep.join([str(out), cp])
def run_robot(target, output, test=None):
    cmd = [sys.executable, '-B', '-m', 'robot', '--outputdir', str(output), '--log', 'NONE', '--report', 'NONE']
    if test is not None: cmd += ['--test', test]
    result = run([*cmd, str(target)])
    if result.returncode or '[ ERROR ]' in result.stdout:
        raise RuntimeError(f'Robot failed for {target} ({test}):\n{result.stdout}')
def run_ikora(target):
    result = run(['java', '-XX:ActiveProcessorCount=2', '-Xmx1g',
                  f'-Dikora.libdoc.python={sys.executable}', f'-Dikora.libdoc.cache={out / "cache"}',
                  '-cp', cp, 'Probe', str(target)])
    if result.returncode: raise RuntimeError(f'Ikora failed for {target}:\n{result.stdout}')
    return [line.split('\t') for line in result.stdout.splitlines() if line.startswith('UNRESOLVED\t')]
def check_project(project):
    suite = project / 'suite.robot'
    names = {test.name for section in get_model(str(suite)).sections
             if section.__class__.__name__ == 'TestCaseSection' for test in section.body}
    output = out / 'python' / project.parent.name / project.name
    for name in sorted(names):
        run_robot(project, output / name, name)
    calls = run_ikora(project)
    found = {fields[1] for fields in calls}
    if found != names:
        raise RuntimeError(f'{project}: expected unresolved in {sorted(names)}, got {sorted(found)}')
    if any(fields[4] != 'keyword_not_found' for fields in calls):
        raise RuntimeError(f'{project}: unexpected reason: {calls}')
    return len(names)
def check_budget(suite):
    names = {test.name for section in get_model(str(suite)).sections
             if section.__class__.__name__ == 'TestCaseSection' for test in section.body}
    run_robot(suite, out / 'budget' / suite.parent.name / suite.stem)
    calls = run_ikora(suite)
    found = {fields[1] for fields in calls if len(fields) >= 6 and fields[4:6] == ['dynamic_target', 'budget_exhausted']}
    if found != names:
        raise RuntimeError(f'{suite}: expected budget_exhausted for {sorted(names)}, got {calls}')
    return len(names)
projects = sorted((here / 'python_imports').glob('*/*'))
suites = sorted((here / 'budget').rglob('*.robot'))
counts = {'python': 0, 'budget': 0}
with ThreadPoolExecutor(max_workers=4) as executor:
    futures = {executor.submit(check_project, p): ('python', p) for p in projects}
    futures.update({executor.submit(check_budget, p): ('budget', p) for p in suites})
    for future in as_completed(futures):
        category, path = futures[future]
        try: number = future.result()
        except Exception as error: raise SystemExit(f'Failed {path}: {error}') from error
        counts[category] += number
        print(f'{category}: {path.name} -- {number} passed and unresolved', flush=True)
print(f'Confirmed {sum(counts.values())} Robot-passing tests: {counts}')
