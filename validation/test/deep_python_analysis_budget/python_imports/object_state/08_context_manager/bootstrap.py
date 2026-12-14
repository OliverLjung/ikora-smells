from pathlib import Path
from robot.libraries.BuiltIn import BuiltIn

def import_path(path):
    BuiltIn().import_library(Path(path).as_posix())

from contextlib import contextmanager
@contextmanager
def acquire(path):
    yield path
class bootstrap:
    def load_tool(self, path):
        with acquire(path) as value:
            import_path(value)
