*** Settings ***
Resource    layer2.resource

*** Keywords ***
Node 5
    [Arguments]    ${target}    ${label}
    TRY
        IF    $False
            Node 6    ${target}    left
        ELSE
            Node 6    ${target}    right
        END
    FINALLY
        No Operation
    END
Node 6
    [Arguments]    ${target}    ${label}
    TRY
        IF    $False
            Node 7    ${target}    left
        ELSE
            Node 7    ${target}    right
        END
    FINALLY
        No Operation
    END
Node 7
    [Arguments]    ${target}    ${label}
    TRY
        IF    $False
            Node 8    ${target}    left
        ELSE
            Node 8    ${target}    right
        END
    FINALLY
        No Operation
    END
Node 8
    [Arguments]    ${target}    ${label}
    TRY
        IF    $False
            Node 9    ${target}    left
        ELSE
            Node 9    ${target}    right
        END
    FINALLY
        No Operation
    END
