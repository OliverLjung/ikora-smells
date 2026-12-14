*** Test Cases ***
Budget
    ${target}    Set Variable    Actual Keyword
    FOR    ${a}    IN RANGE    32
        FOR    ${b}    IN RANGE    32
            ${x}    Set Variable    ${target}
            ${x}    Set Variable    ${target}
            ${x}    Set Variable    ${target}
            ${x}    Set Variable    ${target}
            ${x}    Set Variable    ${target}
            ${x}    Set Variable    ${target}
            ${x}    Set Variable    ${target}
            ${x}    Set Variable    ${target}
            ${x}    Set Variable    ${target}
            ${x}    Set Variable    ${target}
            ${x}    Set Variable    ${target}
            ${x}    Set Variable    ${target}
            ${x}    Set Variable    ${target}
            ${x}    Set Variable    ${target}
            ${x}    Set Variable    ${target}
            ${x}    Set Variable    ${target}
            ${x}    Set Variable    ${target}
            ${x}    Set Variable    ${target}
            ${x}    Set Variable    ${target}
            ${x}    Set Variable    ${target}
            ${x}    Set Variable    ${target}
            ${x}    Set Variable    ${target}
            ${x}    Set Variable    ${target}
            ${x}    Set Variable    ${target}
            Run Keyword    ${target}
        END
    END
*** Keywords ***
Actual Keyword
    No Operation
