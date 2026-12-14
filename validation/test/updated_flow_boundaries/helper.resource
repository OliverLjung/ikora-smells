*** Keywords ***
Set Through While
    VAR    ${n}    ${0}
    WHILE    ${n} < 1
        VAR    ${target}    Actual Keyword    scope=TEST
        ${n}    Evaluate    ${n} + 1
    END
