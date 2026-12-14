*** Settings ***
Library          Collections

*** Test Cases ***
M01 Name From An Inner Loop Item Over Data Taken From An Outer Loop Item
    ${one}    Create Dictionary    keyword=Step Red
    ${steps}    Create List    ${one}
    ${group}    Create Dictionary    steps=${steps}
    ${groups}    Create List    ${group}
    Run Groups    ${groups}

M01a Same With The Values Read By Evaluate And A Skipped Group
    ${one}    Create Dictionary    keyword=Step Blue
    ${steps}    Create List    ${one}
    ${group}    Create Dictionary    steps=${steps}    enabled=${True}
    ${groups}    Create List    ${group}
    Run Groups Evaluated    ${groups}

M01b Name From A Single Loop Item
    ${one}    Create Dictionary    keyword=Step Red
    ${steps}    Create List    ${one}
    Run Steps Once    ${steps}

*** Keywords ***
Run Groups
    [Arguments]    ${groups}
    FOR    ${group}    IN    @{groups}
        ${steps}    Set Variable    ${group}[steps]
        FOR    ${step}    IN    @{steps}
            Run Keyword    ${step}[keyword]
        END
    END

Run Groups Evaluated
    [Arguments]    ${groups}
    FOR    ${group}    IN    @{groups}
        ${enabled}    Evaluate    $group.get('enabled', True)
        IF    not ${enabled}
            CONTINUE
        END
        ${steps}    Evaluate    $group.get('steps', [])
        FOR    ${idx}    ${step}    IN ENUMERATE    @{steps}    start=1
            ${name}    Evaluate    $step.get('keyword', '')
            Run Keyword    ${name}
        END
    END

Run Steps Once
    [Arguments]    ${steps}
    FOR    ${step}    IN    @{steps}
        Run Keyword    ${step}[keyword]
    END

Step Red
    No Operation

Step Blue
    No Operation
