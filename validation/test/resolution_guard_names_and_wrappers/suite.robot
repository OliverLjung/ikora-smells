*** Settings ***

*** Test Cases ***
Wrapper Kinds
    ${kw}    Set Variable    Target Keyword A
    Run Keyword If    ${True}    ${kw}
    Run Keyword And Return Status    ${kw}
    Run Keyword And Ignore Error    ${kw}
    Wait Until Keyword Succeeds    1x    1s    ${kw}
    Run Keywords    ${kw}    AND    Target Keyword B

Normalised Names
    ${kw}    Set Variable    target_keyword a
    Run Keyword    ${kw}

Bdd Prefix
    ${kw}    Set Variable    Target Keyword A
    Run Keyword    Given ${kw}

*** Keywords ***
Target Keyword A
    [Arguments]    @{a}    &{k}
    No Operation

Target Keyword B
    [Arguments]    @{a}    &{k}
    No Operation
