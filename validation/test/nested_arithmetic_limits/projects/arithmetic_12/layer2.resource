*** Settings ***

*** Keywords ***
Node 9
    [Arguments]    ${target}    ${label}
    ${n}    Set Variable    ${0}
    WHILE    $n < 1
        IF    $n + 1 == 1
            Node 10    ${target}    right
        ELSE
            Node 10    ${target}    left
        END
        ${n}    Evaluate    $n + 1
    END
Node 10
    [Arguments]    ${target}    ${label}
    ${n}    Set Variable    ${0}
    WHILE    $n < 1
        IF    $n + 1 == 1
            Node 11    ${target}    right
        ELSE
            Node 11    ${target}    left
        END
        ${n}    Evaluate    $n + 1
    END
Node 11
    [Arguments]    ${target}    ${label}
    ${n}    Set Variable    ${0}
    WHILE    $n < 1
        IF    $n + 1 == 1
            Node 12    ${target}    right
        ELSE
            Node 12    ${target}    left
        END
        ${n}    Evaluate    $n + 1
    END
Node 12
    [Arguments]    ${target}    ${label}
    Run Keyword    ${target}
