"""Check each Robot case in isolation and compare Ikora's diagnostics."""
from pathlib import Path
import os
import subprocess
import sys
from robot.api import get_model

HERE = Path(__file__).resolve().parent
ROOT = next(p for p in Path(__file__).resolve().parents if (p / "pom.xml").is_file())
OUT = ROOT / 'target' / 'updated-flow-boundaries-verification'
CLASSES = ROOT / 'target' / 'classes'
JAR = ROOT / 'target' / 'ikora-smells-0.1.20-SNAPSHOT-all.jar'
EXPECTED = {
    'suite.robot': {
        'While Initially False': ('dynamic_target', 'unknown_input', ''),
        'While Break Once': ('dynamic_target', 'unknown_input', ''),
        'While Continue Then Assign': ('dynamic_target', 'unknown_input', ''),
        'Test Scope From Resource While': ('dynamic_target', 'unknown_input', ''),
        'Try Else Target': ('keyword_not_found', 'null', 'Missing Keyword'),
        'Inline If Variable': ('dynamic_target', 'undecidable_branch', ''),
        'Conditional Keyword Return': ('dynamic_target', 'unmodelled_call', ''),
        'While Updated Target': ('dynamic_target', 'unknown_input', ''),
    },
    'slices.robot': {
        'Literal Slice Control': None,
        'Variable Slice Bound': ('dynamic_target', 'undefined_variable', ''),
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
run(['javac', '-encoding', 'UTF-8', '-cp', cp, '-d', str(OUT), str(HERE / 'FlowProbe.java')])
cp = os.pathsep.join((str(OUT), cp))
for filename, expected in EXPECTED.items():
    suite = HERE / filename
    names = [item.name for section in get_model(str(suite)).sections
             if section.__class__.__name__ == 'TestCaseSection' for item in section.body]
    if len(names) != len(set(names)) or set(names) != set(expected):
        raise AssertionError(f'{filename}: unexpected Robot test names {names}')
    for name in names:
        run([sys.executable, '-m', 'robot', '--output', 'NONE', '--log', 'NONE',
             '--report', 'NONE', '--console', 'quiet', '--test', name, str(suite)])
    output = run(['java', '-XX:ActiveProcessorCount=2', f'-Dikora.libdoc.python={sys.executable}',
                  f'-Dikora.libdoc.cache={OUT / "cache"}', '-cp', cp, 'FlowProbe', str(suite)])
    tests = []
    unresolved = {}
    for line in output.splitlines():
        fields = line.split('\t')
        if fields[0] == 'ERROR':
            raise AssertionError(f'{filename}: unexpected Ikora diagnostic:\n{output}')
        if fields[0] == 'TEST':
            tests.append(fields[1])
        if fields[0] == 'UNRESOLVED':
            if len(fields) != 6 or fields[2] != '${target}' or fields[1] in unresolved:
                raise AssertionError(f'{filename}: unexpected unresolved call:\n{output}')
            unresolved[fields[1]] = tuple(fields[3:])
    if len(tests) != len(expected) or set(tests) != set(expected):
        raise AssertionError(f'{filename}: Ikora test set differs: {tests}')
    wanted = {name: result for name, result in expected.items() if result is not None}
    if unresolved != wanted:
        raise AssertionError(f'{filename}: expected {wanted}, got {unresolved}\n{output}')
    print(f'{filename}: {len(names)} isolated Robot tests passed; {len(wanted)} unresolved calls reproduced')
