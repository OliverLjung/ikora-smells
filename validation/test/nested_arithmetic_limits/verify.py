"""Verify deterministic nested-loop targets and optionally reproduce heap exhaustion."""
from collections import Counter
from pathlib import Path
import argparse
import json
import os
import subprocess
import sys
from robot.api import ExecutionResult, ResultVisitor

HERE = Path(__file__).resolve().parent
ROOT = next(p for p in Path(__file__).resolve().parents if (p / "pom.xml").is_file())
OUT = ROOT / 'target' / 'nested-arithmetic-limits-verification'
CLASSES = ROOT / 'target' / 'classes'
JAR = ROOT / 'target' / 'ikora-smells-0.1.20-SNAPSHOT-all.jar'
PROBE = HERE / 'ArithmeticPhaseProbe.java'
DEFAULT_BUDGET = 100_000
# Events are (source filename, one-based line, keyword, resolution reason, origin).
def exhausted(source, line):
    return (source, line, '${target}', 'dynamic_target', 'budget_exhausted')

def missing(line, keyword):
    return ('suite.robot', line, keyword, 'keyword_not_found', 'null')

# name: Robot test name, (called keyword, optional owner, expected count), default events, comparisons.
CASES = {
    'arithmetic_control_6': ('Nested Paths', ('Target Action', None, 3), [], {1_000_000: []}),
    'arithmetic_9': ('Nested Paths', ('Target Action', None, 3), [exhausted('suite.robot', 7), exhausted('layer2.resource', 28)], {1_000_000: []}),
    'arithmetic_12': ('Nested Paths', ('Target Action', None, 3), [exhausted('suite.robot', 7), exhausted('layer2.resource', 39)],
                      {1_000_000: [exhausted('suite.robot', 7)], 10_000_000: []}),
    'arithmetic_16': ('Nested Paths', ('Target Action', None, 3), [exhausted('suite.robot', 7), exhausted('layer2.resource', 50)],
                      {1_000_000: [exhausted('suite.robot', 7), exhausted('layer2.resource', 50)],
                       10_000_000: [exhausted('suite.robot', 7), exhausted('layer2.resource', 50)]}),
    'membership_9': ('Nested Paths', ('Target Action', None, 3), [exhausted('suite.robot', 7), exhausted('layer2.resource', 28)], {1_000_000: []}),
    'negation_12': ('Nested Paths', ('Target Action', None, 3), [exhausted('suite.robot', 7), exhausted('layer2.resource', 39)], {1_000_000: []}),
    'parameter_control_16': ('Nested Paths', ('Target Action', None, 3), [], {1_000_000: []}),
    'import_addition': ('Import plus', ('Resource Marker', 'target', 1), [missing(10, 'Resource Marker')], {}),
    'import_multiplication': ('Import multiply', ('Resource Marker', 'target', 1), [missing(10, 'Resource Marker')], {}),
    'import_subtraction': ('Import subtract', ('Resource Marker', 'target', 1), [missing(10, 'Resource Marker')], {}),
    'import_membership': ('Import membership', ('Resource Marker', 'target', 1), [missing(10, 'Resource Marker')], {}),
    'import_negation': ('Import negation', ('Resource Marker', 'target', 1), [missing(10, 'Resource Marker')], {}),
    'import_equality_control': ('Import equality', ('Resource Marker', 'target', 1), [], {}),
    'import_nested_resource': ('Nested Paths', ('Resource Marker', 'target', 1), [missing(7, 'Resource Marker')], {}),
    'import_nested_library': ('Nested Paths', ('Launch Action', 'Runtime Tool', 1), [missing(7, 'Runtime Tool.Launch Action')], {}),
    'import_nested_control': ('Nested Paths', ('Resource Marker', 'target', 1), [], {}),
}
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('--stress', action='store_true', help='run the bounded one-billion-unit heap stress case')
parser.add_argument('--stress-timeout', type=int, default=75, help='whole Java process timeout in seconds (default: 75)')
parser.add_argument('--expect-oom', action='store_true', help='require the observed calculation-phase OutOfMemoryError')
args = parser.parse_args()
if args.stress_timeout <= 0:
    parser.error('--stress-timeout must be positive')
if args.expect_oom and not args.stress:
    parser.error('--expect-oom requires --stress')
if not CLASSES.is_dir() or not JAR.is_file():
    raise SystemExit('Build the working tree and standalone dependency JAR first.')
OUT.mkdir(parents=True, exist_ok=True)
env = os.environ.copy()
env.pop('IKORA_ANALYSIS_WORK_BUDGET', None)
for name in ('JAVA_TOOL_OPTIONS', '_JAVA_OPTIONS', 'JDK_JAVA_OPTIONS'):
    env.pop(name, None)
env['PYTHONDONTWRITEBYTECODE'] = '1'

def run(command, timeout=90):
    result = subprocess.run(command, cwd=ROOT, env=env, stdout=subprocess.PIPE,
                            stderr=subprocess.STDOUT, text=True, encoding='utf-8',
                            errors='replace', timeout=timeout)
    if result.returncode or '[ ERROR ]' in result.stdout:
        raise RuntimeError(f'{command}: exit {result.returncode}\n{result.stdout}')
    return result.stdout

cp = os.pathsep.join(map(str, (CLASSES, JAR)))
run(['javac', '-encoding', 'UTF-8', '-cp', cp, '-d', str(OUT), str(PROBE)])
cp = os.pathsep.join((str(OUT), cp))

class KeywordCounter(ResultVisitor):
    def __init__(self, keyword, owner):
        self.keyword, self.owner, self.hits = keyword, owner, 0
    def start_keyword(self, keyword):
        if keyword.name == self.keyword and (self.owner is None or keyword.owner == self.owner):
            self.hits += 1

def robot(project, test_name, action):
    output = OUT / (project.name + '-robot.xml')
    run([sys.executable, '-m', 'robot', '--loglevel', 'NONE', '--output', str(output),
         '--log', 'NONE', '--report', 'NONE', '--console', 'quiet', str(project / 'suite.robot')])
    result = ExecutionResult(str(output))
    tests = list(result.suite.tests)
    if len(tests) != 1 or tests[0].name != test_name or tests[0].status != 'PASS':
        raise AssertionError(f'{project}: unexpected Robot results')
    visitor = KeywordCounter(action[0], action[1])
    result.visit(visitor)
    if visitor.hits != action[2]:
        raise AssertionError(f'{project}: expected {action[2]} executions of {action[:2]}, got {visitor.hits}')

def command(project, budget):
    cmd = ['java', '-XX:ActiveProcessorCount=2', '-Xmx768m', f'-Dikora.libdoc.python={sys.executable}',
           f'-Dikora.libdoc.cache={OUT / "cache"}']
    if budget is not None:
        cmd.append(f'-Dikora.analysis.workBudget={budget}')
    return [*cmd, '-cp', cp, 'ArithmeticPhaseProbe', str(project / 'suite.robot')]

def parse_output(output, project, test_name, work_budget):
    lines = output.splitlines()
    if any(line.startswith(('BUILD_FAILURE\t', 'BUILD_DIAGNOSTIC\t', 'CALCULATE_FAILURE\t')) for line in lines):
        raise AssertionError(f'{project}: build diagnostic or exception:\n{output}')
    builds = [line for line in lines if line.startswith('BUILD_DONE\t')]
    starts = [line for line in lines if line.startswith('CALCULATE_START\t')]
    completions = [line for line in lines if line.startswith('CALCULATE_DONE\t')]
    if len(builds) != 1 or starts != [f'CALCULATE_START\t{test_name}'] or len(completions) != 1:
        raise AssertionError(f'{project}: missing or duplicate phase markers:\n{output}')
    done = completions[0].split('\t')
    if len(done) != 4 or done[1] != test_name:
        raise AssertionError(f'{project}: unexpected completion: {completions[0]}')
    calls = []
    for line in lines:
        if not line.startswith('UNRESOLVED\t'):
            continue
        fields = line.split('\t', 7)
        if len(fields) != 8 or fields[1] != test_name:
            raise AssertionError(f'{project}: unexpected call: {line}')
        source = Path(fields[2])
        if not source.resolve().is_relative_to(project.resolve()):
            raise AssertionError(f'{project}: unexpected call source {source}')
        calls.append((source.name, int(fields[3]), fields[4], fields[5], fields[6]))
        if fields[6] == 'budget_exhausted':
            chain = json.loads(fields[7])
            if not chain or chain[0].get('reason') != 'budget_exhausted' or chain[0].get('workLimit') != work_budget:
                raise AssertionError(f'{project}: invalid budget trace: {fields[7]}')
            phases = chain[0].get('workByPhase', {})
            if not phases or sum(phases.values()) != work_budget:
                raise AssertionError(f'{project}: unexpected budget phase accounting: {phases}')
    if int(done[2]) != len(calls):
        raise AssertionError(f'{project}: reported call count differs from returned calls')
    return calls, int(done[3])

def check(project, test_name, budget, expected):
    output = run(command(project, budget))
    calls, calc_ms = parse_output(output, project, test_name, budget or DEFAULT_BUDGET)
    if Counter(calls) != Counter(expected):
        raise AssertionError(f'{project}, budget={budget}: expected {expected}, got {calls}\n{output}')
    return calc_ms

for name, (test_name, action, default, comparisons) in CASES.items():
    project = HERE / 'projects' / name
    robot(project, test_name, action)
    calc_ms = check(project, test_name, None, default)
    results = [f'default={len(default)} calls ({calc_ms} ms calculation)']
    for budget, expected in comparisons.items():
        elapsed = check(project, test_name, budget, expected)
        results.append(f'{budget}={len(expected)} calls ({elapsed} ms calculation)')
    print(f'{name}: Robot passed ({action[2]} target executions); ' + '; '.join(results), flush=True)

if args.stress:
    project = HERE / 'projects' / 'arithmetic_16'
    test_name = CASES['arithmetic_16'][0]
    cmd = command(project, 1_000_000_000)
    log = OUT / 'arithmetic-16-billion-stress.log'
    try:
        result = subprocess.run(cmd, cwd=ROOT, env=env, stdout=subprocess.PIPE, stderr=subprocess.STDOUT,
                                text=True, encoding='utf-8', errors='replace', timeout=args.stress_timeout)
        output = result.stdout
        log.write_text(output, encoding='utf-8')
        if 'BUILD_DONE\t' not in output or f'CALCULATE_START\t{test_name}' not in output or 'BUILD_DIAGNOSTIC\t' in output:
            raise RuntimeError(f'Stress failed before calculation or produced a build diagnostic:\n{output}')
        marker = f'CALCULATE_FAILURE\t{test_name}\tjava.lang.OutOfMemoryError\t'
        if result.returncode == 2 and marker in output:
            print(f'arithmetic_16: calculation raised OutOfMemoryError; full output: {log}', flush=True)
        elif result.returncode == 0:
            calls, ms = parse_output(output, project, test_name, 1_000_000_000)
            print(f'arithmetic_16: calculation completed in {ms} ms with {len(calls)} unresolved calls; output: {log}', flush=True)
            if args.expect_oom:
                raise AssertionError('Expected OutOfMemoryError, but calculation completed')
        else:
            raise RuntimeError(f'Unexpected stress process result {result.returncode}:\n{output}')
    except subprocess.TimeoutExpired as error:
        output = error.stdout or b''
        if isinstance(output, bytes):
            output = output.decode('utf-8', errors='replace')
        log.write_text(output, encoding='utf-8')
        if 'BUILD_DONE\t' not in output or f'CALCULATE_START\t{test_name}' not in output:
            raise RuntimeError(f'Stress timed out before calculation started:\n{output}') from error
        print(f'arithmetic_16: process exceeded {args.stress_timeout} s after calculation started; partial output: {log}', flush=True)
        if args.expect_oom:
            raise AssertionError('Expected OutOfMemoryError, but the process timed out') from error
