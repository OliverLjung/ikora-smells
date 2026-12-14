*** Settings ***
Library    Collections

*** Test Cases ***
Budget collections
    ${target}=    Set Variable    Target Action
    @{items}=    Create List    Target Action
    @{many}=    Create List    x    x    x    x    x    x    x    x    x    x    x    x    x    x    x    x    x    x    x    x    x    x    x    x    x    x    x    x    x    x    x    x
    FOR    ${a}    IN RANGE    32
        FOR    ${b}    IN RANGE    32
            ${x}=    Get From List    ${items}    0
            ${x}=    Get From List    ${items}    0
            ${x}=    Get From List    ${items}    0
            ${x}=    Get From List    ${items}    0
            ${x}=    Get From List    ${items}    0
            ${x}=    Get From List    ${items}    0
            ${x}=    Get From List    ${items}    0
            ${x}=    Get From List    ${items}    0
            ${x}=    Get From List    ${items}    0
            ${x}=    Get From List    ${items}    0
            ${x}=    Get From List    ${items}    0
            ${x}=    Get From List    ${items}    0
            ${x}=    Get From List    ${items}    0
            ${x}=    Get From List    ${items}    0
            ${x}=    Get From List    ${items}    0
            ${x}=    Get From List    ${items}    0
            ${x}=    Get From List    ${items}    0
            ${x}=    Get From List    ${items}    0
            ${x}=    Get From List    ${items}    0
            ${x}=    Get From List    ${items}    0
            ${x}=    Get From List    ${items}    0
            ${x}=    Get From List    ${items}    0
            ${x}=    Get From List    ${items}    0
            ${x}=    Get From List    ${items}    0
            Run Keyword    ${target}
        END
    END
*** Keywords ***
Target Action
    No Operation

