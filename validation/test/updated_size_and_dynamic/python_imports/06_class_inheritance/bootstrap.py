from pathlib import Path
import sys
sys.path.insert(0,str(Path(__file__).parent))
import helper
class DelegatingLoader(helper.Loader):
    def deliver(self,path):
        super().load(path)
class bootstrap:
    def load_tool(self,path):
        DelegatingLoader().deliver(path)
