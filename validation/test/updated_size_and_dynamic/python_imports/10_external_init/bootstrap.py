from pathlib import Path
import sys
sys.path.insert(0,str(Path(__file__).parent))
import helper
class bootstrap:
    def __init__(self):
        self.loader = helper.Loader()
    def load_tool(self,path):
        self.loader.load(path)
