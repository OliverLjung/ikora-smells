*** Test Cases ***
12_return_aggregate
    ${data}    Nested Data    ${8}
    Should Be Equal    ${data}[name]    done
*** Keywords ***
Nested Data
    [Arguments]    ${n}
    IF    $n <= 0
        &{d}    Create Dictionary    name=done
        RETURN    ${d}
    END
    ${next}    Evaluate    $n - 1
    ${result}    Nested Data    ${next}
    RETURN    ${result}
