*** Settings ***
*** Test Cases ***
A1 Exact Name In Wait Until Keyword Succeeds
    Wait Until Keyword Succeeds    3x    1s    Verify Widget Is Ready    w1    label=x
A2 Exact Name In Run Keyword And Return Status
    ${ok}    Run Keyword And Return Status    Verify Widget Is Ready    w1
A3 Doubled Suffix Control
    Wait Until Keyword Succeeds    3x    1s    Verify Widget Is Ready And Is Ready    w1
*** Keywords ***
Verify Widget Is Ready
    [Arguments]    ${w}    ${label}=${EMPTY}
    No Operation
