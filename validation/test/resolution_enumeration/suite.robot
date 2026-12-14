*** Settings ***
Library          Collections

*** Test Cases ***
E01 Enumerate With Start Option
    ${steps}    Create List    Probe Red    Probe Blue
    FOR    ${idx}    ${step}    IN ENUMERATE    @{steps}    start=1
        Run Keyword    ${step}
    END

E01a Enumerate With Start Option Over Dictionaries Read Through Evaluate
    &{one}    Create Dictionary    keyword=Probe Red
    @{steps}    Create List    ${one}
    FOR    ${idx}    ${step}    IN ENUMERATE    @{steps}    start=1
        ${name}    Evaluate    $step.get('keyword', '')
        Run Keyword    ${name}
    END

E01b Enumerate With Start Zero And Item Access
    &{one}    Create Dictionary    keyword=Probe Blue
    @{steps}    Create List    ${one}
    FOR    ${idx}    ${step}    IN ENUMERATE    @{steps}    start=0
        Run Keyword    ${step}[keyword]
    END

*** Keywords ***
Probe Red
    No Operation

Probe Blue
    No Operation
