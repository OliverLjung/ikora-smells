from pathlib import Path
import sys
sys.path.insert(0,str(Path(__file__).parent))
import helper
class bootstrap:
    def load_tool(self,path):
        self._relay(path)
    def _relay(self,path):
        helper.load_via_function(path)
