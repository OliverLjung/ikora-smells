*** Test Cases ***
Literal Slice Control
    @{targets}    Create List    Wrong Keyword    Actual Keyword    Wrong Keyword
    FOR    ${target}    IN    @{targets}[1:2]
        Run Keyword    ${target}
    END

Variable Slice Bound
    @{targets}    Create List    Wrong Keyword    Actual Keyword    Wrong Keyword
    ${start}    Set Variable    ${1}
    FOR    ${target}    IN    @{targets}[${start}:2]
        Run Keyword    ${target}
    END

*** Keywords ***
Actual Keyword
    No Operation
Wrong Keyword
    Fail    The slice selected the wrong element.
