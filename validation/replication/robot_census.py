"""List test declarations with Robot Framework without running the tests."""

import json
import os
from pathlib import Path
import sys

from robot.api import get_model
from robot.parsing.model.blocks import TestCase, TestCaseSection


def declarations(root):
    if os.name == "nt":
        root = Path("\\\\?\\" + str(root.absolute()))
    rows = []
    for path in sorted(root.rglob("*.robot")):
        for section in get_model(path).sections:
            if isinstance(section, TestCaseSection):
                rows.extend([path.relative_to(root).as_posix(), test.name, test.lineno]
                            for test in section.body if isinstance(test, TestCase) and test.name)
    return rows


if __name__ == "__main__":
    print(json.dumps(declarations(Path(sys.argv[1])), ensure_ascii=True))
