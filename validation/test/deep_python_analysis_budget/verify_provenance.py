"""Check workflow provenance for selected Python import fixtures."""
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
out = root / 'target' / 'deep-budget-python-nov27-provenance'
out.mkdir(parents=True, exist_ok=True)
selected = ['class_methods/01_instance_helper', 'deep_robot_calls/06_deep_forward',
            'cross_module/02_external_class', 'object_state/01_constructor_path',
            'object_state/03_configure_then_load']
for name in selected:
    project = here / 'python_imports' / name
    config = Config()
    config.setLibdocPython(sys.executable)
    config.setLibdocCacheDirectory(File(str(out / 'cache')))
    report = out / (name.replace('/', '_') + '.libraries.json')
    config.setLibdocReport(File(str(report)))
    build = Builder.build(File(str(project)), config, True)
    metadata = json.loads(report.read_text(encoding='utf-8'))
    context = workflow.resolution_context(build, metadata.get('libraries', []))
    calls = []
    for p in build.getProjects():
        for test in p.getTestCases(): workflow.get_test_size(test, Calculator(), calls, context)
    matching = [x for x in calls if x.get('resolution_reason') == 'defined_in_unimported_library'
                and any(Path(path).resolve() == (project / 'lib' / 'tool.py').resolve()
                        for path in x.get('candidate_definitions', []))]
    if len(matching) != 2:
        raise SystemExit(f'{name}: expected two matching candidate labels; got {calls}')
    print(name, json.dumps(matching, ensure_ascii=False), flush=True)
print('Confirmed defined_in_unimported_library for all selected calls.')
