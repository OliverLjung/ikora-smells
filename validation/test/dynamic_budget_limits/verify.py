"""Verify dynamic dispatch at default, reduced, and increased analysis budgets."""
from pathlib import Path
import os
import subprocess
import sys
from robot.api import get_model

HERE = Path(__file__).resolve().parent
ROOT = next(p for p in Path(__file__).resolve().parents if (p / "pom.xml").is_file())
OUT = ROOT / 'target' / 'dynamic-budget-limits-verification'
CLASSES = ROOT / 'target' / 'classes'
JAR = ROOT / 'target' / 'ikora-smells-0.1.20-SNAPSHOT-all.jar'
PROBE = HERE.parent / 'updated_flow_boundaries' / 'FlowProbe.java'
# file: test name, token, default count, raised-budget count
BUDGET_CASES = {
    'direct.robot': ('Budget direct', '${target}', 15, 0),
    'forward.robot': ('Budget forward', '${name}', 1, 0),
    'embedded.robot': ('Budget embedded', 'Execute ${target} safely', 15, 0),
    'conditional.robot': ('Budget conditional', '${target}', 15, 15),
}
if not CLASSES.is_dir() or not JAR.is_file():
    raise SystemExit('Build the working tree and standalone dependency JAR first.')
OUT.mkdir(parents=True, exist_ok=True)
env = os.environ.copy()
env.pop('IKORA_ANALYSIS_WORK_BUDGET', None)
# Prevent externally injected JVM properties from silently changing the budget.
for name in ('JAVA_TOOL_OPTIONS', '_JAVA_OPTIONS', 'JDK_JAVA_OPTIONS'):
    env.pop(name, None)
env['PYTHONDONTWRITEBYTECODE'] = '1'

def run(args, timeout=90):
    result = subprocess.run(args, cwd=ROOT, env=env, stdout=subprocess.PIPE,
                            stderr=subprocess.STDOUT, text=True, encoding='utf-8',
                            errors='replace', timeout=timeout)
    if result.returncode or '[ ERROR ]' in result.stdout:
        raise RuntimeError(f'{args}: exit {result.returncode}\n{result.stdout}')
    return result.stdout

cp = os.pathsep.join(map(str, (CLASSES, JAR)))
run(['javac', '-encoding', 'UTF-8', '-cp', cp, '-d', str(OUT), str(PROBE)])
cp = os.pathsep.join((str(OUT), cp))

def robot(suite, test):
    names = [item.name for section in get_model(str(suite)).sections
             if section.__class__.__name__ == 'TestCaseSection' for item in section.body]
    if names != [test]:
        raise AssertionError(f'{suite}: unexpected tests: {names}')
    run([sys.executable, '-m', 'robot', '--loglevel', 'NONE', '--output', 'NONE',
         '--log', 'NONE', '--report', 'NONE', '--console', 'quiet', str(suite)], timeout=180)

def ikora(suite, test, budget, expected_token, reason, count):
    cmd = ['java', '-XX:ActiveProcessorCount=2', '-Xmx1g',
           f'-Dikora.libdoc.python={sys.executable}', f'-Dikora.libdoc.cache={OUT / "cache"}']
    if budget is not None:
        cmd.append(f'-Dikora.analysis.workBudget={budget}')
    output = run([*cmd, '-cp', cp, 'FlowProbe', str(suite)])
    tests, errors, calls = [], [], []
    for line in output.splitlines():
        fields = line.split('\t')
        if fields[0] == 'TEST': tests.append(fields[1])
        if fields[0] == 'ERROR': errors.append(line)
        if fields[0] == 'UNRESOLVED': calls.append(fields[1:])
    expected = [test, expected_token, 'dynamic_target', reason, '']
    if errors or tests != [test] or len(calls) != count or any(call != expected for call in calls):
        raise AssertionError(f'{suite}, budget={budget}: expected {count} x {expected}; got:\n{output}')

for filename, (test, token, default_count, raised_count) in BUDGET_CASES.items():
    suite = HERE / 'budget' / filename
    robot(suite, test)
    ikora(suite, test, None, token, 'budget_exhausted', default_count)
    ikora(suite, test, 1_000_000, token, 'budget_exhausted', raised_count)
    print(f'{filename}: Robot passed; default {default_count}, raised {raised_count} budget-exhausted sites', flush=True)

for size in (32, 33):
    suite = HERE / 'limits' / f'{size}.robot'
    robot(suite, 'Loop Threshold')
    if size == 32:
        ikora(suite, 'Loop Threshold', None, '${target}', 'budget_exhausted', 0)
        ikora(suite, 'Loop Threshold', 1000, '${target}', 'budget_exhausted', 1)
        ikora(suite, 'Loop Threshold', 1_000_000, '${target}', 'budget_exhausted', 0)
    else:
        ikora(suite, 'Loop Threshold', None, '${target}', 'loop_limit', 1)
        ikora(suite, 'Loop Threshold', 1_000_000, '${target}', 'loop_limit', 1)
    print(f'{size}.robot: Robot passed; expected loop/budget boundary confirmed', flush=True)
