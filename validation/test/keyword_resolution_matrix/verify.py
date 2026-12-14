"""Verify passing Robot examples and Ikora's observed resolution results."""
from collections import Counter
from pathlib import Path
import argparse
import os
import subprocess
import sys
from robot.api import ExecutionResult, ResultVisitor

HERE = Path(__file__).resolve().parent
ROOT = next(p for p in Path(__file__).resolve().parents if (p / "pom.xml").is_file())
OUT = ROOT / 'target' / 'dec08-resolution-matrix-verification'
CLASSES = ROOT / 'target' / 'classes'
JAR = ROOT / 'target' / 'ikora-smells-0.1.20-SNAPSHOT-all.jar'
FLOW = HERE.parent / 'updated_flow_boundaries' / 'FlowProbe.java'
PHASE = HERE.parent / 'nested_arithmetic_limits' / 'ArithmeticPhaseProbe.java'
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('--stress', action='store_true', help='also run high-budget sixteen-transition cases')
parser.add_argument('--stress-timeout', type=int, default=20, help='whole-process timeout in seconds (default: 20)')
args = parser.parse_args()
if args.stress_timeout <= 0: parser.error('--stress-timeout must be positive')
if not CLASSES.is_dir() or not JAR.is_file(): raise SystemExit('Build target/classes and the standalone JAR first.')
OUT.mkdir(parents=True, exist_ok=True)
env = os.environ.copy()
for key in ('IKORA_ANALYSIS_WORK_BUDGET', 'JAVA_TOOL_OPTIONS', '_JAVA_OPTIONS', 'JDK_JAVA_OPTIONS',
            'IKORA_MATRIX_ABSENT_442188', 'IKORA_MATRIX_PATH_ABSENT_442188'):
    env.pop(key, None)
env['PYTHONDONTWRITEBYTECODE'] = '1'

def run(cmd, timeout=90):
    try:
        result = subprocess.run(list(map(str, cmd)), cwd=ROOT, env=env, stdout=subprocess.PIPE,
                                stderr=subprocess.STDOUT, encoding='utf-8', errors='replace', timeout=timeout)
    except subprocess.TimeoutExpired as exc:
        raise RuntimeError(f'Process exceeded {timeout} seconds: {cmd}') from exc
    if result.returncode or '[ ERROR ]' in result.stdout:
        raise RuntimeError(f'Command failed ({result.returncode}): {cmd}\n{result.stdout}')
    return result.stdout

classpath = os.pathsep.join(map(str, (CLASSES, JAR)))
run(['javac', '-encoding', 'UTF-8', '-cp', classpath, '-d', OUT, FLOW, PHASE])
classpath = os.pathsep.join((str(OUT), classpath))
java = ['java', '-XX:ActiveProcessorCount=2', '-Xmx768m', f'-Dikora.libdoc.python={sys.executable}',
        f'-Dikora.libdoc.cache={OUT / "cache"}']

def robot(suite, test=None, counter=False, expected_tests=1):
    output = OUT / 'robot-output.xml'
    command = [sys.executable, '-m', 'robot', '--output', output, '--log', 'NONE',
               '--report', 'NONE', '--console', 'quiet']
    if test: command.extend(['--test', test])
    run([*command, suite])
    result = ExecutionResult(str(output))
    if result.statistics.total.failed: raise AssertionError(f'Robot test failed: {suite}')
    if result.statistics.total.total != expected_tests:
        raise AssertionError(f'{suite}: expected {expected_tests} Robot tests, got {result.statistics.total.total}')
    if counter:
        class CounterVisitor(ResultVisitor):
            hits = 0
            def start_keyword(self, keyword):
                if keyword.name == 'Target Action': self.hits += 1
        visitor = CounterVisitor()
        result.visit(visitor)
        if visitor.hits != 3: raise AssertionError(f'{suite}: expected three Target Action executions, got {visitor.hits}')

def ikora(suite, expected, diagnostics=(), budget=None):
    command = [*java]
    if budget is not None: command.append(f'-Dikora.analysis.workBudget={budget}')
    output = run([*command, '-cp', classpath, 'FlowProbe', suite])
    tests, calls, errors = [], [], []
    for line in output.splitlines():
        fields = line.split('\t')
        if fields[0] == 'TEST': tests.append(fields[1])
        elif fields[0] == 'UNRESOLVED': calls.append(tuple(fields[1:]))
        elif fields[0] == 'ERROR': errors.append(fields[-1])
    wanted = [(name, *entry) for name, entries in expected.items() for entry in entries]
    if len(tests) != len(expected) or set(tests) != set(expected) or Counter(calls) != Counter(wanted) or Counter(errors) != Counter(diagnostics):
        raise AssertionError(f'Unexpected Ikora output for {suite}, budget={budget}:\n{output}\nExpected {wanted}, diagnostics {diagnostics}')

def dynamic(token, origin): return (token, 'dynamic_target', origin, '')
def missing(token, target): return (token, 'keyword_not_found', 'null', target)

def suite_expectations(failures, controls):
    return {**{name: [call] for name, call in failures.items()}, **{name: [] for name in controls}}

cases_fail = {
    'Collection Count Target': dynamic('${items}[${index}]', 'library_return'),
    'String Get Line': missing('${target}', '}Target Action'),
    'Evaluation Base85': dynamic('${target}', 'unsupported_evaluate'),
    'Call Method Dict Pop': dynamic('${target}', 'unmodelled_call'),
    'Call Method Partition': dynamic('${parts}[2]', 'unmodelled_call'),
}
cases_controls = ['String Casefold Python', 'String Split Lines', 'String Replace Regexp', 'String Capitalize Words',
    'Dictionary Remove Returns', 'Collection List Insert', 'Collection Combine', 'Collection Slice Negative',
    'Xml Tag Value', 'Xml Attribute Value', 'Evaluate Bytes Join', 'Evaluate Map Character', 'Evaluate Format Map',
    'Evaluate String Slice Reverse', 'Evaluate Tuple Join', 'Call Method List Pop', 'Run Keyword Return Try',
    'Set Suite Variable From Keyword', 'Set Test Variable In Finally', 'Nested Variables File', 'Key Variable File',
    'For In Enumerate Slice', 'For In Zip Fill', 'Error Status Message', 'Try Except Message']
robot(HERE / 'candidates.robot', expected_tests=30)
ikora(HERE / 'candidates.robot', suite_expectations(cases_fail, cases_controls), ['Found no match to resolve symbol: ${target}'])
print('candidates: 30 Robot tests; 5 unresolved calls', flush=True)

library_fail = {
    'Library List Return': dynamic('${targets}[0]', 'library_return'),
    'Library Generator Iteration': dynamic('${target}', 'unknown_loop_iterable'),
    'Library Return In Setup': dynamic('${target}', 'library_return'),
    'OS Environment Default': dynamic('${target}', 'environment_value'),
    'Get Match Object Group': dynamic('Target ${suffix}', 'unmodelled_call'),
    'Call Method String Format Map': dynamic('${target}', 'unmodelled_call'),
    'Library Return In Test Teardown': dynamic('${target}', 'library_return'),
    'String Split From Right': dynamic('${parts}[1]', 'library_return'),
    'Library Scalar Return': dynamic('${target}', 'library_return'),
    'Library Dictionary Return': dynamic('${mapping}[target]', 'library_return'),
    'Evaluate URL Unquote': dynamic('${target}', 'unsupported_evaluate'),
    'XML XPath Text': dynamic('${target}', 'library_return'),
    'Evaluate Unicode Name': dynamic('${target}', 'unsupported_evaluate'),
}
library_controls = ['String Remove Suffix', 'Call Method Dictionary Set Default', 'Evaluate Regex Sub',
    'DateTime Formatting', 'String Get Lines Pattern', 'Evaluate JSON Loads', 'Evaluate Operator Itemgetter',
    'Evaluate String Template', 'Evaluate Itertools Chain', 'XML Element To String', 'Evaluate Base64 Decode',
    'Library Return In Template']
robot(HERE / 'library_cases.robot', expected_tests=25)
ikora(HERE / 'library_cases.robot', suite_expectations(library_fail, library_controls))
print('library cases: 25 Robot tests; 13 unresolved calls', flush=True)

exceptions = ['Regex Handler Bound Message', 'Glob Handler Bound Message', 'Starts Handler Bound Message',
              'Exact Handler Bound Message', 'Glob Handler Split Message']
robot(HERE / 'exceptions.robot', expected_tests=5)
ikora(HERE / 'exceptions.robot', {name: [] for name in exceptions})
print('exception handlers: 5 Robot tests; all resolve', flush=True)

loop_fail = {'While Assignment At End': dynamic('${target}', 'unknown_input'),
             'For Large Range Dispatch': dynamic('${target}', 'loop_limit')}
loop_controls = ['While Twenty Iterations', 'While Twenty Dynamic Calls', 'Nested Four Loops',
                 'While Counter Condition Target']
robot(HERE / 'loops.robot', expected_tests=6)
ikora(HERE / 'loops.robot', suite_expectations(loop_fail, loop_controls))
print('loops: 6 Robot tests; 2 unresolved calls', flush=True)

amb_fail = {
    'Runtime Library Order From Library Return': missing('Library Shared', 'Library Shared'),
    'Runtime Resource Order From Library Return': missing('Resource Shared', 'Resource Shared'),
    'Search Order Through User Keyword': missing('Library Shared', 'Library Shared'),
    'Search Order Through Dynamic Wrapper': missing('Library Shared', 'Library Shared'),
    'Caught Ambiguous Library Keyword': missing('Library Shared', 'Library Shared'),
    'Caught Ambiguous Resource Keyword': missing('Resource Shared', 'Resource Shared'),
}
amb_controls = ['Search Order In Conditional', 'Explicitly Qualified Library Control']
amb = suite_expectations(amb_fail, amb_controls)
for test in amb: robot(HERE / 'ambiguity' / 'suite.robot', test)
ikora(HERE / 'ambiguity' / 'suite.robot', amb, ['Found no match to resolve symbol: Library Shared'] * 4)
print('ambiguity: 8 isolated Robot tests; 6 unresolved calls', flush=True)

imports = {
    'runtime_env_default': (True, True), 'runtime_eval_path': (True, True),
    'runtime_for_method': (True, False), 'runtime_if_length': (True, False),
    'runtime_method_path': (True, True), 'runtime_split_path': (True, True),
    'runtime_if_simple': (False, False), 'runtime_library_value': (False, False),
    'runtime_literal': (False, False), 'runtime_try_else': (False, False),
    'runtime_try_finally': (False, False), 'runtime_xml_path': (False, False),
}
for name, (unresolved, diagnostic) in imports.items():
    suite = HERE / 'imports' / name / 'suite.robot'
    robot(suite)
    ikora(suite, {'Import ' + name: [missing('Resource Marker', 'Resource Marker')] if unresolved else []},
          ['Found no match to resolve symbol: Resource Marker'] if diagnostic else [])
print('imports: 12 isolated Robot tests; 6 unresolved calls', flush=True)

stress = {'absolute_12': 2, 'dict_membership_12': 2, 'shift_12': 2,
          'absolute_16': 2, 'dict_membership_16': 2, 'shift_16': 2,
          'chained_12': 0, 'floor_div_12': 0, 'is_none_12': 0, 'tuple_membership_12': 0}
for name, count in stress.items():
    suite = HERE / 'stress' / name / 'suite.robot'
    robot(suite, counter=True)
    ikora(suite, {'Chain ' + name: [dynamic('${target}', 'budget_exhausted')] * count})
    if name in ('absolute_12', 'dict_membership_12', 'shift_12'):
        ikora(suite, {'Chain ' + name: [dynamic('${target}', 'budget_exhausted')]}, budget=1_000_000)
        ikora(suite, {'Chain ' + name: []}, budget=10_000_000)
    print(name + ': Robot execution and bounded analysis verified', flush=True)

if args.stress:
    for name in ('absolute_16', 'dict_membership_16', 'shift_16'):
        suite = HERE / 'stress' / name / 'suite.robot'
        cmd = [*java, '-Dikora.analysis.workBudget=1000000000', '-cp', classpath, 'ArithmeticPhaseProbe', suite]
        try:
            result = subprocess.run(list(map(str, cmd)), cwd=ROOT, env=env, stdout=subprocess.PIPE,
                                    stderr=subprocess.STDOUT, encoding='utf-8', errors='replace', timeout=args.stress_timeout)
            output, outcome = result.stdout, f'exit {result.returncode}'
        except subprocess.TimeoutExpired as exc:
            output = exc.stdout or b''
            if isinstance(output, bytes): output = output.decode('utf-8', 'replace')
            outcome = f'whole-process timeout after {args.stress_timeout}s'
        log = OUT / (name + '-stress.log')
        log.write_text(output, encoding='utf-8')
        phase = 'calculation started' if f'CALCULATE_START\tChain {name}' in output else 'calculation not confirmed started'
        print(f'{name}: {outcome}; {phase}; log: {log}', flush=True)
