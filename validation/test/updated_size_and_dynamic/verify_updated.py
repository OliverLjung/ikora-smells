"""Verify size failures, budget exhaustion and cross-module runtime imports."""
from concurrent.futures import ThreadPoolExecutor, as_completed
from pathlib import Path
import os, subprocess, sys
try:
    import yaml
    from robot.api import get_model
except ImportError as error:
    raise SystemExit(f'Install Robot Framework 7.5.1 and PyYAML: {error}')
here = Path(__file__).resolve().parent
root = next(p for p in Path(__file__).resolve().parents if (p / "pom.xml").is_file())
out = root / 'target' / 'updated-size-and-dynamic-verification'
out.mkdir(parents=True, exist_ok=True)
classes = root / 'target' / 'classes'
jar = root / 'target' / 'ikora-smells-0.1.20-SNAPSHOT-all.jar'
if not classes.is_dir() or not jar.is_file():
    raise SystemExit('Compile the working tree and build the standalone dependency JAR first.')
env = os.environ.copy()
env.pop('IKORA_ANALYSIS_WORK_BUDGET', None)
env['PYTHONDONTWRITEBYTECODE'] = '1'
def run(args, timeout=90):
    return subprocess.run(args, cwd=root, env=env, stdout=subprocess.PIPE, stderr=subprocess.STDOUT,
                          text=True, encoding='utf-8', errors='replace', timeout=timeout)
cp = os.pathsep.join(map(str, [classes, jar]))
r = run(['javac', '-encoding', 'UTF-8', '-cp', cp, '-d', str(out), str(here / 'SizePhaseProbe.java')])
if r.returncode: raise SystemExit(r.stdout)
cp = os.pathsep.join([str(out), cp])
def names(suite):
    return {test.name for section in get_model(str(suite)).sections
            if section.__class__.__name__ == 'TestCaseSection' for test in section.body}
def robot(target, test=None):
    cmd = [sys.executable, '-B', '-m', 'robot', '--output', 'NONE', '--log', 'NONE',
           '--report', 'NONE', '--console', 'quiet']
    if test: cmd += ['--test', test]
    result = run([*cmd, str(target)], timeout=180)
    if result.returncode or '[ ERROR ]' in result.stdout:
        raise RuntimeError(f'Robot failed for {target}, {test}:\n{result.stdout}')
def ikora(target):
    return run(['java', '-XX:ActiveProcessorCount=2', '-Xmx1g',
                f'-Dikora.libdoc.python={sys.executable}', f'-Dikora.libdoc.cache={out / "cache"}',
                '-cp', cp, 'SizePhaseProbe', str(target)], timeout=90)
def check_size(suite, expect_failure):
    robot(suite)
    result = ikora(suite)
    if 'BUILD_DONE' not in result.stdout or 'CALCULATE_START\t' not in result.stdout:
        raise RuntimeError(f'Build did not complete for {suite}:\n{result.stdout}')
    if expect_failure:
        if result.returncode != 2 or 'CALCULATE_FAILURE\t' not in result.stdout or 'java.lang.StackOverflowError' not in result.stdout:
            raise RuntimeError(f'Expected calculation StackOverflowError for {suite}:\n{result.stdout}')
    elif result.returncode or 'CALCULATE_DONE\t' not in result.stdout or 'CALCULATE_FAILURE\t' in result.stdout:
        raise RuntimeError(f'Control did not calculate for {suite}:\n{result.stdout}')
    return len(names(suite))
def check_budget(suite):
    robot(suite)
    result = ikora(suite)
    if result.returncode or 'CALCULATE_DONE\t' not in result.stdout:
        raise RuntimeError(f'Ikora failed for {suite}:\n{result.stdout}')
    calls = [line.split('\t') for line in result.stdout.splitlines() if line.startswith('UNRESOLVED\t')]
    found = {fields[1] for fields in calls if len(fields) >= 5 and fields[3:5] == ['dynamic_target', 'budget_exhausted']}
    expected = names(suite)
    if found != expected:
        raise RuntimeError(f'{suite}: expected budget exhaustion for {expected}, got {calls}')
    return len(expected)
def check_project(project):
    suite = project / 'suite.robot'
    expected = names(suite)
    for name in sorted(expected): robot(project, name)
    result = ikora(project)
    if result.returncode: raise RuntimeError(f'Ikora failed for {project}:\n{result.stdout}')
    calls = [line.split('\t') for line in result.stdout.splitlines() if line.startswith('UNRESOLVED\t')]
    found = {fields[1] for fields in calls if len(fields) >= 4 and fields[3] == 'keyword_not_found'}
    if found != expected: raise RuntimeError(f'{project}: expected unresolved for {expected}, got {calls}')
    return len(expected)
def run_group(label, jobs, workers):
    total = 0
    with ThreadPoolExecutor(max_workers=workers) as pool:
        futures = {pool.submit(fn, path, *extra): path for fn, path, extra in jobs}
        for future in as_completed(futures):
            path = futures[future]
            try: count = future.result()
            except Exception as error: raise SystemExit(f'{label}: {path}: {error}') from error
            total += count
            print(f'{label}: {path.name} -- {count} verified', flush=True)
    return total
size_jobs = [(check_size, p, (True,)) for p in sorted((here / 'size_failures').glob('*.robot'))]
control_jobs = [(check_size, p, (False,)) for p in sorted((here / 'size_controls').glob('*.robot'))]
project_jobs = [(check_project, p, ()) for p in sorted((here / 'python_imports').iterdir())]
budget_jobs = [(check_budget, p, ()) for p in sorted((here / 'budget').glob('*.robot'))]
size_count = run_group('calculation failure', size_jobs, 3)
control_count = run_group('size control', control_jobs, 3)
project_count = run_group('Python import', project_jobs, 3)
budget_count = run_group('budget', budget_jobs, 2)
print(f'Confirmed {size_count} calculation failures, {control_count} passing controls, '
      f'{project_count} runtime-import tests and {budget_count} budget-exhaustion tests.')
