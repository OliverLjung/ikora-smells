from pathlib import Path
from robot.libraries.BuiltIn import BuiltIn

def import_path(path):
    BuiltIn().import_library(Path(path).as_posix())

class Parent:
    def _load(self, path):
        import_path(path)
class bootstrap(Parent):
    def load_tool(self, path):
        self._load(path)
