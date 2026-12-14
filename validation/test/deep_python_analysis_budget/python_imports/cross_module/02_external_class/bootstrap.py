from pathlib import Path
import sys
sys.path.insert(0,str(Path(__file__).parent))
from helper_02 import Loader
class bootstrap:
    def load_tool(self,path):
        Loader().load(path)
