*** Settings ***
Library    Collections
*** Test Cases ***
Boolean branch with list membership
    ${target}    Set Variable If    'a' in ['a', 'b']    Target Exists    Other
    Run Keyword    ${target}

Expression module json
    ${x}    Evaluate    json.loads('\"Target Exists\"')    modules=json
    Run Keyword    ${x}

Evaluate ternary inside string
    ${x}    Evaluate    ''.join(('Target', ' Exists'))
    Run Keyword    ${x}

Evaluate numeric fstring
    ${x}    Evaluate    f'Target {5-4}'
    Run Keyword    ${x}

Evaluate lambda
    ${x}    Evaluate    (lambda x: x)('Target Exists')
    Run Keyword    ${x}

Evaluate dictionary comprehension
    ${x}    Evaluate    {k:v for k,v in [('x', 'Target Exists')]}['x']
    Run Keyword    ${x}

Evaluate builtin next
    ${x}    Evaluate    next(iter(['Target Exists']))
    Run Keyword    ${x}

Get dictionary values target
    &{d}    Create Dictionary    a=Target Exists
    @{values}    Get Dictionary Values    ${d}
    Run Keyword    ${values}[0]

Call method dictionary get
    &{data}    Create Dictionary    item=Target Exists
    ${name}    Call Method    ${data}    get    item
    Run Keyword    ${name}

*** Keywords ***
Target Exists
    No Operation
Target 1
    No Operation
Return Target List
    @{x}    Create List    Target Exists
    RETURN    ${x}
Return Target Dict
    &{x}    Create Dictionary    key=Target Exists
    RETURN    ${x}
Get Target Conditionally
    Run Keyword If    True    Return From Keyword    Target Exists
    RETURN    Other
