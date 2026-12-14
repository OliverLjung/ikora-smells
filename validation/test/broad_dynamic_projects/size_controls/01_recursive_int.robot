*** Test Cases ***
01_recursive_int
    Recurse    ${8}
*** Keywords ***
Recurse
    [Arguments]    ${n}
    IF    $n > 0
        ${next}    Evaluate    $n - 1
        Recurse    ${next}
    END
