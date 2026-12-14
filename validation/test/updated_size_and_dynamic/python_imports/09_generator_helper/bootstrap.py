from pathlib import Path
import sys
sys.path.insert(0,str(Path(__file__).parent))
import helper
class bootstrap:
    def load_tool(self,path):
        for value in (x for x in [path]):
            helper.Loader().load(value)
