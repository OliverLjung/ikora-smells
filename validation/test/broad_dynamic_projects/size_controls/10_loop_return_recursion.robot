*** Test Cases ***
10_loop_return_recursion
    Find Depth    ${8}
*** Keywords ***
Find Depth
    [Arguments]    ${n}
    FOR    ${x}    IN    once
        IF    $n <= 0    RETURN    done
        ${next}    Evaluate    $n - 1
        ${out}    Find Depth    ${next}
        RETURN    ${out}
    END
