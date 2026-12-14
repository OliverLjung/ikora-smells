"""Verify nested resource workloads and optionally probe one-billion-unit performance."""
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
OUT = ROOT / 'target' / 'nested-resource-flow-budget-verification'
CLASSES = ROOT / 'target' / 'classes'
JAR = ROOT / 'target' / 'ikora-smells-0.1.20-SNAPSHOT-all.jar'
PROBE = HERE / 'NestedPhaseProbe.java'
DEFAULT_BUDGET = 100_000
# Each event is (source filename, one-based line, resolution reason, origin).
def exhausted(source, line):
    return (source, line, 'dynamic_target', 'budget_exhausted')

def limited(source, line):
    return (source, line, 'analysis_limit', 'null')

# name: Robot test name, target execution count, default events, comparisons.
CASES = {
    'branch_control_3': ('Nested Resource Flow', 3, [], {1_000_000: []}),
    'branch_6': ('Nested Resource Flow', 3, [exhausted('suite.robot', 7), exhausted('layer2.resource', 17)], {1_000_000: []}),
    'branch_9': ('Nested Resource Flow', 3, [exhausted('suite.robot', 7), exhausted('layer2.resource', 28)],
                 {1_000_000: [exhausted('suite.robot', 7), exhausted('layer2.resource', 28)],
                  10_000_000: [exhausted('suite.robot', 7), exhausted('layer2.resource', 28)]}),
    'branch_12': ('Nested Resource Flow', 3, [exhausted('suite.robot', 7), exhausted('layer2.resource', 39)],
                  {10_000_000: [exhausted('suite.robot', 7), exhausted('layer2.resource', 39)]}),
    'linear_control_8': ('Linear While Chain', 2, [], {1_000_000: []}),
    'linear_16': ('Linear While Chain', 2, [exhausted('suite.robot', 7)],
                  {1_000_000: [exhausted('suite.robot', 7)], 10_000_000: []}),
    'linear_24': ('Linear While Chain', 2, [exhausted('suite.robot', 7)],
                  {10_000_000: [exhausted('suite.robot', 7)]}),
    'linear_64_limit': ('Linear While Chain', 2, [exhausted('suite.robot', 7), limited('layer2.resource', 146)],
                        {1_000_000: [exhausted('suite.robot', 7), limited('layer2.resource', 146)]}),
    'variable_false_6': ('Nested Resource Flow', 3, [exhausted('suite.robot', 7), exhausted('layer2.resource', 18)], {1_000_000: []}),
    'keyword_false_6': ('Nested Resource Flow', 3, [exhausted('suite.robot', 7)], {1_000_000: []}),
    'try_finally_12': ('Nested Resource Flow', 3, [exhausted('suite.robot', 7), exhausted('layer2.resource', 39)], {1_000_000: []}),
}
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('--stress', action='store_true', help='also run three bounded 1,000,000,000-unit probes')
parser.add_argument('--stress-timeout', type=int, default=30, help='whole Java process timeout in seconds (default: 30)')
args = parser.parse_args()
if args.stress_timeout <= 0:
    parser.error('--stress-timeout must be positive')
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

class TargetCounter(ResultVisitor):
    def __init__(self):
        self.hits = 0
    def start_keyword(self, keyword):
        if keyword.name == 'Target Action':
            self.hits += 1

def robot(project, test_name, target_hits):
    output = OUT / (project.name + '-robot.xml')
    run([sys.executable, '-m', 'robot', '--loglevel', 'NONE', '--output', str(output),
         '--log', 'NONE', '--report', 'NONE', '--console', 'quiet', str(project / 'suite.robot')])
    result = ExecutionResult(str(output))
    tests = list(result.suite.tests)
    if len(tests) != 1 or tests[0].name != test_name or tests[0].status != 'PASS':
        raise AssertionError(f'{project}: unexpected Robot results')
    visitor = TargetCounter()
    result.visit(visitor)
    if visitor.hits != target_hits:
        raise AssertionError(f'{project}: expected {target_hits} target executions, got {visitor.hits}')

def command(project, budget):
    cmd = ['java', '-XX:ActiveProcessorCount=2', '-Xmx768m', f'-Dikora.libdoc.python={sys.executable}',
           f'-Dikora.libdoc.cache={OUT / "cache"}']
    if budget is not None:
        cmd.append(f'-Dikora.analysis.workBudget={budget}')
    return [*cmd, '-cp', cp, 'NestedPhaseProbe', str(project / 'suite.robot')]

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
        if len(fields) != 8 or fields[1] != test_name or fields[4] != '${target}':
            raise AssertionError(f'{project}: unexpected call: {line}')
        source = Path(fields[2])
        if not source.resolve().is_relative_to(project.resolve()):
            raise AssertionError(f'{project}: unexpected call source {source}')
        calls.append((source.name, int(fields[3]), fields[5], fields[6]))
        if fields[6] == 'budget_exhausted':
            chain = json.loads(fields[7])
            if not chain or chain[0].get('reason') != 'budget_exhausted' or chain[0].get('workLimit') != work_budget:
                raise AssertionError(f'{project}: invalid budget trace: {fields[7]}')
            phases = chain[0].get('workByPhase', {})
            if phases.get('unknown_effects', 0) <= 0 or sum(phases.values()) != work_budget:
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

for name, (test_name, hits, default, comparisons) in CASES.items():
    project = HERE / 'projects' / name
    robot(project, test_name, hits)
    calc_ms = check(project, test_name, None, default)
    results = [f'default={len(default)} calls ({calc_ms} ms calculation)']
    for budget, expected in comparisons.items():
        elapsed = check(project, test_name, budget, expected)
        results.append(f'{budget}={len(expected)} calls ({elapsed} ms calculation)')
    print(f'{name}: Robot passed ({hits} target executions); ' + '; '.join(results), flush=True)

if args.stress:
    for name in ('branch_9', 'branch_12', 'linear_24'):
        project = HERE / 'projects' / name
        test_name = CASES[name][0]
        cmd = command(project, 1_000_000_000)
        try:
            output = run(cmd, timeout=args.stress_timeout)
            calls, calc_ms = parse_output(output, project, test_name, 1_000_000_000)
            print(f'{name}: 1,000,000,000-unit calculation completed in {calc_ms} ms with {len(calls)} unresolved calls', flush=True)
        except subprocess.TimeoutExpired as error:
            output = error.stdout or b''
            if isinstance(output, bytes):
                output = output.decode('utf-8', errors='replace')
            if 'BUILD_DONE\t' not in output or f'CALCULATE_START\t{test_name}' not in output:
                raise RuntimeError(f'{name}: timeout before calculation started:\n{output}') from error
            print(f'{name}: 1,000,000,000-unit process exceeded {args.stress_timeout} s after calculation started', flush=True)
