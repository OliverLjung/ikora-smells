from pathlib import Path
from robot.libraries.BuiltIn import BuiltIn

def import_path(path):
    BuiltIn().import_library(Path(path).as_posix())

class bootstrap:
    @property
    def loader(self):
        return import_path
    def load_tool(self, path):
        self.loader(path)
