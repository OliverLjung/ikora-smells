*** Settings ***

*** Keywords ***
Node 5
    [Arguments]    ${target}    ${label}
    ${n}    Set Variable    ${0}
    WHILE    $n < 1
        IF    $False
            Node 6    ${target}    left
        ELSE
            Node 6    ${target}    right
        END
        ${n}    Evaluate    $n + 1
    END
Node 6
    [Arguments]    ${target}    ${label}
    Run Keyword    ${target}
