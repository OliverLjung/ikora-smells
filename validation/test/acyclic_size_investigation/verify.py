"""Run the Robot suites and check the current inclusive-size observations."""
from pathlib import Path
import os
import subprocess
import sys

here = Path(__file__).resolve().parent
root = next(p for p in Path(__file__).resolve().parents if (p / "pom.xml").is_file())
out = root / 'target' / 'acyclic-size-verification'
out.mkdir(parents=True, exist_ok=True)
classes = root / 'target' / 'classes'
jar = root / 'target' / 'ikora-smells-0.1.20-SNAPSHOT-all.jar'
if not classes.is_dir() or not jar.is_file():
    raise SystemExit('Build the working tree and standalone dependency JAR first.')

def run(command, timeout=60):
    result = subprocess.run(command, cwd=root, text=True, encoding='utf-8', errors='replace',
                            stdout=subprocess.PIPE, stderr=subprocess.STDOUT, timeout=timeout)
    if result.returncode or '[ ERROR ]' in result.stdout:
        raise RuntimeError(f'Command failed: {command}\n{result.stdout}')
    return result.stdout

cp = os.pathsep.join(map(str, (classes, jar)))
run(['javac', '-encoding', 'UTF-8', '-cp', cp, '-d', str(out), str(here / 'MetricsProbe.java')])
cp = os.pathsep.join((str(out), cp))
for filename, name, metrics in [
    ('try_before_failure.robot', 'Calls Before Failure', '10\t10\t18\t18\t0'),
    ('known_failure_control.robot', 'Known Failure Control', '10\t10\t14\t14\t0'),
]:
    suite = here / filename
    run([sys.executable, '-m', 'robot', '--output', 'NONE', '--log', 'NONE', '--report', 'NONE', '--console', 'quiet', str(suite)])
    output = run(['java', '-XX:ActiveProcessorCount=2', f'-Dikora.libdoc.python={sys.executable}',
                  f'-Dikora.libdoc.cache={out / "cache"}', '-cp', cp, 'MetricsProbe', str(suite)])
    expected = f'METRICS\t{name}\t{metrics}'
    if expected not in output.splitlines():
        raise AssertionError(f'{filename}: expected {expected!r}, got:\n{output}')
    print(f'{filename}: Robot passed; {expected}')
