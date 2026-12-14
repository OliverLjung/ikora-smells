*** Settings ***

*** Keywords ***
Node 12
    [Arguments]    ${target}    ${label}
    ${n}    Set Variable    ${0}
    WHILE    $n < 1
        IF    $n + 1 == 1
            Node 13    ${target}    right
        ELSE
            Node 13    ${target}    left
        END
        ${n}    Evaluate    $n + 1
    END
Node 13
    [Arguments]    ${target}    ${label}
    ${n}    Set Variable    ${0}
    WHILE    $n < 1
        IF    $n + 1 == 1
            Node 14    ${target}    right
        ELSE
            Node 14    ${target}    left
        END
        ${n}    Evaluate    $n + 1
    END
Node 14
    [Arguments]    ${target}    ${label}
    ${n}    Set Variable    ${0}
    WHILE    $n < 1
        IF    $n + 1 == 1
            Node 15    ${target}    right
        ELSE
            Node 15    ${target}    left
        END
        ${n}    Evaluate    $n + 1
    END
Node 15
    [Arguments]    ${target}    ${label}
    ${n}    Set Variable    ${0}
    WHILE    $n < 1
        IF    $n + 1 == 1
            Node 16    ${target}    right
        ELSE
            Node 16    ${target}    left
        END
        ${n}    Evaluate    $n + 1
    END
Node 16
    [Arguments]    ${target}    ${label}
    Run Keyword    ${target}
