from pathlib import Path
from robot.libraries.BuiltIn import BuiltIn

def import_path(path):
    BuiltIn().import_resource(Path(path).as_posix())

class bootstrap:
    def load_resource(self,path):
        self.path = path
        self._load()
    def _load(self):
        import_path(self.path)
