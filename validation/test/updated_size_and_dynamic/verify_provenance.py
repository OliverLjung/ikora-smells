"""Check workflow provenance labels for representative cross-module imports."""
from pathlib import Path
import json, sys
here = Path(__file__).resolve().parent
root = next(p for p in Path(__file__).resolve().parents if (p / "pom.xml").is_file())
sys.path.insert(0, str(root / 'analysis'))
try:
    import jpype
    import test_smell_analysis as workflow
except ImportError as error:
    raise SystemExit(f'Install analysis/workflow-requirements.txt: {error}')
workflow.initialize_java()
File = jpype.JClass('java.io.File')
Config = jpype.JClass('lu.uni.serval.ikora.core.BuildConfiguration')
Builder = jpype.JClass('lu.uni.serval.ikora.core.builder.Builder')
Calculator = jpype.JClass('lu.uni.serval.ikora.core.analytics.TestSizeCalculator')
out = root / 'target' / 'updated-size-and-dynamic-provenance'
out.mkdir(parents=True, exist_ok=True)
for name in ['01_bound_callback', '06_class_inheritance', '12_importlib_module']:
    project = here / 'python_imports' / name
    config = Config()
    config.setLibdocPython(sys.executable)
    config.setLibdocCacheDirectory(File(str(out / 'cache')))
    report = out / (name + '.libraries.json')
    config.setLibdocReport(File(str(report)))
    build = Builder.build(File(str(project)), config, True)
    metadata = json.loads(report.read_text(encoding='utf-8'))
    context = workflow.resolution_context(build, metadata.get('libraries', []))
    calls = []
    for item in build.getProjects():
        for test in item.getTestCases(): workflow.get_test_size(test, Calculator(), calls, context)
    matching = [call for call in calls if call.get('resolution_reason') == 'defined_in_unimported_library'
                and any(Path(path).resolve() == (project / 'payloads' / 'task.py').resolve()
                        for path in call.get('candidate_definitions', []))]
    if len(matching) != 2:
        raise SystemExit(f'{name}: expected two matching labels; got {calls}')
    print(name, json.dumps(matching, ensure_ascii=False), flush=True)
print('Confirmed defined_in_unimported_library for six representative calls.')
