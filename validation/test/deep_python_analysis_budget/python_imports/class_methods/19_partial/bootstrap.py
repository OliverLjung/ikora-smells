from pathlib import Path
from robot.libraries.BuiltIn import BuiltIn

def import_path(path):
    BuiltIn().import_library(Path(path).as_posix())

from functools import partial
class bootstrap:
    def load_tool(self, path):
        fn = partial(import_path, path)
        fn()
