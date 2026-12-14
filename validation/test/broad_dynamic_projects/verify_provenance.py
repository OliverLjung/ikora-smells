"""Run the real workflow provenance classifier on hidden-import projects."""
from pathlib import Path
import json, sys
root = next(p for p in Path(__file__).resolve().parents if (p / "pom.xml").is_file())
here = Path(__file__).resolve().parent
sys.path.insert(0, str(root / 'analysis'))
try:
    import jpype
    import test_smell_analysis as workflow
except ImportError as error:
    raise SystemExit(f'Install analysis/workflow-requirements.txt in this Python: {error}')
workflow.initialize_java()
File = jpype.JClass('java.io.File')
Config = jpype.JClass('lu.uni.serval.ikora.core.BuildConfiguration')
Builder = jpype.JClass('lu.uni.serval.ikora.core.builder.Builder')
Calculator = jpype.JClass('lu.uni.serval.ikora.core.analytics.TestSizeCalculator')
out = root / 'target' / 'broad-provenance-verification'
out.mkdir(parents=True, exist_ok=True)
for project in sorted((here / 'python_hidden_imports').iterdir()):
    config = Config()
    config.setLibdocPython(sys.executable)
    config.setLibdocCacheDirectory(File(str(out / 'cache')))
    report = out / (project.name + '.libraries.json')
    config.setLibdocReport(File(str(report)))
    build = Builder.build(File(str(project)), config, True)
    metadata = json.loads(report.read_text(encoding='utf-8'))
    context = workflow.resolution_context(build, metadata.get('libraries', []))
    calls = []
    for p in build.getProjects():
        for test in p.getTestCases():
            workflow.get_test_size(test, Calculator(), calls, context)
    matching = [x for x in calls if x.get('resolution_reason') == 'defined_in_unimported_library'
                and any(Path(path).resolve() == (project / 'lib' / 'tool.py').resolve()
                        for path in x.get('candidate_definitions', []))]
    if len(matching) != 1:
        raise SystemExit(f'{project.name}: expected indexed Python declaration; got {calls}')
    print(project.name, json.dumps(matching[0], ensure_ascii=False), flush=True)
print('Confirmed defined_in_unimported_library for all hidden-import fixtures.')
