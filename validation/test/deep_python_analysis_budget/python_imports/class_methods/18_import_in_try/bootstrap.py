from pathlib import Path
from robot.libraries.BuiltIn import BuiltIn

def import_path(path):
    BuiltIn().import_library(Path(path).as_posix())

class bootstrap:
    def load_tool(self, path):
        try:
            import_path(path)
        finally:
            pass
