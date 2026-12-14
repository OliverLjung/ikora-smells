*** Test Cases ***
02_mutual_recursive
    Even Hop    ${8}
*** Keywords ***
Even Hop
    [Arguments]    ${n}
    IF    $n > 0
        ${next}    Evaluate    $n - 1
        Odd Hop    ${next}
    END
Odd Hop
    [Arguments]    ${n}
    IF    $n > 0
        ${next}    Evaluate    $n - 1
        Even Hop    ${next}
    END
