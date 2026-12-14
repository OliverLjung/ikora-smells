*** Test Cases ***
Budget forward
    ${target}    Set Variable    Actual Keyword
    FOR    ${a}    IN RANGE    32
        FOR    ${b}    IN RANGE    32
            Forward    ${target}
            Forward    ${target}
            Forward    ${target}
            Forward    ${target}
            Forward    ${target}
            Forward    ${target}
            Forward    ${target}
            Forward    ${target}
            Forward    ${target}
            Forward    ${target}
            Forward    ${target}
            Forward    ${target}
            Forward    ${target}
            Forward    ${target}
            Forward    ${target}
        END
    END
*** Keywords ***
Actual Keyword
    No Operation
Forward
    [Arguments]    ${name}
    Run Keyword    ${name}
Execute ${name} safely
    Run Keyword    ${name}
