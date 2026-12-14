*** Settings ***
Library      Collections
Variables    plans.yaml

*** Test Cases ***
L1 Loop Over Data List
    FOR    ${s}    IN    @{PLAN}[login]
        Run Keyword    ${s}[keyword]
    END

L2 Enumerate Over Data List
    FOR    ${i}    ${s}    IN ENUMERATE    @{PLAN}[login]
        Run Keyword    ${s}[keyword]
    END

L3 Evaluate Get On Loop Item
    FOR    ${s}    IN    @{PLAN}[login]
        ${name}    Evaluate    $s.get('keyword', '')
        Run Keyword    ${name}
    END

L4 Wrapper Gets List
    Run Steps Simple    ${PLAN}[login]

Run Login Plan
    Execute Steps    ${PLAN}[login]

Run Logout Plan
    Execute Steps    ${PLAN}[logout]

*** Keywords ***
Run Steps Simple
    [Arguments]    ${steps}
    FOR    ${s}    IN    @{steps}
        Run Keyword    ${s}[keyword]
    END

Execute Steps
    [Arguments]    ${steps}
    FOR    ${idx}    ${step}    IN ENUMERATE    @{steps}
        ${name}    Evaluate    $step.get('keyword', '')
        ${args}    Evaluate    $step.get('args', {})
        Run Keyword    ${name}    &{args}
    END

Target Keyword A
    [Arguments]    @{a}    &{k}
    No Operation

Target Keyword B
    [Arguments]    @{a}    &{k}
    No Operation
