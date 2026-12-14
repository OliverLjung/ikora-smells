from pathlib import Path
from robot.libraries.BuiltIn import BuiltIn
class bootstrap:
    def load_tool(self, path):
        self._load(path)
    def _load(self,path):
        BuiltIn().import_library(Path(path).as_posix())
