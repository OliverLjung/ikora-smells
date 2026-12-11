# SPDX-License-Identifier: Apache-2.0
"""Private subprocess bridge shipped in the JAR. No test keywords are executed."""
import ast
import hashlib
import dis
import importlib.machinery
import importlib.abc
import importlib.metadata
import json
import os
import re
import site
from pathlib import Path
import sys
import time
import xml.etree.ElementTree as ET

SCHEMA = 1
IGNORE = {".git", ".venv", "venv", "node_modules", "__pycache__", ".tox", "target", ".mypy_cache"}
EXTENSIONS = {".py", ".pyi", ".pyd", ".so", ".json", ".yaml", ".yml", ".toml", ".ini", ".cfg", ".xml"}
EXCLUDED_FILES = set()
SOURCE_FINDER = None


def literal_text(value):
    return type(value) is str and len(value) <= 2048 and value.isprintable()


def literal_generator(instructions):
    """Recognize straight-line yields of constant text."""
    operations = [op.opname for op in instructions]
    if operations[:2] == ['RETURN_GENERATOR', 'POP_TOP']:
        instructions = instructions[2:]
    elif operations[:1] == ['GEN_START']:
        instructions = instructions[1:]
    if [op.opname for op in instructions[-2:]] == ['CALL_INTRINSIC_1', 'RERAISE']:
        if instructions[-2].argrepr != 'INTRINSIC_STOPITERATION_ERROR':
            return None
        instructions = instructions[:-2]
    if not instructions:
        return None
    if instructions[-1].opname == 'RETURN_CONST' and instructions[-1].argval is None:
        instructions = instructions[:-1]
    elif ([op.opname for op in instructions[-2:]] == ['LOAD_CONST', 'RETURN_VALUE']
          and instructions[-2].argval is None):
        instructions = instructions[:-2]
    else:
        return None
    if len(instructions) % 3 or not 1 <= len(instructions) // 3 <= 64:
        return None
    values = []
    for i in range(0, len(instructions), 3):
        load, yield_value, discard = instructions[i:i + 3]
        if (load.opname, yield_value.opname, discard.opname) != ('LOAD_CONST', 'YIELD_VALUE', 'POP_TOP'):
            return None
        if not literal_text(load.argval):
            return None
        values.append(load.argval)
    return 'generator', json.dumps(values)


def literal_keyword_return(keyword):
    """Recognize a literal return without calling the keyword or its dispatcher."""
    from robot.running.dynamicmethods import RunKeyword
    from inspect import CO_GENERATOR, CO_COROUTINE, CO_ASYNC_GENERATOR
    from types import FunctionType, MethodType

    if keyword.embedded or keyword.args.minargs:
        return None
    method = keyword.method
    dynamic = isinstance(method, RunKeyword)
    if dynamic:
        method = method.method
    function = method.__func__ if type(method) is MethodType else method
    if type(function) is not FunctionType:
        return None
    code = function.__code__
    if code.co_flags & (CO_COROUTINE | CO_ASYNC_GENERATOR) or len(code.co_code) > 4096:
        return None
    instructions = [op for op in dis.get_instructions(code)
                    if op.opname not in {'RESUME', 'NOP', 'CACHE', 'EXTENDED_ARG', 'COPY_FREE_VARS'}]
    if code.co_flags & CO_GENERATOR:
        return literal_generator(instructions) if not dynamic and type(method) is FunctionType else None
    if dynamic:
        if (type(method) is not MethodType or code.co_argcount < 3 or len(instructions) < 5
                or getattr(code, 'co_exceptiontable', b'')):
            return None
        load, name, compare, branch = instructions[:4]
        if (load.opname != 'LOAD_FAST' or load.argval != code.co_varnames[1]
                or (name.opname, name.argval) != ('LOAD_CONST', keyword.name)
                or compare.opname != 'COMPARE_OP' or compare.argval != '=='
                or branch.opname not in {'POP_JUMP_IF_FALSE', 'POP_JUMP_FORWARD_IF_FALSE'}):
            return None
        instructions = [op for op in instructions[4:] if op.offset < branch.argval]
    operations = [op.opname for op in instructions]
    if operations in (['LOAD_CONST', 'RETURN_VALUE'], ['RETURN_CONST']):
        value = instructions[0].argval
        if type(value) is bool:
            return "boolean", str(value).lower()
        if literal_text(value):
            annotated = dynamic or getattr(function, "robot_name", None) == keyword.name
            return "string" if annotated else "import-string", value
    if dynamic or type(method) is not FunctionType or len(instructions) < 2:
        return None
    if operations == ['BUILD_LIST', 'LOAD_CONST', 'LIST_EXTEND', 'RETURN_VALUE']:
        values = instructions[1].argval
        if (instructions[0].argval == 0 and instructions[2].argval == 1
                and type(values) is tuple and len(values) <= 64 and all(map(literal_text, values))):
            return 'json', json.dumps(values)
        return None
    if operations[-2:] == ['BUILD_CONST_KEY_MAP', 'RETURN_VALUE']:
        count = instructions[-2].argval
        entries = instructions[:-2]
        keys = entries[-1].argval if entries else None
        if (1 <= count <= 64 and len(entries) == count + 1 and all(op.opname == 'LOAD_CONST' for op in entries)
                and type(keys) is tuple and len(keys) == count and all(map(literal_text, keys))
                and all(literal_text(op.argval) for op in entries[:-1])):
            return 'json', json.dumps(dict(zip(keys, (op.argval for op in entries[:-1]))))
        return None
    if operations[-2:] not in (['BUILD_LIST', 'RETURN_VALUE'], ['BUILD_MAP', 'RETURN_VALUE']):
        return None
    count = instructions[-2].argval
    mapping = operations[-2] == 'BUILD_MAP'
    if count > 64 or len(instructions) != count * (2 if mapping else 1) + 2:
        return None
    if any(op.opname != 'LOAD_CONST' or not literal_text(op.argval) for op in instructions[:-2]):
        return None
    values = [op.argval for op in instructions[:-2]]
    if mapping:
        return "json", json.dumps(dict(zip(values[::2], values[1::2])))
    return "json", json.dumps(values)


def local_keyword_imports(library, source):
    """Summarize a single local import using literals and exported keyword arguments."""
    from types import FunctionType, MethodType, ModuleType

    if not isinstance(source, str):
        return {}
    file = Path(source).resolve()
    if file.suffix.lower() != '.py' or file.stat().st_size > 64 * 1024:
        return {}

    def body(node):
        return node.body[1:] if ast.get_docstring(node) is not None else node.body

    def fail():
        raise ValueError('Unmodelled Python import')

    namespaces = {}
    node_paths = {}
    method_owners = {}
    local_search = ast.dump(ast.parse('sys.path.insert(0,str(Path(__file__).parent))').body[0])

    def namespace(path):
        if path in namespaces:
            return namespaces[path]
        if len(namespaces) >= 8 or path.parent != file.parent or path.stat().st_size > 64 * 1024:
            fail()
        bindings = {}
        tree = ast.parse(path.read_bytes())
        for node in body(tree):
            if isinstance(node, ast.ImportFrom) and node.level == 0:
                declarations = [(item.asname or item.name, ('symbol', node.module, item.name)) for item in node.names]
            elif isinstance(node, ast.Import):
                declarations = [(item.asname or item.name, ('module', item.name)) for item in node.names]
            elif isinstance(node, ast.FunctionDef):
                declarations = [(node.name, ('function', node, None, None))]
            elif isinstance(node, ast.ClassDef):
                declarations = [(node.name, ('construct', (path, node.name), node))]
                method_owners.update((member, (path, node.name)) for member in body(node)
                                     if isinstance(member, ast.FunctionDef))
            elif isinstance(node, ast.Expr) and bindings.get('sys') == ('module', 'sys') and (
                    bindings.get('Path') == ('symbol', 'pathlib', 'Path') and ast.dump(node) == local_search):
                # Libdoc has already imported this module. Recognize the search-path
                # declaration and verify the selected helper below using its loaded origin.
                continue
            else:
                fail()
            for name, binding in declarations:
                if name in bindings or name in {'*', '__file__'}:
                    fail()
                bindings[name] = binding
        node_paths.update((node, path) for node in ast.walk(tree))
        namespaces[path] = bindings
        return bindings

    def sibling(name):
        module = sys.modules.get(name)
        if type(module) is not ModuleType or not re.fullmatch(r'[A-Za-z_]\w*', name):
            fail()
        loaded = vars(module).get('__file__')
        if not isinstance(loaded, str):
            fail()
        path = Path(loaded).resolve()
        if path != file.parent / (name + '.py'):
            fail()
        return namespace(path)

    def text(value):
        if isinstance(value, tuple) and value[0] in {'text', 'arg', 'field', 'join', 'concat', 'absolute', 'normalize'}:
            return value
        fail()

    def base_class(owner, cls):
        if len(cls.bases) != 1:
            fail()
        base = cls.bases[0]
        bindings = namespace(owner[0])
        if isinstance(base, ast.Name):
            parent = bindings.get(base.id)
        elif isinstance(base, ast.Attribute) and isinstance(base.value, ast.Name):
            module = bindings.get(base.value.id)
            parent = sibling(module[1]).get(base.attr) if module and module[0] == 'module' else None
        else:
            parent = None
        if parent is None or parent[0] != 'construct':
            fail()
        return parent[1]

    def method(owner, name, required=True):
        selected = None
        for _ in range(8):
            binding = namespace(owner[0]).get(owner[1])
            if binding is None or binding[0] != 'construct':
                fail()
            cls = binding[2]
            if cls.keywords or any(not library_decorator(value) for value in cls.decorator_list):
                fail()
            methods = body(cls)
            special = {'__new__', '__getattr__', '__getattribute__', '__setattr__', '__init_subclass__'}
            if any(not isinstance(item, ast.FunctionDef) or item.name in special for item in methods):
                fail()
            found = [item for item in methods if item.name == name]
            if len(found) > 1:
                fail()
            if selected is None and found:
                selected = found[0]
            if not cls.bases and (selected is not None or not required):
                return selected
            owner = base_class(owner, cls)
        fail()

    def robot_decorator(node, name):
        return (isinstance(node, ast.Call) and isinstance(node.func, ast.Name)
                and namespace(node_paths[node]).get(node.func.id) == ('symbol', 'robot.api.deco', name)
                and all(isinstance(value, ast.Constant) for value in node.args)
                and all(item.arg and isinstance(item.value, ast.Constant) for item in node.keywords))

    def library_decorator(node):
        return robot_decorator(node, 'library') and not node.args

    def plain_decorator(node, name):
        return (len(node.decorator_list) == 1 and isinstance(node.decorator_list[0], ast.Name)
                and node.decorator_list[0].id == name and name not in namespace(node_paths[node]))

    def returned_expression(node, kind):
        steps = body(node)
        if len(steps) == 1 and isinstance(steps[0], kind):
            return steps[0].value
        return None

    def direct_fields(owner):
        cls = namespace(owner[0])[owner[1]][2]
        fields = set()
        for member in body(cls):
            if not isinstance(member, ast.FunctionDef) or member.name == '__init__' or not member.args.args:
                continue
            steps = body(member)
            if len(steps) == 1 and isinstance(steps[0], ast.Assign) and len(steps[0].targets) == 1:
                target = steps[0].targets[0]
                if (isinstance(target, ast.Attribute) and isinstance(target.value, ast.Name)
                        and target.value.id == member.args.args[0].arg):
                    fields.add(target.attr)
        return fields

    def written_fields(owner):
        cls = namespace(owner[0])[owner[1]][2]
        fields = {node.attr for member in body(cls)
                  if isinstance(member, ast.FunctionDef) and member.name != '__init__' and member.args.args
                  for node in ast.walk(member)
                  if isinstance(node, ast.Attribute) and isinstance(node.ctx, (ast.Store, ast.Del))
                  and isinstance(node.value, ast.Name) and node.value.id == member.args.args[0].arg}
        return fields | written_fields(base_class(owner, cls)) if cls.bases else fields

    def function_env(node):
        args = node.args
        if args.posonlyargs or args.kwonlyargs or args.vararg or node.returns:
            fail()
        if any(arg.annotation for arg in args.args):
            fail()
        names = [arg.arg for arg in args.args]
        if not all(isinstance(default, ast.Constant) and isinstance(default.value, str) for default in args.defaults):
            fail()
        return names, {name: ('text', default.value)
                       for name, default in zip(names[len(names) - len(args.defaults):], args.defaults)}

    class Summary:
        def __init__(self):
            self.effects = []
            self.active = set()
            self.remaining = 256
            self.condition = None

        def instance(self, owner, args, named):
            receiver = ('instance', owner, {})
            init = method(owner, '__init__', required=False)
            if init is not None:
                if init.decorator_list:
                    fail()
                effects = len(self.effects)
                value = self.invoke(init, receiver, args, named)
                if value is not None or len(self.effects) != effects:
                    fail()
            elif args or named:
                fail()
            return receiver

        def invoke(self, node, receiver, arguments, named, captured=None):
            if len(self.active) >= 12 or node in self.active:
                fail()
            names, defaults = function_env(node)
            decorated = [item.id if isinstance(item, ast.Name) else None for item in node.decorator_list
                         if not robot_decorator(item, 'keyword')]
            if decorated == ['staticmethod']:
                receiver = None
            elif decorated == ['classmethod'] and receiver is not None:
                receiver = ('class', receiver[1])
            elif decorated:
                fail()
            values = ([receiver] if receiver is not None else []) + arguments
            if len(values) > len(names):
                fail()
            bindings = dict(zip(names, values))
            extra = {key: item for key, item in named.items() if key not in names}
            if (extra and not node.args.kwarg) or bindings.keys() & named.keys():
                fail()
            bindings.update((key, item) for key, item in named.items() if key in names)
            if any(name not in bindings and name not in defaults for name in names):
                fail()
            scope = dict(captured or {})
            scope.pop('@method', None)
            if receiver is not None and node in method_owners:
                scope['@method'] = (method_owners[node], receiver)
            scope.update(defaults)
            scope.update(bindings)
            if node.args.kwarg:
                scope[node.args.kwarg.arg] = extra
            self.active.add(node)
            try:
                steps = body(node)
                if steps and isinstance(steps[-1], ast.Return):
                    self.run(steps[:-1], scope)
                    return self.value(steps[-1].value, scope)
                self.run(steps, scope)
            finally:
                self.active.remove(node)

        def run(self, steps, scope):
            for node in steps:
                self.remaining -= 1
                if self.remaining < 0:
                    fail()
                if isinstance(node, ast.Expr) and isinstance(node.value, ast.Call):
                    self.value(node.value, scope)
                elif isinstance(node, ast.Assign) and len(node.targets) == 1:
                    value = self.value(node.value, scope)
                    target = node.targets[0]
                    if isinstance(target, ast.Name):
                        scope[target.id] = value
                    elif isinstance(target, ast.Attribute) and isinstance(target.value, ast.Name):
                        obj = scope.get(target.value.id)
                        if (not isinstance(obj, tuple) or obj[0] != 'instance' or target.attr in obj[2]
                                or method(obj[1], target.attr, required=False) is not None):
                            fail()
                        # A write on this execution path can feed a helper in this call.
                        obj[2][target.attr] = value
                    elif (isinstance(target, (ast.List, ast.Tuple)) and isinstance(value, list)
                          and len(value) == len(target.elts) and all(isinstance(item, ast.Name) for item in target.elts)):
                        scope.update((item.id, part) for item, part in zip(target.elts, value))
                    else:
                        fail()
                elif isinstance(node, ast.Import) and [(item.name, item.asname) for item in node.names] == [('os', None)]:
                    scope['os'] = ('symbol', 'os')
                elif isinstance(node, ast.FunctionDef) and not node.decorator_list:
                    # Rebind together with lexical locals when the helper is called.
                    scope[node.name] = ('function', node, None, scope)
                elif isinstance(node, ast.For) and not node.orelse and isinstance(node.target, ast.Name):
                    source = node.iter
                    if isinstance(source, ast.GeneratorExp) and len(source.generators) == 1:
                        loop = source.generators[0]
                        if (not loop.ifs and not loop.is_async and isinstance(loop.target, ast.Name)
                                and isinstance(source.elt, ast.Name) and source.elt.id == loop.target.id):
                            source = loop.iter
                    iterable = self.value(source, scope)
                    if not isinstance(iterable, list) or len(iterable) != 1:
                        fail()
                    scope[node.target.id] = iterable[0]
                    self.run(node.body, scope)
                elif isinstance(node, ast.Try) and not node.handlers and not node.orelse:
                    self.run(node.body, scope)
                    self.run(node.finalbody, scope)
                elif isinstance(node, ast.With) and len(node.items) == 1 and isinstance(node.items[0].optional_vars, ast.Name):
                    entry = node.items[0]
                    scope[entry.optional_vars.id] = self.context_value(entry.context_expr, scope)
                    self.run(node.body, scope)
                elif isinstance(node, ast.If):
                    condition = self.value(node.test, scope)
                    if type(condition) is bool:
                        self.run(node.body if condition else node.orelse, scope)
                    elif (isinstance(condition, tuple) and condition[0] == 'endswith'
                          and len(self.active) == 1 and node is steps[-1] and not node.orelse):
                        self.condition = condition
                        self.run(node.body, scope)
                    else:
                        fail()
                elif not isinstance(node, ast.Pass):
                    fail()

        def context_value(self, expression, scope):
            if not isinstance(expression, ast.Call) or expression.keywords:
                fail()
            function = self.value(expression.func, scope)
            if not isinstance(function, tuple) or function[0] != 'function' or function[2] is not None:
                fail()
            node = function[1]
            decorators = node.decorator_list
            if (len(decorators) != 1 or not isinstance(decorators[0], ast.Name)
                    or namespace(node_paths[node]).get(decorators[0].id) != ('symbol', 'contextlib', 'contextmanager')):
                fail()
            statements = body(node)
            names, _ = function_env(node)
            if (len(statements) != 1 or not isinstance(statements[0], ast.Expr)
                    or not isinstance(statements[0].value, ast.Yield) or len(expression.args) != len(names)):
                fail()
            bindings = dict(zip(names, [self.value(arg, scope) for arg in expression.args]))
            return self.value(statements[0].value.value, bindings)

        def attribute(self, value, name):
            if name == 'endswith' and isinstance(value, tuple) and value[0] in {'arg', 'text', 'concat'}:
                return ('endswith-method', value)
            if value == ('built-in',) and name in {'import_library', 'import_resource'}:
                return ('import', name)
            if value == ('symbol', 'os') and name == 'path':
                return ('symbol', 'os.path')
            if value == ('symbol', 'os.path') and name == 'normpath':
                return ('normalize',)
            if value == ('module', 'importlib') and name == 'import_module':
                return ('import-module',)
            if isinstance(value, tuple) and value[0] == 'module':
                return sibling(value[1])[name]
            if isinstance(value, tuple) and value[0] == 'super':
                return ('function', method(value[1], name), value[2], None)
            if isinstance(value, tuple) and value[0] == 'construct':
                implementation = method(value[1], name)
                if plain_decorator(implementation, 'staticmethod') or plain_decorator(implementation, 'classmethod'):
                    return ('function', implementation, ('class', value[1]), None)
                fail()
            if isinstance(value, tuple) and value[0] == 'path':
                if (name == 'parent' and value[1][0] == 'text'
                        and Path(value[1][1]) in namespaces):
                    return ('path', ('text', str(file.parent)))
                if name in {'as_posix', 'resolve'}:
                    return ('path-method', name, value[1])
            if isinstance(value, tuple) and value[0] in {'instance', 'class'}:
                if value[0] == 'instance' and name in value[2]:
                    return value[2][name]
                implementation = method(value[1], name, required=False)
                if implementation is None:
                    if value[0] == 'instance' and name in direct_fields(value[1]):
                        return ('field', name)
                    fail()
                if value[0] == 'instance' and plain_decorator(implementation, 'property'):
                    expression = returned_expression(implementation, ast.Return)
                    names, _ = function_env(implementation)
                    if expression is None or len(names) != 1:
                        fail()
                    return self.value(expression, {names[0]: value})
                return ('function', implementation, value, None)
            fail()

        def value(self, node, scope):
            self.remaining -= 1
            if self.remaining < 0:
                fail()
            if isinstance(node, ast.Constant) and type(node.value) in {str, bool}:
                return ('text', node.value) if type(node.value) is str else node.value
            if isinstance(node, ast.Name):
                if node.id in scope:
                    return scope[node.id]
                if node.id == '__file__':
                    return ('text', str(node_paths[node]))
                binding = namespace(node_paths[node]).get(node.id)
                if binding is not None:
                    if (binding[0] == 'symbol' and len(binding) == 3
                            and binding[1] in sys.modules and (file.parent / (binding[1] + '.py')).is_file()):
                        return sibling(binding[1])[binding[2]]
                    return binding
                if node.id == 'getattr':
                    return ('getattr',)
                if node.id == 'super' and '@method' in scope:
                    return ('super-call',)
            if isinstance(node, (ast.Tuple, ast.List)):
                return [self.value(item, scope) for item in node.elts]
            if isinstance(node, ast.Dict) and all(isinstance(key, ast.Constant) and type(key.value) is str for key in node.keys):
                return {key.value: self.value(item, scope) for key, item in zip(node.keys, node.values)}
            if isinstance(node, ast.Subscript) and isinstance(node.slice, ast.Constant):
                value = self.value(node.value, scope)
                if isinstance(value, (dict, list)):
                    return value[node.slice.value]
            if isinstance(node, ast.BinOp):
                left, right = self.value(node.left, scope), self.value(node.right, scope)
                if isinstance(node.op, ast.Add):
                    return ('concat', text(left), text(right))
                if isinstance(node.op, ast.Div) and isinstance(left, tuple) and left[0] == 'path':
                    return ('path', ('join', left[1], text(right)))
            if isinstance(node, ast.Attribute):
                return self.attribute(self.value(node.value, scope), node.attr)
            if isinstance(node, ast.Call):
                function = self.value(node.func, scope)
                args = [self.value(arg, scope) for arg in node.args]
                named = {}
                for kw in node.keywords:
                    value = self.value(kw.value, scope)
                    items = {kw.arg: value} if kw.arg else value
                    if not isinstance(items, dict) or named.keys() & items.keys():
                        fail()
                    named.update(items)
                if (function == ('symbol', 'pathlib', 'Path') and len(args) == 1 and not named):
                    return args[0] if isinstance(args[0], tuple) and args[0][0] == 'path' else ('path', text(args[0]))
                if function == ('symbol', 'robot.libraries.BuiltIn', 'BuiltIn') and not args and not named:
                    return ('built-in',)
                if function == ('getattr',) and len(args) == 2 and not named and text(args[1])[0] == 'text':
                    return self.attribute(args[0], args[1][1])
                if function == ('normalize',) and len(args) == 1 and not named:
                    return ('normalize', text(args[0]))
                if function == ('import-module',) and len(args) == 1 and not named and text(args[0])[0] == 'text':
                    sibling(args[0][1])
                    return ('module', args[0][1])
                if function == ('super-call',) and not args and not named:
                    owner, receiver = scope['@method']
                    return ('super', base_class(owner, namespace(owner[0])[owner[1]][2]), receiver)
                if (function == ('symbol', 'functools', 'partial') and args and not named
                        and isinstance(args[0], tuple) and args[0][0] == 'function'):
                    return ('partial', args[0], args[1:])
                if isinstance(function, tuple) and function[0] == 'partial':
                    args = function[2] + args
                    function = function[1]
                if isinstance(function, tuple) and function[0] == 'construct':
                    return self.instance(function[1], args, named)
                if isinstance(function, tuple) and function[0] == 'instance':
                    function = self.attribute(function, '__call__')
                if isinstance(function, tuple) and function[0] == 'function':
                    return self.invoke(function[1], function[2], args, named, function[3])
                if isinstance(function, tuple) and function[0] == 'path-method' and not args and not named:
                    return function[2] if function[1] == 'as_posix' else ('path', ('absolute', function[2]))
                if isinstance(function, tuple) and function[0] == 'endswith-method' and len(args) == 1 and not named:
                    return ('endswith', function[1], text(args[0]))
                if isinstance(function, tuple) and function[0] == 'import' and len(args) == 1 and not named:
                    self.effects.append((function[1], text(args[0])))
                    return None
            fail()

    imports = {}
    root = namespace(file)
    for keyword in library.keywords:
        try:
            exported = keyword.method
            function = exported.__func__ if type(exported) is MethodType else exported
            if type(function) is not FunctionType or Path(function.__code__.co_filename).resolve() != file:
                continue
            owner = library.code
            receiver = None
            summary = Summary()
            if type(owner) is ModuleType:
                entry = root[function.__name__]
                if entry[0] != 'function':
                    continue
                node = entry[1]
            elif isinstance(owner, type) and owner.__name__ in root:
                if any(item in vars(owner) for item in ('__getattr__', '__getattribute__', '__setattr__')):
                    continue
                class_key = (file, owner.__name__)
                node = method(class_key, function.__name__)
                if type(exported) is MethodType:
                    if isinstance(exported.__self__, type):
                        receiver = ('class', class_key)
                    else:
                        args, named = library.init.positional, library.init.named
                        if not all(type(value) is str for value in [*args, *named.values()]):
                            continue
                        receiver = summary.instance(class_key, [('text', arg) for arg in args],
                                                    {name: ('text', arg) for name, arg in named.items()})
                        # A field written by another keyword is tracked at the Robot call site.
                        for field in written_fields(class_key):
                            receiver[2].pop(field, None)
            else:
                continue
            if node.lineno != function.__code__.co_firstlineno and not node.decorator_list:
                continue
            names, defaults = function_env(node)
            names = names[1:] if receiver is not None else names
            named_only = []
            if node.args.kwarg:
                named_only = sorted({item.slice.value for item in ast.walk(node)
                                     if isinstance(item, ast.Subscript) and isinstance(item.value, ast.Name)
                                     and item.value.id == node.args.kwarg.arg and isinstance(item.slice, ast.Constant)
                                     and isinstance(item.slice.value, str) and item.slice.value not in names})
            initial_fields = dict(receiver[2]) if receiver is not None and receiver[0] == 'instance' else {}
            summary.invoke(node, receiver, [('arg', name) for name in names],
                           {name: ('arg', name) for name in named_only})
            updated = {key: val for key, val in receiver[2].items() if key not in initial_fields} if receiver and receiver[0] == 'instance' else {}
            field = None
            if not summary.effects and len(updated) == 1:
                field, value = next(iter(updated.items()))
                if field in direct_fields(receiver[1]):
                    summary.effects.append(('set_field', text(value)))
            elif updated and receiver[0] == 'instance' and updated.keys() & direct_fields(receiver[1]):
                continue
            if len(summary.effects) == 1:
                kind, expression = summary.effects[0]
                imports[keyword.name] = {'kind': kind, 'path': expression, 'parameters': names + named_only,
                                         'namedOnly': named_only, 'defaults': defaults, 'origin': str(file),
                                         'condition': summary.condition, 'field': field}
        except (KeyError, IndexError, TypeError, ValueError, RecursionError):
            pass

    def referenced_fields(expression):
        if isinstance(expression, tuple):
            if expression[0] == 'field':
                return {expression[1]}
            return set().union(*(referenced_fields(part) for part in expression[1:]))
        return set()

    # Only replay Python state when an import actually depends on it.
    needed = set()
    for effect in imports.values():
        if effect['kind'] != 'set_field':
            needed.update(referenced_fields(effect['path']) | referenced_fields(effect['condition']))
    while True:
        dependencies = set().union(*(referenced_fields(effect['path']) for effect in imports.values()
                                     if effect['kind'] == 'set_field' and effect['field'] in needed))
        if dependencies <= needed:
            break
        needed.update(dependencies)
    return {name: json.dumps(effect) for name, effect in imports.items()
            if effect['kind'] != 'set_field' or effect['field'] in needed}


class AmbiguousLocalModule(ImportError):
    pass


class StaticAPIUnavailable(Exception):
    pass


def static_declaration_library(name):
    """Use Robot's static keyword creator without executing an unknown constructor."""
    import inspect
    from robot.utils import Importer
    from robot.running.testlibraries import ClassLibrary
    from robot.running.librarykeyword import LibraryInit
    code, source = Importer('library').import_class_or_module(name, return_source=True)
    if not inspect.isclass(code):
        raise StaticAPIUnavailable()
    for method in ('get_keyword_names', 'getKeywordNames', 'run_keyword', 'runKeyword', '__getattr__', '__del__'):
        if inspect.getattr_static(code, method, None) is not None:
            raise StaticAPIUnavailable()
    for method in ('__dir__', '__getattribute__'):
        if inspect.getattr_static(code, method) is not inspect.getattr_static(object, method):
            raise StaticAPIUnavailable()
    try:
        instance = object.__new__(code)
    except TypeError:
        raise StaticAPIUnavailable() from None
    library = ClassLibrary(code, LibraryInit.from_class(code), source=source)
    library.instance = instance
    library._has_listeners = False
    library.create_keywords()
    return library


class RepositorySourceFinder(importlib.abc.MetaPathFinder):
    """Resolve unique helper modules in explicitly supplied source directories."""
    def __init__(self, directories, explicit):
        self.directories = list(dict.fromkeys(directories))
        self.explicit = explicit
        self.cache = {}

    def find_spec(self, fullname, path=None, target=None):
        if path is not None or '.' in fullname or fullname == 'robot' or fullname in getattr(sys, 'stdlib_module_names', sys.builtin_module_names):
            return None
        if fullname not in self.cache:
            explicit = importlib.machinery.PathFinder.find_spec(fullname, self.explicit)
            if explicit is not None:
                # A file import's temporary sys.path entry has been removed by
                # the time its constructor runs. Keep its own helpers available.
                return explicit if explicit.origin else None
            found = {}
            for directory in self.directories:
                spec = importlib.machinery.PathFinder.find_spec(fullname, [directory])
                if spec is not None and spec.origin and spec.origin not in {'built-in', 'frozen'}:
                    found[str(Path(spec.origin).resolve())] = spec
            self.cache[fullname] = found
        found = self.cache[fullname]
        if len(found) > 1:
            raise AmbiguousLocalModule('Ambiguous repository Python module: ' + fullname)
        return next(iter(found.values()), None)


def import_failure(error):
    """Keep useful import identifiers, never raw exception/constructor output."""
    if isinstance(error, StaticAPIUnavailable):
        return dict(category='argument_dependent_api', hint='provide_statically_known_constructor_arguments')
    messages, seen = [], set()
    current = error
    is_import = False
    while current is not None and id(current) not in seen and len(seen) < 8:
        seen.add(id(current))
        is_import |= isinstance(current, ImportError)
        messages.append(str(current))
        current = current.__cause__ or current.__context__
    text = '\n'.join(messages)
    if 'Ambiguous repository Python module:' in text:
        match = re.search(r'Ambiguous repository Python module: ([A-Za-z_][A-Za-z0-9_]*)', text)
        return dict(category='ambiguous_local_module', module=match[1] if match else '',
                    hint='configure_an_explicit_python_import_path')
    identifier = r'[A-Za-z_][A-Za-z0-9_.]*'
    missing = re.search(r"No module named ['\"](" + identifier + r")[\"']", text)
    if missing:
        return dict(category='missing_module', module=missing[1],
                    hint='check_dependency_declarations_and_import_paths')
    symbol = re.search(r"cannot import name ['\"](" + identifier + r")[\"'] from "
                       r"(?:partially initialized module )?['\"](" + identifier + r")[\"']", text)
    if symbol:
        circular = 'partially initialized module' in text or 'circular import' in text
        return dict(category='circular_import' if circular else 'missing_symbol',
                    module=symbol[2], symbol=symbol[1],
                    hint='check_import_cycles' if circular else 'check_dependency_api_compatibility')
    if re.search(r'cannot open shared object file|DLL load failed|undefined symbol:', text, re.I):
        return dict(category='native_dependency', hint='check_native_runtime_libraries')
    if is_import or 'ImportError:' in text:
        return dict(category='import_error', hint='check_library_imports_and_dependency_versions')
    if 'Initializing library ' in text and ' failed:' in text:
        return dict(category='initialization_failed', hint='check_library_constructor_arguments_and_runtime_configuration')
    if re.search(r'Library .+ expected .*arguments?, got|Library .+ got (?:unexpected|multiple)', text):
        return dict(category='invalid_arguments', hint='check_library_import_arguments')
    return None


def digest(data):
    return hashlib.sha256(json.dumps(data, sort_keys=True, separators=(",", ":")).encode()).hexdigest()


def import_context(diagnostic, request):
    """Locate a failed import without executing alternatives or changing versions."""
    if not diagnostic or diagnostic.get('category') not in {'missing_module', 'missing_symbol', 'circular_import', 'ambiguous_local_module'}:
        return
    name = diagnostic['module']
    paths = [Path(p).resolve() for p in request.get('searchPaths', []) + request.get('sourceDirectories', [])]
    dependencies = [Path(p).resolve() for p in request.get('dependencyPaths', [])]
    library = Path(request.get('library', ''))
    if library.is_file():
        paths.insert(0, library.resolve().parent)
    if diagnostic.get('category') == 'missing_module' and request.get('library','').split('.')[0] == name.split('.')[0]:
        alternatives=set()
        for root in paths + dependencies:
            pending=[(root,[])]
            for part in name.split('.'):
                following=[]
                for directory,components in pending:
                    try: children=list(directory.iterdir())
                    except OSError: continue
                    for child in children:
                        actual=child.stem if child.suffix=='.py' else child.name
                        if actual.casefold()==part.casefold() and (child.is_dir() or child.suffix=='.py'):
                            following.append((child,components+[actual]))
                pending=following
            alternatives.update('.'.join(components) for _,components in pending if '.'.join(components)!=name)
        if alternatives:
            diagnostic.update(category='import_name_case_mismatch',candidateModules=sorted(alternatives),
                              hint='check_case_sensitive_python_import_name')
    def scope(path):
        if any(path.is_relative_to(Path(root).resolve()) for root in request.get('sourceRoots', [])):
            return 'project'
        if any(path.is_relative_to(root) for root in dependencies):
            return 'dependency'
        return 'project' if any(path.is_relative_to(root) for root in paths) else 'tooling_or_other'
    loaded = sys.modules.get(name)
    origin = vars(loaded).get('__file__') if loaded is not None else None
    selected = Path(origin).resolve() if isinstance(origin, str) and Path(origin).is_file() else None
    if selected is not None:
        diagnostic.update(moduleOrigin=str(selected), moduleOriginScope=scope(selected))
    candidates = dict.fromkeys([selected] if selected else [])
    relative = Path(*name.split('.'))
    for root in paths + dependencies:
        for candidate in (root / relative.with_suffix('.py'), root / relative / '__init__.py'):
            if candidate.is_file():
                candidates[candidate.resolve()] = None
    found = []
    import ast
    for candidate in candidates:
        declared = None
        if diagnostic.get('symbol') and candidate.suffix == '.py' and candidate.stat().st_size <= 2 * 1024 * 1024:
            try:
                tree = ast.parse(candidate.read_text(encoding='utf-8-sig'))
                names = {node.name for node in tree.body if isinstance(node, (ast.FunctionDef, ast.AsyncFunctionDef, ast.ClassDef))}
                for node in tree.body:
                    if isinstance(node, (ast.Import, ast.ImportFrom)):
                        names.update(alias.asname or alias.name.split('.')[0] for alias in node.names)
                    elif isinstance(node, (ast.Assign, ast.AnnAssign)):
                        for target in node.targets if isinstance(node, ast.Assign) else [node.target]:
                            names.update(item.id for item in ast.walk(target) if isinstance(item, ast.Name))
                declared = diagnostic['symbol'] in names
            except (OSError, UnicodeError, SyntaxError):
                pass
        found.append(dict(path=str(candidate), scope=scope(candidate), declaresRequestedSymbol=declared))
    diagnostic['moduleCandidates'] = found
    diagnostic['shadowingSuspected'] = selected is not None and any(
        item['path'] != str(selected) and item['declaresRequestedSymbol'] is True for item in found)


def prefer_target_modules(host_sites, library=''):
    """A cached tooling module must not hide an explicitly available target copy."""
    replaced = []
    search = list(sys.path)
    path = Path(library)
    if path.is_file():
        search.insert(0, str(path.resolve().parent))
    for name, module in list(sys.modules.items()):
        if '.' in name or name == 'robot' or module is None:
            continue
        origin = vars(module).get('__file__')
        if not isinstance(origin, str):
            continue
        origin = Path(origin).resolve()
        if not any(origin.is_relative_to(root) for root in host_sites):
            continue
        spec = (SOURCE_FINDER.find_spec(name) if SOURCE_FINDER else None) or importlib.machinery.PathFinder.find_spec(name, search)
        if spec is None or not spec.origin or spec.origin in {'built-in', 'frozen'}:
            continue
        target = Path(spec.origin).resolve()
        if target == origin or any(target.is_relative_to(root) for root in host_sites):
            continue
        for cached in list(sys.modules):
            if cached == name or cached.startswith(name + '.'):
                del sys.modules[cached]
        replaced.append(name)
    return replaced


class SourceFingerprint:
    """Hash each file and directory once per probe, including overlapping roots."""

    def __init__(self, request):
        self.cache_directory = Path(request["cacheDirectory"]).resolve()
        self.files = {}
        self.directories = {}

    def file(self, path):
        if path not in self.files:
            self.files[path] = hashlib.sha256(path.read_bytes()).hexdigest()
        return self.files[path]

    def tree(self, root):
        root = Path(root).resolve()
        if root.is_file():
            return self.file(root)
        return self.directory(root)

    def directory(self, root):
        if root in self.directories:
            return self.directories[root]
        self.directories[root] = None  # Break directory alias cycles on Windows.
        entries = []
        try:
            with os.scandir(root) as listing:
                children = sorted(listing, key=lambda entry: entry.name)
        except OSError:
            children = ()  # Like os.walk, skip unreadable directories.
        for child in children:
            if child.is_symlink():
                continue
            path = root / child.name
            if child.is_dir(follow_symlinks=False):
                if child.name in IGNORE:
                    continue
                # Windows junctions can reach the same directory through
                # another name. Resolve directory entries there before descent.
                if os.name == 'nt':
                    path = path.resolve()
                    if root.is_relative_to(path):
                        continue
                if path != self.cache_directory:
                    child_hash = self.directory(path)
                    if child_hash is not None:
                        entries.append((child.name, "dir", child_hash))
            elif path.suffix.lower() in EXTENSIONS and str(path) not in EXCLUDED_FILES:
                entries.append((child.name, "file", self.file(path)))
        self.directories[root] = digest(entries)
        return self.directories[root]


def module_source(name, standard):
    if name in standard:
        import robot
        return Path(robot.__file__).parent, name != "Remote"
    path = Path(name)
    if path.is_file():
        return path.parent.resolve(), True
    if path.is_dir():
        return path.resolve(), True
    target = "robot.libraries." + name if name in standard else name
    search = sys.path
    found = None
    full = []
    for part in target.split("."):
        full.append(part)
        try:
            spec = (SOURCE_FINDER.find_spec(part) if len(full) == 1 and SOURCE_FINDER else None) or importlib.machinery.PathFinder.find_spec(".".join(full), search)
        except AmbiguousLocalModule:
            return None, False  # Report per-library during generation, not as a batch probe failure.
        if spec is None:
            break  # A final class name can legitimately be part of the import.
        if found is None:
            if spec.submodule_search_locations:
                found = Path(next(iter(spec.submodule_search_locations)))
            elif spec.origin and spec.origin not in {"built-in", "frozen"}:
                found = Path(spec.origin)
        search = list(spec.submodule_search_locations or [])
        if not search:
            break
    return found, found is not None and target not in {"Remote", "robot.libraries.Remote"}


def materialize(expression, unescape):
    if "data" in expression:
        return data_variable_value(expression["data"])
    if "value" in expression:
        return expression["value"]
    if "literal" in expression:
        return unescape(expression["literal"])
    if "variable" in expression:
        return materialize(expression["variable"], unescape)
    parts = [materialize(part, unescape) for part in expression["parts"]]
    return parts[0] if len(parts) == 1 else "".join(str(part) for part in parts)


def data_variable_value(value):
    """Match Robot's YAML/JSON importer, including nested DotDict attributes."""
    from robot.utils import DotDict
    if "mapping" in value:
        return DotDict((data_variable_value(key), data_variable_value(item)) for key, item in value["mapping"])
    if "sequence" in value:
        return [data_variable_value(item) for item in value["sequence"]]
    return value["scalar"]


def variable_object_attributes(value):
    """Read plain fields and constant getters without invoking user descriptors."""
    from _collections import _tuplegetter
    from inspect import CO_ASYNC_GENERATOR, CO_COROUTINE, CO_GENERATOR, getattr_static
    from types import FunctionType, GetSetDescriptorType, SimpleNamespace

    cls = type(value)
    if type(cls) is not type:
        return {}
    tuple_object = issubclass(cls, tuple)
    getter = (SimpleNamespace.__getattribute__ if cls is SimpleNamespace else
              tuple.__getattribute__ if tuple_object else object.__getattribute__)
    if getattr_static(cls, "__getattribute__") is not getter:
        return {}
    descriptor = getattr_static(value, "__dict__", None)
    fields = vars(value) if (cls is SimpleNamespace or
                             type(descriptor) is GetSetDescriptorType and descriptor.__name__ == "__dict__") else {}
    names = {name for name in fields if type(name) is str}
    for base in cls.__mro__:
        names.update(name for name, descriptor in vars(base).items()
                     if type(descriptor) in (property, _tuplegetter))
    if len(names) > 64:
        return {}
    result = {}
    for name in names:
        if type(name) is not str or not name.isidentifier() or name.startswith("_"):
            continue
        item = getattr_static(value, name, None)
        if type(item) is _tuplegetter and tuple_object:
            try:
                item = item.__get__(value, cls)
            except (IndexError, TypeError):
                continue
        elif type(item) is property:
            function = item.fget
            if type(function) is not FunctionType:
                continue
            code = function.__code__
            if (code.co_argcount != 1 or code.co_kwonlyargcount
                    or code.co_flags & (CO_GENERATOR | CO_COROUTINE | CO_ASYNC_GENERATOR) or len(code.co_code) > 4096):
                continue
            instructions = [op for op in dis.get_instructions(code)
                            if op.opname not in {'RESUME', 'NOP', 'CACHE', 'EXTENDED_ARG', 'COPY_FREE_VARS'}]
            if [op.opname for op in instructions] not in (['LOAD_CONST', 'RETURN_VALUE'], ['RETURN_CONST']):
                continue
            item = instructions[0].argval
        elif name not in fields or item is not fields[name]:
            continue
        if type(item) is str and len(item) <= 2048:
            result[name] = item
    return result


def render(expression, variables, unescape, counter):
    if "literal" in expression:
        return expression["literal"]
    if "parts" in expression:
        return "".join(render(part, variables, unescape, counter) for part in expression["parts"])
    name = "${IKORA_AUTODOC_%d}" % counter[0]
    counter[0] += 1
    variables[name] = materialize(expression, unescape)
    return name


def main(request, response):
    global SOURCE_FINDER
    # Documented metadata-only initialization hook (e.g. KubeLibrary). Confined
    # to this isolated exporter; never changes the analysed test environment.
    if request["mode"] != "variables":
        os.environ["INIT_FOR_LIBDOC_ONLY"] = "1"
    EXCLUDED_FILES.update(str(Path(p).resolve()) for p in request.get("excludedFiles", []))
    # Import the configured environment's Robot installation before project paths
    # are added. Project files named robot.py must not replace the framework.
    sys.path[:] = [p for p in sys.path if p and Path(p).resolve() != Path.cwd().resolve()]
    import robot
    from robot.libraries import STDLIBS
    from robot.utils import unescape
    version_match = re.fullmatch(r"(\d+)\.(\d+)(?:\.(\d+))?(.*)", robot.__version__)
    version = tuple(int(part or 0) for part in version_match.groups()[:3]) if version_match else ()
    prerelease = version_match and re.search(r"(?:a|b|rc|dev)", version_match.group(4), re.I)
    if version < (7, 5, 1) or version == (7, 5, 1) and prerelease:
        raise RuntimeError("Automatic generation requires Robot Framework 7.5.1 or newer")
    if "dependencyPaths" in request:
        # Robot is the modern measuring instrument. Target dependencies are
        # isolated: a missing historical library must not fall back to a newer
        # package installed alongside the analysis tooling.
        host_sites = {Path(p).resolve() for p in site.getsitepackages() + [site.getusersitepackages()]}
        sys.path[:] = [p for p in sys.path if Path(p).resolve() not in host_sites]
        sys.path[:0] = request["dependencyPaths"]
    sys.path[:0] = request["searchPaths"]
    explicit = list(request['searchPaths'])
    library_path = Path(request.get('library', request.get('path', '')))
    if library_path.is_file():
        explicit.insert(0, str(library_path.resolve().parent))
    SOURCE_FINDER = RepositorySourceFinder(request.get('sourceDirectories', []), explicit)
    sys.meta_path.insert(0, SOURCE_FINDER)
    if "dependencyPaths" in request:
        response['isolatedModules'] = prefer_target_modules(host_sites, request.get('library', request.get('path', '')))
    os.chdir(request["executionDirectory"])
    if request["mode"] == "variables":
        import math
        from robot.variables.filesetter import PythonImporter
        arguments = [materialize(expression, unescape) for expression in request["arguments"]]
        def portable(value, budget, depth=0):
            budget[0] -= 1
            if budget[0] < 0 or depth > 8:
                return False
            if isinstance(value, float):
                return math.isfinite(value)
            if value is None or isinstance(value, (str, bool, int)):
                return True
            if type(value) is list:
                return len(value) <= 64 and all(portable(item, budget, depth + 1) for item in value)
            if type(value) is dict:
                return len(value) <= 64 and all(type(key) is str and portable(item, budget, depth + 1)
                                                for key, item in value.items())
            return False

        values = []
        for name, value in PythonImporter().import_variables(request["path"], arguments):
            if not isinstance(name, str):
                raise ValueError("Variable names must be strings")
            known = portable(value, [512])
            item = {"name": name, "known": known}
            if known:
                item["value"] = value
            else:
                attributes = variable_object_attributes(value)
                if attributes:
                    item["attributes"] = attributes
            values.append(item)
        response.update(variables=values, interpreter=sys.executable, robot=robot.__version__)
        return
    if request["mode"] == "probe":
        fingerprints = SourceFingerprint(request)
        sources, roots = [], set()
        for path in request["searchPaths"] + request.get('sourceRoots', []) + request.get('sourceDirectories', []):
            root = Path(path).resolve()
            if root not in roots and root.is_dir():
                roots.add(root)
                sources.append((path, fingerprints.directory(root)))
        environment = {k: v for k, v in os.environ.items() if not k.startswith("IKORA_LIBDOC_")}
        dependency_key = request.get("dependencyEnvironmentKey")
        if dependency_key is None:
            dependency_key = sorted((str(d.metadata.get("Name") or ""), str(d.version or ""))
                                    for d in importlib.metadata.distributions())
        environment_key = digest({"python": sys.executable, "version": sys.version, "robot": robot.__version__,
                                  "frameworkSource": fingerprints.tree(Path(robot.__file__).parent),
                                  "packages": dependency_key, "environment": environment, "sources": sources})
        items = []
        for item in request["libraries"]:
            source, cacheable = module_source(item["library"], STDLIBS)
            inputs = []
            for argument in item["arguments"]:
                value = materialize(argument, unescape)
                if isinstance(value, str):
                    for candidate in [value, value.split("=", 1)[-1]]:
                        try:
                            if Path(candidate).is_file():
                                inputs.append((str(Path(candidate).resolve()), fingerprints.tree(candidate)))
                        except (OSError, ValueError):
                            pass
            entry = {"id": item["id"], "source": digest([fingerprints.tree(source) if source else "unlocated", inputs]),
                     "cacheable": cacheable}
            if "alias" in item:
                alias = materialize(item["alias"], unescape)
                if not isinstance(alias, str):
                    entry["error"] = "Library alias must resolve to a string"
                else:
                    entry["alias"] = alias
            items.append(entry)
        response.update(environment=environment_key, libraries=items, interpreter=sys.executable, robot=robot.__version__)
    else:
        from robot.variables import Variables
        from robot.running import TestLibrary
        from robot.libdocpkg.model import LibraryDoc
        from robot.libdocpkg.robotbuilder import KeywordDocBuilder
        variables = Variables()
        for name, value in [("${True}", True), ("${False}", False), ("${None}", None), ("${EMPTY}", "")]:
            variables[name] = value
        counter = [0]
        arguments = [render(expression, variables, unescape, counter) for expression in request["arguments"]]
        library = (static_declaration_library(request['library']) if request.get('staticDeclarationOnly')
                   else TestLibrary.from_name(request["library"], args=arguments, variables=variables))
        # Robot can retain a bad keyword (e.g. a duplicate normalized name)
        # while the rest of the library remains usable. Do not discard its API.
        invalid_keywords = [keyword.name for keyword in library.keywords if keyword.error]
        library.keywords = [keyword for keyword in library.keywords if not keyword.error]
        document = LibraryDoc(name=request["library"], version=library.version, scope=library.scope.name)
        document.keywords = KeywordDocBuilder().build_keywords(library)
        # Only keyword signatures are retained below. Type documentation is not
        # needed, and its builder is absent in earlier Robot 7 releases. The XML
        # writer still expects a mapping for annotated return values.
        for keyword in document.keywords:
            keyword.type_docs.setdefault("return", {})
        document.save(request["output"], format="XML")
        # Cache only API metadata, not library docs, source paths, initializers,
        # example code, or constructor values.
        spec = ET.parse(request["output"])
        root = spec.getroot()
        root.attrib = {k: v for k, v in root.attrib.items() if k in {"name", "version", "type", "specversion"}}
        entries = list(root.findall("kw")) + list(root.findall("./keywords/kw"))
        if len(entries) != len(document.keywords):
            raise RuntimeError("Unsupported Libdoc keyword layout")
        for child in list(root):
            if child.tag not in {"kw", "keywords"}:
                root.remove(child)
        embedded = {kw.name: kw.embedded.name.pattern for kw in library.keywords if kw.embedded}
        returns = {}
        imports = {}
        if request['library'].lower().endswith('.py') and not request.get('staticDeclarationOnly'):
            try:
                imports = local_keyword_imports(library, request['library'])
            except (OSError, SyntaxError, ValueError, RecursionError):
                pass
            for kw in library.keywords:
                try:
                    value = literal_keyword_return(kw)
                    if value is not None:
                        returns[kw.name] = value
                except (AttributeError, TypeError, ValueError):
                    pass
        for keyword in entries:
            keyword.attrib = {"name": keyword.attrib["name"]}
            for field in list(keyword):
                if field.tag != "arguments":
                    keyword.remove(field)
            if keyword.attrib['name'] in embedded:
                ET.SubElement(keyword, 'embedded').text = embedded[keyword.attrib['name']]
            if keyword.attrib['name'] in returns:
                kind, value = returns[keyword.attrib['name']]
                ET.SubElement(keyword, 'literal-return', type=kind).text = value
            if keyword.attrib['name'] in imports:
                ET.SubElement(keyword, 'runtime-library-import').text = imports[keyword.attrib['name']]
        for name in invalid_keywords:
            ET.SubElement(root, 'invalid-keyword', name=name)
        spec.write(request["output"], encoding="utf-8", xml_declaration=True)
        response.update(keywords=len(document.keywords), version=library.version,
                        invalidKeywords=invalid_keywords)


def run_request(read_request):
    result = {"schema": SCHEMA, "pid": os.getpid()}
    request = {}
    try:
        request = read_request()
        main(request, result)
    except BaseException as error:
        # Keep constructor values and arbitrary library output out of the report.
        diagnostic = import_failure(error)
        try:
            import_context(diagnostic, request)
        except Exception:
            pass  # Diagnostic discovery must never replace the original failure.
        result.update(error=type(error).__name__, reason=diagnostic['category'] if diagnostic else
                      "unsupported_robot" if "requires Robot Framework" in str(error) else "generation_failed")
        if diagnostic:
            result['importFailure'] = diagnostic
    return request, result


def pipe_request(marker):
    # Keep arbitrary constructor output off the protocol stream, including
    # low-level writes and output from children. The duplicate is not inherited.
    with os.fdopen(os.dup(sys.stdout.fileno()), "wb") as channel, open(os.devnull, "wb") as silence:
        os.dup2(silence.fileno(), sys.stdout.fileno())
        os.dup2(silence.fileno(), sys.stderr.fileno())
        input_stream = sys.stdin.buffer
        _, result = run_request(lambda: json.loads(input_stream.readline().decode("utf-8")))
        channel.write(b"\n" + marker.encode("ascii") + json.dumps(result).encode("utf-8") + b"\n")
        channel.flush()
        input_stream.readline()  # Acknowledge only after Java has stopped any descendants.
    return result


if __name__ == "__main__":
    if sys.argv[1] == "--pipe":
        result = pipe_request(sys.argv[2])
    else:
        request_path, response_path = (Path(path).resolve() for path in sys.argv[1:3])
        request, result = run_request(lambda: json.loads(request_path.read_text(encoding="utf-8")))
        temporary = response_path.with_suffix(".tmp")
        temporary.write_text(json.dumps(result), encoding="utf-8")
        os.replace(temporary, response_path)
        if request.get("acknowledge"):
            acknowledgement = response_path.with_suffix(".ack")
            deadline = time.monotonic() + 30
            while not acknowledgement.exists() and time.monotonic() < deadline:
                time.sleep(0.01)
    raise SystemExit(1 if "error" in result else 0)
