"""Verify passing Robot tests and Ikora dynamic-target, import, and budget results."""
from pathlib import Path
import os
import subprocess
import sys
from robot.api import get_model

HERE = Path(__file__).resolve().parent
ROOT = next(p for p in Path(__file__).resolve().parents if (p / "pom.xml").is_file())
OUT = ROOT / 'target' / 'dec01-broad-values-verification'
CLASSES = ROOT / 'target' / 'classes'
JAR = ROOT / 'target' / 'ikora-smells-0.1.20-SNAPSHOT-all.jar'
PROBE = HERE.parent / 'updated_flow_boundaries' / 'FlowProbe.java'

def dynamic(token, origin):
    return (token, 'dynamic_target', origin, '')

DYNAMIC = {
    'Python Random Choice': dynamic('${target}', 'unsupported_evaluate'),
    'Python Datetime Format': dynamic('${target}', 'unsupported_evaluate'),
    'Python Hash Digest': dynamic('${target}', 'unsupported_evaluate'),
    'Python Decimal Index': dynamic('${targets}[${i}]', 'unsupported_evaluate'),
    'Python Fraction Index': dynamic('${targets}[${i}]', 'unsupported_evaluate'),
    'Python Operator Methodcaller': dynamic('${target}', 'unsupported_evaluate'),
    'Python Partial Call': dynamic('${target}', 'unsupported_evaluate'),
    'Python Counter': dynamic('${target}', 'unsupported_evaluate'),
    'Python Dataclass Asdict': dynamic('${target}', 'unsupported_evaluate'),
    'Datetime Conversion': dynamic('${target}', 'library_return'),
    'String Set Lines': None,
    'Python String Join Control': None,
    'Python Max Key': None,
}
EXCEPTIONS = {
    'Regexp Exception Binding': dynamic('${message}', 'undefined_variable'),
    'Glob Exception Binding': dynamic('${message}', 'undefined_variable'),
    'Exact Exception Binding Control': None,
    'Exception Message Split': dynamic('${parts}[1]', 'library_return'),
}
# folder: missing keyword and whether Builder emits a missing-symbol diagnostic
IMPORTS = {
    'datetime_resource': ('Resource Marker', True),
    'python_date_resource': ('Resource Marker', True),
    'random_resource': ('Resource Marker', True),
    'operator_resource': ('Resource Marker', True),
    'counter_library': ('Launch Action', True),
    'datetime_alias': ('Year2024.Launch Action', False),
}
# Higher-budget unresolved call-site count (default count is one in every suite).
BUDGET = {'datetime24.robot': 0, 'xml24.robot': 0, 'collection24.robot': 0, 'unsupported_eval12.robot': 1}
if not CLASSES.is_dir() or not JAR.is_file():
    raise SystemExit('Build the working tree and standalone dependency JAR first.')
OUT.mkdir(parents=True, exist_ok=True)
env = os.environ.copy()
env.pop('IKORA_ANALYSIS_WORK_BUDGET', None)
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

def robot(suite, expected):
    names = [item.name for section in get_model(str(suite)).sections
             if section.__class__.__name__ == 'TestCaseSection' for item in section.body]
    if len(names) != len(set(names)) or set(names) != set(expected):
        raise AssertionError(f'{suite}: unexpected Robot tests {names}')
    for test in names:
        run([sys.executable, '-m', 'robot', '--loglevel', 'NONE', '--output', 'NONE',
             '--log', 'NONE', '--report', 'NONE', '--console', 'quiet', '--test', test, str(suite)], timeout=180)

def ikora(suite, expected, errors=(), budget=None):
    cmd = ['java', '-XX:ActiveProcessorCount=2', '-Xmx1g', f'-Dikora.libdoc.python={sys.executable}',
           f'-Dikora.libdoc.cache={OUT / "cache"}']
    if budget is not None:
        cmd.append(f'-Dikora.analysis.workBudget={budget}')
    output = run([*cmd, '-cp', cp, 'FlowProbe', str(suite)])
    tests, found_errors, calls = [], [], []
    for line in output.splitlines():
        fields = line.split('\t')
        if fields[0] == 'TEST': tests.append(fields[1])
        if fields[0] == 'ERROR': found_errors.append(fields[-1])
        if fields[0] == 'UNRESOLVED': calls.append(tuple(fields[1:]))
    want_calls = [entry for test, values in expected.items() for entry in values]
    if (len(tests) != len(expected) or set(tests) != set(expected)
            or sorted(calls) != sorted(want_calls) or sorted(found_errors) != sorted(errors)):
        raise AssertionError(f'{suite}, budget={budget}: unexpected Ikora output:\n{output}\nExpected {want_calls}; errors {errors}')

def entries(values):
    return {name: [] if value is None else [(name, *value)] for name, value in values.items()}

suite = HERE / 'dynamic.robot'
robot(suite, DYNAMIC)
ikora(suite, entries(DYNAMIC))
print('dynamic.robot: 13 Robot tests passed; 10 unresolved dynamic targets', flush=True)
suite = HERE / 'exception_binding.robot'
robot(suite, EXCEPTIONS)
ikora(suite, entries(EXCEPTIONS))
print('exception_binding.robot: 4 Robot tests passed; 3 unresolved dynamic targets', flush=True)

for folder, (keyword, diagnostic) in IMPORTS.items():
    suite = HERE / 'imports' / folder / 'suite.robot'
    robot(suite, [folder])
    errors = [f'Found no match to resolve symbol: {keyword}'] if diagnostic else []
    ikora(suite, {folder: [(folder, keyword, 'keyword_not_found', 'null', keyword)]}, errors)
    print(f'{folder}: Robot passed; keyword_not_found reproduced', flush=True)
suite = HERE / 'imports' / 'literal_control' / 'suite.robot'
control = {'Literal Resource Import': [], 'Literal Library Alias': []}
robot(suite, control)
ikora(suite, control)
print('literal_control: both isolated Robot tests passed and resolved', flush=True)

for filename, raised_count in BUDGET.items():
    suite = HERE / 'budget' / filename
    robot(suite, ['Budget'])
    call = ('Budget', '${target}', 'dynamic_target', 'budget_exhausted', '')
    ikora(suite, {'Budget': [call]})
    ikora(suite, {'Budget': [call] * raised_count}, budget=1_000_000)
    print(f'{filename}: Robot passed; 1 default-budget site, {raised_count} at 1,000,000', flush=True)
