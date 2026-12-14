from robot.api.deco import keyword, library
@library(scope='SUITE', auto_keywords=False)
class decorated_lib:
    @keyword('Decorated Target')
    def underlying(self): pass
    @keyword('Greeting ${person}')
    def embedded(self, person): return person
    @keyword('Return Target')
    def return_target(self): return 'Decorated Target'
    @keyword('Custom Signature')
    def custom(self, value='ok', *, mode='fast'):
        return value + mode
