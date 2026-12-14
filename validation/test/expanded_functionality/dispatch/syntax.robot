*** Settings ***
Library    Collections
*** Test Cases ***
Kwargs forwarding
    Forward Named    target=Target Exists

For zip longest
    @{a}    Create List    Target Exists
    @{b}    Create List    x
    FOR    ${v}    ${unused}    IN ZIP    ${a}    ${b}    mode=LONGEST
        Run Keyword    ${v}
    END

Keyword target from evaluate arithmetic
    ${target}    Evaluate    ['Missing', 'Target Exists'][1]
    Run Keyword    ${target}

Variable indirection list
    @{names}    Create List    Target Exists
    ${index}    Set Variable    ${0}
    Run Keyword    ${names}[${index}]

Variable attribute dict
    &{mapping}    Create Dictionary    k=Target Exists
    Run Keyword    ${mapping.k}

Expression variable keyword call
    Run Keyword    ${{"Target Exists"}}

*** Keywords ***
Target Exists
    No Operation
Value${number}Works
    No Operation
Pair ${first} and ${second}
    No Operation
Color ${colour:red|blue} selected
    No Operation
Keyword Named Only
    [Arguments]    @{pos}    ${mode}=slow
    Should Be Equal    ${mode}    fast
Forward Many
    [Arguments]    @{values}
    Run Keyword    @{values}
Forward Named
    [Arguments]    &{options}
    Run Keyword    ${options}[target]
Helper Sets Local
    Set Local Variable    ${mytarget}    Target Exists
    Run Keyword    ${mytarget}
Echo Argument
    [Arguments]    ${arg}
    Should Be Equal    ${arg}    one=two
Returns Value
    RETURN    Target Exists
