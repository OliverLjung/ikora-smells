from pathlib import Path
from robot.libraries.BuiltIn import BuiltIn
class bootstrap:
    def load_tool(self, directory, name):
        path = Path(directory) / name
        self._load(path)
    def _load(self,path):
        BuiltIn().import_library(path.as_posix())
