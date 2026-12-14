from pathlib import Path
from robot.libraries.BuiltIn import BuiltIn
class bootstrap:
    def load_tool(self, name):
        self._load(Path(__file__).parent / 'lib' / name)
    def _load(self,path):
        BuiltIn().import_library(path.as_posix())
