"""Verify Robot execution and exact Ikora results for these differential fixtures."""
from pathlib import Path
import os
import subprocess
import sys

HERE = Path(__file__).resolve().parent
ROOT = next(p for p in Path(__file__).resolve().parents if (p / "pom.xml").is_file())
OUT = ROOT / 'target' / 'dec03-additional-syntax-verification'
CLASSES = ROOT / 'target' / 'classes'
JAR = ROOT / 'target' / 'ikora-smells-0.1.20-SNAPSHOT-all.jar'
PROBE = HERE.parent / 'updated_flow_boundaries' / 'FlowProbe.java'
if not CLASSES.is_dir() or not JAR.is_file():
    raise SystemExit('Build target/classes and the standalone JAR first; see generated_tests/README.md.')
OUT.mkdir(parents=True, exist_ok=True)
env = os.environ.copy()
for key in ('IKORA_ANALYSIS_WORK_BUDGET', 'JAVA_TOOL_OPTIONS', '_JAVA_OPTIONS', 'JDK_JAVA_OPTIONS'):
    env.pop(key, None)
env['PYTHONDONTWRITEBYTECODE'] = '1'

def run(command, timeout=90):
    try:
        result = subprocess.run([str(x) for x in command], cwd=ROOT, env=env,
                                stdout=subprocess.PIPE, stderr=subprocess.STDOUT,
                                encoding='utf-8', errors='replace', timeout=timeout)
    except subprocess.TimeoutExpired as exc:
        raise RuntimeError(f'Process timed out after {timeout} seconds: {command}') from exc
    if result.returncode or '[ ERROR ]' in result.stdout:
        raise RuntimeError(f'Process failed ({result.returncode}): {command}\n{result.stdout}')
    return result.stdout

cp = os.pathsep.join(map(str, (CLASSES, JAR)))
run(['javac', '-encoding', 'UTF-8', '-cp', cp, '-d', OUT, PROBE])
cp = os.pathsep.join((str(OUT), cp))

def robot(suite):
    run([sys.executable, '-m', 'robot', '--output', 'NONE', '--log', 'NONE',
         '--report', 'NONE', '--console', 'quiet', suite])

def ikora(suite, expected, budget=None):
    cmd = ['java', '-XX:ActiveProcessorCount=2', '-Xmx1g',
           f'-Dikora.libdoc.python={sys.executable}', f'-Dikora.libdoc.cache={OUT / "cache"}']
    if budget is not None:
        cmd.append(f'-Dikora.analysis.workBudget={budget}')
    output = run([*cmd, '-cp', cp, 'FlowProbe', suite])
    tests, calls, errors = [], [], []
    for line in output.splitlines():
        parts = line.split('\t')
        if parts[0] == 'TEST': tests.append(parts[1])
        elif parts[0] == 'UNRESOLVED': calls.append(tuple(parts[1:]))
        elif parts[0] == 'ERROR': errors.append(line)
    wanted = [(name, *value) for name, value in expected.items() if value is not None]
    if len(tests) != len(expected) or set(tests) != set(expected) or sorted(calls) != sorted(wanted) or errors:
        raise AssertionError(f'Unexpected results for {suite}, budget={budget}:\n{output}\nExpected {wanted}')

def dynamic(origin):
    return ('${target}', 'dynamic_target', origin, '')

cases = {
    'Nested Variable Name': None, 'Variable File Dictionary Key': None,
    'Variable File List Negative Index': None, 'List Remove Index As Target': dynamic('library_return'),
    'Dictionary Pop As Target': None, 'Keyword Status Return': None,
    'Run Keyword And Expect Error Return': None, 'Try Except Message Target': None,
    'For Enumerate Target': None, 'Dictionary Values Target': None,
}
robot(HERE / 'cases.robot')
ikora(HERE / 'cases.robot', cases)
print('cases.robot: 10 Robot tests pass, 1 unresolved call', flush=True)

for name in ('for_tuple', 'if_expression', 'for_enumerate', 'try_finally',
             'try_except', 'run_on_failure', 'while_boolean', 'if_elif'):
    suite = HERE / 'projects' / name / 'suite.robot'
    robot(suite)
    call = ('Resource Marker', 'keyword_not_found', 'null', 'Resource Marker') if name in ('for_tuple', 'if_expression') else None
    ikora(suite, {'Import ' + name: call})
print('runtime imports: 8 Robot tests pass, 2 unresolved calls', flush=True)

for name in ('collections', 'enumerate', 'inline_if', 'try_finally'):
    suite = HERE / 'stress' / (name + '.robot')
    robot(suite)
    default = None if name == 'enumerate' else dynamic('budget_exhausted')
    ikora(suite, {'Budget ' + name: default})
    ikora(suite, {'Budget ' + name: dynamic('budget_exhausted') if name == 'inline_if' else None}, 1_000_000)
    if name == 'inline_if':
        ikora(suite, {'Budget ' + name: None}, 10_000_000)
    print(f'{name}: Robot passed; Ikora default and increased budgets checked', flush=True)
