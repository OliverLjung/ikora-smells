from pathlib import Path
from robot.libraries.BuiltIn import BuiltIn

def import_path(path):
    BuiltIn().import_library(Path(path).as_posix())

def relay(path):
    import_path(path)
class bootstrap:
    def load_tool(self, path):
        relay(path)
