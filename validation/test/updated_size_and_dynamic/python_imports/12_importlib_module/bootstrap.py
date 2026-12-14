from pathlib import Path
import sys
sys.path.insert(0,str(Path(__file__).parent))
import helper
import importlib
class bootstrap:
    def load_tool(self,path):
        m = importlib.import_module('helper')
        m.Loader().load(path)
