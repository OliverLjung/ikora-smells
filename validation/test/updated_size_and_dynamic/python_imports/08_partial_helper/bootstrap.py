from pathlib import Path
import sys
sys.path.insert(0,str(Path(__file__).parent))
import helper
from functools import partial
class bootstrap:
    def load_tool(self,path):
        op = partial(helper.Loader().load,path)
        op()
