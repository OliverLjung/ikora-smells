"""Run the fixtures in Robot and compare Ikora's unresolved calls with the baseline."""
from pathlib import Path
import os
import subprocess
import sys

HERE = Path(__file__).resolve().parent
ROOT = next(p for p in Path(__file__).resolve().parents if (p / "pom.xml").is_file())
OUT = ROOT / 'target' / 'dec03-dispatch-verification'
CLASSES = ROOT / 'target' / 'classes'
JAR = ROOT / 'target' / 'ikora-smells-0.1.20-SNAPSHOT-all.jar'
PROBE = HERE.parent / 'updated_flow_boundaries' / 'FlowProbe.java'
EXPECTED = {
    'cases.robot': {
        'Resource Return Through TRY': ('${target}', 'unmodelled_call'),
        'Dictionary Mutation In WHILE': None,
        'String Replacement In Inline IF': None,
        'Variable File Bytes Decode': ('${target}', 'unsupported_evaluate'),
        'Resource Embedded Argument': ('${target}', 'unsupported_evaluate'),
        'Keyword Only Arguments': ('${chosen}', 'unsupported_evaluate'),
        'List Comprehension In Template': ('${chosen}', 'unsupported_evaluate'),
    },
    'libraries.robot': {
        'Regexp Groups As Target': None,
        'Fetch Environment With Default': ('${target}', 'environment_value'),
        'Collection Remove From List': ('${target}', 'library_return'),
        'String Case Conversion': None,
        'Evaluate Conditional Lambda': ('${target}', 'unsupported_evaluate'),
    },
}
if not CLASSES.is_dir() or not JAR.is_file():
    raise SystemExit('Build target/classes and the standalone JAR first; see the parent README.')
OUT.mkdir(parents=True, exist_ok=True)
env = os.environ.copy()
for key in ('IKORA_FIXTURE_ABSENT_984731', 'IKORA_ANALYSIS_WORK_BUDGET',
            'JAVA_TOOL_OPTIONS', '_JAVA_OPTIONS', 'JDK_JAVA_OPTIONS'):
    env.pop(key, None)
env['PYTHONDONTWRITEBYTECODE'] = '1'

def run(command):
    result = subprocess.run(list(map(str, command)), cwd=ROOT, env=env,
                            stdout=subprocess.PIPE, stderr=subprocess.STDOUT,
                            encoding='utf-8', errors='replace', timeout=60)
    if result.returncode or '[ ERROR ]' in result.stdout:
        raise RuntimeError(f'{command}: exit {result.returncode}\n{result.stdout}')
    return result.stdout

classpath = os.pathsep.join(map(str, (CLASSES, JAR)))
run(['javac', '-encoding', 'UTF-8', '-cp', classpath, '-d', OUT, PROBE])
classpath = os.pathsep.join((str(OUT), classpath))
for filename, expected in EXPECTED.items():
    suite = HERE / filename
    run([sys.executable, '-m', 'robot', '--output', 'NONE', '--log', 'NONE',
         '--report', 'NONE', '--console', 'quiet', suite])
    output = run(['java', '-XX:ActiveProcessorCount=2', '-Xmx1g',
                  f'-Dikora.libdoc.python={sys.executable}',
                  f'-Dikora.libdoc.cache={OUT / "cache"}',
                  '-cp', classpath, 'FlowProbe', suite])
    tests, calls, errors = [], [], []
    for line in output.splitlines():
        fields = line.split('\t')
        if fields[0] == 'TEST':
            tests.append(fields[1])
        elif fields[0] == 'UNRESOLVED':
            calls.append(tuple(fields[1:]))
        elif fields[0] == 'ERROR':
            errors.append(line)
    wanted = [(name, value[0], 'dynamic_target', value[1], '')
              for name, value in expected.items() if value is not None]
    if len(tests) != len(expected) or set(tests) != set(expected) or sorted(calls) != sorted(wanted) or errors:
        raise AssertionError(f'Unexpected Ikora results for {filename}:\n{output}\nExpected {wanted}')
    print(f'{filename}: {len(tests)} Robot tests passed; {len(calls)} unresolved calls')
