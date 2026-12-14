from pathlib import Path
from robot.libraries.BuiltIn import BuiltIn

def load_tool():
    BuiltIn().import_library((Path(__file__).parent / 'lib' / 'tool.py').as_posix())

def load_tool_via_helper():
    load_tool()
