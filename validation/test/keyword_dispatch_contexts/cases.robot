*** Settings ***
Resource    actions.resource
Variables    values.py
Library    Collections
Library    String

*** Test Cases ***
Resource Return Through TRY
    TRY
        ${target}=    Resource Target    try
        Run Keyword    ${target}
    FINALLY
        No Operation
    END

Dictionary Mutation In WHILE
    &{mapping}=    Create Dictionary    target=ignored
    Set To Dictionary    ${mapping}    target=${PY_TARGET}
    WHILE    True    limit=2
        Run Keyword    ${mapping}[target]
        BREAK
    END

String Replacement In Inline IF
    ${target}=    Replace String    Go_Action    _    ${SPACE}
    IF    True    Run Keyword    ${target}

Variable File Bytes Decode
    ${target}=    Evaluate    bytes($PARTS).decode('ascii')
    Run Keyword    ${target}

Resource Embedded Argument
    Execute route alpha

Keyword Only Arguments
    Dispatch Named    target=${PY_TARGET}

List Comprehension In Template
    [Template]    Dispatch Computed
    alpha
    beta

*** Keywords ***
Dispatch Named
    [Arguments]    @{unused}    ${target}
    ${chosen}=    Evaluate    ''.join(reversed(list(reversed($target))))
    Run Keyword    ${chosen}

Dispatch Computed
    [Arguments]    ${item}
    ${chosen}=    Evaluate    ''.join([c for c in $PY_TARGET if c])
    Run Keyword    ${chosen}
