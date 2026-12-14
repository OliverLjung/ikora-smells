from pathlib import Path
from robot.libraries.BuiltIn import BuiltIn

def import_path(path):
    BuiltIn().import_library(Path(path).as_posix())

class bootstrap:
    def load_tool(self, path):
        fn = self._factory()
        fn(path)
    def _factory(self):
        return self._load
    def _load(self, path):
        import_path(path)
