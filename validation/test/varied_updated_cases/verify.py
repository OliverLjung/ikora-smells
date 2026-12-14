"""Check isolated Robot execution and exact Ikora diagnostic outcomes."""
from pathlib import Path
import os
import subprocess
import sys
from robot.api import get_model

HERE = Path(__file__).resolve().parent
ROOT = next(p for p in Path(__file__).resolve().parents if (p / "pom.xml").is_file())
OUT = ROOT / 'target' / 'varied-updated-cases-verification'
CLASSES = ROOT / 'target' / 'classes'
JAR = ROOT / 'target' / 'ikora-smells-0.1.20-SNAPSHOT-all.jar'
PROBE = HERE.parent / 'updated_flow_boundaries' / 'FlowProbe.java'
DISPATCH = {
    'List Slice Variable Step': ('${target}', 'dynamic_target', 'undefined_variable', ''),
    'List Slice Negative Step': ('${target}', 'dynamic_target', 'unknown_loop_iterable', ''),
    'List Slice Positive Step': ('${target}', 'dynamic_target', 'unknown_loop_iterable', ''),
    'List Slice Literal Control': None,
    'Evaluate Slice Object': ('${target}', 'dynamic_target', 'unsupported_evaluate', ''),
    'String Fetch Between': ('${target}', 'dynamic_target', 'library_return', ''),
}
# folder: test name, unresolved call (or None), whether a builder missing-symbol error is emitted
IMPORTS = {
    'import_in_while': ('Import In While', None, False),
    'import_try_else': ('Import Try Else', 'Resource Marker', False),
    'import_user_returned_path': ('Import User Returned Path', 'Resource Marker', True),
    'import_path_join': ('Import Path Join', 'Resource Marker', True),
    'import_path_normalization': ('Import Path Normalization', 'Resource Marker', True),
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

def check(suite, expected, error_message=None):
    names = [item.name for section in get_model(str(suite)).sections
             if section.__class__.__name__ == 'TestCaseSection' for item in section.body]
    if len(names) != len(set(names)) or set(names) != set(expected):
        raise AssertionError(f'{suite}: unexpected Robot test names {names}')
    for name in names:
        run([sys.executable, '-m', 'robot', '--output', 'NONE', '--log', 'NONE',
             '--report', 'NONE', '--console', 'quiet', '--test', name, str(suite)])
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
    wanted_errors = [error_message] if error_message else []
    if errors != wanted_errors or len(tests) != len(expected) or set(tests) != set(expected):
        raise AssertionError(f'{suite}: unexpected Ikora errors or test names:\n{output}')
    wanted = {name: result for name, result in expected.items() if result is not None}
    if unresolved != wanted:
        raise AssertionError(f'{suite}: expected {wanted}, got {unresolved}\n{output}')
    print(f'{suite.relative_to(HERE)}: {len(names)} Robot tests passed; {len(wanted)} unresolved')

check(HERE / 'dispatch.robot', DISPATCH)
for folder, (test, keyword, diagnostic) in IMPORTS.items():
    expected = None if keyword is None else (keyword, 'keyword_not_found', 'null', keyword)
    error = f'Found no match to resolve symbol: {keyword}' if diagnostic else None
    check(HERE / 'imports' / folder / 'suite.robot', {test: expected}, error)
