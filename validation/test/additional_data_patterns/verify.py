"""Verify passing Robot examples and their current Ikora diagnostics."""
from pathlib import Path
import os
import subprocess
import sys
from robot.api import get_model
try:
    import yaml  # Robot requires PyYAML for its YAML variable files.
except ImportError as error:
    raise SystemExit(f'Install PyYAML in the Robot interpreter: {error}')

HERE = Path(__file__).resolve().parent
ROOT = next(p for p in Path(__file__).resolve().parents if (p / "pom.xml").is_file())
OUT = ROOT / 'target' / 'additional-data-patterns-verification'
CLASSES = ROOT / 'target' / 'classes'
JAR = ROOT / 'target' / 'ikora-smells-0.1.20-SNAPSHOT-all.jar'
PROBE = HERE.parent / 'updated_flow_boundaries' / 'FlowProbe.java'
# A non-None entry is (unresolved keyword token, resolution reason, origin, attempted names).
def dynamic(token, origin):
    return (token, 'dynamic_target', origin, '')
EXPECTED = {
    'mutations.robot': {
        'Append Expanded List': dynamic('${targets}[0]', 'other'),
        'Append Scalar Control': None,
        'Append Nested List': dynamic('${outer}[0][1]', 'other'),
        'Set Nested List Value': dynamic('${outer}[0][0]', 'other'),
        'Set Nested Dictionary Value': dynamic('${outer}[inner][target]', 'other'),
        'Nested Dict Assignment': dynamic('${outer}[inner][target]', 'unknown_input'),
        'Remove Nested List': dynamic('${outer}[0][0]', 'other'),
        'Reverse Nested List': dynamic('${outer}[0][0]', 'other'),
        'Set Variable List Slice': dynamic('${targets}[0]', 'unknown_input'),
    },
    'yaml_variables/suite.robot': {
        'YAML Merge String Key Control': None,
        'YAML Integer Key': dynamic('${INTEGER_KEYS}[${1}]', 'undefined_variable'),
        'YAML Boolean Key': dynamic('${BOOLEAN_KEYS}[${True}]', 'undefined_variable'),
        'YAML Float Key': dynamic('${FLOAT_KEYS}[${1.5}]', 'undefined_variable'),
        'YAML Null Key': dynamic('${NULL_KEYS}[${None}]', 'undefined_variable'),
    },
    'python_variables/suite.robot': {
        'Python Object Attribute': dynamic('${BOX.name}', 'other'),
        'Python Object Property': dynamic('${BOX.target}', 'other'),
        'Python Simple Namespace': dynamic('${SIMPLE.name}', 'other'),
        'Python Named Tuple': dynamic('${RECORD.name}', 'other'),
        'Python Dictionary Control': None,
    },
}
if not CLASSES.is_dir() or not JAR.is_file():
    raise SystemExit('Build the working tree and standalone dependency JAR first.')
OUT.mkdir(parents=True, exist_ok=True)
env = os.environ.copy()
env.pop('IKORA_ANALYSIS_WORK_BUDGET', None)
env['PYTHONDONTWRITEBYTECODE'] = '1'

def run(args):
    result = subprocess.run(args, cwd=ROOT, env=env, stdout=subprocess.PIPE,
                            stderr=subprocess.STDOUT, text=True, encoding='utf-8',
                            errors='replace', timeout=60)
    if result.returncode or '[ ERROR ]' in result.stdout:
        raise RuntimeError(f'{args}: exit {result.returncode}\n{result.stdout}')
    return result.stdout

cp = os.pathsep.join(map(str, (CLASSES, JAR)))
run(['javac', '-encoding', 'UTF-8', '-cp', cp, '-d', str(OUT), str(PROBE)])
cp = os.pathsep.join((str(OUT), cp))
for name, expected in EXPECTED.items():
    suite = HERE / name
    names = [item.name for section in get_model(str(suite)).sections
             if section.__class__.__name__ == 'TestCaseSection' for item in section.body]
    if len(names) != len(set(names)) or set(names) != set(expected):
        raise AssertionError(f'{suite}: unexpected Robot test names: {names}')
    for test in names:
        run([sys.executable, '-m', 'robot', '--output', 'NONE', '--log', 'NONE',
             '--report', 'NONE', '--console', 'quiet', '--test', test, str(suite)])
    output = run(['java', '-XX:ActiveProcessorCount=2', f'-Dikora.libdoc.python={sys.executable}',
                  f'-Dikora.libdoc.cache={OUT / "cache"}', '-cp', cp, 'FlowProbe', str(suite)])
    tests, errors, unresolved = [], [], {}
    for line in output.splitlines():
        fields = line.split('\t')
        if fields[0] == 'ERROR': errors.append(fields[-1])
        if fields[0] == 'TEST': tests.append(fields[1])
        if fields[0] == 'UNRESOLVED':
            if len(fields) != 6 or fields[1] in unresolved:
                raise AssertionError(f'{suite}: unexpected unresolved call:\n{output}')
            unresolved[fields[1]] = tuple(fields[2:])
    wanted = {test: value for test, value in expected.items() if value is not None}
    if errors or len(tests) != len(expected) or set(tests) != set(expected) or unresolved != wanted:
        raise AssertionError(f'{suite}: expected {wanted}, found {unresolved}; errors {errors}\n{output}')
    print(f'{name}: {len(names)} isolated Robot tests passed; {len(wanted)} unresolved calls reproduced')
