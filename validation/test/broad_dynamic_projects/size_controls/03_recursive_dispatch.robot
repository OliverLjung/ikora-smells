*** Test Cases ***
03_recursive_dispatch
    Dynamic Recurse    ${8}
*** Keywords ***
Dynamic Recurse
    [Arguments]    ${n}
    IF    $n > 0
        ${next}    Evaluate    $n - 1
        Run Keyword    Dynamic Recurse    ${next}
    END
