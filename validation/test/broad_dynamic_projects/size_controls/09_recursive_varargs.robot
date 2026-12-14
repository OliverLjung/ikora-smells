*** Test Cases ***
09_recursive_varargs
    Forward Recurse    ${8}    a    b
*** Keywords ***
Forward Recurse
    [Arguments]    ${n}    @{args}
    IF    $n > 0
        ${next}    Evaluate    $n - 1
        Forward Recurse    ${next}    @{args}
    END
