from pathlib import Path
from robot.libraries.BuiltIn import BuiltIn

def import_path(path):
    BuiltIn().import_library(Path(path).as_posix())

class bootstrap:
    def __init__(self, path):
        self.path = path
    def load_tool(self):
        self._load()
    def _load(self):
        import_path(self.path)
