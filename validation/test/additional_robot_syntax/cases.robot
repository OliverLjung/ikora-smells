*** Settings ***
Library    Collections
Library    String
Variables    values.py

*** Test Cases ***
Nested Variable Name
    ${selector}=    Set Variable    DESTINATION
    Run Keyword    ${${selector}}

Variable File Dictionary Key
    Run Keyword    ${ROUTES}[primary]

Variable File List Negative Index
    Run Keyword    ${ROUTES_LIST}[-1]

List Remove Index As Target
    @{items}=    Create List    unused    Target Action
    ${target}=    Remove From List    ${items}    -1
    Run Keyword    ${target}

Dictionary Pop As Target
    &{items}=    Create Dictionary    target=Target Action
    ${target}=    Pop From Dictionary    ${items}    target
    Run Keyword    ${target}

Keyword Status Return
    ${ok}    ${value}=    Run Keyword And Ignore Error    Return Target
    Should Be Equal    ${ok}    PASS
    Run Keyword    ${value}

Run Keyword And Expect Error Return
    ${error}=    Run Keyword And Expect Error    Target Action    Fail    Target Action
    Run Keyword    ${error}

Try Except Message Target
    TRY
        Fail    Target Action
    EXCEPT    AS    ${message}
        Run Keyword    ${message}
    END

For Enumerate Target
    @{items}=    Create List    Target Action
    FOR    ${index}    ${target}    IN ENUMERATE    @{items}
        Run Keyword    ${target}
    END

Dictionary Values Target
    &{items}=    Create Dictionary    a=Target Action
    @{values}=    Get Dictionary Values    ${items}
    Run Keyword    ${values}[0]

*** Keywords ***
Target Action
    No Operation

Return Target
    RETURN    Target Action

