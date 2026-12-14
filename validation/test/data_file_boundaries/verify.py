"""Verify variable-file import boundaries against Robot and Ikora."""
from pathlib import Path
import os
import subprocess
import sys
from robot.api import get_model
try:
    import yaml  # Robot's YAML variable-file support
except ImportError as error:
    raise SystemExit(f'Install PyYAML in the Robot interpreter: {error}')

HERE = Path(__file__).resolve().parent
ROOT = next(p for p in Path(__file__).resolve().parents if (p / "pom.xml").is_file())
OUT = ROOT / 'target' / 'data-file-boundaries-verification'
CLASSES = ROOT / 'target' / 'classes'
JAR = ROOT / 'target' / 'ikora-smells-0.1.20-SNAPSHOT-all.jar'
PROBE = HERE.parent / 'expression_resolution' / 'Probe.java'
CASES = {
    'json_depth_ok': ('JSON depth control', None),
    'json_depth_failure': ('JSON deep data', 'invalid_json'),
    'yaml_depth_ok': ('YAML depth control', None),
    'yaml_depth_failure': ('YAML deep data', 'invalid_yaml'),
    'yaml_alias_ok': ('YAML aliases control', None),
    'yaml_alias_failure': ('YAML aliases limit', 'invalid_yaml'),
    'json_nan_failure': ('JSON NaN extension', 'invalid_json'),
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
for folder, (test, failure) in CASES.items():
    suite = HERE / folder / 'suite.robot'
    names = [item.name for section in get_model(str(suite)).sections
             if section.__class__.__name__ == 'TestCaseSection' for item in section.body]
    if names != [test]:
        raise AssertionError(f'{suite}: unexpected Robot test names: {names}')
    run([sys.executable, '-m', 'robot', '--output', 'NONE', '--log', 'NONE',
         '--report', 'NONE', '--console', 'quiet', str(suite)])
    output = run(['java', '-XX:ActiveProcessorCount=2', f'-Dikora.libdoc.python={sys.executable}',
                  f'-Dikora.libdoc.cache={OUT / "cache"}', '-cp', cp, 'Probe', str(suite)])
    errors = [line for line in output.splitlines() if line.startswith('ERROR\t')]
    unresolved = [line.split('\t') for line in output.splitlines() if line.startswith('UNRESOLVED\t')]
    if failure is None:
        if errors or unresolved:
            raise AssertionError(f'{folder}: control did not resolve cleanly:\n{output}')
    else:
        if len(errors) != 1 or f'({failure})' not in errors[0]:
            raise AssertionError(f'{folder}: expected {failure}:\n{output}')
        if len(unresolved) != 1 or unresolved[0][1] != test or unresolved[0][3:] != ['${TARGET}', 'dynamic_target', 'undefined_variable']:
            raise AssertionError(f'{folder}: unexpected unresolved calls:\n{output}')
    print(f'{folder}: Robot passed; ' + (f'{failure} and undefined target reproduced' if failure else 'Ikora control resolved'))
