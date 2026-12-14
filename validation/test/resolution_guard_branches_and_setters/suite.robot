*** Settings ***
Suite Setup    Init Names

*** Variables ***
${FLAG}    ${True}
${KW}      Target Keyword A

*** Test Cases ***
If Else Assign
    IF    ${FLAG}
        ${kw}    Set Variable    Target Keyword A
    ELSE
        ${kw}    Set Variable    Target Keyword B
    END
    Run Keyword    ${kw}

If Unknown Condition
    IF    ${UNKNOWN_FLAG}
        ${kw}    Set Variable    Target Keyword A
    ELSE
        ${kw}    Set Variable    Target Keyword B
    END
    Run Keyword    ${kw}

Set Variable If Name
    ${kw}    Set Variable If    ${FLAG}    Target Keyword A    Target Keyword B
    Run Keyword    ${kw}

Test Variable Setter
    Set Test Variable    ${kw}    Target Keyword A
    Run Keyword    ${kw}

Suite Variable Setter
    Set Suite Variable    ${kw2}    Target Keyword A
    Run Keyword    ${kw2}

Suite Setup Value
    Run Keyword    ${SETUP_KW}

Setter Overrides Table
    Set Suite Variable    ${KW}    Target Keyword B
    Run Keyword    ${KW}

*** Keywords ***
Init Names
    Set Suite Variable    ${SETUP_KW}    Target Keyword A

Target Keyword A
    [Arguments]    @{a}    &{k}
    No Operation

Target Keyword B
    [Arguments]    @{a}    &{k}
    No Operation
