from pathlib import Path
from robot.libraries.BuiltIn import BuiltIn

def import_path(path):
    BuiltIn().import_library(Path(path).as_posix())

class bootstrap:
    @staticmethod
    def load_tool(path):
        import_path(path)
