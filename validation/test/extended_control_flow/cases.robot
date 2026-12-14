*** Settings ***
Library    Collections
Library    String
Variables    values.py

*** Test Cases ***
List Slice Tail Step
    FOR    ${target}    IN    @{TARGETS}[1::2]
        Run Keyword    ${target}
    END

List Slice Reverse Empty Bound
    FOR    ${target}    IN    @{TARGETS}[::-2]
        Run Keyword    ${target}
    END

Nested List Loop Zip
    @{left}=    Create List    Target Action
    @{right}=    Create List    label
    FOR    ${target}    ${label}    IN ZIP    ${left}    ${right}
        Run Keyword    ${target}
    END

Dictionary Lookup With Variable Key
    ${key}=    Set Variable    primary
    Run Keyword    ${MAPPING}[${key}]

Try Finally Assigns Variable
    ${target}=    Set Variable    Wrong Action
    TRY
        No Operation
    FINALLY
        ${target}=    Set Variable    Target Action
    END
    Run Keyword    ${target}

Loop Scoped VAR
    FOR    ${n}    IN RANGE    1
        VAR    ${target}    Target Action    scope=TEST
    END
    Run Keyword    ${target}

Conditional Return From Keyword
    ${target}=    Conditional Value    ${True}
    Run Keyword    ${target}

String Get Lines Matching Pattern
    ${target}=    Get Lines Matching Pattern    Target Action${\n}ignored    Target*
    Run Keyword    ${target}

Collection Dictionary Items
    &{mapping}=    Create Dictionary    first=Target Action
    @{pairs}=    Get Dictionary Items    ${mapping}
    Run Keyword    ${pairs}[1]

Loop Exit On Condition
    ${target}=    Set Variable    Target Action
    FOR    ${n}    IN RANGE    2
        Exit For Loop If    ${n} == 0
        ${target}=    Set Variable    Wrong Action
    END
    Run Keyword    ${target}

*** Keywords ***
Target Action
    No Operation
Wrong Action
    Fail    Wrong target selected
Conditional Value
    [Arguments]    ${condition}
    IF    ${condition}    RETURN    Target Action
    RETURN    Wrong Action
