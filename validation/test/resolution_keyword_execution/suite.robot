*** Settings ***
*** Variables ***
${FLAG}    ${True}
*** Test Cases ***
B1 Run Keywords And Run Keyword If In The Body
    Run Keywords    Log    x    AND    Run Keyword If    ${FLAG}    Delete Gadget Entry    n1
B2 Run Keywords And Run Keyword If In The Teardown
    No Operation
    [Teardown]    Run Keywords    Log    x    AND    Run Keyword If    ${FLAG}    Delete Gadget Entry    n1
B3 Abbreviated Name Control
    Run Keywords    Log    x    AND    Run Keyword If    ${FLAG}    Delete Gdgt Entry    n1
*** Keywords ***
Delete Gadget Entry
    [Arguments]    ${n}
    No Operation
