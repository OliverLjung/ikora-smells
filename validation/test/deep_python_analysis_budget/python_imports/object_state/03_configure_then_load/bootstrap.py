from pathlib import Path
from robot.libraries.BuiltIn import BuiltIn

def import_path(path):
    BuiltIn().import_library(Path(path).as_posix())

class bootstrap:
    def configure_tool(self, path):
        self.path = path
    def load_tool(self):
        self._load(self.path)
    def _load(self, path):
        import_path(path)
