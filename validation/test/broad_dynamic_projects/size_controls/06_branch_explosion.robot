*** Test Cases ***
06_branch_explosion
    Branches    ${5}
*** Keywords ***
Branches
    [Arguments]    ${n}
    IF    $n > 0
        ${next}    Evaluate    $n - 1
        Branches    ${next}
        Branches    ${next}
    END
