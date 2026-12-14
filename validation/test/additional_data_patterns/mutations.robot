*** Settings ***
Library    Collections
*** Test Cases ***
Append Expanded List
    @{targets}    Create List
    @{add}    Create List    Actual Keyword
    Append To List    ${targets}    @{add}
    Run Keyword    ${targets}[0]
Append Scalar Control
    @{targets}    Create List
    Append To List    ${targets}    Actual Keyword
    Run Keyword    ${targets}[0]
Append Nested List
    @{inner}    Create List    Wrong Keyword
    @{outer}    Create List    ${inner}
    Append To List    ${outer}[0]    Actual Keyword
    Run Keyword    ${outer}[0][1]
Set Nested List Value
    @{inner}    Create List    Wrong Keyword
    @{outer}    Create List    ${inner}
    Set List Value    ${outer}[0]    0    Actual Keyword
    Run Keyword    ${outer}[0][0]
Set Nested Dictionary Value
    &{inner}    Create Dictionary    target=Wrong Keyword
    &{outer}    Create Dictionary    inner=${inner}
    Set To Dictionary    ${outer}[inner]    target=Actual Keyword
    Run Keyword    ${outer}[inner][target]
Nested Dict Assignment
    &{inner}    Create Dictionary    target=Wrong Keyword
    &{outer}    Create Dictionary    inner=${inner}
    ${outer}[inner][target]    Set Variable    Actual Keyword
    Run Keyword    ${outer}[inner][target]
Remove Nested List
    @{inner}    Create List    Wrong Keyword    Actual Keyword
    @{outer}    Create List    ${inner}
    Remove From List    ${outer}[0]    0
    Run Keyword    ${outer}[0][0]
Reverse Nested List
    @{inner}    Create List    Wrong Keyword    Actual Keyword
    @{outer}    Create List    ${inner}
    Reverse List    ${outer}[0]
    Run Keyword    ${outer}[0][0]
Set Variable List Slice
    @{targets}    Create List    Wrong Keyword    Wrong Keyword
    @{replacement}    Create List    Actual Keyword
    ${targets}[0:1]    Set Variable    ${replacement}
    Run Keyword    ${targets}[0]
*** Keywords ***
Actual Keyword
    No Operation
Wrong Keyword
    Fail    Wrong target was selected.
