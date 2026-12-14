*** Keywords ***
Orchestrate
    [Arguments]    ${target}
    ${i}=    Set Variable    ${0}
    WHILE    ${i} < 2
        Node 0    ${target}    right
        ${i}=    Evaluate    ${i} + 1
    END
Node 0
    [Arguments]    ${target}    ${label}
    ${n}=    Set Variable    ${0}
    WHILE    $n < 1
        IF    ($n << 1) == 0
            Node 1    ${target}    right
        ELSE
            Node 1    ${target}    left
        END
        ${n}=    Evaluate    $n + 1
    END
Node 1
    [Arguments]    ${target}    ${label}
    ${n}=    Set Variable    ${0}
    WHILE    $n < 1
        IF    ($n << 1) == 0
            Node 2    ${target}    right
        ELSE
            Node 2    ${target}    left
        END
        ${n}=    Evaluate    $n + 1
    END
Node 2
    [Arguments]    ${target}    ${label}
    ${n}=    Set Variable    ${0}
    WHILE    $n < 1
        IF    ($n << 1) == 0
            Node 3    ${target}    right
        ELSE
            Node 3    ${target}    left
        END
        ${n}=    Evaluate    $n + 1
    END
Node 3
    [Arguments]    ${target}    ${label}
    ${n}=    Set Variable    ${0}
    WHILE    $n < 1
        IF    ($n << 1) == 0
            Node 4    ${target}    right
        ELSE
            Node 4    ${target}    left
        END
        ${n}=    Evaluate    $n + 1
    END
Node 4
    [Arguments]    ${target}    ${label}
    ${n}=    Set Variable    ${0}
    WHILE    $n < 1
        IF    ($n << 1) == 0
            Node 5    ${target}    right
        ELSE
            Node 5    ${target}    left
        END
        ${n}=    Evaluate    $n + 1
    END
Node 5
    [Arguments]    ${target}    ${label}
    ${n}=    Set Variable    ${0}
    WHILE    $n < 1
        IF    ($n << 1) == 0
            Node 6    ${target}    right
        ELSE
            Node 6    ${target}    left
        END
        ${n}=    Evaluate    $n + 1
    END
Node 6
    [Arguments]    ${target}    ${label}
    ${n}=    Set Variable    ${0}
    WHILE    $n < 1
        IF    ($n << 1) == 0
            Node 7    ${target}    right
        ELSE
            Node 7    ${target}    left
        END
        ${n}=    Evaluate    $n + 1
    END
Node 7
    [Arguments]    ${target}    ${label}
    ${n}=    Set Variable    ${0}
    WHILE    $n < 1
        IF    ($n << 1) == 0
            Node 8    ${target}    right
        ELSE
            Node 8    ${target}    left
        END
        ${n}=    Evaluate    $n + 1
    END
Node 8
    [Arguments]    ${target}    ${label}
    ${n}=    Set Variable    ${0}
    WHILE    $n < 1
        IF    ($n << 1) == 0
            Node 9    ${target}    right
        ELSE
            Node 9    ${target}    left
        END
        ${n}=    Evaluate    $n + 1
    END
Node 9
    [Arguments]    ${target}    ${label}
    ${n}=    Set Variable    ${0}
    WHILE    $n < 1
        IF    ($n << 1) == 0
            Node 10    ${target}    right
        ELSE
            Node 10    ${target}    left
        END
        ${n}=    Evaluate    $n + 1
    END
Node 10
    [Arguments]    ${target}    ${label}
    ${n}=    Set Variable    ${0}
    WHILE    $n < 1
        IF    ($n << 1) == 0
            Node 11    ${target}    right
        ELSE
            Node 11    ${target}    left
        END
        ${n}=    Evaluate    $n + 1
    END
Node 11
    [Arguments]    ${target}    ${label}
    ${n}=    Set Variable    ${0}
    WHILE    $n < 1
        IF    ($n << 1) == 0
            Node 12    ${target}    right
        ELSE
            Node 12    ${target}    left
        END
        ${n}=    Evaluate    $n + 1
    END
Node 12
    [Arguments]    ${target}    ${label}
    ${n}=    Set Variable    ${0}
    WHILE    $n < 1
        IF    ($n << 1) == 0
            Node 13    ${target}    right
        ELSE
            Node 13    ${target}    left
        END
        ${n}=    Evaluate    $n + 1
    END
Node 13
    [Arguments]    ${target}    ${label}
    ${n}=    Set Variable    ${0}
    WHILE    $n < 1
        IF    ($n << 1) == 0
            Node 14    ${target}    right
        ELSE
            Node 14    ${target}    left
        END
        ${n}=    Evaluate    $n + 1
    END
Node 14
    [Arguments]    ${target}    ${label}
    ${n}=    Set Variable    ${0}
    WHILE    $n < 1
        IF    ($n << 1) == 0
            Node 15    ${target}    right
        ELSE
            Node 15    ${target}    left
        END
        ${n}=    Evaluate    $n + 1
    END
Node 15
    [Arguments]    ${target}    ${label}
    ${n}=    Set Variable    ${0}
    WHILE    $n < 1
        IF    ($n << 1) == 0
            Node 16    ${target}    right
        ELSE
            Node 16    ${target}    left
        END
        ${n}=    Evaluate    $n + 1
    END
Node 16
    [Arguments]    ${target}    ${label}
    Run Keyword    ${target}
