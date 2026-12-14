*** Settings ***
Library    Collections
Library    String
Library    XML
Library    OperatingSystem
Library    DateTime
Library    target_library.py
Variables    values.py

*** Test Cases ***
Get Match Object Group
    ${pattern}=    Evaluate    __import__('re').compile('Target (.*)')
    ${match}=    Call Method    ${pattern}    match    Target Action
    ${suffix}=    Call Method    ${match}    group    ${1}
    Run Keyword    Target ${suffix}

String Get Lines Pattern
    ${result}=    Get Lines Matching Pattern    Target Action    Target*
    Run Keyword    ${result}

String Remove Suffix
    ${result}=    Remove String    Target Action!    !
    Run Keyword    ${result}

String Split From Right
    @{parts}=    Split String From Right    extra:Target Action    :    1
    Run Keyword    ${parts}[1]

XML XPath Text
    ${root}=    Parse XML    <root><item kind="x">Target Action</item></root>
    ${target}=    Get Element Text    ${root}    ./item[@kind='x']
    Run Keyword    ${target}

XML Element To String
    ${element}=    Parse XML    <TargetAction/>
    ${text}=    Element To String    ${element}
    ${target}=    Set Variable    Target Action
    Run Keyword    ${target}

OS Environment Default
    ${target}=    Get Environment Variable    IKORA_MATRIX_ABSENT_442188    Target Action
    Run Keyword    ${target}

DateTime Formatting
    ${stamp}=    Convert Date    2020-01-02    result_format=%Y
    Should Be Equal    ${stamp}    2020
    ${target}=    Set Variable    Target Action
    Run Keyword    ${target}

Library Scalar Return
    ${target}=    Produce Target
    Run Keyword    ${target}

Library Dictionary Return
    ${mapping}=    Produce Mapping
    Run Keyword    ${mapping}[target]

Library List Return
    @{targets}=    Produce Targets
    Run Keyword    ${targets}[0]

Library Generator Iteration
    ${targets}=    Produce Generator
    FOR    ${target}    IN    @{targets}
        Run Keyword    ${target}
    END

Library Return In Test Teardown
    [Teardown]    Dispatch Produced Target
    No Operation

Library Return In Setup
    [Setup]    Dispatch Produced Target
    No Operation

Library Return In Template
    [Template]    Dispatch Value
    Target Action

Call Method Dictionary Set Default
    &{values}=    Create Dictionary
    ${target}=    Call Method    ${values}    setdefault    a    Target Action
    Run Keyword    ${target}

Call Method String Format Map
    &{values}=    Create Dictionary    x=Target
    ${target}=    Call Method    {x} Action    format_map    ${values}
    Run Keyword    ${target}

Evaluate Unicode Name
    ${target}=    Evaluate    'Target ' + __import__('unicodedata').lookup('LATIN CAPITAL LETTER A') + 'ction'
    Run Keyword    ${target}

Evaluate JSON Loads
    ${target}=    Evaluate    __import__('json').loads('["Target Action"]')[0]
    Run Keyword    ${target}

Evaluate Base64 Decode
    ${target}=    Evaluate    __import__('base64').b64decode('VGFyZ2V0IEFjdGlvbg==').decode()
    Run Keyword    ${target}

Evaluate URL Unquote
    ${target}=    Evaluate    __import__('urllib.parse', fromlist=['']).unquote('Target%20Action')
    Run Keyword    ${target}

Evaluate String Template
    ${target}=    Evaluate    __import__('string').Template('Target '+chr(36)+'suffix').substitute(suffix='Action')
    Run Keyword    ${target}

Evaluate Itertools Chain
    ${target}=    Evaluate    ''.join(__import__('itertools').chain('Target ', 'Action'))
    Run Keyword    ${target}

Evaluate Regex Sub
    ${target}=    Evaluate    __import__('re').sub('_', ' ', 'Target_Action')
    Run Keyword    ${target}

Evaluate Operator Itemgetter
    ${target}=    Evaluate    __import__('operator').itemgetter('a')({'a':'Target Action'})
    Run Keyword    ${target}

*** Keywords ***
Target Action
    No Operation
Dispatch Produced Target
    ${target}=    Produce Target
    Run Keyword    ${target}
Dispatch Value
    [Arguments]    ${value}
    Run Keyword    ${value}
