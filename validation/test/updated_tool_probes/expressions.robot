*** Test Cases ***
Capitalization swapcase
    ${target}    Evaluate    'tARGET eXISTS'.swapcase()
    Run Keyword    ${target}

String translate
    ${target}    Evaluate    'Target_Exists'.translate(str.maketrans('_', ' '))
    Run Keyword    ${target}

String split once
    ${target}    Evaluate    'Target Exists,Other'.split(',')[0]
    Run Keyword    ${target}

String rsplit once
    ${target}    Evaluate    'Other,Target Exists'.rsplit(',', 1)[1]
    Run Keyword    ${target}

String partition
    ${target}    Evaluate    'Target Exists|Other'.partition('|')[0]
    Run Keyword    ${target}

String removeprefix
    ${target}    Evaluate    'xTarget Exists'.removeprefix('x')
    Run Keyword    ${target}

String removesuffix
    ${target}    Evaluate    'Target Existsx'.removesuffix('x')
    Run Keyword    ${target}

String center strip
    ${target}    Evaluate    'Target Exists'.center(20).strip()
    Run Keyword    ${target}

Percent format
    ${target}    Evaluate    '%s %s' % ('Target', 'Exists')
    Run Keyword    ${target}

Format map
    ${target}    Evaluate    '{name}'.format_map({'name': 'Target Exists'})
    Run Keyword    ${target}

Unicode normalize
    ${target}    Evaluate    unicodedata.normalize('NFKC', 'Target Exists')    modules=unicodedata
    Run Keyword    ${target}

Getattr string
    ${target}    Evaluate    getattr('target exists', 'title')()
    Run Keyword    ${target}

Lambda function
    ${target}    Evaluate    (lambda x: x.title())('target exists')
    Run Keyword    ${target}

Operator concat
    ${target}    Evaluate    operator.add('Target ', 'Exists')    modules=operator
    Run Keyword    ${target}

Join generator
    ${target}    Evaluate    ''.join(x for x in ['Target', ' Exists'])
    Run Keyword    ${target}

Generator next filter
    ${target}    Evaluate    next(x for x in ['Other', 'Target Exists'] if x.startswith('Target'))
    Run Keyword    ${target}

Dict get fallback
    ${target}    Evaluate    {'x': 'Target Exists'}.get('x', 'Other')
    Run Keyword    ${target}

Dict item view
    ${target}    Evaluate    list({'x':'Target Exists'}.values())[0]
    Run Keyword    ${target}

Dict union
    ${target}    Evaluate    ({'a':'Other'} | {'a':'Target Exists'})['a']
    Run Keyword    ${target}

List slice reverse
    ${target}    Evaluate    ['Other', 'Target Exists'][::-1][0]
    Run Keyword    ${target}

Tuple reversed
    ${target}    Evaluate    tuple(reversed(('Other', 'Target Exists')))[0]
    Run Keyword    ${target}

Comprehension condition arithmetic
    ${target}    Evaluate    [x for i,x in enumerate(['Other','Target Exists']) if i == 1][0]
    Run Keyword    ${target}

Zip dict
    ${target}    Evaluate    dict(zip(['k'], ['Target Exists']))['k']
    Run Keyword    ${target}

Map lambda
    ${target}    Evaluate    list(map(lambda x: x.title(), ['target exists']))[0]
    Run Keyword    ${target}

Filter lambda
    ${target}    Evaluate    list(filter(lambda x: x.startswith('Target'), ['Other', 'Target Exists']))[0]
    Run Keyword    ${target}

Sorted key length
    ${target}    Evaluate    sorted(['x', 'Target Exists'], key=len)[1]
    Run Keyword    ${target}

Max key length
    ${target}    Evaluate    max(['x', 'Target Exists'], key=len)
    Run Keyword    ${target}

Conditional isinstance
    ${target}    Evaluate    'Target Exists' if isinstance(1, int) else 'Other'
    Run Keyword    ${target}

Regex substitution
    ${target}    Evaluate    re.sub('XXX', 'Exists', 'Target XXX')    modules=re
    Run Keyword    ${target}

Regex match group
    ${target}    Evaluate    re.match('(Target .*)', 'Target Exists').group(1)    modules=re
    Run Keyword    ${target}

Path basename
    ${target}    Evaluate    pathlib.PurePosixPath('/a/Target Exists').name    modules=pathlib
    Run Keyword    ${target}

Base64 decode
    ${target}    Evaluate    base64.b64decode('VGFyZ2V0IEV4aXN0cw==').decode()    modules=base64
    Run Keyword    ${target}

String conversion
    ${target}    Evaluate    str(b'Target Exists', 'utf8')
    Run Keyword    ${target}

Arithmetic index
    ${target}    Evaluate    ['Other', 'Target Exists'][2 // 2]
    Run Keyword    ${target}

*** Keywords ***
Target Exists
    No Operation
