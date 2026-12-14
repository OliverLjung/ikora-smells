*** Settings ***
Library    Collections

*** Variables ***
@{SUITE_LIST}    Target Keyword A    Target Keyword B

*** Test Cases ***
For Literal List
    FOR    ${kw}    IN    Target Keyword A    Target Keyword B
        Run Keyword    ${kw}
    END

For Created List
    @{names}    Create List    Target Keyword A    Target Keyword B
    FOR    ${kw}    IN    @{names}
        Run Keyword    ${kw}
    END

For Enumerate
    FOR    ${i}    ${kw}    IN ENUMERATE    Target Keyword A    Target Keyword B
        Run Keyword    ${kw}
    END

For Suite List
    FOR    ${kw}    IN    @{SUITE_LIST}
        Run Keyword    ${kw}
    END

For Dict Items
    &{map}    Create Dictionary    a=Target Keyword A    b=Target Keyword B
    FOR    ${key}    ${kw}    IN    &{map}
        Run Keyword    ${kw}
    END

For Dict Keys Item Access
    &{map}    Create Dictionary    a=Target Keyword A    b=Target Keyword B
    ${keys}    Get Dictionary Keys    ${map}
    FOR    ${key}    IN    @{keys}
        Run Keyword    ${map}[${key}]
    END

For Unknown List
    FOR    ${kw}    IN    @{UNKNOWN_LIST}
        Run Keyword    ${kw}
    END

*** Keywords ***
Target Keyword A
    [Arguments]    @{a}    &{k}
    No Operation

Target Keyword B
    [Arguments]    @{a}    &{k}
    No Operation
