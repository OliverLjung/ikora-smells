from collections import namedtuple
from types import SimpleNamespace

class TargetObject:
    def __init__(self):
        self.name = 'Actual Keyword'
    @property
    def target(self):
        return 'Actual Keyword'

Record = namedtuple('Record', 'name')
BOX = TargetObject()
SIMPLE = SimpleNamespace(name='Actual Keyword')
RECORD = Record('Actual Keyword')
DATA = {'actual': 'Actual Keyword'}
