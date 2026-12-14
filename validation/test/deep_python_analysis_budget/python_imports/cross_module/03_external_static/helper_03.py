from pathlib import Path
from robot.libraries.BuiltIn import BuiltIn
class Loader:
    @staticmethod
    def load(path):
        BuiltIn().import_library(Path(path).as_posix())
