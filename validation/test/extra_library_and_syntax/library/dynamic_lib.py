class dynamic_lib:
    ROBOT_LIBRARY_SCOPE = 'GLOBAL'
    def get_keyword_names(self):
        return ['Dynamic Target', 'Dynamic Return', 'Do ${item}', 'Dynamic Named']
    def get_keyword_arguments(self, name):
        if name == 'Dynamic Named': return ['value=ok']
        if name == 'Do ${item}': return ['item']
        return []
    def run_keyword(self, name, args, kwargs=None):
        if name == 'Dynamic Return': return 'Dynamic Target'
        if name.startswith('Do '): return None
        if name == 'Dynamic Named': return (kwargs or {}).get('value', args[0] if args else 'ok')
        return None
