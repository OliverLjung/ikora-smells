*** Test Cases ***
For list slice
    @{names}    Create List    Target Exists    Target Exists
    FOR    ${name}    IN    @{names}[0:1]
        Run Keyword    ${name}
    END

Variable typed inline
    Test Typed Target    Target Exists

Keyword with double spaces in name
    Keyword\ \ Space

FOR ZIP fill
    @{names}    Create List    Target Exists    Target Exists
    @{labels}    Create List    x
    FOR    ${name}    ${label}    IN ZIP    ${names}    ${labels}    mode=LONGEST    fill=y
        Run Keyword    ${name}
    END

Inline variable method
    Run Keyword    ${{str("Target Exists")}}

*** Keywords ***
Target Exists
    No Operation
Test Typed Target
    [Arguments]    ${target: str}
    Run Keyword    ${target}
Möt ${who}
    No Operation
Repeat ${text:a+}
    No Operation
Keyword\ \ Space
    No Operation
Check Value
    [Arguments]    ${value}
    Should Not Be Empty    ${value}
With Keyword Teardown
    [Teardown]    Target Exists
    Target Exists
Use Target List
    [Arguments]    @{targets}
    Run Keyword    @{targets}
