*** Settings ***

*** Keywords ***
Node 7
    [Arguments]    ${target}    ${label}
    ${n}    Set Variable    ${0}
    WHILE    $n < 1
        IF    $False
            Node 8    ${target}    left
        ELSE
            Node 8    ${target}    right
        END
        ${n}    Evaluate    $n + 1
    END
Node 8
    [Arguments]    ${target}    ${label}
    ${n}    Set Variable    ${0}
    WHILE    $n < 1
        IF    $False
            Node 9    ${target}    left
        ELSE
            Node 9    ${target}    right
        END
        ${n}    Evaluate    $n + 1
    END
Node 9
    [Arguments]    ${target}    ${label}
    Run Keyword    ${target}
