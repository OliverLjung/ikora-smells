*** Settings ***
Library          Collections

*** Test Cases ***
V1 Known Data Replace Expression In The Name
    ${kind}    Set Variable    Foo
    ${lead}    Set Variable    pre_
    @{conds}    Create List    pre_a    pre_b
    &{data}    Create Dictionary    pre_a=1    pre_b=2
    FOR    ${c}    IN    @{conds}
        ${v}    Evaluate    $data.get('${c}', '')
        IF    '${v}' != '${EMPTY}'
            Run Keyword    Probe ${kind} Level ${c.replace('${lead}', '')}
        END
    END

V2 Known Data Passed To A Helper Keyword
    &{data}    Create Dictionary    pre_a=1    pre_b=2
    Check Conditions    ${data}

V3 Plain Variable In The Name Control
    ${kind}    Set Variable    Foo
    ${lead}    Set Variable    pre_
    @{conds}    Create List    pre_a    pre_b
    &{data}    Create Dictionary    pre_a=1    pre_b=2
    FOR    ${c}    IN    @{conds}
        ${v}    Evaluate    $data.get('${c}', '')
        IF    '${v}' != '${EMPTY}'
            Run Keyword    Probe ${kind} Level ${c}
        END
    END


*** Keywords ***
Check Conditions
    [Arguments]    ${data}
    ${kind}    Set Variable    Foo
    ${lead}    Set Variable    pre_
    @{conds}    Create List    pre_a    pre_b
    FOR    ${c}    IN    @{conds}
        ${v}    Evaluate    $data.get('${c}', '')
        IF    '${v}' != '${EMPTY}'
            Run Keyword    Probe ${kind} Level ${c.replace('${lead}', '')}
        END
    END

Probe ${kind} Level ${name}
    No Operation
