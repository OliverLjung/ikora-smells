*** Test Cases ***
While Twenty Iterations
    ${i}=    Set Variable    ${0}
    WHILE    $i < 20
        Run Keyword    Target Action
        ${i}=    Evaluate    $i + 1
    END

While Twenty Dynamic Calls
    ${target}=    Set Variable    Target Action
    ${i}=    Set Variable    ${0}
    WHILE    $i < 20
        Run Keyword    ${target}
        ${i}=    Evaluate    $i + 1
    END

While Assignment At End
    ${i}=    Set Variable    ${0}
    ${target}=    Set Variable    Target Action
    WHILE    $i < 20
        ${target}=    Set Variable    Target Action
        ${i}=    Evaluate    $i + 1
    END
    Run Keyword    ${target}

For Large Range Dispatch
    ${target}=    Set Variable    Target Action
    FOR    ${i}    IN RANGE    1025
        Run Keyword    ${target}
    END

Nested Four Loops
    ${target}=    Set Variable    Target Action
    FOR    ${a}    IN RANGE    3
        FOR    ${b}    IN RANGE    3
            FOR    ${c}    IN RANGE    3
                FOR    ${d}    IN RANGE    3
                    Run Keyword    ${target}
                END
            END
        END
    END

While Counter Condition Target
    ${i}=    Set Variable    ${0}
    WHILE    $i < 20
        ${target}=    Set Variable If    $i >= 0    Target Action    Target Action
        Run Keyword    ${target}
        ${i}=    Evaluate    $i + 1
    END

*** Keywords ***
Target Action
    No Operation
