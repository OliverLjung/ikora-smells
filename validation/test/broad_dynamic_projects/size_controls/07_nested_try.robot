*** Test Cases ***
07_nested_try
    Outer Try    ${6}
*** Keywords ***
Outer Try
    [Arguments]    ${n}
    TRY
        IF    $n > 0
            ${next}    Evaluate    $n - 1
            Outer Try    ${next}
        END
    FINALLY
        No Operation
    END
