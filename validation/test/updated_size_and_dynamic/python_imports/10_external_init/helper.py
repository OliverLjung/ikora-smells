from pathlib import Path
from robot.libraries.BuiltIn import BuiltIn
class Loader:
    def load(self, path):
        BuiltIn().import_library(Path(path).as_posix())
def load_via_function(path):
    Loader().load(path)
