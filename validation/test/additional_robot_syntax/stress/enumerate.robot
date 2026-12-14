*** Test Cases ***
Budget enumerate
    ${target}=    Set Variable    Target Action
    @{items}=    Create List    Target Action
    @{many}=    Create List    x    x    x    x    x    x    x    x    x    x    x    x    x    x    x    x    x    x    x    x    x    x    x    x    x    x    x    x    x    x    x    x
    FOR    ${a}    IN RANGE    32
        FOR    ${index}    ${b}    IN ENUMERATE    @{many}
            ${x}=    Set Variable    ${target}
            ${x}=    Set Variable    ${target}
            ${x}=    Set Variable    ${target}
            ${x}=    Set Variable    ${target}
            ${x}=    Set Variable    ${target}
            ${x}=    Set Variable    ${target}
            ${x}=    Set Variable    ${target}
            ${x}=    Set Variable    ${target}
            ${x}=    Set Variable    ${target}
            ${x}=    Set Variable    ${target}
            ${x}=    Set Variable    ${target}
            ${x}=    Set Variable    ${target}
            ${x}=    Set Variable    ${target}
            ${x}=    Set Variable    ${target}
            ${x}=    Set Variable    ${target}
            ${x}=    Set Variable    ${target}
            ${x}=    Set Variable    ${target}
            ${x}=    Set Variable    ${target}
            ${x}=    Set Variable    ${target}
            ${x}=    Set Variable    ${target}
            ${x}=    Set Variable    ${target}
            ${x}=    Set Variable    ${target}
            ${x}=    Set Variable    ${target}
            ${x}=    Set Variable    ${target}
            Run Keyword    ${target}
        END
    END
*** Keywords ***
Target Action
    No Operation
