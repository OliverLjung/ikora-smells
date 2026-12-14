"""Run each Robot test independently and compare current Ikora results."""
from pathlib import Path
import os
import subprocess
import sys
from robot.api import get_model

HERE = Path(__file__).resolve().parent
ROOT = next(p for p in Path(__file__).resolve().parents if (p / "pom.xml").is_file())
OUT = ROOT / 'target' / 'runtime-data-dec01-verification'
CLASSES = ROOT / 'target' / 'classes'
JAR = ROOT / 'target' / 'ikora-smells-0.1.20-SNAPSHOT-all.jar'
PROBE = HERE.parent / 'updated_flow_boundaries' / 'FlowProbe.java'

def dynamic(token, origin):
    return (token, 'dynamic_target', origin, '')

DYNAMIC = {
    'Evaluate List Unpack': dynamic('${target}', 'unsupported_evaluate'),
    'Evaluate JSON Decoder': dynamic('${target}', 'unsupported_evaluate'),
    'Evaluate Bytes Decode': dynamic('${target}', 'unsupported_evaluate'),
    'Evaluate Regex Group': dynamic('${target}', 'unsupported_evaluate'),
    'Dict Pop Item': dynamic('${pair}[1]', 'unmodelled_call'),
    'List Pop Method': dynamic('${target}', 'unmodelled_call'),
    'String Regexp Capture': dynamic('${matches}[0]', 'library_return'),
    'List Count Lookup': dynamic('${values}[${i}]', 'library_return'),
    'Evaluate String Translate': None,
    'Dictionary Get With Default': None,
    'String Encoding Roundtrip': None,
}
IMPORTS = {
    'text_resource': 'Resource Marker',
    'binary_resource': 'Resource Marker',
    'lookup_library': 'Launch Action',
    'regexp_resource': 'Resource Marker',
    'eval_path_resource': 'Resource Marker',
}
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

def check(suite, expected, expected_errors=()):
    names = [item.name for section in get_model(str(suite)).sections
             if section.__class__.__name__ == 'TestCaseSection' for item in section.body]
    if len(names) != len(set(names)) or set(names) != set(expected):
        raise AssertionError(f'{suite}: unexpected Robot tests {names}')
    for test in names:
        run([sys.executable, '-m', 'robot', '--output', 'NONE', '--log', 'NONE',
             '--report', 'NONE', '--console', 'quiet', '--test', test, str(suite)])
    output = run(['java', '-XX:ActiveProcessorCount=2', '-Xmx1g', f'-Dikora.libdoc.python={sys.executable}',
                  f'-Dikora.libdoc.cache={OUT / "cache"}', '-cp', cp, 'FlowProbe', str(suite)])
    tests, errors, calls = [], [], {}
    for line in output.splitlines():
        fields = line.split('\t')
        if fields[0] == 'TEST': tests.append(fields[1])
        if fields[0] == 'ERROR': errors.append(fields[-1])
        if fields[0] == 'UNRESOLVED':
            if len(fields) != 6 or fields[1] in calls:
                raise AssertionError(f'{suite}: unexpected unresolved call:\n{output}')
            calls[fields[1]] = tuple(fields[2:])
    wanted = {name: result for name, result in expected.items() if result is not None}
    if (len(tests) != len(expected) or set(tests) != set(expected)
            or sorted(errors) != sorted(expected_errors) or calls != wanted):
        raise AssertionError(f'{suite}: expected {wanted}, errors {expected_errors}; got:\n{output}')
    print(f'{suite.relative_to(HERE)}: {len(names)} isolated Robot tests passed; {len(wanted)} unresolved', flush=True)

check(HERE / 'dynamic.robot', DYNAMIC)
for folder, keyword in IMPORTS.items():
    suite = HERE / 'imports' / folder / 'suite.robot'
    expected = {folder: (keyword, 'keyword_not_found', 'null', keyword)}
    check(suite, expected, [f'Found no match to resolve symbol: {keyword}'])
check(HERE / 'imports' / 'literal_control' / 'suite.robot',
      {'Literal Resource Import': None, 'Literal Library Alias': None})
