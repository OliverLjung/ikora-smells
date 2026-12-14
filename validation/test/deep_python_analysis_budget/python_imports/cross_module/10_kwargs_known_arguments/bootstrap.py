from pathlib import Path
from robot.libraries.BuiltIn import BuiltIn
class bootstrap:
    def load_tool(self, **options):
        self._load(options['path'])
    def _load(self,path):
        BuiltIn().import_library(Path(path).as_posix())
