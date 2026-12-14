*** Settings ***

*** Keywords ***
Node 9
    [Arguments]    ${target}    ${label}
    ${n}    Set Variable    ${0}
    WHILE    $n < 1
        IF    $False
            Node 10    ${target}    left
        ELSE
            Node 10    ${target}    right
        END
        ${n}    Evaluate    $n + 1
    END
Node 10
    [Arguments]    ${target}    ${label}
    ${n}    Set Variable    ${0}
    WHILE    $n < 1
        IF    $False
            Node 11    ${target}    left
        ELSE
            Node 11    ${target}    right
        END
        ${n}    Evaluate    $n + 1
    END
Node 11
    [Arguments]    ${target}    ${label}
    ${n}    Set Variable    ${0}
    WHILE    $n < 1
        IF    $False
            Node 12    ${target}    left
        ELSE
            Node 12    ${target}    right
        END
        ${n}    Evaluate    $n + 1
    END
Node 12
    [Arguments]    ${target}    ${label}
    Run Keyword    ${target}
