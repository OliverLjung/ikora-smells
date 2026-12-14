from pathlib import Path
from robot.api.deco import keyword, library
from robot.libraries.BuiltIn import BuiltIn
@library(auto_keywords=False)
class bootstrap:
    @keyword('Load Tool')
    def renamed(self,path):
        self._load(path)
    def _load(self,path):
        BuiltIn().import_library(Path(path).as_posix())
