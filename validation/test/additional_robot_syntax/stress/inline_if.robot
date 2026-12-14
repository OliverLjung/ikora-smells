*** Test Cases ***
Budget inline_if
    ${target}=    Set Variable    Target Action
    @{items}=    Create List    Target Action
    @{many}=    Create List    x    x    x    x    x    x    x    x    x    x    x    x    x    x    x    x    x    x    x    x    x    x    x    x    x    x    x    x    x    x    x    x
    FOR    ${a}    IN RANGE    32
        FOR    ${b}    IN RANGE    32
            IF    ${True}    No Operation
            IF    ${True}    No Operation
            IF    ${True}    No Operation
            IF    ${True}    No Operation
            IF    ${True}    No Operation
            IF    ${True}    No Operation
            IF    ${True}    No Operation
            IF    ${True}    No Operation
            IF    ${True}    No Operation
            IF    ${True}    No Operation
            IF    ${True}    No Operation
            IF    ${True}    No Operation
            IF    ${True}    No Operation
            IF    ${True}    No Operation
            IF    ${True}    No Operation
            IF    ${True}    No Operation
            IF    ${True}    No Operation
            IF    ${True}    No Operation
            IF    ${True}    No Operation
            IF    ${True}    No Operation
            IF    ${True}    No Operation
            IF    ${True}    No Operation
            IF    ${True}    No Operation
            IF    ${True}    No Operation
            Run Keyword    ${target}
        END
    END
*** Keywords ***
Target Action
    No Operation

