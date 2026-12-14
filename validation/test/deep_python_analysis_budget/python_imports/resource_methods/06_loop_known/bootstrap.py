from pathlib import Path
from robot.libraries.BuiltIn import BuiltIn

def import_path(path):
    BuiltIn().import_resource(Path(path).as_posix())

class bootstrap:
    def load_resource(self,path):
        for value in [path]:
            import_path(value)
