*** Settings ***
Library    String
*** Test Cases ***
Budget
    ${target}    Set Variable    Actual Keyword
    FOR    ${a}    IN RANGE    32
        FOR    ${b}    IN RANGE    32
            ${x}    Wait Until Keyword Succeeds    1x    0s    Set Variable    sample
            ${x}    Wait Until Keyword Succeeds    1x    0s    Set Variable    sample
            ${x}    Wait Until Keyword Succeeds    1x    0s    Set Variable    sample
            ${x}    Wait Until Keyword Succeeds    1x    0s    Set Variable    sample
            ${x}    Wait Until Keyword Succeeds    1x    0s    Set Variable    sample
            ${x}    Wait Until Keyword Succeeds    1x    0s    Set Variable    sample
            ${x}    Wait Until Keyword Succeeds    1x    0s    Set Variable    sample
            ${x}    Wait Until Keyword Succeeds    1x    0s    Set Variable    sample
            ${x}    Wait Until Keyword Succeeds    1x    0s    Set Variable    sample
            ${x}    Wait Until Keyword Succeeds    1x    0s    Set Variable    sample
            ${x}    Wait Until Keyword Succeeds    1x    0s    Set Variable    sample
            ${x}    Wait Until Keyword Succeeds    1x    0s    Set Variable    sample
            ${x}    Wait Until Keyword Succeeds    1x    0s    Set Variable    sample
            ${x}    Wait Until Keyword Succeeds    1x    0s    Set Variable    sample
            ${x}    Wait Until Keyword Succeeds    1x    0s    Set Variable    sample
            ${x}    Wait Until Keyword Succeeds    1x    0s    Set Variable    sample
            ${x}    Wait Until Keyword Succeeds    1x    0s    Set Variable    sample
            ${x}    Wait Until Keyword Succeeds    1x    0s    Set Variable    sample
            ${x}    Wait Until Keyword Succeeds    1x    0s    Set Variable    sample
            ${x}    Wait Until Keyword Succeeds    1x    0s    Set Variable    sample
            ${x}    Wait Until Keyword Succeeds    1x    0s    Set Variable    sample
            ${x}    Wait Until Keyword Succeeds    1x    0s    Set Variable    sample
            ${x}    Wait Until Keyword Succeeds    1x    0s    Set Variable    sample
            ${x}    Wait Until Keyword Succeeds    1x    0s    Set Variable    sample
            Run Keyword    ${target}
        END
    END
*** Keywords ***
Actual Keyword
    No Operation
