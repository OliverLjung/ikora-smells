"""Check Robot execution and Ikora's call-resolution and work-budget observations."""
from pathlib import Path
import argparse
import os
import subprocess
import sys
from robot.api import ExecutionResult, ResultVisitor

HERE = Path(__file__).resolve().parent
ROOT = next(p for p in Path(__file__).resolve().parents if (p / "pom.xml").is_file())
OUT = ROOT / 'target' / 'dec03-control-extensions-verification'
CLASSES = ROOT / 'target' / 'classes'
JAR = ROOT / 'target' / 'ikora-smells-0.1.20-SNAPSHOT-all.jar'
FLOW = HERE.parent / 'updated_flow_boundaries' / 'FlowProbe.java'
PHASE = HERE.parent / 'nested_arithmetic_limits' / 'ArithmeticPhaseProbe.java'
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('--stress', action='store_true', help='run 16-level cases with a one-billion-unit budget')
parser.add_argument('--stress-timeout', type=int, default=20, help='whole-process timeout in seconds (default: 20)')
args = parser.parse_args()
if args.stress_timeout <= 0: parser.error('--stress-timeout must be positive')
if not CLASSES.is_dir() or not JAR.is_file(): raise SystemExit('Build classes and the standalone JAR first.')
OUT.mkdir(parents=True, exist_ok=True)
env = os.environ.copy()
for key in ('IKORA_ANALYSIS_WORK_BUDGET', 'JAVA_TOOL_OPTIONS', '_JAVA_OPTIONS', 'JDK_JAVA_OPTIONS'):
    env.pop(key, None)
env['PYTHONDONTWRITEBYTECODE'] = '1'

def run(cmd, timeout=90):
    p = subprocess.run(list(map(str, cmd)), cwd=ROOT, env=env, stdout=subprocess.PIPE,
                       stderr=subprocess.STDOUT, encoding='utf-8', errors='replace', timeout=timeout)
    if p.returncode or '[ ERROR ]' in p.stdout:
        raise RuntimeError(f'Command failed ({p.returncode}): {cmd}\n{p.stdout}')
    return p.stdout

cp = os.pathsep.join(map(str, (CLASSES, JAR)))
run(['javac', '-encoding', 'UTF-8', '-cp', cp, '-d', OUT, FLOW, PHASE])
cp = os.pathsep.join((str(OUT), cp))
java = ['java', '-XX:ActiveProcessorCount=2', '-Xmx768m', f'-Dikora.libdoc.python={sys.executable}',
        f'-Dikora.libdoc.cache={OUT / "cache"}']

def robot(suite, label, expected_count=None):
    output = OUT / (label + '.xml')
    run([sys.executable, '-m', 'robot', '--output', output, '--log', 'NONE',
         '--report', 'NONE', '--console', 'quiet', suite])
    result = ExecutionResult(str(output))
    if result.statistics.total.failed: raise AssertionError(f'Robot test failed: {suite}')
    if expected_count is not None:
        class Counter(ResultVisitor):
            hits = 0
            def start_keyword(self, keyword):
                if keyword.name == 'Target Action': self.hits += 1
        counter = Counter()
        result.visit(counter)
        if counter.hits != expected_count: raise AssertionError(f'{suite}: got {counter.hits} Target Action calls')

robot(HERE / 'cases.robot', 'cases')
out = run([*java, '-cp', cp, 'FlowProbe', HERE / 'cases.robot'])
tests = [line.split('\t')[1] for line in out.splitlines() if line.startswith('TEST\t')]
expected = {'List Slice Tail Step', 'List Slice Reverse Empty Bound', 'Nested List Loop Zip',
            'Dictionary Lookup With Variable Key', 'Try Finally Assigns Variable', 'Loop Scoped VAR',
            'Conditional Return From Keyword', 'String Get Lines Matching Pattern',
            'Collection Dictionary Items', 'Loop Exit On Condition'}
calls = [line for line in out.splitlines() if line.startswith('UNRESOLVED\t')]
errors = [line for line in out.splitlines() if line.startswith('ERROR\t')]
wanted = {'UNRESOLVED\tString Get Lines Matching Pattern\t${target}\tkeyword_not_found\tnull\tTarget Action${',
          'UNRESOLVED\tCollection Dictionary Items\t${pairs}[1]\tdynamic_target\tlibrary_return\t'}
if len(tests) != len(expected) or set(tests) != expected or set(calls) != wanted or len(calls) != 2 or len(errors) != 1 or not errors[0].endswith('Found no match to resolve symbol: ${target}'):
    raise AssertionError('Unexpected Ikora output:\n' + out)
print('cases.robot: 10 Robot tests pass, two unresolved calls and one builder diagnostic', flush=True)

def check_chain(name, budget, count):
    suite = HERE / 'stress' / name / 'suite.robot'
    command = [*java]
    if budget is not None: command.append(f'-Dikora.analysis.workBudget={budget}')
    out = run([*command, '-cp', cp, 'ArithmeticPhaseProbe', suite])
    lines = [line.split('\t') for line in out.splitlines() if line.startswith('UNRESOLVED\t')]
    if 'BUILD_DIAGNOSTIC\t' in out or f'CALCULATE_DONE\tChain {name}\t{count}\t' not in out or len(lines) != count:
        raise AssertionError(f'{name} budget={budget}:\n{out}')
    for fields in lines:
        if fields[1] != 'Chain ' + name or fields[4:7] != ['${target}', 'dynamic_target', 'budget_exhausted']:
            raise AssertionError(f'Unexpected unresolved call: {fields[:7]}')
    if count == 2:
        actual = {(Path(f[2]).name, int(f[3])) for f in lines}
        want = {('suite.robot', 7), ('chain.resource', 187 if name.endswith('_16') else 143)}
        if actual != want: raise AssertionError(f'Unexpected locations: {actual}, wanted {want}')

for name in ('comparison_12', 'modulo_12', 'power_12', 'modulo_16', 'power_16'):
    suite = HERE / 'stress' / name / 'suite.robot'
    robot(suite, name, 3)
    check_chain(name, None, 0 if name == 'comparison_12' else 2)
    if name in ('modulo_12', 'power_12'):
        check_chain(name, 1_000_000, 1)
        check_chain(name, 10_000_000, 0)
    print(name + ': Robot execution and bounded Ikora checks passed', flush=True)

if args.stress:
    for name in ('modulo_16', 'power_16'):
        suite = HERE / 'stress' / name / 'suite.robot'
        cmd = [*java, '-Dikora.analysis.workBudget=1000000000', '-cp', cp, 'ArithmeticPhaseProbe', suite]
        try:
            p = subprocess.run(list(map(str, cmd)), cwd=ROOT, env=env, stdout=subprocess.PIPE,
                               stderr=subprocess.STDOUT, encoding='utf-8', errors='replace', timeout=args.stress_timeout)
            output = p.stdout
            outcome = f'exit {p.returncode}'
        except subprocess.TimeoutExpired as exc:
            output = exc.stdout or b''
            if isinstance(output, bytes): output = output.decode('utf-8', 'replace')
            outcome = f'whole-process timeout after {args.stress_timeout}s'
        (OUT / (name + '-stress.log')).write_text(output, encoding='utf-8')
        phase = 'calculation started' if f'CALCULATE_START\tChain {name}' in output else 'calculation not confirmed started'
        print(f'{name}: {outcome}; {phase}; details in {OUT / (name + "-stress.log")}', flush=True)

