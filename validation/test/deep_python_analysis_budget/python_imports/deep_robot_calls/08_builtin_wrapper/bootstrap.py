from pathlib import Path
from robot.libraries.BuiltIn import BuiltIn
class bootstrap:
    def load_tool(self, path):
        self._first(path)
    def _first(self, path):
        self._second(path)
    @staticmethod
    def _second(path):
        BuiltIn().import_library(Path(path).as_posix())
