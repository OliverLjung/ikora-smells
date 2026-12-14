*** Settings ***
Resource    helper.resource

*** Test Cases ***
While Initially False
    VAR    ${target}    Actual Keyword
    WHILE    $False
        VAR    ${target}    Missing Keyword
    END
    Run Keyword    ${target}

While Break Once
    VAR    ${target}    Missing Keyword
    WHILE    $True
        VAR    ${target}    Actual Keyword
        BREAK
    END
    Run Keyword    ${target}

While Continue Then Assign
    VAR    ${i}    ${0}
    VAR    ${target}    Missing Keyword
    WHILE    ${i} < 2
        ${i}    Evaluate    ${i} + 1
        IF    ${i} == 1    CONTINUE
        VAR    ${target}    Actual Keyword
    END
    Run Keyword    ${target}

Test Scope From Resource While
    Set Through While
    Run Keyword    ${target}

Try Else Target
    TRY
        No Operation
    EXCEPT
        VAR    ${target}    Missing Keyword
    ELSE
        VAR    ${target}    Actual Keyword
    END
    Run Keyword    ${target}

Inline If Variable
    IF    $True    VAR    ${target}    Actual Keyword
    Run Keyword    ${target}

Conditional Keyword Return
    ${target}    Run Keyword If    $True    Return Actual    ELSE    Return Missing
    Run Keyword    ${target}

While Updated Target
    ${target}    Set Variable    Missing Keyword
    ${i}    Set Variable    ${0}
    WHILE    ${i} < 1
        ${target}    Set Variable    Actual Keyword
        ${i}    Evaluate    ${i} + 1
    END
    Run Keyword    ${target}

*** Keywords ***
Actual Keyword
    No Operation
Return Actual
    RETURN    Actual Keyword
Return Missing
    RETURN    Missing Keyword
