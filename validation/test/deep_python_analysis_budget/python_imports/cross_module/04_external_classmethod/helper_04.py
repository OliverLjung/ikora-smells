from pathlib import Path
from robot.libraries.BuiltIn import BuiltIn
class Loader:
    @classmethod
    def load(cls,path):
        BuiltIn().import_library(Path(path).as_posix())
