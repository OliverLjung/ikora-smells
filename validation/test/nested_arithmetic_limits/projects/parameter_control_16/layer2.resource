*** Settings ***

*** Keywords ***
Node 12
    [Arguments]    ${target}    ${label}
    ${n}    Set Variable    ${0}
    WHILE    $n < 1
        IF    '${label}' == 'left'
            Node 13    ${target}    left
        ELSE
            Node 13    ${target}    right
        END
        ${n}    Evaluate    $n + 1
    END
Node 13
    [Arguments]    ${target}    ${label}
    ${n}    Set Variable    ${0}
    WHILE    $n < 1
        IF    '${label}' == 'left'
            Node 14    ${target}    left
        ELSE
            Node 14    ${target}    right
        END
        ${n}    Evaluate    $n + 1
    END
Node 14
    [Arguments]    ${target}    ${label}
    ${n}    Set Variable    ${0}
    WHILE    $n < 1
        IF    '${label}' == 'left'
            Node 15    ${target}    left
        ELSE
            Node 15    ${target}    right
        END
        ${n}    Evaluate    $n + 1
    END
Node 15
    [Arguments]    ${target}    ${label}
    ${n}    Set Variable    ${0}
    WHILE    $n < 1
        IF    '${label}' == 'left'
            Node 16    ${target}    left
        ELSE
            Node 16    ${target}    right
        END
        ${n}    Evaluate    $n + 1
    END
Node 16
    [Arguments]    ${target}    ${label}
    Run Keyword    ${target}
